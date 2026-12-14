"""Configuration settings for GramSetu AI Service."""

from functools import lru_cache
from typing import Literal

from pydantic import model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class AiSettings(BaseSettings):
    """Runtime settings read from environment or `.env`."""

    model_config = SettingsConfigDict(
        env_file=(".env", "../.env"),
        env_file_encoding="utf-8",
        extra="ignore",
    )

    app_env: Literal["development", "staging", "production"] = "development"
    app_name: str = "GramSetu AI Service"
    app_version: str = "0.2.0"
    api_v1_prefix: str = "/v1"

    ai_service_api_key: str = "change-me"
    speech_provider: Literal["local_fallback", "bhashini"] = "local_fallback"
    bhashini_user_id: str = ""
    bhashini_api_key: str = ""
    bhashini_pipeline_url: str = "https://dhruva-api.bhashini.gov.in/services/inference/pipeline"

    embedding_model: str = "gemini-embedding-001"
    embedding_dimensions: int = 768
    faiss_index_path: str = "../data/faiss_index"
    rag_corpus_path: str = "../data/rag-corpus"
    classifier_train_path: str = "../data/classifier/complaints_train.jsonl"

    llm_provider: Literal["gemini", "extractive_fallback"] = "gemini"
    llm_api_key: str = ""
    gemini_api_key: str = ""
    llm_model_name: str = "gemini-3.5-flash-lite"
    triage_model_name: str = "gemini-3.5-flash-lite"

    rag_cache_ttl_seconds: int = 300
    gemini_max_retries: int = 2
    triage_llm_confidence_threshold: float = 0.78

    @property
    def effective_llm_api_key(self) -> str:
        """Resolve free-tier Gemini API key from LLM_API_KEY or GEMINI_API_KEY."""
        return self.llm_api_key.strip() or self.gemini_api_key.strip()

    @model_validator(mode="after")
    def validate_non_dev_secret(self) -> "AiSettings":
        """Reject placeholder or short internal API keys outside development."""
        if self.app_env != "development" and (
            self.ai_service_api_key == "change-me"
            or self.ai_service_api_key.startswith("dev-only-")
            or len(self.ai_service_api_key) < 16
        ):
            raise ValueError(
                "AI_SERVICE_API_KEY must be a strong >=16-char secret outside development."
            )
        return self


@lru_cache(maxsize=1)
def get_ai_settings() -> AiSettings:
    """Return cached AI service settings instance."""
    return AiSettings()
