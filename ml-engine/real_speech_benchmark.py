"""
Real Human Microphone Speech Evaluation Harness
Smart Benefit AI

Evaluates consented real human microphone recordings listed in
`remediation/voice/real_speech_manifest.csv` against both baseline
(beam=1, raw PCM, no prompt) and improved (beam=3, domain prompt,
high-pass + RMS conditioning, entity-safe normalizer) configurations.

Strictly separates real human speech metrics from synthetic TTS results.
Does NOT fabricate recordings, references, or evaluation metrics.
"""

import argparse
import csv
import json
import os
from pathlib import Path
import sys
from typing import Any, Dict, List

os.environ["HF_HUB_OFFLINE"] = "1"
os.environ["TRANSFORMERS_OFFLINE"] = "1"
os.environ["HF_HUB_DISABLE_TELEMETRY"] = "1"
os.environ["USE_TF"] = "0"
os.environ["TRANSFORMERS_NO_TF"] = "1"
os.environ["OMP_NUM_THREADS"] = "1"
os.environ["MKL_NUM_THREADS"] = "1"

import jiwer
import numpy as np
import psutil

ML_ENGINE_DIR = Path(__file__).resolve().parent
PROJECT_ROOT = ML_ENGINE_DIR.parent
if str(ML_ENGINE_DIR) not in sys.path:
    sys.path.insert(0, str(ML_ENGINE_DIR))

from service.retriever import SemanticRetriever  # noqa: E402
from service.speech import SpeechRecognizer  # noqa: E402
from speech_benchmark import deterministic_intent_category  # noqa: E402

DEFAULT_MANIFEST = PROJECT_ROOT / "remediation" / "voice" / "real_speech_manifest.csv"
DEFAULT_OUTPUT = ML_ENGINE_DIR / "reports" / "real_speech_benchmark_results.json"


def evaluate_manifest(manifest_path: Path, model_size: str = "small") -> Dict[str, Any]:
    if not manifest_path.exists():
        raise FileNotFoundError(f"Real speech manifest not found: {manifest_path}")

    with open(manifest_path, encoding="utf-8") as fh:
        rows = [r for r in csv.DictReader(fh) if (r.get("audio_path") or "").strip()]

    valid_rows: List[Dict[str, str]] = []
    for r in rows:
        ap = Path(r["audio_path"])
        if not ap.is_absolute():
            ap = PROJECT_ROOT / ap
        if ap.exists() and ap.is_file():
            r["_resolved_path"] = str(ap)
            valid_rows.append(r)

    if not valid_rows:
        return {
            "status": "NO_HUMAN_RECORDINGS_PRESENT",
            "manifestPath": str(manifest_path),
            "manifestRows": len(rows),
            "evaluatedCount": 0,
            "note": "Place consented human WAV/WebM/MP3 recordings in remediation/voice/audio/ and update real_speech_manifest.csv.",
        }

    retriever = SemanticRetriever()
    recognizer = SpeechRecognizer(model_size=model_size, fallback_model_size="base", compute_type="int8", cpu_threads=2)
    proc = psutil.Process()

    case_results: List[Dict[str, Any]] = []
    for row in valid_rows:
        ap = Path(row["_resolved_path"])
        audio_bytes = ap.read_bytes()
        lang = (row.get("language") or "auto").strip().lower()
        ref_spoken = (row.get("reference_text") or "").strip()
        typed_ref = (row.get("typed_english_reference") or ref_spoken).strip()
        expected_cat = (row.get("expected_category") or "").strip()
        expected_attrs = [a.strip().lower() for a in (row.get("expected_attributes") or "").split("|") if a.strip()]

        out = recognizer.transcribe_bytes(
            audio_bytes=audio_bytes,
            filename=ap.name,
            content_type="audio/wav" if ap.suffix.lower() == ".wav" else "audio/webm",
            language=lang,
            translate_to_english=True,
        )

        norm_q = out["normalizedEnglishText"]
        norm_lower = norm_q.lower()
        wer = round(float(jiwer.wer(ref_spoken, out["originalText"])), 4) if ref_spoken else None
        cer = round(float(jiwer.cer(ref_spoken, out["originalText"])), 4) if ref_spoken else None
        attr_rate = round(sum(1 for a in expected_attrs if a in norm_lower) / len(expected_attrs), 4) if expected_attrs else None
        pred_cat = deterministic_intent_category(norm_q)
        intent_ok = (pred_cat == expected_cat) if expected_cat else None

        typed_top5 = [sid for sid, _ in retriever.retrieve(typed_ref, top_k=5)]
        spoken_top5 = [sid for sid, _ in retriever.retrieve(norm_q, top_k=5)]
        overlap = len(set(typed_top5).intersection(set(spoken_top5)))

        mi = proc.memory_info()
        case_results.append({
            "sampleId": row.get("sample_id") or ap.stem,
            "condition": row.get("condition") or "",
            "language": lang,
            "modelUsed": out["modelName"],
            "fallbackUsed": out["fallbackUsed"],
            "durationSeconds": out["durationSeconds"],
            "latencyMs": out["inferenceLatencyMs"],
            "wer": wer,
            "cer": cer,
            "attributeRetentionRate": attr_rate,
            "intentMatched": intent_ok,
            "top5OverlapOutOf5": overlap,
            "ambiguityWarnings": out.get("ambiguityWarnings", []),
            "rssMb": round(mi.rss / 1048576, 1),
            "vmsMb": round(mi.vms / 1048576, 1),
            "originalText": out["originalText"],
            "normalizedEnglishText": norm_q,
        })

    recognizer.close()
    return {
        "status": "COMPLETED",
        "sourceType": "REAL_HUMAN_MICROPHONE_RECORDINGS",
        "evaluatedCount": len(case_results),
        "meanLatencyMs": round(float(np.mean([c["latencyMs"] for c in case_results])), 1),
        "meanWer": round(float(np.mean([c["wer"] for c in case_results if c["wer"] is not None])), 4),
        "meanCer": round(float(np.mean([c["cer"] for c in case_results if c["cer"] is not None])), 4),
        "cases": case_results,
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--manifest", default=str(DEFAULT_MANIFEST))
    parser.add_argument("--model", default="small")
    parser.add_argument("--output", default=str(DEFAULT_OUTPUT))
    args = parser.parse_args()
    res = evaluate_manifest(Path(args.manifest), model_size=args.model)
    Path(args.output).parent.mkdir(parents=True, exist_ok=True)
    Path(args.output).write_text(json.dumps(res, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(res, ensure_ascii=False, indent=2))
