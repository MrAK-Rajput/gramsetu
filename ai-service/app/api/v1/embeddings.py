"""768-dimensional embedding endpoint for pgvector and FAISS indexing."""

from typing import Annotated

from fastapi import APIRouter, Depends, Request

from app.core.security import verify_internal_api_key
from app.embeddings.provider import EmbeddingProvider
from app.schemas.ai import EmbedRequest, EmbedResponse

router = APIRouter(tags=["embeddings"])


def get_embedding_provider(request: Request) -> EmbeddingProvider:
    """Resolve EmbeddingProvider on application state."""
    return request.app.state.embedding_provider  # type: ignore[no-any-return]


@router.post("/embeddings", response_model=EmbedResponse)
async def embed_texts(
    payload: EmbedRequest,
    _api_key: Annotated[str, Depends(verify_internal_api_key)],
    provider: Annotated[EmbeddingProvider, Depends(get_embedding_provider)],
) -> EmbedResponse:
    """Encode input strings into normalized 768-dim float vectors."""
    vectors, model_name = await provider.embed_texts(payload.texts)
    dims = len(vectors[0]) if vectors else 768
    return EmbedResponse(model=model_name, dimensions=dims, vectors=vectors)
