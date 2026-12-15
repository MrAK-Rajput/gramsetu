"""FastAPI application factory for GramSetu AI Service."""

from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastapi import FastAPI

from app.api.v1.router import api_v1_router
from app.asr_tts.provider import SpeechProvider
from app.classifier.nlp_classifier import BilingualNlpClassifier
from app.core.config import AiSettings, get_ai_settings
from app.core.logging import configure_logging
from app.embeddings.provider import EmbeddingProvider
from app.rag.llm_adapter import GeminiGroundedLlmAdapter
from app.rag.retriever import RagRetrieverService
from app.triage.agent import GrievanceTriageAgent


def create_ai_app(settings: AiSettings | None = None) -> FastAPI:
    """Construct the isolated AI inference FastAPI application."""
    resolved_settings = settings or get_ai_settings()
    configure_logging(resolved_settings.app_env)
    classifier = BilingualNlpClassifier(train_path=resolved_settings.classifier_train_path)
    embedding_provider = EmbeddingProvider(resolved_settings)
    speech_provider = SpeechProvider(resolved_settings)
    llm_adapter = GeminiGroundedLlmAdapter(resolved_settings)
    rag_service = RagRetrieverService(
        settings=resolved_settings,
        embedding_provider=embedding_provider,
        llm_adapter=llm_adapter,
        speech_provider=speech_provider,
    )
    triage_agent = GrievanceTriageAgent(resolved_settings, classifier)

    @asynccontextmanager
    async def lifespan(application: FastAPI) -> AsyncIterator[None]:
        application.state.settings = resolved_settings
        application.state.classifier = classifier
        application.state.embedding_provider = embedding_provider
        application.state.speech_provider = speech_provider
        application.state.rag_service = rag_service
        application.state.triage_agent = triage_agent
        await rag_service.ensure_loaded()
        yield

    application = FastAPI(
        title=resolved_settings.app_name,
        version=resolved_settings.app_version,
        lifespan=lifespan,
    )
    application.state.settings = resolved_settings
    application.state.classifier = classifier
    application.state.embedding_provider = embedding_provider
    application.state.speech_provider = speech_provider
    application.state.rag_service = rag_service
    application.state.triage_agent = triage_agent
    application.dependency_overrides[get_ai_settings] = lambda: resolved_settings
    application.include_router(api_v1_router, prefix=resolved_settings.api_v1_prefix)
    return application


app = create_ai_app()
