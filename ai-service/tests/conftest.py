"""Keep AI tests offline and isolate generated index files from developer env settings."""

import atexit
import os
from pathlib import Path
from tempfile import TemporaryDirectory

_REPOSITORY_ROOT = Path(__file__).resolve().parents[2]
_TEST_INDEX_DIR = TemporaryDirectory(prefix="gramsetu-ai-tests-")
atexit.register(_TEST_INDEX_DIR.cleanup)

os.environ.update(
    {
        "APP_ENV": "development",
        "AI_SERVICE_API_KEY": "test-ai-service-key",
        "LLM_API_KEY": "",
        "GEMINI_API_KEY": "",
        "LLM_PROVIDER": "gemini",
        "SPEECH_PROVIDER": "local_fallback",
        "FAISS_INDEX_PATH": _TEST_INDEX_DIR.name,
        "RAG_CORPUS_PATH": str(_REPOSITORY_ROOT / "data" / "rag-corpus"),
        "CLASSIFIER_TRAIN_PATH": str(
            _REPOSITORY_ROOT / "data" / "classifier" / "complaints_train.jsonl"
        ),
    }
)
