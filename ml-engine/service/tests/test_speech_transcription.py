"""Unit and integration tests for multilingual speech recognition and language normalization."""

import glob
import io
import os
import sys
import tempfile
import time
import unittest
import wave
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import patch

import numpy as np
from fastapi.testclient import TestClient

ML_ENGINE_DIR = Path(__file__).resolve().parents[2]
if str(ML_ENGINE_DIR) not in sys.path:
    sys.path.insert(0, str(ML_ENGINE_DIR))

from service.app import app  # noqa: E402
from service.normalizer import normalize_to_english  # noqa: E402
from service.speech import SpeechRecognizer, preprocess_audio_for_asr  # noqa: E402
from service.vocabulary import get_domain_vocabulary  # noqa: E402


def _make_wav_bytes(duration_sec: float = 1.0, sample_rate: int = 16000) -> bytes:
    buf = io.BytesIO()
    n_samples = int(duration_sec * sample_rate)
    t = np.linspace(0, duration_sec, n_samples, endpoint=False)
    tone = (0.2 * np.sin(2.0 * np.pi * 440.0 * t) * 32767.0).astype(np.int16)
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(tone.tobytes())
    return buf.getvalue()


class _FakeWhisperModel:
    def __init__(self, delay_sec: float = 0.0, text_tr: str = "", text_en: str = "", lang: str = "en"):
        self.delay_sec = delay_sec
        self.text_tr = text_tr
        self.text_en = text_en
        self.lang = lang
        self.calls = 0

    def transcribe(self, audio, language=None, task="transcribe", **kwargs):
        self.calls += 1
        if self.delay_sec > 0:
            time.sleep(self.delay_sec)
        txt = self.text_en if task == "translate" else self.text_tr
        segs = [SimpleNamespace(text=txt)] if txt else []
        info = SimpleNamespace(language=self.lang, language_probability=0.98)
        return segs, info


class TestSpeechTranscriptionService(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls._client_cm = TestClient(app)
        cls.client = cls._client_cm.__enter__()

    @classmethod
    def tearDownClass(cls) -> None:
        cls._client_cm.__exit__(None, None, None)

    def test_01_normalizer_preserves_states_numbers_and_welfare_terms(self) -> None:
        norm_ta = normalize_to_english(
            original_text="நான் தமிழ்நாடு தஞ்சாவூர் மாவட்டத்தில் உள்ள விவசாயி. பயிர் காப்பீடு உதவி வேண்டும்.",
            detected_language="ta",
            whisper_english_translation="I am a member of Tamil Nadu, Tanjavore district. I need your help.",
        )
        self.assertTrue(norm_ta.normalizationApplied if hasattr(norm_ta, "normalizationApplied") else norm_ta.normalization_applied)
        en_lower = norm_ta.normalized_english_text.lower()
        self.assertIn("tamil nadu", en_lower)
        self.assertIn("thanjavur", en_lower)
        self.assertIn("farmer", en_lower)
        self.assertIn("crop insurance", en_lower)

        norm_hi = normalize_to_english(
            original_text="मेरी वार्षिक आय 180000 रुपये है और मुझे राजस्थान में छोटे व्यवसाय के लिए 50000 रुपये का ऋण चाहिए।",
            detected_language="hi",
            whisper_english_translation="I need money in Rajasthan.",
        )
        self.assertIn("Rajasthan", norm_hi.normalized_english_text)
        self.assertIn("180000", norm_hi.normalized_english_text)
        self.assertIn("50000", norm_hi.normalized_english_text)
        self.assertIn("loan", norm_hi.normalized_english_text.lower())

    def test_02_rejects_empty_bad_extension_corrupted_and_unsupported_language(self) -> None:
        resp_empty = self.client.post(
            "/api/v1/transcribe",
            files={"audio": ("empty.wav", b"", "audio/wav")},
            data={"language": "en"},
        )
        self.assertEqual(resp_empty.status_code, 400)

        resp_ext = self.client.post(
            "/api/v1/transcribe",
            files={"audio": ("payload.txt", b"not audio", "text/plain")},
            data={"language": "en"},
        )
        self.assertEqual(resp_ext.status_code, 400)

        resp_corrupt = self.client.post(
            "/api/v1/transcribe",
            files={"audio": ("fake.wav", b"not_a_real_wav_stream_1234567890", "audio/wav")},
            data={"language": "en"},
        )
        self.assertEqual(resp_corrupt.status_code, 400)

        resp_lang = self.client.post(
            "/api/v1/transcribe",
            files={"audio": ("ok.wav", _make_wav_bytes(1.0), "audio/wav")},
            data={"language": "fr"},
        )
        self.assertEqual(resp_lang.status_code, 400)

    def test_03_rejects_too_short_too_long_and_oversized_audio(self) -> None:
        resp_short = self.client.post(
            "/api/v1/transcribe",
            files={"audio": ("short.wav", _make_wav_bytes(0.1), "audio/wav")},
            data={"language": "en"},
        )
        self.assertEqual(resp_short.status_code, 400)

        resp_long = self.client.post(
            "/api/v1/transcribe",
            files={"audio": ("long.wav", _make_wav_bytes(46.0), "audio/wav")},
            data={"language": "en"},
        )
        self.assertEqual(resp_long.status_code, 400)

        recognizer = SpeechRecognizer(model_instance=_FakeWhisperModel())
        with self.assertRaises(ValueError):
            recognizer.transcribe_bytes(
                audio_bytes=b"0" * 500,
                filename="big.wav",
                content_type="audio/wav",
                language="en",
                max_upload_bytes=100,
            )
        recognizer.close()

    def test_04_deletes_temp_files_and_does_not_log_sensitive_text(self) -> None:
        secret_phrase = "SECRET_BENEFICIARY_QUERY_CHENNAI_998877"
        fake_model = _FakeWhisperModel(
            text_tr=secret_phrase,
            text_en=secret_phrase,
            lang="ta",
        )
        recognizer = SpeechRecognizer(model_instance=fake_model)
        before_tmp = set(glob.glob(os.path.join(tempfile.gettempdir(), "sb_voice_*")))

        with patch.object(app.state, "speech_recognizer", recognizer):
            with self.assertLogs("service.speech", level="INFO") as logs:
                resp = self.client.post(
                    "/api/v1/transcribe",
                    files={"audio": ("query.wav", _make_wav_bytes(1.2), "audio/wav")},
                    data={"language": "ta"},
                )

        self.assertEqual(resp.status_code, 200)
        body = resp.json()
        self.assertEqual(body["originalText"], secret_phrase)
        self.assertIn("VOICE TRANSCRIPTION", "\n".join(logs.output))
        self.assertNotIn(secret_phrase, "\n".join(logs.output))

        after_tmp = set(glob.glob(os.path.join(tempfile.gettempdir(), "sb_voice_*")))
        self.assertEqual(after_tmp - before_tmp, set())
        recognizer.close()

    def test_05_timeout_returns_504_and_singleton_model_reused(self) -> None:
        slow_model = _FakeWhisperModel(delay_sec=1.5, text_tr="test")
        recognizer = SpeechRecognizer(model_instance=slow_model)
        with patch("service.speech.SPEECH_TIMEOUT_SEC", 0.2):
            with patch.object(app.state, "speech_recognizer", recognizer):
                resp = self.client.post(
                    "/api/v1/transcribe",
                    files={"audio": ("slow.wav", _make_wav_bytes(1.0), "audio/wav")},
                    data={"language": "en"},
                )
        self.assertEqual(resp.status_code, 504)
        recognizer.close()

        reused_model = _FakeWhisperModel(text_tr="I need student scholarship", lang="en")
        singleton = SpeechRecognizer(model_instance=reused_model)
        with patch.object(app.state, "speech_recognizer", singleton):
            r1 = self.client.post("/api/v1/transcribe", files={"audio": ("a.wav", _make_wav_bytes(1.0), "audio/wav")}, data={"language": "en"})
            r2 = self.client.post("/transcribe", files={"audio": ("b.wav", _make_wav_bytes(1.0), "audio/wav")}, data={"language": "en"})
        self.assertEqual(r1.status_code, 200)
        self.assertEqual(r2.status_code, 200)
        self.assertEqual(reused_model.calls, 2)
        singleton.close()

    def test_06_memory_error_falls_back_to_base_or_returns_informative_503(self) -> None:
        fallback_model = _FakeWhisperModel(text_tr="I need farmer crop insurance", lang="en")
        recognizer = SpeechRecognizer(model_size="small", fallback_model_size="base")

        def build_small_oom_then_base(size: str):
            if size == "small":
                raise MemoryError("bad allocation")
            return fallback_model

        with patch.object(recognizer, "_build_model", side_effect=build_small_oom_then_base):
            with patch.object(app.state, "speech_recognizer", recognizer):
                resp = self.client.post(
                    "/api/v1/transcribe",
                    files={"audio": ("ok.wav", _make_wav_bytes(1.0), "audio/wav")},
                    data={"language": "en"},
                )

        self.assertEqual(resp.status_code, 200)
        data = resp.json()
        self.assertTrue(data["fallbackUsed"])
        self.assertEqual(data["modelName"], "faster-whisper-base-int8")
        self.assertEqual(data["originalText"], "I need farmer crop insurance")
        recognizer.close()

        exhausted = SpeechRecognizer(model_size="small", fallback_model_size="base")
        with patch.object(exhausted, "_build_model", side_effect=RuntimeError("bad allocation")):
            with patch.object(app.state, "speech_recognizer", exhausted):
                resp_503 = self.client.post(
                    "/api/v1/transcribe",
                    files={"audio": ("ok.wav", _make_wav_bytes(1.0), "audio/wav")},
                    data={"language": "en"},
                )
        self.assertEqual(resp_503.status_code, 503)
        self.assertIn("Insufficient system memory", resp_503.json()["detail"])
        exhausted.close()

        # Even when starting in --low-memory (base -> base), base OOM should fall back to tiny if configured
        low_mem = SpeechRecognizer(model_size="base", fallback_model_size="base")
        tiny_model = _FakeWhisperModel(text_tr="Need crop insurance", lang="en")

        def build_base_oom_then_tiny(size: str):
            if size == "base":
                raise MemoryError("bad allocation")
            return tiny_model

        with patch.object(low_mem, "_build_model", side_effect=build_base_oom_then_tiny):
            with patch.object(app.state, "speech_recognizer", low_mem):
                resp_tiny = self.client.post(
                    "/api/v1/transcribe",
                    files={"audio": ("ok.wav", _make_wav_bytes(1.0), "audio/wav")},
                    data={"language": "en"},
                )
        self.assertEqual(resp_tiny.status_code, 200)
        self.assertTrue(resp_tiny.json()["fallbackUsed"])
        self.assertEqual(resp_tiny.json()["modelName"], "faster-whisper-tiny-int8")
        low_mem.close()

    def test_07_entity_safe_ambiguity_flagging_and_audio_preprocessing(self) -> None:
        vocab = get_domain_vocabulary()
        self.assertGreaterEqual(vocab.scheme_count, 4703)
        self.assertIn("Thanjavur", [canon for _, canon in __import__("service.vocabulary", fromlist=["TAMIL_NADU_DISTRICTS"]).TAMIL_NADU_DISTRICTS])

        # Ambiguous Whisper formatting "1.50,000" must NOT be silently overwritten; must emit warning
        ambig = normalize_to_english(
            original_text="I have annual income 1.50,000 in Erode",
            detected_language="en",
            requested_language="auto",
            language_probability=0.43,
        )
        self.assertEqual(ambig.normalized_english_text, "I have annual income 1.50,000 in Erode")
        self.assertTrue(ambig.needs_manual_verification)
        self.assertGreaterEqual(len(ambig.ambiguity_warnings), 2)
        self.assertIn("Erode", ambig.preserved_entities)

        # Quiet 16kHz sine waveform gets safely boosted without clipping > 0.95
        quiet = (0.005 * np.sin(np.linspace(0, 200, 16000))).astype(np.float32)
        boosted = preprocess_audio_for_asr(quiet)
        self.assertGreater(float(np.sqrt(np.mean(boosted ** 2))), float(np.sqrt(np.mean(quiet ** 2))))
        self.assertLessEqual(float(np.max(np.abs(boosted))), 0.951)

    def test_08_normalizer_preserves_overseas_higher_education_constraints(self) -> None:
        ta_overseas = normalize_to_english(
            original_text="நான் தமிழ்நாடு மாணவர், வெளிநாட்டு உயர்கல்வி உதவித்தொகை வேண்டும்",
            detected_language="ta",
            whisper_english_translation="I am a Tamil Nadu student needing overseas higher education scholarship.",
        )
        en_lower = ta_overseas.normalized_english_text.lower()
        self.assertIn("tamil nadu", en_lower)
        self.assertIn("overseas study abroad", en_lower)
        self.assertIn("higher education", en_lower)
        self.assertIn("scholarship", en_lower)


if __name__ == "__main__":
    unittest.main()
