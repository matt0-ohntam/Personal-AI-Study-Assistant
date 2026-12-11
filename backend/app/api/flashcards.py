from datetime import datetime, timezone
from typing import List, Optional

from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy.orm import Session

from app.api.deps import get_current_user
from app.database.session import get_db
from app.models.entities import Document, Flashcard, Subject, User
from app.schemas.api_schemas import (
    FlashcardCreateManualRequest,
    FlashcardGenerateRequest,
    FlashcardResponse,
    FlashcardUpdateRequest,
)
from app.services.flashcard_service import (
    apply_spaced_repetition_review,
    generate_flashcards_from_document,
)

router = APIRouter(prefix="/api/flashcards", tags=["Flashcards"])


@router.post(
    "/generate",
    response_model=List[FlashcardResponse],
    status_code=status.HTTP_201_CREATED,
)
def generate_flashcards_endpoint(
    payload: FlashcardGenerateRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    subj = (
        db.query(Subject)
        .filter(Subject.id == payload.subject_id, Subject.user_id == current_user.id)
        .first()
    )
    if not subj:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Môn học không tồn tại.",
        )

    doc = (
        db.query(Document)
        .filter(
            Document.id == payload.document_id,
            Document.subject_id == subj.id,
            Document.user_id == current_user.id,
        )
        .first()
    )
    if not doc:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Tài liệu không tồn tại trong môn học đã chọn.",
        )
    if doc.processing_status != "COMPLETED":
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Tài liệu cần hoàn tất xử lý (COMPLETED) trước khi sinh Flashcard.",
        )

    try:
        cards = generate_flashcards_from_document(
            db=db,
            user_id=current_user.id,
            subject_id=subj.id,
            document=doc,
            count=payload.count,
            topic=payload.topic,
        )
    except ValueError as ve:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(ve))

    return [FlashcardResponse.model_validate(c) for c in cards]


@router.post("", response_model=FlashcardResponse, status_code=status.HTTP_201_CREATED)
def create_manual_flashcard(
    payload: FlashcardCreateManualRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    subj = (
        db.query(Subject)
        .filter(Subject.id == payload.subject_id, Subject.user_id == current_user.id)
        .first()
    )
    if not subj:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Môn học không tồn tại.",
        )

    if payload.document_id is not None:
        doc = (
            db.query(Document)
            .filter(
                Document.id == payload.document_id,
                Document.subject_id == subj.id,
                Document.user_id == current_user.id,
            )
            .first()
        )
        if not doc:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Tài liệu liên kết không hợp lệ.",
            )

    card = Flashcard(
        user_id=current_user.id,
        subject_id=subj.id,
        document_id=payload.document_id,
        front_content=payload.front_content.strip(),
        back_content=payload.back_content.strip(),
        difficulty=payload.difficulty,
        review_status="NEW",
        interval_days=0,
        repetitions=0,
        next_review_date=datetime.now(timezone.utc),
    )
    db.add(card)
    db.commit()
    db.refresh(card)
    return FlashcardResponse.model_validate(card)


@router.get("", response_model=List[FlashcardResponse])
def list_flashcards(
    subject_id: Optional[int] = Query(default=None, gt=0),
    document_id: Optional[int] = Query(default=None, gt=0),
    due_only: bool = Query(default=False),
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    q = db.query(Flashcard).filter(Flashcard.user_id == current_user.id)
    if subject_id is not None:
        q = q.filter(Flashcard.subject_id == subject_id)
    if document_id is not None:
        q = q.filter(Flashcard.document_id == document_id)
    if due_only:
        now = datetime.now(timezone.utc)
        q = q.filter(
            (Flashcard.review_status != "REMEMBERED")
            | (Flashcard.next_review_date <= now)
        )
    cards = q.order_by(Flashcard.id.desc()).all()
    return [FlashcardResponse.model_validate(c) for c in cards]


@router.put("/{flashcard_id}", response_model=FlashcardResponse)
def update_or_review_flashcard(
    flashcard_id: int,
    payload: FlashcardUpdateRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    card = (
        db.query(Flashcard)
        .filter(Flashcard.id == flashcard_id, Flashcard.user_id == current_user.id)
        .first()
    )
    if not card:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy thẻ Flashcard.",
        )

    if payload.front_content is not None:
        card.front_content = payload.front_content.strip()
    if payload.back_content is not None:
        card.back_content = payload.back_content.strip()
    if payload.difficulty is not None:
        card.difficulty = payload.difficulty
    if payload.review_result is not None:
        apply_spaced_repetition_review(
            card, remembered=(payload.review_result == "REMEMBERED")
        )

    db.commit()
    db.refresh(card)
    return FlashcardResponse.model_validate(card)


@router.delete("/{flashcard_id}")
def delete_flashcard(
    flashcard_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    card = (
        db.query(Flashcard)
        .filter(Flashcard.id == flashcard_id, Flashcard.user_id == current_user.id)
        .first()
    )
    if not card:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy thẻ Flashcard.",
        )
    db.delete(card)
    db.commit()
    return {"message": "Đã xóa thẻ Flashcard."}
