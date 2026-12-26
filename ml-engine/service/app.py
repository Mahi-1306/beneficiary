"""Isolated FastAPI entrypoint for Smart Benefit AI semantic scheme retrieval."""

from contextlib import asynccontextmanager
import logging
from typing import Optional

from fastapi import FastAPI, File, Form, HTTPException, Request, UploadFile, status

from .config import (
    EMBEDDING_MODEL_NAME,
    EXPECTED_EMBEDDING_DIM,
    SPEECH_MAX_UPLOAD_BYTES,
    WHISPER_COMPUTE_TYPE,
    WHISPER_MODEL_SIZE,
)
from .retriever import SemanticRetriever
from .schemas import HealthResponse, RetrievalResultItem, RetrieveRequest, RetrieveResponse, TranscribeResponse
from .speech import AudioValidationError, SpeechMemoryError, SpeechRecognizer, TranscriptionTimeoutError

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)


@asynccontextmanager
async def lifespan(app: FastAPI):
    """Load embeddings, scheme cache, and offline models once for reuse."""
    logger.info("Initializing SemanticRetriever in offline mode...")
    app.state.retriever = SemanticRetriever()
    app.state.speech_recognizer = SpeechRecognizer()
    app.state.startup_error = None
    try:
        yield
    finally:
        if getattr(app.state, "speech_recognizer", None) is not None:
            app.state.speech_recognizer.close()
        app.state.retriever = None
        app.state.speech_recognizer = None


app = FastAPI(
    title="Smart Benefit AI – Semantic Retrieval Service",
    description="Isolated offline semantic candidate retrieval using precomputed all-MiniLM-L6-v2 embeddings.",
    version="1.0.0",
    lifespan=lifespan,
)


def _get_retriever(request: Request) -> SemanticRetriever:
    retriever: Optional[SemanticRetriever] = getattr(request.app.state, "retriever", None)
    if retriever is None or not retriever.offline_loaded:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Semantic retrieval engine is not initialized.",
        )
    return retriever


@app.get("/api/v1/health", response_model=HealthResponse)
def health(request: Request) -> HealthResponse:
    """Report service readiness, embedding metadata, and speech ASR readiness."""
    retriever = _get_retriever(request)
    recognizer: Optional[SpeechRecognizer] = getattr(request.app.state, "speech_recognizer", None)
    return HealthResponse(
        status="UP",
        embeddingCount=retriever.embedding_count,
        embeddingDimension=retriever.embedding_dimension or EXPECTED_EMBEDDING_DIM,
        modelName=retriever.model_name or EMBEDDING_MODEL_NAME,
        offlineLoaded=retriever.offline_loaded,
        speechModelName=(
            recognizer.active_model_label
            if recognizer is not None
            else f"faster-whisper-{WHISPER_MODEL_SIZE}-{WHISPER_COMPUTE_TYPE}"
        ),
        speechLoaded=bool(recognizer and recognizer.is_loaded),
    )


async def _handle_transcribe(
    request: Request,
    audio: UploadFile,
    language: str,
    translateToEnglish: bool,
) -> TranscribeResponse:
    recognizer: Optional[SpeechRecognizer] = getattr(request.app.state, "speech_recognizer", None)
    if recognizer is None:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Speech recognition service is not initialized.",
        )

    audio_bytes = await audio.read(SPEECH_MAX_UPLOAD_BYTES + 1)
    try:
        payload = recognizer.transcribe_bytes(
            audio_bytes=audio_bytes,
            filename=audio.filename,
            content_type=audio.content_type,
            language=language,
            translate_to_english=translateToEnglish,
        )
    except AudioValidationError as exc:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(exc)) from exc
    except TranscriptionTimeoutError as exc:
        logger.warning("Speech transcription timed out: %s", exc)
        raise HTTPException(status_code=status.HTTP_504_GATEWAY_TIMEOUT, detail=str(exc)) from exc
    except SpeechMemoryError as exc:
        logger.warning("Speech transcription rejected due to memory limit: %s", exc)
        raise HTTPException(status_code=status.HTTP_503_SERVICE_UNAVAILABLE, detail=str(exc)) from exc
    except FileNotFoundError as exc:
        logger.error("Speech model files missing: %s", exc)
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Local speech recognition model files are not available.",
        ) from exc
    except Exception as exc:
        logger.exception("Unexpected error during speech transcription")
        raise HTTPException(
            status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
            detail="Speech transcription failed due to an internal processing error.",
        ) from exc

    return TranscribeResponse(**payload)


@app.post("/api/v1/transcribe", response_model=TranscribeResponse)
async def transcribe_v1(
    request: Request,
    audio: UploadFile = File(...),
    language: str = Form("auto"),
    translateToEnglish: bool = Form(True),
) -> TranscribeResponse:
    """Transcribe multilingual citizen voice audio and normalize entities for English retrieval."""
    return await _handle_transcribe(request, audio, language, translateToEnglish)


@app.post("/transcribe", response_model=TranscribeResponse)
async def transcribe_root(
    request: Request,
    audio: UploadFile = File(...),
    language: str = Form("auto"),
    translateToEnglish: bool = Form(True),
) -> TranscribeResponse:
    """Alias route for /api/v1/transcribe."""
    return await _handle_transcribe(request, audio, language, translateToEnglish)


@app.post("/api/v1/retrieve", response_model=RetrieveResponse)
def retrieve(payload: RetrieveRequest, request: Request) -> RetrieveResponse:
    """Encode beneficiary need and return top-K semantically similar scheme IDs."""
    retriever = _get_retriever(request)
    try:
        pairs = retriever.retrieve(
            need=payload.need,
            top_k=payload.topK,
            allowed_scheme_ids=payload.allowedSchemeIds,
        )
    except ValueError as exc:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail=str(exc),
        ) from exc
    except Exception as exc:
        logger.exception("Unexpected error during semantic retrieval")
        raise HTTPException(
            status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
            detail="Semantic retrieval failed due to an internal processing error.",
        ) from exc

    return RetrieveResponse(
        results=[
            RetrievalResultItem(schemeId=scheme_id, semanticSimilarity=similarity)
            for scheme_id, similarity in pairs
        ],
        embeddingCount=retriever.embedding_count,
    )
