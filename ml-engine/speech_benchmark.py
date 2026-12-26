"""
Preliminary Multilingual Speech Recognition & Scheme Consistency Benchmark
Smart Benefit AI

Evaluates the production SpeechRecognizer (`faster-whisper-small`, int8, CPU)
and entity-preserving LanguageNormalizer across:
- English, Tamil, Hindi, Tamil-English code-mixed
- Normal, slow (-20%), and fast (+25%) speaking speeds
- Synthetic 15 dB SNR ambient background noise
- Indian states, districts, numeric amounts, and income/age thresholds

Outputs measured results to ml-engine/reports/speech_benchmark_results.json.
Uses synthetic edge-tts speech generated in a temporary directory and deleted after evaluation.
"""

import asyncio
import json
import os
from pathlib import Path
import sys
import tempfile
import time
from typing import Any, Dict, List, Set, Tuple

os.environ["HF_HUB_OFFLINE"] = "1"
os.environ["TRANSFORMERS_OFFLINE"] = "1"
os.environ["HF_HUB_DISABLE_TELEMETRY"] = "1"
os.environ["USE_TF"] = "0"
os.environ["TRANSFORMERS_NO_TF"] = "1"

import edge_tts
import jiwer
import numpy as np

ML_ENGINE_DIR = Path(__file__).resolve().parent
if str(ML_ENGINE_DIR) not in sys.path:
    sys.path.insert(0, str(ML_ENGINE_DIR))

from service.retriever import SemanticRetriever  # noqa: E402
from service.speech import SpeechRecognizer, decode_audio_to_16k_mono  # noqa: E402


BENCHMARK_CASES: List[Dict[str, Any]] = [
    {
        "id": "SPK_EN_STUDENT",
        "condition": "English / Clean / Normal speed / State + Numeric income",
        "language": "en",
        "voice": "en-IN-NeerjaNeural",
        "rate": "+0%",
        "noise_snr_db": None,
        "spoken_reference": "I am an undergraduate college student in Tamil Nadu with annual family income 150000 rupees looking for scholarship.",
        "typed_english_reference": "I am an undergraduate college student in Tamil Nadu with annual family income 150000 rupees looking for scholarship.",
        "expected_category": "Education",
        "expected_attributes": ["tamil nadu", "student", "scholarship", "150000"],
    },
    {
        "id": "SPK_EN_FARMER_FAST",
        "condition": "English / Fast (+25%) / State + District",
        "language": "en",
        "voice": "en-IN-PrabhatNeural",
        "rate": "+25%",
        "noise_snr_db": None,
        "spoken_reference": "Heavy rain damaged my paddy crop in Thanjavur district Tamil Nadu and I need crop insurance relief.",
        "typed_english_reference": "Heavy rain damaged my paddy crop in Thanjavur district Tamil Nadu and I need crop insurance relief.",
        "expected_category": "Agriculture",
        "expected_attributes": ["tamil nadu", "thanjavur", "crop"],
    },
    {
        "id": "SPK_EN_FARMER_NOISY_15DB",
        "condition": "English / 15 dB Ambient Noise / State + District",
        "language": "en",
        "voice": "en-IN-PrabhatNeural",
        "rate": "+0%",
        "noise_snr_db": 15.0,
        "spoken_reference": "Heavy rain damaged my paddy crop in Thanjavur district Tamil Nadu and I need crop insurance relief.",
        "typed_english_reference": "Heavy rain damaged my paddy crop in Thanjavur district Tamil Nadu and I need crop insurance relief.",
        "expected_category": "Agriculture",
        "expected_attributes": ["tamil nadu", "thanjavur", "crop"],
    },
    {
        "id": "SPK_TA_FARMER",
        "condition": "Tamil / Clean / Normal speed / State + District",
        "language": "ta",
        "voice": "ta-IN-PallaviNeural",
        "rate": "+0%",
        "noise_snr_db": None,
        "spoken_reference": "நான் தமிழ்நாடு தஞ்சாவூர் மாவட்டத்தில் உள்ள விவசாயி. பயிர் காப்பீடு உதவி வேண்டும்.",
        "typed_english_reference": "I am a farmer in Thanjavur district Tamil Nadu looking for crop insurance assistance.",
        "expected_category": "Agriculture",
        "expected_attributes": ["tamil nadu", "thanjavur", "farmer", "crop insurance"],
    },
    {
        "id": "SPK_TA_STUDENT_SLOW",
        "condition": "Tamil / Slow (-20%) / Income threshold",
        "language": "ta",
        "voice": "ta-IN-ValluvarNeural",
        "rate": "-20%",
        "noise_snr_db": None,
        "spoken_reference": "என் குடும்ப ஆண்டு வருமானம் 120000 ரூபாய். கல்லூரி மாணவர் உதவித்தொகை வேண்டும்.",
        "typed_english_reference": "My annual family income is 120000 rupees and I need college student scholarship.",
        "expected_category": "Education",
        "expected_attributes": ["student", "college", "scholarship", "120000"],
    },
    {
        "id": "SPK_TA_FARMER_NOISY_15DB",
        "condition": "Tamil / 15 dB Ambient Noise / State + District",
        "language": "ta",
        "voice": "ta-IN-PallaviNeural",
        "rate": "+0%",
        "noise_snr_db": 15.0,
        "spoken_reference": "நான் தமிழ்நாடு தஞ்சாவூர் மாவட்டத்தில் உள்ள விவசாயி. பயிர் காப்பீடு உதவி வேண்டும்.",
        "typed_english_reference": "I am a farmer in Thanjavur district Tamil Nadu looking for crop insurance assistance.",
        "expected_category": "Agriculture",
        "expected_attributes": ["tamil nadu", "thanjavur", "farmer", "crop insurance"],
    },
    {
        "id": "SPK_HI_PENSION",
        "condition": "Hindi / Clean / Normal speed / State + Age 65",
        "language": "hi",
        "voice": "hi-IN-SwaraNeural",
        "rate": "+0%",
        "noise_snr_db": None,
        "spoken_reference": "मैं उत्तर प्रदेश का 65 वर्षीय वरिष्ठ नागरिक हूं और मुझे वृद्धावस्था पेंशन सहायता चाहिए।",
        "typed_english_reference": "I am a 65 year old senior citizen from Uttar Pradesh looking for old age pension support.",
        "expected_category": "Social Welfare",
        "expected_attributes": ["uttar pradesh", "pension", "65"],
    },
    {
        "id": "SPK_HI_LOAN_NUM",
        "condition": "Hindi / Clean / Normal speed / State + 180000 & 50000",
        "language": "hi",
        "voice": "hi-IN-MadhurNeural",
        "rate": "+0%",
        "noise_snr_db": None,
        "spoken_reference": "मेरी वार्षिक आय 180000 रुपये है और मुझे राजस्थान में छोटे व्यवसाय के लिए 50000 रुपये का ऋण चाहिए।",
        "typed_english_reference": "My annual income is 180000 rupees and I need 50000 rupees small business loan in Rajasthan.",
        "expected_category": "Business & Entrepreneurship",
        "expected_attributes": ["rajasthan", "180000", "50000", "loan"],
    },
    {
        "id": "SPK_TA_EN_MIX",
        "condition": "Tamil-English Code-Mixed / City + Numeric income 200000",
        "language": "ta-en",
        "voice": "ta-IN-PallaviNeural",
        "rate": "+0%",
        "noise_snr_db": None,
        "spoken_reference": "நான் Chennai college B.Tech student, annual family income 200000 rupees, scholarship scheme வேணும்.",
        "typed_english_reference": "I am a Chennai college B.Tech student with annual family income 200000 rupees looking for scholarship scheme.",
        "expected_category": "Education",
        "expected_attributes": ["chennai", "student", "scholarship", "200000"],
    },
]


def deterministic_intent_category(text: str) -> str:
    """Replicate Spring Boot DeterministicIntentService.deriveIntent category precedence."""
    norm = (text or "").lower()
    if any(k in norm for k in ("student", "education", "school", "college", "scholarship", "university", "ug", "freeship")):
        return "Education"
    if any(k in norm for k in ("farmer", "farm", "crop", "agriculture", "cultivation")):
        return "Agriculture"
    if any(k in norm for k in ("senior citizen", "elderly", "old age", "pension")):
        return "Social Welfare"
    if any(k in norm for k in ("loan", "bank loan", "small business", "business", "entrepreneur")):
        return "Business & Entrepreneurship"
    if any(k in norm for k in ("disability", "disabled", "differently abled")):
        return "Social Welfare"
    if any(k in norm for k in ("employment", "job", "unemployed", "skill training")):
        return "Skills & Employment"
    if any(k in norm for k in ("housing", "house", "home", "shelter")):
        return "Housing & Shelter"
    if any(k in norm for k in ("women", "woman", "female", "widow")):
        return "Women and Child"
    if any(k in norm for k in ("health", "hospital", "medical", "treatment")):
        return "Healthcare"
    if any(k in norm for k in ("gas", "lpg", "cylinder", "cooking")):
        return "Social Welfare"
    return "GENERAL"


def write_wav_bytes(pcm: np.ndarray, sample_rate: int = 16000) -> bytes:
    import io
    import wave

    clipped = np.clip(pcm, -1.0, 1.0)
    int16 = (clipped * 32767.0).astype(np.int16)
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(int16.tobytes())
    return buf.getvalue()


def add_gaussian_noise(pcm: np.ndarray, snr_db: float, seed: int = 42) -> np.ndarray:
    rng = np.random.default_rng(seed)
    sig_power = float(np.mean(pcm ** 2)) + 1e-12
    noise_power = sig_power / (10.0 ** (snr_db / 10.0))
    noise = rng.normal(0.0, np.sqrt(noise_power), size=pcm.shape).astype(np.float32)
    return (pcm + noise).astype(np.float32)


async def generate_tts_files(tmp_dir: Path) -> None:
    for case in BENCHMARK_CASES:
        out = tmp_dir / f"{case['id']}.mp3"
        comm = edge_tts.Communicate(case["spoken_reference"], case["voice"], rate=case["rate"])
        await comm.save(str(out))


def main() -> None:
    retriever = SemanticRetriever()
    recognizer = SpeechRecognizer(model_size="small", compute_type="int8", cpu_threads=4, local_files_only=True)
    t_warm = time.perf_counter()
    recognizer._get_or_load_model()
    warmup_s = round(time.perf_counter() - t_warm, 2)

    results: List[Dict[str, Any]] = []
    with tempfile.TemporaryDirectory(prefix="sb_bench_") as tmp_name:
        tmp_dir = Path(tmp_name)
        asyncio.run(generate_tts_files(tmp_dir))

        for case in BENCHMARK_CASES:
            mp3_path = tmp_dir / f"{case['id']}.mp3"
            if case["noise_snr_db"] is not None:
                pcm, _ = decode_audio_to_16k_mono(mp3_path)
                noisy_pcm = add_gaussian_noise(pcm, case["noise_snr_db"])
                audio_bytes = write_wav_bytes(noisy_pcm)
                fname, ctype = f"{case['id']}.wav", "audio/wav"
            else:
                audio_bytes = mp3_path.read_bytes()
                fname, ctype = f"{case['id']}.mp3", "audio/mpeg"

            out = recognizer.transcribe_bytes(
                audio_bytes=audio_bytes,
                filename=fname,
                content_type=ctype,
                language=case["language"],
                translate_to_english=True,
                timeout_sec=60.0,
            )

            wer = round(float(jiwer.wer(case["spoken_reference"], out["originalText"])), 4)
            cer = round(float(jiwer.cer(case["spoken_reference"], out["originalText"])), 4)

            norm_query = out["normalizedEnglishText"]
            norm_lower = norm_query.lower()
            preserved_hits = [a for a in case["expected_attributes"] if a in norm_lower]
            attr_retention = round(len(preserved_hits) / len(case["expected_attributes"]), 4)

            pred_intent = deterministic_intent_category(norm_query)
            intent_ok = pred_intent == case["expected_category"]

            typed_top5 = [sid for sid, _ in retriever.retrieve(case["typed_english_reference"], top_k=5)]
            spoken_top5 = [sid for sid, _ in retriever.retrieve(norm_query, top_k=5)]
            overlap = len(set(typed_top5).intersection(set(spoken_top5)))
            jaccard = round(len(set(typed_top5).intersection(set(spoken_top5))) / len(set(typed_top5).union(set(spoken_top5))), 4)
            top1_match = bool(typed_top5 and spoken_top5 and typed_top5[0] == spoken_top5[0])

            results.append({
                "id": case["id"],
                "condition": case["condition"],
                "language": case["language"],
                "modelUsed": out["modelName"],
                "fallbackUsed": out["fallbackUsed"],
                "durationSeconds": out["durationSeconds"],
                "latencyMs": out["inferenceLatencyMs"],
                "wer": wer,
                "cer": cer,
                "expectedAttributes": case["expected_attributes"],
                "preservedAttributeHits": preserved_hits,
                "attributeRetentionRate": attr_retention,
                "expectedIntentCategory": case["expected_category"],
                "predictedIntentCategory": pred_intent,
                "intentMatched": intent_ok,
                "typedTop5Ids": typed_top5,
                "spokenTop5Ids": spoken_top5,
                "top5OverlapCount": overlap,
                "top5Jaccard": jaccard,
                "top1ExactMatch": top1_match,
                "normalizationMethod": out["normalizationMethod"],
                "originalText": out["originalText"],
                "normalizedEnglishText": norm_query,
            })
            print(
                f"{case['id']}: dur={out['durationSeconds']}s lat={out['inferenceLatencyMs']}ms "
                f"WER={wer} CER={cer} Attr={attr_retention} Intent={intent_ok}({pred_intent}) "
                f"Top5Overlap={overlap}/5 Top1={top1_match}",
                flush=True,
            )

    recognizer.close()
    used_models = sorted({r["modelUsed"] for r in results})
    summary = {
        "requestedModel": "faster-whisper-small-int8",
        "actualModelsUsed": used_models,
        "fallbackCases": sum(1 for r in results if r["fallbackUsed"]),
        "warmupSeconds": warmup_s,
        "totalCases": len(results),
        "meanLatencyMs": round(float(np.mean([r["latencyMs"] for r in results])), 1),
        "meanWer": round(float(np.mean([r["wer"] for r in results])), 4),
        "meanCer": round(float(np.mean([r["cer"] for r in results])), 4),
        "meanAttributeRetention": round(float(np.mean([r["attributeRetentionRate"] for r in results])), 4),
        "intentAccuracy": round(float(np.mean([1.0 if r["intentMatched"] else 0.0 for r in results])), 4),
        "meanTop5OverlapOutOf5": round(float(np.mean([r["top5OverlapCount"] for r in results])), 2),
        "meanTop5Jaccard": round(float(np.mean([r["top5Jaccard"] for r in results])), 4),
        "top1ConsistencyRate": round(float(np.mean([1.0 if r["top1ExactMatch"] else 0.0 for r in results])), 4),
        "cases": results,
    }
    report_path = ML_ENGINE_DIR / "reports" / "speech_benchmark_results.json"
    report_path.parent.mkdir(parents=True, exist_ok=True)
    report_path.write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
    print("SUMMARY:", json.dumps({k: v for k, v in summary.items() if k != "cases"}, indent=2), flush=True)


if __name__ == "__main__":
    main()
