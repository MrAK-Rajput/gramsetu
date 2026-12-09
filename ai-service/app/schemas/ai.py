"""Internal HTTP contracts for classification, embeddings, speech, and RAG."""

from pydantic import BaseModel, ConfigDict, Field


class HealthResponse(BaseModel):
    """Health and readiness probe status."""

    status: str
    service: str
    version: str
    speech_provider: str
    llm_provider: str


class ClassifyRequest(BaseModel):
    """Input text for ML/hybrid grievance categorization."""

    model_config = ConfigDict(extra="forbid")

    description: str = Field(min_length=3, max_length=4000)


class ClassifyResponse(BaseModel):
    """Predicted grievance category, confidence, department mapping, and model tag."""

    category: str
    confidence: float
    department_name: str
    classifier_version: str


class EmbedRequest(BaseModel):
    """Text inputs to encode into 768-dimensional L2-normalized vectors."""

    model_config = ConfigDict(extra="forbid")

    texts: list[str] = Field(min_length=1, max_length=32)


class EmbedResponse(BaseModel):
    """L2-normalized embedding vectors aligned with pgvector(768) / FAISS."""

    model: str
    dimensions: int
    vectors: list[list[float]]
