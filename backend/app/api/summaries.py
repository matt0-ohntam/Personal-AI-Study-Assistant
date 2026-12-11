import json
from typing import List, Optional

from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy.orm import Session

from app.api.deps import get_current_user
from app.database.session import get_db
from app.models.entities import Document, Summary, User
from app.schemas.api_schemas import (
    CitationItem,
    SummaryGenerateRequest,
    SummaryResponse,
)
from app.services.rag_service import generate_document_summary

router = APIRouter(prefix="/api/summaries", tags=["Summaries"])


def _to_summary_response(item: Summary) -> SummaryResponse:
    try:
        sources = [CitationItem(**s) for s in json.loads(item.sources_json or "[]")]
    except Exception:
        sources = []
    return SummaryResponse(
        id=item.id,
        user_id=item.user_id,
        subject_id=item.subject_id,
        document_id=item.document_id,
        summary_type=item.summary_type,
        scope_info=item.scope_info,
        title=item.title,
        content=item.content,
        sources=sources,
        created_at=item.created_at,
    )


@router.post("/generate", response_model=SummaryResponse, status_code=status.HTTP_201_CREATED)
def create_document_summary(
    payload: SummaryGenerateRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    doc = (
        db.query(Document)
        .filter(
            Document.id == payload.document_id,
            Document.user_id == current_user.id,
        )
        .first()
    )
    if not doc:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy tài liệu hoặc bạn không có quyền truy cập.",
        )
    if doc.processing_status != "COMPLETED":
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Tài liệu hiện ở trạng thái {doc.processing_status}, cần hoàn tất xử lý (COMPLETED) trước khi tóm tắt.",
        )
    if (
        payload.start_page is not None
        and payload.end_page is not None
        and payload.start_page > payload.end_page
    ):
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Trang bắt đầu không được lớn hơn trang kết thúc.",
        )

    try:
        title, content, scope_info, citations = generate_document_summary(
            db=db,
            doc=doc,
            summary_mode=payload.summary_mode,
            chapter_or_topic=payload.chapter_or_topic,
            start_page=payload.start_page,
            end_page=payload.end_page,
        )
    except ValueError as ve:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(ve))

    summary_entity = Summary(
        user_id=current_user.id,
        subject_id=doc.subject_id,
        document_id=doc.id,
        summary_type=payload.summary_mode,
        scope_info=scope_info,
        title=title,
        content=content,
        sources_json=json.dumps([c.model_dump() for c in citations], ensure_ascii=False),
    )
    db.add(summary_entity)
    db.commit()
    db.refresh(summary_entity)
    return _to_summary_response(summary_entity)


@router.get("", response_model=List[SummaryResponse])
def list_summaries(
    document_id: Optional[int] = Query(default=None, gt=0),
    subject_id: Optional[int] = Query(default=None, gt=0),
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    q = db.query(Summary).filter(Summary.user_id == current_user.id)
    if document_id is not None:
        q = q.filter(Summary.document_id == document_id)
    if subject_id is not None:
        q = q.filter(Summary.subject_id == subject_id)
    rows = q.order_by(Summary.id.desc()).all()
    return [_to_summary_response(r) for r in rows]


@router.get("/{summary_id}", response_model=SummaryResponse)
def get_summary_by_id(
    summary_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    item = (
        db.query(Summary)
        .filter(Summary.id == summary_id, Summary.user_id == current_user.id)
        .first()
    )
    if not item:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy bản tóm tắt.",
        )
    return _to_summary_response(item)


@router.delete("/{summary_id}")
def delete_summary(
    summary_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    item = (
        db.query(Summary)
        .filter(Summary.id == summary_id, Summary.user_id == current_user.id)
        .first()
    )
    if not item:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy bản tóm tắt.",
        )
    db.delete(item)
    db.commit()
    return {"message": "Đã xóa bản tóm tắt."}
