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
    app_version: str = "0.1.0"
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
    llm_provider: Literal["gemini", "extractive_fallback"] = "gemini"
    llm_api_key: str = ""
    llm_model_name: str = "gemini-2.0-flash"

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
