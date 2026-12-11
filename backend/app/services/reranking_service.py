from dataclasses import dataclass
import re
from typing import List, Set
import unicodedata


STOPWORDS: Set[str] = {
    # Tiếng Việt phổ biến (từ hư, từ nghi vấn, liên từ)
    "là", "và", "của", "trong", "cho", "có", "được", "các", "những", "một",
    "này", "kia", "đó", "đây", "khi", "nào", "gì", "ai", "đâu", "sao",
    "như", "thế", "nào", "tại", "vì", "do", "bởi", "nên", "mà", "nhưng",
    "hoặc", "hay", "về", "với", "trên", "dưới", "từ", "đến", "ở", "theo",
    "bằng", "để", "không", "chưa", "chẳng", "rất", "quá", "hơn", "nhất",
    "cũng", "vẫn", "đã", "đang", "sẽ", "cần", "phải", "nếu", "thì", "tuy",
    "hãy", "cho", "biết", "trình", "bày", "giải", "thích", "nêu", "kể",
    "bao", "nhiêu", "làm", "sao", "gồm", "những", "việc", "cách", "thức",
    "loại", "phần", "câu", "hỏi", "trả", "lời", "dựa", "vào", "tài", "liệu",
    # Tiếng Anh cơ bản
    "the", "is", "are", "was", "were", "be", "been", "being", "a", "an",
    "of", "in", "on", "at", "to", "for", "from", "by", "with", "about",
    "as", "into", "like", "through", "after", "over", "between", "out",
    "and", "or", "but", "if", "then", "else", "when", "where", "why",
    "how", "what", "which", "who", "whom", "this", "that", "these", "those",
    "can", "could", "would", "should", "may", "might", "must", "do", "does",
    "did", "have", "has", "had", "explain", "describe", "list",
}


@dataclass
class RankedChunkCandidate:
    chunk_id: int
    document_id: int
    file_name: str
    page_number: int
    section_title: str
    content: str
    semantic_score: float
    bm25_score: float
    rrf_score: float
    keyword_overlap: float = 0.0
    final_score: float = 0.0


def tokenize_vietnamese_simple(text: str) -> List[str]:
    if not text:
        return []
    norm = unicodedata.normalize("NFC", text).lower()
    return re.findall(r"[\w]+", norm, flags=re.UNICODE)


def tokenize_keywords(text: str) -> List[str]:
    """Tách token nội dung tiếng Việt/Anh, loại bỏ hư từ (stopwords) và ký tự đơn lẻ."""
    tokens = tokenize_vietnamese_simple(text)
    filtered = [t for t in tokens if len(t) > 1 and t not in STOPWORDS]
    return filtered if filtered else [t for t in tokens if len(t) > 1]


def rerank_candidates(
    query: str,
    candidates: List[RankedChunkCandidate],
    top_k: int = 5,
) -> List[RankedChunkCandidate]:
    """
    Reranking kết hợp Semantic Similarity, Hybrid RRF, độ phủ từ khóa nội dung
    (đã lọc stopwords), khớp cụm từ (bigram) và độ khớp tiêu đề/tên tệp.
    """
    if not candidates:
        return []

    q_norm = unicodedata.normalize("NFC", query).lower().strip()
    q_keywords = tokenize_keywords(q_norm)
    q_keyword_set = set(q_keywords)

    # Bigram từ chuỗi từ khóa có nghĩa (vd: "khóa ngoại", "vòng đời", "hàm tạo")
    q_bigrams = {
        f"{q_keywords[i]} {q_keywords[i + 1]}" for i in range(len(q_keywords) - 1)
    }
    raw_bigrams = {
        f"{raw[i]} {raw[i + 1]}"
        for raw in [tokenize_vietnamese_simple(q_norm)]
        for i in range(len(raw) - 1)
        if raw[i] not in STOPWORDS or raw[i + 1] not in STOPWORDS
    }
    all_bigrams = q_bigrams | raw_bigrams

    for cand in candidates:
        c_norm = unicodedata.normalize("NFC", cand.content).lower()
        c_tokens = set(tokenize_vietnamese_simple(c_norm))

        keyword_overlap = (
            len(q_keyword_set & c_tokens) / max(len(q_keyword_set), 1)
            if q_keyword_set
            else 0.0
        )
        cand.keyword_overlap = keyword_overlap

        bigram_hits = (
            sum(1 for bg in all_bigrams if bg in c_norm) / max(len(all_bigrams), 1)
            if all_bigrams
            else 0.0
        )

        heading_boost = 0.0
        title_source = f"{cand.section_title or ''} {cand.file_name or ''}".strip()
        if title_source:
            sec_tokens = set(tokenize_keywords(title_source))
            if q_keyword_set & sec_tokens:
                match_ratio = len(q_keyword_set & sec_tokens) / max(len(q_keyword_set), 1)
                heading_boost = 0.05 + 0.07 * match_ratio

        cand.final_score = (
            0.52 * max(cand.semantic_score, 0.0)
            + 0.24 * keyword_overlap
            + 0.14 * bigram_hits
            + 0.10 * min(cand.rrf_score * 30.0, 1.0)
            + heading_boost
        )

    candidates.sort(key=lambda item: item.final_score, reverse=True)
    return candidates[:top_k]
