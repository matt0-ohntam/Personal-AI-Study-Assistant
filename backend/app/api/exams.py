import json
from typing import List, Optional

from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy.orm import Session

from app.api.deps import get_current_user
from app.database.session import get_db
from app.models.entities import Document, Exam, ExamQuestion, Subject, User
from app.schemas.api_schemas import (
    ExamGenerateRequest,
    ExamQuestionForTaking,
    ExamQuestionGraded,
    ExamResultResponse,
    ExamSubmitRequest,
    ExamSummaryResponse,
    ExamTakingDetailResponse,
)
from app.services.quiz_service import (
    generate_exam_from_documents,
    grade_exam_submission,
)

router = APIRouter(prefix="/api/exams", tags=["Exams"])


def _to_exam_summary(exam: Exam) -> ExamSummaryResponse:
    return ExamSummaryResponse(
        id=exam.id,
        user_id=exam.user_id,
        subject_id=exam.subject_id,
        title=exam.title,
        total_questions=exam.total_questions,
        correct_count=exam.correct_count,
        score=exam.score,
        duration_minutes=exam.duration_minutes,
        status=exam.status,
        created_at=exam.created_at,
        submitted_at=exam.submitted_at,
    )


def _parse_options(raw_json: Optional[str]) -> List[str]:
    try:
        return [str(x) for x in json.loads(raw_json or "[]")]
    except Exception:
        return []


@router.post(
    "/generate",
    response_model=ExamTakingDetailResponse,
    status_code=status.HTTP_201_CREATED,
)
def generate_exam_endpoint(
    payload: ExamGenerateRequest,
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
            detail="Môn học không tồn tại hoặc không thuộc quyền sở hữu.",
        )

    if payload.document_ids:
        owned_completed = (
            db.query(Document)
            .filter(
                Document.user_id == current_user.id,
                Document.subject_id == subj.id,
                Document.id.in_(payload.document_ids),
                Document.processing_status == "COMPLETED",
            )
            .count()
        )
        if owned_completed != len(set(payload.document_ids)):
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Tài liệu chọn tạo đề không hợp lệ hoặc chưa hoàn tất xử lý (COMPLETED).",
            )

    try:
        exam = generate_exam_from_documents(
            db=db,
            user_id=current_user.id,
            subject_id=subj.id,
            document_ids=payload.document_ids,
            topic=payload.topic,
            num_questions=payload.num_questions,
            difficulty=payload.difficulty,
            question_types=list(payload.question_types),
            duration_minutes=payload.duration_minutes,
            custom_title=payload.title,
        )
    except ValueError as ve:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=str(ve))

    questions = (
        db.query(ExamQuestion)
        .filter(ExamQuestion.exam_id == exam.id)
        .order_by(ExamQuestion.id.asc())
        .all()
    )
    taking_questions = [
        ExamQuestionForTaking(
            question_id=q.id,
            question_text=q.question_text,
            question_type=q.question_type,
            options=_parse_options(q.options_json),
            difficulty=q.difficulty,
        )
        for q in questions
    ]
    return ExamTakingDetailResponse(
        exam=_to_exam_summary(exam),
        questions=taking_questions,
    )


@router.get("", response_model=List[ExamSummaryResponse])
def list_exams(
    subject_id: Optional[int] = Query(default=None, gt=0),
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    q = db.query(Exam).filter(Exam.user_id == current_user.id)
    if subject_id is not None:
        q = q.filter(Exam.subject_id == subject_id)
    exams = q.order_by(Exam.id.desc()).all()
    return [_to_exam_summary(e) for e in exams]


@router.get("/{exam_id}", response_model=ExamTakingDetailResponse)
def get_exam_for_taking(
    exam_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    """
    Lấy đề thi để làm bài (tuyệt đối không lộ đáp án đúng trước khi nộp bài).
    """
    exam = (
        db.query(Exam)
        .filter(Exam.id == exam_id, Exam.user_id == current_user.id)
        .first()
    )
    if not exam:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy đề thi.",
        )

    questions = (
        db.query(ExamQuestion)
        .filter(ExamQuestion.exam_id == exam.id)
        .order_by(ExamQuestion.id.asc())
        .all()
    )
    return ExamTakingDetailResponse(
        exam=_to_exam_summary(exam),
        questions=[
            ExamQuestionForTaking(
                question_id=q.id,
                question_text=q.question_text,
                question_type=q.question_type,
                options=_parse_options(q.options_json),
                difficulty=q.difficulty,
            )
            for q in questions
        ],
    )


@router.post("/{exam_id}/submit", response_model=ExamResultResponse)
def submit_exam_answers(
    exam_id: int,
    payload: ExamSubmitRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    exam = (
        db.query(Exam)
        .filter(Exam.id == exam_id, Exam.user_id == current_user.id)
        .first()
    )
    if not exam:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy đề thi.",
        )
    if exam.submitted_at is not None:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Đề thi này đã được nộp trước đó.",
        )

    answers_map = {item.question_id: item.answer for item in payload.answers}
    graded_exam = grade_exam_submission(
        db=db,
        exam=exam,
        answers_map=answers_map,
        time_spent_seconds=payload.time_spent_seconds,
    )
    return _build_exam_result_response(db, graded_exam)


@router.get("/{exam_id}/result", response_model=ExamResultResponse)
def get_exam_result(
    exam_id: int,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    exam = (
        db.query(Exam)
        .filter(Exam.id == exam_id, Exam.user_id == current_user.id)
        .first()
    )
    if not exam:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Không tìm thấy đề thi.",
        )
    if exam.submitted_at is None:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Bạn cần nộp bài thi trước khi xem đáp án và giải thích.",
        )
    return _build_exam_result_response(db, exam)


def _build_exam_result_response(db: Session, exam: Exam) -> ExamResultResponse:
    questions = (
        db.query(ExamQuestion)
        .filter(ExamQuestion.exam_id == exam.id)
        .order_by(ExamQuestion.id.asc())
        .all()
    )
    graded_items = [
        ExamQuestionGraded(
            question_id=q.id,
            question_text=q.question_text,
            question_type=q.question_type,
            options=_parse_options(q.options_json),
            correct_answer=q.correct_answer,
            user_answer=q.user_answer,
            is_correct=q.is_correct,
            score_earned=float(q.score_earned or 0.0),
            ai_feedback=q.ai_feedback,
            explanation=q.explanation,
            difficulty=q.difficulty,
            topic_tag=q.topic_tag,
            source_document=q.source_document,
            source_page=q.source_page,
        )
        for q in questions
    ]
    return ExamResultResponse(
        exam=_to_exam_summary(exam),
        questions=graded_items,
    )
