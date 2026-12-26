"""Local multilingual speech recognition engine powered by faster-whisper."""

from concurrent.futures import ThreadPoolExecutor, TimeoutError as FuturesTimeoutError
import gc
import logging
import os
from pathlib import Path
import tempfile
import threading
import time
from typing import Any, Dict, Optional, Tuple

import av
import numpy as np
from faster_whisper import WhisperModel

from .config import (
    ALLOWED_AUDIO_EXTENSIONS,
    ALLOWED_AUDIO_MIME_PREFIXES,
    SPEECH_AUDIO_PREPROCESS,
    SPEECH_BEAM_SIZE,
    SPEECH_ENABLE_HOTWORDS,
    SPEECH_LOCAL_FILES_ONLY,
    SPEECH_MAX_DURATION_SEC,
    SPEECH_MAX_UPLOAD_BYTES,
    SPEECH_MIN_DURATION_SEC,
    SPEECH_TIMEOUT_SEC,
    SUPPORTED_SPEECH_LANGUAGES,
    WHISPER_COMPUTE_TYPE,
    WHISPER_CPU_THREADS,
    WHISPER_FALLBACK_MODEL_SIZE,
    WHISPER_MODEL_SIZE,
)
from .normalizer import normalize_to_english
from .vocabulary import get_domain_vocabulary

logger = logging.getLogger(__name__)

TARGET_SAMPLE_RATE = 16000


class AudioValidationError(ValueError):
    """Raised when uploaded audio fails format, size, or duration checks."""


class TranscriptionTimeoutError(TimeoutError):
    """Raised when local ASR inference exceeds the configured timeout budget."""


class SpeechMemoryError(MemoryError):
    """Raised when Whisper model allocation fails even after low-memory fallback."""


def _is_memory_error(exc: BaseException) -> bool:
    if isinstance(exc, MemoryError):
        return True
    msg = str(exc).lower()
    return (
        "bad allocation" in msg
        or "out of memory" in msg
        or "not enough memory" in msg
        or "cannot allocate" in msg
        or "bad_alloc" in msg
    )


def decode_audio_to_16k_mono(audio_path: Path) -> Tuple[np.ndarray, float]:
    """
    Decode audio bytes safely via PyAV into 16 kHz mono float32 PCM samples.
    Avoids faster-whisper's internal decode_audio `metadata_errors` kwarg bug on PyAV 19+.
    """
    resampler = av.audio.resampler.AudioResampler(format="flt", layout="mono", rate=TARGET_SAMPLE_RATE)
    chunks = []
    try:
        with av.open(str(audio_path), mode="r") as container:
            audio_stream = next((stream for stream in container.streams if stream.type == "audio"), None)
            if audio_stream is None:
                raise AudioValidationError("Uploaded media contains no valid audio stream.")
            for frame in container.decode(audio_stream):
                for resampled in resampler.resample(frame):
                    arr = resampled.to_ndarray()
                    chunks.append(arr.reshape(-1).astype(np.float32, copy=False))
            for resampled in resampler.resample(None):
                arr = resampled.to_ndarray()
                chunks.append(arr.reshape(-1).astype(np.float32, copy=False))
    except AudioValidationError:
        raise
    except Exception as exc:
        raise AudioValidationError("Could not decode uploaded audio. Please provide valid WebM, WAV, MP3, OGG, or M4A audio.") from exc

    if not chunks:
        raise AudioValidationError("Uploaded audio contains zero samples.")

    pcm = np.concatenate(chunks)
    if pcm.size == 0 or not np.isfinite(pcm).all():
        raise AudioValidationError("Uploaded audio decoded to empty or non-finite samples.")

    duration_sec = float(pcm.size) / float(TARGET_SAMPLE_RATE)
    return pcm, duration_sec


def preprocess_audio_for_asr(pcm: np.ndarray) -> np.ndarray:
    """
    Lightweight CPU audio conditioning (<1 ms):
    - Removes DC offset and sub-80 Hz mic rumble.
    - Normalizes RMS loudness toward -20 dBFS (bounded gain <= 15x, peak <= 0.95)
      to assist low-volume rural/mobile microphone recordings without clipping.
    """
    if pcm.size == 0:
        return pcm
    x = pcm.astype(np.float32, copy=True)
    x = x - float(np.mean(x))
    alpha = 0.969  # ~80 Hz high-pass at 16 kHz
    try:
        from scipy.signal import lfilter

        x = lfilter([alpha, -alpha], [1.0, -alpha], x).astype(np.float32)
    except Exception:
        # Pure NumPy fallback if scipy is unavailable
        diffs = np.empty_like(x)
        diffs[0] = x[0]
        diffs[1:] = x[1:] - x[:-1]
        x = diffs

    rms = float(np.sqrt(np.mean(x ** 2)))
    if rms > 1e-4:
        gain = min(15.0, 0.10 / rms)
        x = x * gain
    max_abs = float(np.max(np.abs(x)))
    if max_abs > 0.95:
        x = x * (0.95 / max_abs)
    return np.clip(x, -1.0, 1.0).astype(np.float32, copy=False)


class SpeechRecognizer:
    """
    Thread-safe singleton wrapper around CTranslate2 faster-whisper.

    Security & Privacy:
    - Enforces local offline model loading by default.
    - Deletes temporary audio files deterministically after decoding.
    - Never logs raw audio bytes or beneficiary transcription contents.
    """

    def __init__(
        self,
        model_size: str = WHISPER_MODEL_SIZE,
        fallback_model_size: Optional[str] = WHISPER_FALLBACK_MODEL_SIZE,
        compute_type: str = WHISPER_COMPUTE_TYPE,
        cpu_threads: int = WHISPER_CPU_THREADS,
        local_files_only: bool = SPEECH_LOCAL_FILES_ONLY,
        model_instance: Any = None,
    ) -> None:
        self.model_size = (model_size or "small").strip().lower()
        fb = (fallback_model_size or "").strip().lower()
        if not fb or fb == "none":
            self.fallback_model_size: Optional[str] = None
            self._fallback_chain: Tuple[str, ...] = ()
        else:
            chain: List[str] = []
            for candidate in (fb, "tiny"):
                if candidate != self.model_size and candidate not in chain:
                    chain.append(candidate)
            self._fallback_chain = tuple(chain)
            self.fallback_model_size = chain[0] if chain else None
        self.compute_type = compute_type
        self.cpu_threads = max(1, int(cpu_threads))
        self.local_files_only = local_files_only
        self._model_lock = threading.Lock()
        self._executor = ThreadPoolExecutor(max_workers=1, thread_name_prefix="whisper-asr")
        self._model = model_instance
        self._active_model_size = self.model_size
        self._fallback_used = False
        self._tried_models: set[str] = set()

    @property
    def is_loaded(self) -> bool:
        return self._model is not None

    @property
    def active_model_label(self) -> str:
        return f"faster-whisper-{self._active_model_size}-{self.compute_type}"

    def _build_model(self, size: str) -> Any:
        gc.collect()
        logger.info(
            "Loading faster-whisper model size=%s compute_type=%s cpu_threads=%d local_files_only=%s",
            size,
            self.compute_type,
            self.cpu_threads,
            self.local_files_only,
        )
        return WhisperModel(
            size,
            device="cpu",
            compute_type=self.compute_type,
            cpu_threads=self.cpu_threads,
            num_workers=1,
            local_files_only=self.local_files_only,
        )

    def _switch_to_fallback_locked(self, reason: BaseException) -> Any:
        self._model = None
        gc.collect()
        if not self._fallback_chain:
            logger.error(
                "[VOICE] Memory allocation failed for '%s' (%s) and no fallback model is configured.",
                self._active_model_size,
                reason,
            )
            raise SpeechMemoryError(
                f"Insufficient system memory to load local speech recognition model '{self.model_size}' ({reason}). Please close unused applications or type your need manually."
            ) from reason

        last_exc: BaseException = reason
        self._tried_models.add(self._active_model_size)
        for fb_size in self._fallback_chain:
            if fb_size in self._tried_models:
                continue
            self._tried_models.add(fb_size)
            logger.warning(
                "[VOICE] Memory allocation failed for '%s' (%s); falling back to '%s'.",
                self._active_model_size,
                last_exc,
                fb_size,
            )
            try:
                self._model = self._build_model(fb_size)
                self._active_model_size = fb_size
                self._fallback_used = True
                return self._model
            except Exception as fb_exc:
                self._model = None
                gc.collect()
                if not _is_memory_error(fb_exc):
                    raise
                last_exc = fb_exc

        logger.error(
            "[VOICE] Insufficient system memory after trying '%s' and fallback(s) %s (%s).",
            self.model_size,
            ", ".join(self._fallback_chain),
            last_exc,
        )
        raise SpeechMemoryError(
            f"Insufficient system memory to load speech model (tried '{self.model_size}' and fallback {', '.join(self._fallback_chain)}). Please free memory or type your need manually."
        ) from last_exc

    def _get_or_load_model(self) -> Any:
        if self._model is not None:
            return self._model
        with self._model_lock:
            if self._model is None:
                try:
                    self._model = self._build_model(self.model_size)
                    self._active_model_size = self.model_size
                    self._fallback_used = False
                except Exception as exc:
                    if not _is_memory_error(exc):
                        raise
                    return self._switch_to_fallback_locked(exc)
        return self._model

    def close(self) -> None:
        self._executor.shutdown(wait=False)

    def validate_upload_metadata(
        self,
        filename: Optional[str],
        content_type: Optional[str],
        size_bytes: int,
        language: str,
        max_bytes: int = SPEECH_MAX_UPLOAD_BYTES,
    ) -> Tuple[str, str]:
        requested_lang = (language or "auto").strip().lower()
        if requested_lang not in SUPPORTED_SPEECH_LANGUAGES:
            raise AudioValidationError(
                f"Unsupported language '{requested_lang}'. Supported values: {', '.join(sorted(SUPPORTED_SPEECH_LANGUAGES))}."
            )

        if size_bytes <= 0:
            raise AudioValidationError("Audio file is empty.")
        if size_bytes > max_bytes:
            raise AudioValidationError(
                f"Audio file size ({size_bytes} bytes) exceeds limit of {max_bytes} bytes."
            )

        ext = Path(filename or "audio.webm").suffix.lower()
        clean_mime = (content_type or "").split(";")[0].strip().lower()
        ext_ok = ext in ALLOWED_AUDIO_EXTENSIONS
        mime_ok = not clean_mime or clean_mime == "application/octet-stream" or clean_mime.startswith(ALLOWED_AUDIO_MIME_PREFIXES)
        if not ext_ok or not mime_ok:
            raise AudioValidationError(
                f"Unsupported audio format (extension='{ext}', contentType='{clean_mime}')."
            )
        return requested_lang, ext or ".webm"

    def _run_whisper(
        self,
        pcm: np.ndarray,
        requested_lang: str,
        translate_to_english: bool,
    ) -> Dict[str, Any]:
        model = self._get_or_load_model()
        vocab = get_domain_vocabulary()
        processed_pcm = preprocess_audio_for_asr(pcm) if SPEECH_AUDIO_PREPROCESS else pcm

        whisper_lang = None if requested_lang in ("auto", "ta-en") else requested_lang
        prompt = vocab.build_initial_prompt(requested_lang)
        hotwords = vocab.build_hotwords(requested_lang) if SPEECH_ENABLE_HOTWORDS else None
        beam_size = max(1, int(SPEECH_BEAM_SIZE))
        vad_params = {"min_silence_duration_ms": 700, "speech_pad_ms": 400}

        transcribe_kwargs: Dict[str, Any] = {
            "language": whisper_lang,
            "task": "transcribe",
            "beam_size": beam_size,
            "temperature": (0.0, 0.2, 0.4),
            "vad_filter": True,
            "vad_parameters": vad_params,
            "condition_on_previous_text": False,
            "repetition_penalty": 1.1,
            "no_repeat_ngram_size": 3,
            "initial_prompt": prompt,
        }
        if hotwords:
            transcribe_kwargs["hotwords"] = hotwords

        try:
            segments, info = model.transcribe(processed_pcm, **transcribe_kwargs)
            original_text = " ".join(seg.text.strip() for seg in segments if seg.text).strip()
        except Exception as exc:
            if not _is_memory_error(exc):
                raise
            has_untried = any(m != self._active_model_size and m not in self._tried_models for m in self._fallback_chain)
            if not has_untried:
                raise SpeechMemoryError(
                    "Insufficient system memory during speech transcription. Please close unused applications or type your need manually."
                ) from exc
            with self._model_lock:
                model = self._switch_to_fallback_locked(exc)
            try:
                segments, info = model.transcribe(processed_pcm, **transcribe_kwargs)
                original_text = " ".join(seg.text.strip() for seg in segments if seg.text).strip()
            except Exception as retry_exc:
                if _is_memory_error(retry_exc):
                    raise SpeechMemoryError(
                        "Insufficient system memory during fallback speech transcription. Please free memory or type manually."
                    ) from retry_exc
                raise

        detected_lang = getattr(info, "language", None) or (whisper_lang or "en")
        lang_prob = float(getattr(info, "language_probability", 0.0) or 0.0)

        whisper_translation: Optional[str] = None
        if translate_to_english and original_text and (detected_lang != "en" or requested_lang in ("ta", "hi", "ta-en")):
            tr_lang = whisper_lang if whisper_lang is not None else (detected_lang if detected_lang in ("ta", "hi") else None)
            tr_kwargs: Dict[str, Any] = {
                "language": tr_lang,
                "task": "translate",
                "beam_size": beam_size,
                "temperature": (0.0, 0.2, 0.4),
                "vad_filter": True,
                "vad_parameters": vad_params,
                "condition_on_previous_text": False,
                "repetition_penalty": 1.1,
                "no_repeat_ngram_size": 3,
                "initial_prompt": vocab.build_initial_prompt("en"),
            }
            try:
                tr_segments, _ = model.transcribe(processed_pcm, **tr_kwargs)
                whisper_translation = " ".join(seg.text.strip() for seg in tr_segments if seg.text).strip()
            except Exception as tr_exc:
                if not _is_memory_error(tr_exc):
                    raise
                logger.warning("[VOICE] Skipping secondary Whisper translate pass due to tight memory (%s); using entity normalizer.", tr_exc)

        norm = normalize_to_english(
            original_text=original_text,
            detected_language=detected_lang if requested_lang != "ta-en" else "ta-en",
            whisper_english_translation=whisper_translation,
            requested_language=requested_lang,
            language_probability=lang_prob,
        )

        return {
            "originalText": original_text,
            "normalizedEnglishText": norm.normalized_english_text,
            "detectedLanguage": requested_lang if requested_lang == "ta-en" else detected_lang,
            "requestedLanguage": requested_lang,
            "languageProbability": round(lang_prob, 4),
            "normalizationApplied": norm.normalization_applied,
            "normalizationMethod": norm.normalization_method,
            "preservedEntities": norm.preserved_entities,
            "needsManualVerification": norm.needs_manual_verification or not original_text,
            "ambiguityWarnings": norm.ambiguity_warnings,
        }

    def transcribe_bytes(
        self,
        audio_bytes: bytes,
        filename: Optional[str],
        content_type: Optional[str],
        language: str = "auto",
        translate_to_english: bool = True,
        timeout_sec: Optional[float] = None,
        min_duration_sec: Optional[float] = None,
        max_duration_sec: Optional[float] = None,
        max_upload_bytes: Optional[int] = None,
    ) -> Dict[str, Any]:
        eff_timeout = SPEECH_TIMEOUT_SEC if timeout_sec is None else timeout_sec
        eff_min_dur = SPEECH_MIN_DURATION_SEC if min_duration_sec is None else min_duration_sec
        eff_max_dur = SPEECH_MAX_DURATION_SEC if max_duration_sec is None else max_duration_sec
        eff_max_bytes = SPEECH_MAX_UPLOAD_BYTES if max_upload_bytes is None else max_upload_bytes

        t_start = time.perf_counter()
        requested_lang, suffix = self.validate_upload_metadata(
            filename=filename,
            content_type=content_type,
            size_bytes=len(audio_bytes),
            language=language,
            max_bytes=eff_max_bytes,
        )

        tmp_path: Optional[Path] = None
        try:
            with tempfile.NamedTemporaryFile(prefix="sb_voice_", suffix=suffix, delete=False) as tmp:
                tmp.write(audio_bytes)
                tmp_path = Path(tmp.name)

            pcm, duration_sec = decode_audio_to_16k_mono(tmp_path)
            if duration_sec < eff_min_dur:
                raise AudioValidationError(
                    f"Recording is too short ({duration_sec:.2f}s). Speak for at least {eff_min_dur:.1f}s."
                )
            if duration_sec > eff_max_dur:
                raise AudioValidationError(
                    f"Recording exceeds maximum allowed duration ({duration_sec:.1f}s > {eff_max_dur:.0f}s)."
                )

            future = self._executor.submit(
                self._run_whisper,
                pcm,
                requested_lang,
                translate_to_english,
            )
            try:
                result = future.result(timeout=eff_timeout)
            except FuturesTimeoutError as exc:
                future.cancel()
                raise TranscriptionTimeoutError(
                    f"Speech transcription timed out after {eff_timeout:.0f}s."
                ) from exc

            latency_ms = round((time.perf_counter() - t_start) * 1000.0, 1)
            result["durationSeconds"] = round(duration_sec, 2)
            result["inferenceLatencyMs"] = latency_ms
            result["modelName"] = self.active_model_label
            result["fallbackUsed"] = self._fallback_used

            # Log operational metadata ONLY (never raw audio or user speech content)
            logger.info(
                "[VOICE TRANSCRIPTION] model=%s fallback=%s requestedLang=%s detectedLang=%s durationSec=%.2f latencyMs=%.1f method=%s entityCount=%d",
                result["modelName"],
                result["fallbackUsed"],
                requested_lang,
                result["detectedLanguage"],
                duration_sec,
                latency_ms,
                result["normalizationMethod"],
                len(result["preservedEntities"]),
            )
            return result
        finally:
            if tmp_path is not None and tmp_path.exists():
                try:
                    os.unlink(tmp_path)
                except OSError:
                    logger.warning("Failed to remove temporary audio file %s", tmp_path.name)
