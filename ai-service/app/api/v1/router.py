"""Top-level v1 API router for ai-service."""

from fastapi import APIRouter

from app.api.v1.classify import router as classify_router
from app.api.v1.embeddings import router as embeddings_router
from app.api.v1.health import router as health_router
from app.api.v1.rag import router as rag_router
from app.api.v1.speech import router as speech_router
from app.api.v1.triage import router as triage_router

api_v1_router = APIRouter()
api_v1_router.include_router(health_router)
api_v1_router.include_router(classify_router)
api_v1_router.include_router(embeddings_router)
api_v1_router.include_router(speech_router)
api_v1_router.include_router(rag_router)
api_v1_router.include_router(triage_router)
