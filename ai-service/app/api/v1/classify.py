"""Grievance NLP classification endpoint."""

from typing import Annotated

from fastapi import APIRouter, Depends, Request

from app.classifier.nlp_classifier import BilingualNlpClassifier
from app.core.security import verify_internal_api_key
from app.schemas.ai import ClassifyRequest, ClassifyResponse

router = APIRouter(tags=["classifier"])


def get_classifier(request: Request) -> BilingualNlpClassifier:
    """Resolve the pre-warmed bilingual NLP classifier on app state."""
    return request.app.state.classifier  # type: ignore[no-any-return]


@router.post("/classify", response_model=ClassifyResponse)
async def classify_text(
    payload: ClassifyRequest,
    _api_key: Annotated[str, Depends(verify_internal_api_key)],
    classifier: Annotated[BilingualNlpClassifier, Depends(get_classifier)],
) -> ClassifyResponse:
    """Predict grievance category and department mapping using ML + deterministic safety net."""
    result = classifier.predict(payload.description)
    return ClassifyResponse(
        category=result.category,
        confidence=result.confidence,
        department_name=result.department_name,
        classifier_version=result.classifier_version,
    )
