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


class SynthesizeRequest(BaseModel):
    """Speech synthesis request (aligned with NoticeTtsSynthesizer)."""

    model_config = ConfigDict(extra="forbid")

    text: str = Field(min_length=1, max_length=2000)
    language: str = Field(default="hi", min_length=2, max_length=10)


class SynthesizeResponse(BaseModel):
    """Synthesized base64 audio payload."""

    audio_base64: str
    mime: str
    provider: str


class TranscribeRequest(BaseModel):
    """Base64 audio transcription request for BHASHINI/local fallback."""

    model_config = ConfigDict(extra="forbid")

    audio_base64: str = Field(min_length=4, max_length=7_000_000)
    language: str = Field(default="hi", min_length=2, max_length=10)
    mime: str = Field(default="audio/wav", min_length=3, max_length=64)


class TranscribeResponse(BaseModel):
    """ASR transcript response."""

    text: str
    language: str
    confidence: float
    provider: str


class TranslateRequest(BaseModel):
    """Text translation request automatically scrubbed for PII before leaving service."""

    model_config = ConfigDict(extra="forbid")

    text: str = Field(min_length=1, max_length=4000)
    source_language: str = Field(min_length=2, max_length=10)
    target_language: str = Field(min_length=2, max_length=10)


class TranslateResponse(BaseModel):
    """Translated text and PII scrub telemetry."""

    translated_text: str
    source_language: str
    target_language: str
    provider: str
    pii_redacted_count: int


class CitationItem(BaseModel):
    """Verified corpus source metadata cited in every non-refusal RAG answer."""

    doc_id: str
    title: str
    url: str
    published_at: str | None = None
    verified_at: str
    passage_ref: str


class EscalationInfo(BaseModel):
    """Escalation guidance returned whenever RAG refuses an ungrounded/blocked prompt."""

    needed: bool
    reason: str | None = None
    contact: str | None = None


class RagQueryRequest(BaseModel):
    """Citizen or guest question against verified GramSetu RAG corpus."""

    model_config = ConfigDict(extra="forbid")

    query: str = Field(min_length=2, max_length=2000)
    language: str = Field(default="hi", min_length=2, max_length=10)
    top_k: int = Field(default=3, ge=1, le=8)


class RagQueryResponse(BaseModel):
    """Strict grounded answer + citations, or answer=None with escalation."""

    answer: str | None
    language: str
    citations: list[CitationItem]
    confidence: float
    escalation: EscalationInfo


class RagIngestRequest(BaseModel):
    """Trigger FAISS index rebuild from verified corpus documents."""

    model_config = ConfigDict(extra="forbid")

    corpus_dir: str | None = None


class RagIngestResponse(BaseModel):
    """Summary of verified chunks indexed into FAISS."""

    indexed_documents: int
    skipped_unverified_documents: int
    indexed_chunks: int
    embedding_model: str
    index_path: str
