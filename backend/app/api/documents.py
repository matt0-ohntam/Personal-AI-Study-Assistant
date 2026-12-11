import hashlib
from pathlib import Path
from typing import List, Optional
import uuid

from fastapi import (
    APIRouter,
    BackgroundTasks,
    Depends,
    File,
    Form,
    HTTPException,
    Query,
    UploadFile,
    status,
)
from sqlalchemy.orm import Session

from app.api.deps import get_current_user
from app.core.config import settings
from app.database.session import get_db
from app.models.entities import Document, Subject, User
from app.schemas.api_schemas import DocumentResponse, DocumentStatusResponse
from app.services.document_service import SUPPORTED_TYPES
from app.services.rag_service import process_document_ingestion
from app.services.retrieval_service import vector_store

router = APIRouter(prefix="/api/documents", tags=["Documents"])


def _to_doc_response(doc: Document, subject_name: Optional[str] = None) -> DocumentResponse:
    resolved_subj_name = subject_name or (doc.subject.name if doc.subject else None)
    return DocumentResponse(
        id=doc.id,
        user_id=doc.user_id,
        subject_id=doc.subject_id,
        subject_name=resolved_subj_name,
        file_name=doc.file_name,
        file_type=doc.file_type,
        file_size=doc.file_size,
        total_pages=doc.total_pages,
        processing_status=doc.processing_status,
        processing_error=doc.processing_error,
        uploaded_at=doc.uploaded_at,
    )


@router.post("/upload", response_model=DocumentResponse, status_code=status.HTTP_201_CREATED)
async def upload_document(
    background_tasks: BackgroundTasks,
    subject_id: int = Form(..., gt=0),
    process_sync: bool = Form(default=False),
    file: UploadFile = File(...),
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
            detail="Môn học được chọn không tồn tại hoặc không thuộc quyền sở hữu.",
        )

    original_name = (file.filename or "").strip()
    if not original_name or "." not in original_name:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Tên tệp không hợp lệ hoặc thiếu phần mở rộng.",
        )

    ext = original_name.rsplit(".", 1)[-1].upper()
    if ext not in SUPPORTED_TYPES:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Định dạng tệp không hỗ trợ. Chỉ chấp nhận: PDF, DOCX, PPTX, TXT.",
        )

    # Đọc theo chunk, kiểm tra rỗng, giới hạn dung lượng và tính SHA-256
    user_upload_dir = settings.uploads_path / str(current_user.id)
    user_upload_dir.mkdir(parents=True, exist_ok=True)
    safe_disk_name = f"{uuid.uuid4().hex}.{ext.lower()}"
    target_path = user_upload_dir / safe_disk_name

    hasher = hashlib.sha256()
    total_bytes = 0

    try:
        with target_path.open("wb") as out_f:
            while True:
                chunk = await file.read(65536)
                if not chunk:
                    break
                total_bytes += len(chunk)
                if total_bytes > settings.max_upload_bytes:
                    out_f.close()
                    target_path.unlink(missing_ok=True)
                    raise HTTPException(
                        status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
                        detail=f"Tệp vượt quá giới hạn tối đa {settings.MAX_UPLOAD_SIZE_MB} MB.",
                    )
                out_f.write(chunk)
                hasher.update(chunk)
    except HTTPException:
        raise
    except Exception as exc:
        target_path.unlink(missing_ok=True)
        raise HTTPException(
            status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
            detail=f"Lỗi lưu tệp tải lên: {exc}",
        )

    if total_bytes == 0:
        target_path.unlink(missing_ok=True)
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Tệp tải lên đang trống (0 byte).",
        )

    file_hash = hasher.hexdigest()
    duplicate = (
        db.query(Document)
        .filter(
            Document.user_id == current_user.id,
            Document.subject_id == subject_id,
            Document.file_hash == file_hash,
        )
        .first()
    )
    if duplicate:
        target_path.unlink(missing_ok=True)
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail=f"Tài liệu trùng lặp nội dung với '{duplicate.file_name}' trong môn học này.",
        )

    doc = Document(
        user_id=current_user.id,
        subject_id=subject_id,
        file_name=Path(original_name).name,
        file_type=ext,
        file_size=total_bytes,
        file_hash=file_hash,
        storage_path=str(target_path),
        total_pages=0,
        processing_status="PROCESSING",
    )
    db.add(doc)
    db.commit()
    db.refresh(doc)

    if process_sync:
        process_document_ingestion(doc.id, db=db)
        db.refresh(doc)
    else:
        background_tasks.add_task(process_document_ingestion, doc.id)

    return _to_doc_response(doc, subject_name=subj.name)


@router.get("", response_model=List[DocumentResponse])
def list_documents(
    subject_id: Optional[int] = Query(default=None, gt=0),
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    q = db.query(Document).filter(Document.user_id == current_user.id)
    if subject_id is not None:
        q = q.filter(Document.subject_id == subject_id)
    docs = q.order_by(Document.id.desc()).all()
    return [_to_doc_response(d) for d in docs]


@router.get("/{document_id}", response_model=DocumentResponse)
def get_document_detail(
    document_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    doc = (
        db.query(Document)
        .filter(Document.id == document_id, Document.user_id == current_user.id)
        .first()
    )
    if not doc:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy tài liệu.",
        )
    return _to_doc_response(doc)


@router.get("/{document_id}/status", response_model=DocumentStatusResponse)
def get_document_status(
    document_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    doc = (
        db.query(Document)
        .filter(Document.id == document_id, Document.user_id == current_user.id)
        .first()
    )
    if not doc:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy tài liệu.",
        )
    return DocumentStatusResponse(
        id=doc.id,
        processing_status=doc.processing_status,
        total_pages=doc.total_pages,
        processing_error=doc.processing_error,
    )


@router.delete("/{document_id}")
def delete_document(
    document_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    doc = (
        db.query(Document)
        .filter(Document.id == document_id, Document.user_id == current_user.id)
        .first()
    )
    if not doc:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy tài liệu.",
        )

    disk_path = Path(doc.storage_path) if doc.storage_path else None
    vector_store.delete_by_document(user_id=current_user.id, document_id=doc.id)

    db.delete(doc)
    db.commit()

    if disk_path and disk_path.exists():
        try:
            disk_path.unlink()
        except OSError:
            pass

    return {"message": "Đã xóa tài liệu và toàn bộ dữ liệu vector liên quan."}
