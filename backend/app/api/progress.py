from typing import List

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import func
from sqlalchemy.orm import Session

from app.api.deps import get_current_user
from app.api.exams import _to_exam_summary
from app.database.session import get_db
from app.models.entities import (
    Conversation,
    Document,
    Exam,
    ExamQuestion,
    Flashcard,
    Message,
    Subject,
    Summary,
    User,
)
from app.schemas.api_schemas import (
    ActivityHistoryItem,
    ProgressHistoryResponse,
    ProgressOverviewResponse,
    SubjectProgressResponse,
    WeakTopicItem,
)

router = APIRouter(prefix="/api/progress", tags=["Progress & Analytics"])


@router.get("/overview", response_model=ProgressOverviewResponse)
def get_progress_overview(
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    uid = current_user.id
    total_subjects = (
        db.query(func.count(Subject.id)).filter(Subject.user_id == uid).scalar() or 0
    )
    total_documents = (
        db.query(func.count(Document.id)).filter(Document.user_id == uid).scalar() or 0
    )
    completed_documents = (
        db.query(func.count(Document.id))
        .filter(Document.user_id == uid, Document.processing_status == "COMPLETED")
        .scalar()
        or 0
    )
    total_questions_asked = (
        db.query(func.count(Message.id))
        .join(Conversation, Message.conversation_id == Conversation.id)
        .filter(Conversation.user_id == uid, Message.sender == "USER")
        .scalar()
        or 0
    )

    submitted_exams = (
        db.query(Exam)
        .filter(Exam.user_id == uid, Exam.submitted_at.isnot(None))
        .all()
    )
    completed_exams = len(submitted_exams)

    average_score = None
    accuracy_rate = None
    if completed_exams > 0:
        scores = [e.score for e in submitted_exams if e.score is not None]
        if scores:
            average_score = round(sum(scores) / len(scores), 2)
        tot_q = sum(e.total_questions for e in submitted_exams)
        tot_c = sum(e.correct_count for e in submitted_exams)
        if tot_q > 0:
            accuracy_rate = round((tot_c * 100.0) / tot_q, 2)

    total_flashcards = (
        db.query(func.count(Flashcard.id)).filter(Flashcard.user_id == uid).scalar() or 0
    )
    flashcards_studied = (
        db.query(func.count(Flashcard.id))
        .filter(Flashcard.user_id == uid, Flashcard.review_status != "NEW")
        .scalar()
        or 0
    )

    # Thống kê chủ đề thường trả lời sai từ lịch sử bài thi thực tế
    wrong_rows = (
        db.query(
            ExamQuestion.topic_tag,
            Exam.subject_id,
            func.count(ExamQuestion.id).label("wrong_cnt"),
        )
        .join(Exam, ExamQuestion.exam_id == Exam.id)
        .filter(
            Exam.user_id == uid,
            Exam.submitted_at.isnot(None),
            ExamQuestion.is_correct.is_(False),
            ExamQuestion.topic_tag.isnot(None),
        )
        .group_by(ExamQuestion.topic_tag, Exam.subject_id)
        .order_by(func.count(ExamQuestion.id).desc())
        .limit(6)
        .all()
    )
    weak_topics = [
        WeakTopicItem(
            topic=row[0],
            subject_id=int(row[1]),
            wrong_count=int(row[2]),
        )
        for row in wrong_rows
        if row[0]
    ]

    return ProgressOverviewResponse(
        total_subjects=int(total_subjects),
        total_documents=int(total_documents),
        completed_documents=int(completed_documents),
        total_questions_asked=int(total_questions_asked),
        completed_exams=completed_exams,
        average_score=average_score,
        accuracy_rate=accuracy_rate,
        flashcards_studied=int(flashcards_studied),
        total_flashcards=int(total_flashcards),
        weak_topics=weak_topics,
    )


@router.get("/subjects/{subject_id}", response_model=SubjectProgressResponse)
def get_subject_progress(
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

    doc_count = (
        db.query(func.count(Document.id))
        .filter(Document.subject_id == subj.id, Document.user_id == current_user.id)
        .scalar()
        or 0
    )
    submitted_exams = (
        db.query(Exam)
        .filter(
            Exam.subject_id == subj.id,
            Exam.user_id == current_user.id,
            Exam.submitted_at.isnot(None),
        )
        .all()
    )
    avg_score = None
    acc_rate = None
    if submitted_exams:
        scores = [e.score for e in submitted_exams if e.score is not None]
        if scores:
            avg_score = round(sum(scores) / len(scores), 2)
        tot_q = sum(e.total_questions for e in submitted_exams)
        tot_c = sum(e.correct_count for e in submitted_exams)
        if tot_q > 0:
            acc_rate = round((tot_c * 100.0) / tot_q, 2)

    fc_total = (
        db.query(func.count(Flashcard.id))
        .filter(Flashcard.subject_id == subj.id, Flashcard.user_id == current_user.id)
        .scalar()
        or 0
    )
    fc_remembered = (
        db.query(func.count(Flashcard.id))
        .filter(
            Flashcard.subject_id == subj.id,
            Flashcard.user_id == current_user.id,
            Flashcard.review_status == "REMEMBERED",
        )
        .scalar()
        or 0
    )

    weak_rows = (
        db.query(ExamQuestion.topic_tag, func.count(ExamQuestion.id))
        .join(Exam, ExamQuestion.exam_id == Exam.id)
        .filter(
            Exam.subject_id == subj.id,
            Exam.user_id == current_user.id,
            Exam.submitted_at.isnot(None),
            ExamQuestion.is_correct.is_(False),
            ExamQuestion.topic_tag.isnot(None),
        )
        .group_by(ExamQuestion.topic_tag)
        .order_by(func.count(ExamQuestion.id).desc())
        .limit(5)
        .all()
    )

    return SubjectProgressResponse(
        subject_id=subj.id,
        subject_name=subj.name,
        document_count=int(doc_count),
        completed_exams=len(submitted_exams),
        average_score=avg_score,
        accuracy_rate=acc_rate,
        flashcards_total=int(fc_total),
        flashcards_remembered=int(fc_remembered),
        weak_topics=[r[0] for r in weak_rows if r[0]],
    )


@router.get("/history", response_model=ProgressHistoryResponse)
def get_learning_history(
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    uid = current_user.id
    recent_exams_orm = (
        db.query(Exam)
        .filter(Exam.user_id == uid)
        .order_by(Exam.id.desc())
        .limit(15)
        .all()
    )

    activities: List[ActivityHistoryItem] = []

    for d in (
        db.query(Document)
        .filter(Document.user_id == uid)
        .order_by(Document.id.desc())
        .limit(8)
        .all()
    ):
        activities.append(
            ActivityHistoryItem(
                activity_type="DOCUMENT_UPLOAD",
                title=f"Tải tài liệu: {d.file_name}",
                detail=f"Trạng thái: {d.processing_status}",
                created_at=d.uploaded_at,
            )
        )

    for s in (
        db.query(Summary)
        .filter(Summary.user_id == uid)
        .order_by(Summary.id.desc())
        .limit(8)
        .all()
    ):
        activities.append(
            ActivityHistoryItem(
                activity_type="SUMMARY",
                title=s.title,
                detail=f"Chế độ: {s.summary_type}",
                created_at=s.created_at,
            )
        )

    for e in recent_exams_orm[:8]:
        score_txt = f"{e.score}/10" if e.score is not None else "Chưa nộp"
        activities.append(
            ActivityHistoryItem(
                activity_type="EXAM",
                title=e.title,
                detail=f"Kết quả: {score_txt} ({e.correct_count}/{e.total_questions} câu đúng)",
                created_at=e.submitted_at or e.created_at,
            )
        )

    for c in (
        db.query(Conversation)
        .filter(Conversation.user_id == uid)
        .order_by(Conversation.updated_at.desc())
        .limit(8)
        .all()
    ):
        activities.append(
            ActivityHistoryItem(
                activity_type="CHAT",
                title=f"Hỏi đáp AI: {c.title}",
                detail="Phiên hội thoại RAG",
                created_at=c.updated_at,
            )
        )

    activities.sort(key=lambda item: item.created_at, reverse=True)

    return ProgressHistoryResponse(
        recent_exams=[_to_exam_summary(e) for e in recent_exams_orm],
        recent_activities=activities[:20],
    )
