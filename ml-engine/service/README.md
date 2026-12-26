# Smart Benefit AI – Isolated Semantic Retrieval Service

**Directory:** `ml-engine/service/`  
**Port:** `8000`  
**Status:** Milestone 1 (Isolated FastAPI Service — Not Integrated with Spring Boot Yet)

---

## 1. Architectural Role & Boundaries

This service provides **offline semantic candidate retrieval** over the existing 4,703-scheme catalog using precomputed `all-MiniLM-L6-v2` embeddings (`ml-engine/data/scheme_embeddings.npy`) aligned 1:1 with `ml-engine/data/schemes_cache.csv`.

In the Smart Benefit AI recommendation pipeline:
- **What this service DOES:** Encodes the citizen's raw natural-language need (`need`) into a 384-dimensional unit vector using the locally cached `all-MiniLM-L6-v2` SentenceTransformer (`local_files_only=True`, `HF_HUB_OFFLINE=1`, `TRANSFORMERS_OFFLINE=1`) and computes cosine similarities against the precomputed scheme matrix to return the top-K semantically similar `schemeId`s.
- **What this service NEVER DOES:**
  - Does **not** evaluate statutory eligibility (AIBERA in Spring Boot remains the sole deterministic eligibility authority).
  - Does **not** accept or process sensitive beneficiary attributes (`caste`, `religion`, `gender`, `disability`, `income`, `age`, `PII`, or document-extracted fields); extra request fields are strictly rejected (`HTTP 422`).
  - Does **not** enforce state jurisdiction or domain filters (reserved for Spring Boot hybrid fusion).
  - Does **not** load or invoke the offline RF, XGBoost, LightGBM, or Isolation Forest `.joblib` artifacts.
  - Does **not** modify or regenerate `scheme_embeddings.npy`, `schemes_cache.csv`, or MySQL records.

---

## 2. Dependencies (Existing Environment)

All required dependencies are already satisfied by the existing Python `3.13.9` environment (`ml-engine/requirements.txt` plus `fastapi`, `uvicorn`, `pydantic`, `httpx`):
- `fastapi` (`0.135.1`)
- `uvicorn` (`0.42.0`)
- `pydantic` (`2.12.5`)
- `sentence-transformers` (`6.3.0`)
- `numpy` (`2.3.4`), `pandas` (`2.3.3`)

If setting up on a fresh machine with existing wheels/packages:
```powershell
pip install -r ml-engine/requirements.txt fastapi uvicorn
```

---

## 3. Starting the Service (Port 8000)

From the `ml-engine` directory:
```powershell
cd "c:\Users\kmahi\OneDrive\Desktop\new project\ml-engine"
uvicorn service.app:app --host 127.0.0.1 --port 8000
```

Or from the project root:
```powershell
uvicorn service.app:app --app-dir "ml-engine" --host 127.0.0.1 --port 8000
```

---

## 4. Running Automated Tests

Run the built-in `unittest` suite from `ml-engine`:
```powershell
cd "c:\Users\kmahi\OneDrive\Desktop\new project\ml-engine"
python -m unittest discover -s service/tests -v
```

---

## 5. API Reference & Examples

### Health Check: `GET /api/v1/health`

**Request:**
```bash
curl http://127.0.0.1:8000/api/v1/health
```

**Response (`200 OK`):**
```json
{
  "status": "UP",
  "embeddingCount": 4703,
  "embeddingDimension": 384,
  "modelName": "all-MiniLM-L6-v2",
  "offlineLoaded": true
}
```

### Semantic Retrieval: `POST /api/v1/retrieve`

**Request:**
```bash
curl -X POST http://127.0.0.1:8000/api/v1/retrieve \
  -H "Content-Type: application/json" \
  -d "{\"need\": \"Heavy rain destroyed my paddy crop.\", \"topK\": 5}"
```

**Response (`200 OK`):**
```json
{
  "results": [
    {
      "schemeId": 287,
      "semanticSimilarity": 0.491021
    }
  ],
  "embeddingCount": 4703
}
```
*(Exact similarity scores depend on the live model output; `topK` accepts integers from `1` to `100`, defaulting to `30`.)*

---

### Multilingual Voice Transcription: `POST /api/v1/transcribe` (alias: `POST /transcribe`)

Accepts `multipart/form-data` (`audio`, `language` in `{auto, en, ta, hi, ta-en}`, `translateToEnglish=true|false`) up to `10 MB` (`0.4s`–`45s`). Uses local `faster-whisper-small` (`int8` on CPU) plus deterministic entity/location preservation (`service/normalizer.py`). Temporary audio files are deleted immediately after decoding, and raw transcripts are never logged.

**Request:**
```bash
curl -X POST http://127.0.0.1:8000/api/v1/transcribe \
  -F "audio=@sample_tamil.wav" \
  -F "language=ta" \
  -F "translateToEnglish=true"
```
