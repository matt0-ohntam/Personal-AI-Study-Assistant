import logging
import time
from typing import Any, Callable, List, Optional, TypeVar

from google import genai
from google.genai import errors as genai_errors
from google.genai import types
import numpy as np

from app.core.config import settings

logger = logging.getLogger(__name__)
_T = TypeVar("_T")
_TRANSIENT_HTTP_CODES = {429, 500, 502, 503, 504}


class AIConfigurationError(RuntimeError):
    """Ngoại lệ báo hiệu chưa cấu hình GEMINI_API_KEY."""


def get_genai_client() -> genai.Client:
    api_key = (settings.GEMINI_API_KEY or "").strip()
    if not api_key:
        raise AIConfigurationError(
            "Chưa cấu hình GEMINI_API_KEY trong tệp backend/.env. "
            "Vui lòng bổ sung khóa API để sử dụng tính năng AI/RAG."
        )
    return genai.Client(api_key=api_key)


def _is_transient_gemini_error(exc: Exception) -> bool:
    if isinstance(exc, genai_errors.APIError):
        return getattr(exc, "code", None) in _TRANSIENT_HTTP_CODES
    return False


def _call_with_retry(fn: Callable[[], _T], delays: tuple = (1.5, 3.0, 6.0)) -> _T:
    last_exc: Optional[Exception] = None
    total_attempts = len(delays) + 1
    for attempt in range(total_attempts):
        try:
            return fn()
        except Exception as exc:
            last_exc = exc
            if attempt >= len(delays) or not _is_transient_gemini_error(exc):
                raise
            wait_s = delays[attempt]
            logger.warning(
                "Gemini API tạm thời quá tải (%s). Thử lại sau %.1fs (lần %s/%s).",
                exc,
                wait_s,
                attempt + 2,
                total_attempts,
            )
            time.sleep(wait_s)
    assert last_exc is not None
    raise last_exc


def generate_content_with_retry(
    contents: Any,
    config: Optional[types.GenerateContentConfig] = None,
    model: Optional[str] = None,
) -> Any:
    """Gọi Gemini generate_content có cơ chế retry an toàn khi API gặp 429/503 nhất thời."""
    client = get_genai_client()
    target_model = model or settings.GEMINI_GENERATION_MODEL
    return _call_with_retry(
        lambda: client.models.generate_content(
            model=target_model,
            contents=contents,
            config=config,
        )
    )


def _l2_normalize(vec: np.ndarray) -> np.ndarray:
    norm = float(np.linalg.norm(vec))
    if norm > 1e-12:
        return (vec / norm).astype(np.float32)
    return vec.astype(np.float32)


def embed_texts(
    texts: List[str],
    task_type: str = "RETRIEVAL_DOCUMENT",
) -> List[np.ndarray]:
    """
    Tạo vector embedding hỗ trợ tiếng Việt bằng Gemini Embedding Model theo lô (batch),
    sử dụng task_type chuyên biệt cho RAG (RETRIEVAL_DOCUMENT / RETRIEVAL_QUERY).
    """
    if not texts:
        return []

    client = get_genai_client()
    all_vectors: List[np.ndarray] = []
    batch_size = 40
    embed_cfg = types.EmbedContentConfig(task_type=task_type) if task_type else None

    for i in range(0, len(texts), batch_size):
        batch = texts[i : i + batch_size]
        response = _call_with_retry(
            lambda b=batch: client.models.embed_content(
                model=settings.GEMINI_EMBEDDING_MODEL,
                contents=b,
                config=embed_cfg,
            )
        )
        if not response.embeddings or len(response.embeddings) != len(batch):
            raise RuntimeError("Dịch vụ Embedding không trả về đủ số lượng vector.")
        for emb in response.embeddings:
            arr = np.array(emb.values, dtype=np.float32)
            all_vectors.append(_l2_normalize(arr))

    return all_vectors


def embed_query(query: str) -> np.ndarray:
    vectors = embed_texts([query], task_type="RETRIEVAL_QUERY")
    return vectors[0]
