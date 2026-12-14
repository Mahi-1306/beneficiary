"""Isolated FastAPI entrypoint for Smart Benefit AI semantic scheme retrieval."""

from contextlib import asynccontextmanager
import logging
from typing import Optional

from fastapi import FastAPI, HTTPException, Request, status

from .config import EMBEDDING_MODEL_NAME, EXPECTED_EMBEDDING_DIM
from .retriever import SemanticRetriever
from .schemas import HealthResponse, RetrievalResultItem, RetrieveRequest, RetrieveResponse

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)


@asynccontextmanager
async def lifespan(app: FastAPI):
    """Load embeddings, scheme cache, and offline SentenceTransformer once on startup."""
    logger.info("Initializing SemanticRetriever in offline mode...")
    app.state.retriever = SemanticRetriever()
    app.state.startup_error = None
    try:
        yield
    finally:
        app.state.retriever = None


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
    """Report service readiness, embedding metadata, and offline model status."""
    retriever = _get_retriever(request)
    return HealthResponse(
        status="UP",
        embeddingCount=retriever.embedding_count,
        embeddingDimension=retriever.embedding_dimension or EXPECTED_EMBEDDING_DIM,
        modelName=retriever.model_name or EMBEDDING_MODEL_NAME,
        offlineLoaded=retriever.offline_loaded,
    )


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
