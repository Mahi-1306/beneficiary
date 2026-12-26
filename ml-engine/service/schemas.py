"""Pydantic request and response contracts for semantic scheme retrieval."""

import math
from typing import List, Optional
from pydantic import BaseModel, ConfigDict, Field, StrictInt, field_validator

from .config import DEFAULT_TOP_K, MAX_NEED_LENGTH, TOP_K_MAX, TOP_K_MIN


class RetrieveRequest(BaseModel):
    """
    Request payload for semantic retrieval.
    Uses extra='forbid' so sensitive beneficiary attributes (caste, religion, gender,
    disability, income, age, PII) and raw state strings are strictly rejected with HTTP 422.
    Optional allowedSchemeIds permits non-sensitive jurisdiction/active pre-filtering
    before topK selection to prevent cross-state candidate starvation.
    """

    model_config = ConfigDict(extra="forbid")

    need: str = Field(..., max_length=MAX_NEED_LENGTH, description="Natural language beneficiary need")
    topK: StrictInt = Field(default=DEFAULT_TOP_K, ge=TOP_K_MIN, le=TOP_K_MAX, description="Number of top candidates (1-100)")
    allowedSchemeIds: Optional[List[StrictInt]] = Field(
        default=None,
        max_length=5000,
        description="Optional list of active, jurisdiction-eligible scheme IDs to pre-filter before topK ranking",
    )

    @field_validator("need")
    @classmethod
    def validate_need_non_empty(cls, value: str) -> str:
        if not isinstance(value, str):
            raise ValueError("'need' must be a string.")
        cleaned = value.strip()
        if not cleaned:
            raise ValueError("'need' must be a non-empty natural language description.")
        return cleaned

    @field_validator("allowedSchemeIds")
    @classmethod
    def validate_allowed_scheme_ids(cls, value: Optional[List[int]]) -> Optional[List[int]]:
        if value is None:
            return None
        for sid in value:
            if sid <= 0:
                raise ValueError("'allowedSchemeIds' must contain strictly positive integers.")
        return value


class RetrievalResultItem(BaseModel):
    """Single retrieved scheme candidate with actual cosine similarity."""

    model_config = ConfigDict(extra="forbid")

    schemeId: int
    semanticSimilarity: float

    @field_validator("semanticSimilarity")
    @classmethod
    def validate_finite_similarity(cls, value: float) -> float:
        if not math.isfinite(value):
            raise ValueError("semanticSimilarity must be a finite number.")
        return value


class RetrieveResponse(BaseModel):
    """Response payload for semantic scheme retrieval."""

    model_config = ConfigDict(extra="forbid")

    results: List[RetrievalResultItem]
    embeddingCount: int


class HealthResponse(BaseModel):
    """Health and model readiness status payload."""

    model_config = ConfigDict(extra="forbid")

    status: str
    embeddingCount: int
    embeddingDimension: int
    modelName: str
    offlineLoaded: bool
    speechModelName: Optional[str] = None
    speechLoaded: Optional[bool] = None


class TranscribeResponse(BaseModel):
    """Structured multilingual speech transcription and English query normalization output."""

    model_config = ConfigDict(extra="forbid")

    originalText: str
    normalizedEnglishText: str
    detectedLanguage: str
    requestedLanguage: str
    languageProbability: float
    durationSeconds: float
    inferenceLatencyMs: float
    normalizationApplied: bool
    normalizationMethod: str
    preservedEntities: List[str]
    needsManualVerification: bool
    modelName: str
    fallbackUsed: bool = False
    ambiguityWarnings: List[str] = Field(default_factory=list)
