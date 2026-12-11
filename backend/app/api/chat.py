import json
from typing import List

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.orm import Session

from app.api.deps import get_current_user
from app.database.session import get_db
from app.models.entities import Conversation, Document, Message, Subject, User
from app.schemas.api_schemas import (
    ChatRequest,
    ChatTurnResponse,
    CitationItem,
    ConversationResponse,
    MessageResponse,
)
from app.services.rag_service import answer_question_with_rag

router = APIRouter(prefix="/api", tags=["Chat & RAG"])


def _to_conv_response(conv: Conversation) -> ConversationResponse:
    try:
        doc_ids = [int(x) for x in json.loads(conv.document_ids_json or "[]")]
    except Exception:
        doc_ids = []
    return ConversationResponse(
        id=conv.id,
        user_id=conv.user_id,
        subject_id=conv.subject_id,
        document_ids=doc_ids,
        title=conv.title,
        created_at=conv.created_at,
        updated_at=conv.updated_at,
    )


def _to_msg_response(msg: Message) -> MessageResponse:
    try:
        raw_sources = json.loads(msg.sources_json or "[]")
        sources = [CitationItem(**item) for item in raw_sources]
    except Exception:
        sources = []
    return MessageResponse(
        id=msg.id,
        conversation_id=msg.conversation_id,
        sender=msg.sender,
        content=msg.content,
        sources=sources,
        created_at=msg.created_at,
    )


@router.post("/chat", response_model=ChatTurnResponse)
def chat_with_documents(
    payload: ChatRequest,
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
            detail="Môn học không tồn tại hoặc không thuộc quyền truy cập.",
        )

    # Kiểm tra quyền sở hữu và trạng thái COMPLETED của tài liệu
    doc_filter = db.query(Document).filter(
        Document.user_id == current_user.id,
        Document.subject_id == subj.id,
        Document.processing_status == "COMPLETED",
    )
    if payload.document_ids:
        owned_docs = doc_filter.filter(Document.id.in_(payload.document_ids)).all()
        if len(owned_docs) != len(set(payload.document_ids)):
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Một hoặc nhiều tài liệu được chọn không hợp lệ hoặc chưa hoàn tất xử lý (COMPLETED).",
            )
    else:
        if doc_filter.count() == 0:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Môn học chưa có tài liệu nào hoàn tất xử lý (COMPLETED) để hỏi đáp RAG.",
            )

    if payload.conversation_id:
        conv = (
            db.query(Conversation)
            .filter(
                Conversation.id == payload.conversation_id,
                Conversation.user_id == current_user.id,
            )
            .first()
        )
        if not conv:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Cuộc hội thoại không tồn tại.",
            )
    else:
        short_title = payload.question.strip()[:80]
        conv = Conversation(
            user_id=current_user.id,
            subject_id=subj.id,
            document_ids_json=json.dumps(payload.document_ids or []),
            title=short_title,
        )
        db.add(conv)
        db.flush()

    prev_msgs = (
        db.query(Message)
        .filter(Message.conversation_id == conv.id)
        .order_by(Message.id.asc())
        .all()
    )
    recent_history = [(m.sender, m.content) for m in prev_msgs[-6:]]

    answer_text, citations = answer_question_with_rag(
        db=db,
        user_id=current_user.id,
        subject_id=subj.id,
        question=payload.question.strip(),
        document_ids=payload.document_ids,
        recent_history=recent_history,
    )

    user_msg = Message(
        conversation_id=conv.id,
        sender="USER",
        content=payload.question.strip(),
        sources_json="[]",
    )
    ai_msg = Message(
        conversation_id=conv.id,
        sender="AI",
        content=answer_text,
        sources_json=json.dumps(
            [c.model_dump() for c in citations], ensure_ascii=False
        ),
    )
    db.add(user_msg)
    db.add(ai_msg)
    if payload.document_ids is not None:
        conv.document_ids_json = json.dumps(payload.document_ids)
    db.commit()
    db.refresh(conv)
    db.refresh(user_msg)
    db.refresh(ai_msg)

    return ChatTurnResponse(
        conversation=_to_conv_response(conv),
        user_message=_to_msg_response(user_msg),
        ai_message=_to_msg_response(ai_msg),
    )


@router.get("/conversations", response_model=List[ConversationResponse])
def list_conversations(
    subject_id: int = None,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    q = db.query(Conversation).filter(Conversation.user_id == current_user.id)
    if subject_id is not None:
        q = q.filter(Conversation.subject_id == subject_id)
    convs = q.order_by(Conversation.updated_at.desc(), Conversation.id.desc()).all()
    return [_to_conv_response(c) for c in convs]


@router.get("/conversations/{conversation_id}", response_model=ConversationResponse)
def get_conversation(
    conversation_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    conv = (
        db.query(Conversation)
        .filter(
            Conversation.id == conversation_id,
            Conversation.user_id == current_user.id,
        )
        .first()
    )
    if not conv:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy cuộc hội thoại.",
        )
    return _to_conv_response(conv)


@router.get("/conversations/{conversation_id}/messages", response_model=List[MessageResponse])
def get_conversation_messages(
    conversation_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    conv = (
        db.query(Conversation)
        .filter(
            Conversation.id == conversation_id,
            Conversation.user_id == current_user.id,
        )
        .first()
    )
    if not conv:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy cuộc hội thoại.",
        )
    msgs = (
        db.query(Message)
        .filter(Message.conversation_id == conv.id)
        .order_by(Message.id.asc())
        .all()
    )
    return [_to_msg_response(m) for m in msgs]


@router.delete("/conversations/{conversation_id}")
def delete_conversation(
    conversation_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    conv = (
        db.query(Conversation)
        .filter(
            Conversation.id == conversation_id,
            Conversation.user_id == current_user.id,
        )
        .first()
    )
    if not conv:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy cuộc hội thoại.",
        )
    db.delete(conv)
    db.commit()
    return {"message": "Đã xóa cuộc hội thoại."}
