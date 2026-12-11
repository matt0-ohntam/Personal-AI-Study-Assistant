from contextlib import contextmanager
import logging
import sqlite3
from typing import Dict, Iterator, List, Optional, Sequence

import numpy as np
from rank_bm25 import BM25Okapi
from sqlalchemy.orm import Session

from app.core.config import settings
from app.models.entities import Document, DocumentChunk
from app.services.embedding_service import embed_query
from app.services.reranking_service import (
    RankedChunkCandidate,
    rerank_candidates,
    tokenize_keywords,
)

logger = logging.getLogger(__name__)


class VectorIndexStore:
    """
    Persistent Vector Database lưu tại storage/vectordb/vector_index.sqlite.
    Đảm bảo cô lập tuyệt đối theo (user_id, subject_id, document_id) và xóa tức thời theo document_id.
    """

    def __init__(self) -> None:
        self.db_file = settings.vectordb_path / "vector_index.sqlite"
        self._init_store()

    @contextmanager
    def _connect(self) -> Iterator[sqlite3.Connection]:
        conn = sqlite3.connect(str(self.db_file), timeout=30.0)
        try:
            conn.execute("PRAGMA journal_mode=WAL;")
            yield conn
        finally:
            conn.close()

    def _init_store(self) -> None:
        with self._connect() as conn:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS chunk_vectors (
                    chunk_id INTEGER PRIMARY KEY,
                    user_id INTEGER NOT NULL,
                    subject_id INTEGER NOT NULL,
                    document_id INTEGER NOT NULL,
                    dim INTEGER NOT NULL,
                    vector_blob BLOB NOT NULL
                );
                """
            )
            conn.execute(
                "CREATE INDEX IF NOT EXISTS idx_vec_scope "
                "ON chunk_vectors(user_id, subject_id, document_id);"
            )
            conn.commit()

    def upsert_vectors(
        self,
        user_id: int,
        subject_id: int,
        document_id: int,
        chunk_ids: Sequence[int],
        vectors: Sequence[np.ndarray],
    ) -> None:
        if not chunk_ids:
            return
        rows = [
            (
                int(cid),
                int(user_id),
                int(subject_id),
                int(document_id),
                int(vec.shape[0]),
                vec.astype(np.float32).tobytes(),
            )
            for cid, vec in zip(chunk_ids, vectors)
        ]
        with self._connect() as conn:
            conn.executemany(
                """
                INSERT OR REPLACE INTO chunk_vectors
                (chunk_id, user_id, subject_id, document_id, dim, vector_blob)
                VALUES (?, ?, ?, ?, ?, ?);
                """,
                rows,
            )
            conn.commit()

    def delete_by_document(self, user_id: int, document_id: int) -> int:
        with self._connect() as conn:
            cur = conn.execute(
                "DELETE FROM chunk_vectors WHERE user_id = ? AND document_id = ?;",
                (int(user_id), int(document_id)),
            )
            conn.commit()
            return cur.rowcount

    def delete_by_subject(self, user_id: int, subject_id: int) -> int:
        with self._connect() as conn:
            cur = conn.execute(
                "DELETE FROM chunk_vectors WHERE user_id = ? AND subject_id = ?;",
                (int(user_id), int(subject_id)),
            )
            conn.commit()
            return cur.rowcount

    def semantic_search(
        self,
        user_id: int,
        subject_id: int,
        query_vector: np.ndarray,
        document_ids: Optional[List[int]] = None,
        limit: int = 20,
    ) -> Dict[int, float]:
        q_dim = int(query_vector.shape[0])
        params: List[int] = [int(user_id), int(subject_id), q_dim]
        sql = (
            "SELECT chunk_id, vector_blob FROM chunk_vectors "
            "WHERE user_id = ? AND subject_id = ? AND dim = ?"
        )
        if document_ids:
            placeholders = ",".join("?" for _ in document_ids)
            sql += f" AND document_id IN ({placeholders})"
            params.extend(int(d) for d in document_ids)

        with self._connect() as conn:
            rows = conn.execute(sql, params).fetchall()

        if not rows:
            return {}

        cids = [r[0] for r in rows]
        matrix = np.vstack([np.frombuffer(r[1], dtype=np.float32) for r in rows])
        scores = matrix @ query_vector.astype(np.float32)

        top_indices = np.argsort(scores)[::-1][:limit]
        return {int(cids[idx]): float(scores[idx]) for idx in top_indices}


vector_store = VectorIndexStore()


def hybrid_retrieve_chunks(
    db: Session,
    user_id: int,
    subject_id: int,
    query: str,
    document_ids: Optional[List[int]] = None,
    top_k: Optional[int] = None,
) -> List[RankedChunkCandidate]:
    """
    Truy xuất kết hợp Hybrid Retrieval (Vector Semantic Search + BM25) + Reciprocal Rank Fusion + Reranking.
    Chỉ truy xuất trên các tài liệu COMPLETED thuộc đúng user_id và subject_id.
    """
    final_k = top_k or settings.TOP_K_RETRIEVAL

    chunk_query = (
        db.query(DocumentChunk, Document.file_name)
        .join(Document, DocumentChunk.document_id == Document.id)
        .filter(
            DocumentChunk.user_id == user_id,
            DocumentChunk.subject_id == subject_id,
            Document.user_id == user_id,
            Document.processing_status == "COMPLETED",
        )
    )
    if document_ids:
        chunk_query = chunk_query.filter(DocumentChunk.document_id.in_(document_ids))

    chunk_rows = chunk_query.order_by(DocumentChunk.id.asc()).all()
    if not chunk_rows:
        return []

    chunk_map: Dict[int, tuple[DocumentChunk, str]] = {
        row[0].id: (row[0], row[1]) for row in chunk_rows
    }

    # 1. Semantic Vector Search
    q_vec = embed_query(query)
    semantic_scores = vector_store.semantic_search(
        user_id=user_id,
        subject_id=subject_id,
        query_vector=q_vec,
        document_ids=document_ids,
        limit=max(final_k * 4, 20),
    )
    semantic_ranked_ids = [
        cid for cid, _ in sorted(semantic_scores.items(), key=lambda x: x[1], reverse=True)
        if cid in chunk_map
    ]

    # 2. BM25 Lexical Search trên tập Chunk hợp lệ (lọc stopwords để giảm nhiễu)
    ordered_ids = [row[0].id for row in chunk_rows]
    tokenized_corpus = [tokenize_keywords(row[0].content) for row in chunk_rows]
    q_tokens = tokenize_keywords(query)

    bm25_scores: Dict[int, float] = {}
    bm25_ranked_ids: List[int] = []
    if q_tokens and any(tokenized_corpus):
        bm25 = BM25Okapi(tokenized_corpus)
        raw_bm25 = bm25.get_scores(q_tokens)
        top_bm25_idx = np.argsort(raw_bm25)[::-1][: max(final_k * 4, 20)]
        for idx in top_bm25_idx:
            score_val = float(raw_bm25[idx])
            if score_val > 0:
                cid = ordered_ids[int(idx)]
                bm25_scores[cid] = score_val
                bm25_ranked_ids.append(cid)

    # 3. Reciprocal Rank Fusion (RRF, k = 60)
    rrf_k = 60.0
    rrf_totals: Dict[int, float] = {}
    for rank, cid in enumerate(semantic_ranked_ids):
        rrf_totals[cid] = rrf_totals.get(cid, 0.0) + 1.0 / (rrf_k + rank + 1)
    for rank, cid in enumerate(bm25_ranked_ids):
        rrf_totals[cid] = rrf_totals.get(cid, 0.0) + 1.0 / (rrf_k + rank + 1)

    candidate_ids = list(rrf_totals.keys()) or ordered_ids[: final_k * 2]

    candidates: List[RankedChunkCandidate] = []
    for cid in candidate_ids:
        if cid not in chunk_map:
            continue
        chunk_obj, fname = chunk_map[cid]
        candidates.append(
            RankedChunkCandidate(
                chunk_id=cid,
                document_id=chunk_obj.document_id,
                file_name=fname,
                page_number=chunk_obj.page_number,
                section_title=chunk_obj.section_title or "",
                content=chunk_obj.content,
                semantic_score=semantic_scores.get(cid, 0.0),
                bm25_score=bm25_scores.get(cid, 0.0),
                rrf_score=rrf_totals.get(cid, 0.0),
            )
        )

    # 4. Reranking chọn Top-K đoạn phù hợp nhất
    return rerank_candidates(query=query, candidates=candidates, top_k=final_k)
