from datetime import datetime, timedelta, timezone
from typing import List, Optional

from google.genai import types
from sqlalchemy.orm import Session

from app.core.config import settings
from app.models.entities import Document, DocumentChunk, Flashcard
from app.services.embedding_service import generate_content_with_retry
from app.services.rag_service import _parse_json_safely
from app.services.retrieval_service import hybrid_retrieve_chunks


def generate_flashcards_from_document(
    db: Session,
    user_id: int,
    subject_id: int,
    document: Document,
    count: int = 8,
    topic: Optional[str] = None,
) -> List[Flashcard]:
    """
    Tự động trích xuất khái niệm/câu hỏi trọng tâm từ tài liệu để tạo bộ Flashcard.
    """
    if topic and topic.strip():
        candidates = hybrid_retrieve_chunks(
            db=db,
            user_id=user_id,
            subject_id=subject_id,
            query=topic.strip(),
            document_ids=[document.id],
            top_k=min(max(count * 2, 6), 14),
        )
        chunks_text = "\n\n---\n\n".join(
            f"[Trang {c.page_number}]\n{c.content}" for c in candidates
        )
    else:
        chunks = (
            db.query(DocumentChunk)
            .filter(
                DocumentChunk.document_id == document.id,
                DocumentChunk.user_id == user_id,
            )
            .order_by(DocumentChunk.chunk_index.asc())
            .all()
        )
        if len(chunks) > 14:
            step = max(len(chunks) // 14, 1)
            chunks = chunks[::step][:14]
        chunks_text = "\n\n---\n\n".join(
            f"[Trang {c.page_number}]\n{c.content}" for c in chunks
        )

    if not chunks_text.strip():
        raise ValueError("Tài liệu chưa có nội dung trích xuất để tạo Flashcard.")

    system_prompt = (
        "Bạn là chuyên gia tạo thẻ ghi nhớ (Flashcard) học thuật. Quy tắc:\n"
        "1. Chỉ tạo thẻ từ kiến thức thực tế có trong <DOCUMENT_CONTENT>.\n"
        "2. Mặt trước ('front_content') ngắn gọn: một thuật ngữ, câu hỏi cốt lõi hoặc định lý.\n"
        "3. Mặt sau ('back_content') súc tích, chính xác kèm ghi chú trang tham chiếu ngắn nếu hữu ích.\n"
        "4. Trả về JSON hợp lệ:\n"
        "{\n"
        "  \"flashcards\": [\n"
        "    {\n"
        "      \"front_content\": \"...\",\n"
        "      \"back_content\": \"...\",\n"
        "      \"difficulty\": \"EASY|MEDIUM|HARD\"\n"
        "    }\n"
        "  ]\n"
        "}"
    )

    user_prompt = (
        f"Hãy tạo {count} thẻ Flashcard tiếng Việt từ tài liệu '{document.file_name}'.\n"
        + (f"Chủ đề ưu tiên: {topic}\n" if topic else "")
        + f"\n<DOCUMENT_CONTENT>\n{chunks_text}\n</DOCUMENT_CONTENT>"
    )

    response = generate_content_with_retry(
        contents=user_prompt,
        config=types.GenerateContentConfig(
            system_instruction=system_prompt,
            temperature=0.25,
            response_mime_type="application/json",
        ),
    )

    parsed = _parse_json_safely(response.text or "{}")
    raw_cards = parsed.get("flashcards") or []
    created_cards: List[Flashcard] = []
    now = datetime.now(timezone.utc)

    for item in raw_cards[:count]:
        front = str(item.get("front_content") or "").strip()
        back = str(item.get("back_content") or "").strip()
        diff = str(item.get("difficulty") or "MEDIUM").strip().upper()
        if not front or not back:
            continue
        card = Flashcard(
            user_id=user_id,
            subject_id=subject_id,
            document_id=document.id,
            front_content=front,
            back_content=back,
            difficulty=diff if diff in {"EASY", "MEDIUM", "HARD"} else "MEDIUM",
            review_status="NEW",
            interval_days=0,
            repetitions=0,
            next_review_date=now,
        )
        db.add(card)
        created_cards.append(card)

    if not created_cards:
        raise RuntimeError("Không sinh được thẻ Flashcard hợp lệ từ tài liệu.")

    db.commit()
    for c in created_cards:
        db.refresh(c)
    return created_cards


def apply_spaced_repetition_review(card: Flashcard, remembered: bool) -> None:
    """
    Cập nhật lịch ôn tập lặp lại ngắt quãng (Spaced Repetition):
    - Đã nhớ (REMEMBERED): tăng khoảng cách ngày ôn (1 -> 3 -> 7 -> 14 -> 30 ngày).
    - Chưa nhớ (NOT_REMEMBERED): đặt trạng thái LEARNING và lên lịch ôn lại sau 1 ngày (hoặc trong ngày).
    """
    now = datetime.now(timezone.utc)
    if remembered:
        card.repetitions = (card.repetitions or 0) + 1
        schedule = [1, 3, 7, 14, 30]
        idx = min(card.repetitions - 1, len(schedule) - 1)
        card.interval_days = schedule[idx]
        card.review_status = "REMEMBERED"
        card.next_review_date = now + timedelta(days=card.interval_days)
    else:
        card.repetitions = 0
        card.interval_days = 1
        card.review_status = "LEARNING"
        card.next_review_date = now + timedelta(hours=6)
