from pathlib import Path
from typing import List

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import func
from sqlalchemy.orm import Session

from app.api.deps import get_current_user
from app.database.session import get_db
from app.models.entities import Document, Exam, Subject, User
from app.schemas.api_schemas import (
    SubjectCreateRequest,
    SubjectResponse,
    SubjectUpdateRequest,
)
from app.services.retrieval_service import vector_store

router = APIRouter(prefix="/api/subjects", tags=["Subjects"])


def _build_subject_response(db: Session, subj: Subject) -> SubjectResponse:
    doc_count = (
        db.query(func.count(Document.id))
        .filter(Document.subject_id == subj.id, Document.user_id == subj.user_id)
        .scalar()
        or 0
    )
    exam_count = (
        db.query(func.count(Exam.id))
        .filter(
            Exam.subject_id == subj.id,
            Exam.user_id == subj.user_id,
            Exam.submitted_at.isnot(None),
        )
        .scalar()
        or 0
    )
    return SubjectResponse(
        id=subj.id,
        user_id=subj.user_id,
        name=subj.name,
        description=subj.description or "",
        document_count=int(doc_count),
        completed_exam_count=int(exam_count),
        created_at=subj.created_at,
        updated_at=subj.updated_at,
    )


@router.get("", response_model=List[SubjectResponse])
def list_subjects(
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    subjects = (
        db.query(Subject)
        .filter(Subject.user_id == current_user.id)
        .order_by(Subject.updated_at.desc(), Subject.id.desc())
        .all()
    )
    return [_build_subject_response(db, s) for s in subjects]


@router.post("", response_model=SubjectResponse, status_code=status.HTTP_201_CREATED)
def create_subject(
    payload: SubjectCreateRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    clean_name = payload.name.strip()
    dup = (
        db.query(Subject)
        .filter(
            Subject.user_id == current_user.id,
            func.lower(Subject.name) == clean_name.lower(),
        )
        .first()
    )
    if dup:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="Môn học có tên này đã tồn tại.",
        )

    subj = Subject(
        user_id=current_user.id,
        name=clean_name,
        description=(payload.description or "").strip(),
    )
    db.add(subj)
    db.commit()
    db.refresh(subj)
    return _build_subject_response(db, subj)


@router.get("/{subject_id}", response_model=SubjectResponse)
def get_subject(
    subject_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    subj = (
        db.query(Subject)
        .filter(Subject.id == subject_id, Subject.user_id == current_user.id)
        .first()
    )
    if not subj:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy môn học.",
        )
    return _build_subject_response(db, subj)


@router.put("/{subject_id}", response_model=SubjectResponse)
def update_subject(
    subject_id: int,
    payload: SubjectUpdateRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    subj = (
        db.query(Subject)
        .filter(Subject.id == subject_id, Subject.user_id == current_user.id)
        .first()
    )
    if not subj:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy môn học.",
        )

    clean_name = payload.name.strip()
    dup = (
        db.query(Subject)
        .filter(
            Subject.user_id == current_user.id,
            func.lower(Subject.name) == clean_name.lower(),
            Subject.id != subject_id,
        )
        .first()
    )
    if dup:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="Tên môn học đã được sử dụng.",
        )

    subj.name = clean_name
    subj.description = (payload.description or "").strip()
    db.commit()
    db.refresh(subj)
    return _build_subject_response(db, subj)


@router.delete("/{subject_id}")
def delete_subject(
    subject_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    subj = (
        db.query(Subject)
        .filter(Subject.id == subject_id, Subject.user_id == current_user.id)
        .first()
    )
    if not subj:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy môn học.",
        )

    # Thu thập đường dẫn các tệp vật lý thuộc môn học để xóa đồng bộ
    docs = (
        db.query(Document)
        .filter(Document.subject_id == subj.id, Document.user_id == current_user.id)
        .all()
    )
    file_paths = [Path(d.storage_path) for d in docs if d.storage_path]

    # Xóa toàn bộ vector của môn học khỏi Vector Store
    vector_store.delete_by_subject(user_id=current_user.id, subject_id=subj.id)

    db.delete(subj)
    db.commit()

    for fp in file_paths:
        try:
            if fp.exists():
                fp.unlink()
        except OSError:
            pass

    return {"message": "Đã xóa môn học cùng toàn bộ tài liệu và dữ liệu RAG liên quan."}
