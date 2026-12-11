from datetime import datetime
from typing import Dict, List, Literal, Optional
from pydantic import BaseModel, ConfigDict, EmailStr, Field


# ==================== AUTH ====================

class RegisterRequest(BaseModel):
    full_name: str = Field(..., min_length=2, max_length=150)
    email: EmailStr
    password: str = Field(..., min_length=6, max_length=128)


class LoginRequest(BaseModel):
    email: EmailStr
    password: str = Field(..., min_length=6, max_length=128)


class RefreshTokenRequest(BaseModel):
    refresh_token: str = Field(..., min_length=10)


class LogoutRequest(BaseModel):
    refresh_token: Optional[str] = None


class UpdateProfileRequest(BaseModel):
    full_name: str = Field(..., min_length=2, max_length=150)


class ChangePasswordRequest(BaseModel):
    current_password: str = Field(..., min_length=6, max_length=128)
    new_password: str = Field(..., min_length=6, max_length=128)


class UserResponse(BaseModel):
    id: int
    full_name: str
    email: str
    created_at: datetime

    model_config = ConfigDict(from_attributes=True)


class AuthTokenResponse(BaseModel):
    access_token: str
    refresh_token: str
    token_type: str = "bearer"
    user: UserResponse


# ==================== SUBJECTS ====================

class SubjectCreateRequest(BaseModel):
    name: str = Field(..., min_length=1, max_length=200)
    description: Optional[str] = Field(default="", max_length=1000)


class SubjectUpdateRequest(BaseModel):
    name: str = Field(..., min_length=1, max_length=200)
    description: Optional[str] = Field(default="", max_length=1000)


class SubjectResponse(BaseModel):
    id: int
    user_id: int
    name: str
    description: Optional[str] = ""
    document_count: int = 0
    completed_exam_count: int = 0
    created_at: datetime
    updated_at: datetime


# ==================== DOCUMENTS ====================

class DocumentResponse(BaseModel):
    id: int
    user_id: int
    subject_id: int
    subject_name: Optional[str] = None
    file_name: str
    file_type: str
    file_size: int
    total_pages: int
    processing_status: str
    processing_error: Optional[str] = None
    uploaded_at: datetime


class DocumentStatusResponse(BaseModel):
    id: int
    processing_status: str
    total_pages: int
    processing_error: Optional[str] = None


# ==================== CITATIONS & CHAT ====================

class CitationItem(BaseModel):
    document_id: int
    file_name: str
    page_number: int
    chunk_id: int
    excerpt: str


class ChatRequest(BaseModel):
    subject_id: int = Field(..., gt=0)
    document_ids: Optional[List[int]] = None
    conversation_id: Optional[int] = None
    question: str = Field(..., min_length=2, max_length=4000)


class MessageResponse(BaseModel):
    id: int
    conversation_id: int
    sender: str
    content: str
    sources: List[CitationItem] = []
    created_at: datetime


class ConversationResponse(BaseModel):
    id: int
    user_id: int
    subject_id: Optional[int] = None
    document_ids: List[int] = []
    title: str
    created_at: datetime
    updated_at: datetime


class ChatTurnResponse(BaseModel):
    conversation: ConversationResponse
    user_message: MessageResponse
    ai_message: MessageResponse


# ==================== SUMMARIES ====================

class SummaryGenerateRequest(BaseModel):
    document_id: int = Field(..., gt=0)
    summary_mode: Literal[
        "SHORT", "DETAILED", "BULLET", "OUTLINE", "CONCEPTS", "STUDY_NOTES"
    ] = "BULLET"
    chapter_or_topic: Optional[str] = Field(default=None, max_length=200)
    start_page: Optional[int] = Field(default=None, ge=1)
    end_page: Optional[int] = Field(default=None, ge=1)


class SummaryResponse(BaseModel):
    id: int
    user_id: int
    subject_id: int
    document_id: int
    summary_type: str
    scope_info: Optional[str] = None
    title: str
    content: str
    sources: List[CitationItem] = []
    created_at: datetime


# ==================== EXAMS ====================

class ExamGenerateRequest(BaseModel):
    subject_id: int = Field(..., gt=0)
    document_ids: Optional[List[int]] = None
    topic: Optional[str] = Field(default=None, max_length=200)
    num_questions: int = Field(default=5, ge=1, le=30)
    difficulty: Literal["EASY", "MEDIUM", "HARD"] = "MEDIUM"
    question_types: List[
        Literal["SINGLE_CHOICE", "MULTIPLE_CHOICE", "TRUE_FALSE", "ESSAY"]
    ] = Field(default_factory=lambda: ["SINGLE_CHOICE"])
    duration_minutes: int = Field(default=15, ge=1, le=180)
    title: Optional[str] = Field(default=None, max_length=255)


class ExamQuestionForTaking(BaseModel):
    """Câu hỏi trả về TRƯỚC khi nộp bài (tuyệt đối ẩn correct_answer & explanation)."""
    question_id: int
    question_text: str
    question_type: str
    options: List[str] = []
    difficulty: str


class ExamQuestionGraded(BaseModel):
    """Câu hỏi đầy đủ đáp án, nhận xét và nguồn trang SAU khi nộp bài."""
    question_id: int
    question_text: str
    question_type: str
    options: List[str] = []
    correct_answer: str
    user_answer: Optional[str] = None
    is_correct: Optional[bool] = None
    score_earned: float = 0.0
    ai_feedback: Optional[str] = None
    explanation: str
    difficulty: str
    topic_tag: Optional[str] = None
    source_document: Optional[str] = None
    source_page: Optional[int] = None


class ExamSummaryResponse(BaseModel):
    id: int
    user_id: int
    subject_id: int
    title: str
    total_questions: int
    correct_count: int
    score: Optional[float] = None
    duration_minutes: int
    status: str
    created_at: datetime
    submitted_at: Optional[datetime] = None


class ExamTakingDetailResponse(BaseModel):
    exam: ExamSummaryResponse
    questions: List[ExamQuestionForTaking]


class AnswerSubmissionItem(BaseModel):
    question_id: int
    answer: str = ""


class ExamSubmitRequest(BaseModel):
    answers: List[AnswerSubmissionItem]
    time_spent_seconds: int = Field(default=0, ge=0)


class ExamResultResponse(BaseModel):
    exam: ExamSummaryResponse
    questions: List[ExamQuestionGraded]


# ==================== FLASHCARDS ====================

class FlashcardGenerateRequest(BaseModel):
    subject_id: int = Field(..., gt=0)
    document_id: int = Field(..., gt=0)
    count: int = Field(default=8, ge=1, le=30)
    topic: Optional[str] = Field(default=None, max_length=200)


class FlashcardCreateManualRequest(BaseModel):
    subject_id: int = Field(..., gt=0)
    document_id: Optional[int] = None
    front_content: str = Field(..., min_length=1, max_length=2000)
    back_content: str = Field(..., min_length=1, max_length=4000)
    difficulty: Literal["EASY", "MEDIUM", "HARD"] = "MEDIUM"


class FlashcardUpdateRequest(BaseModel):
    front_content: Optional[str] = Field(default=None, min_length=1, max_length=2000)
    back_content: Optional[str] = Field(default=None, min_length=1, max_length=4000)
    difficulty: Optional[Literal["EASY", "MEDIUM", "HARD"]] = None
    review_result: Optional[Literal["REMEMBERED", "NOT_REMEMBERED"]] = None


class FlashcardResponse(BaseModel):
    id: int
    user_id: int
    subject_id: int
    document_id: Optional[int] = None
    front_content: str
    back_content: str
    difficulty: str
    review_status: str
    interval_days: int
    next_review_date: Optional[datetime] = None
    created_at: datetime
    updated_at: datetime

    model_config = ConfigDict(from_attributes=True)


# ==================== PROGRESS ====================

class WeakTopicItem(BaseModel):
    topic: str
    wrong_count: int
    subject_id: int


class ProgressOverviewResponse(BaseModel):
    total_subjects: int
    total_documents: int
    completed_documents: int
    total_questions_asked: int
    completed_exams: int
    average_score: Optional[float] = None
    accuracy_rate: Optional[float] = None
    flashcards_studied: int
    total_flashcards: int
    weak_topics: List[WeakTopicItem] = []


class SubjectProgressResponse(BaseModel):
    subject_id: int
    subject_name: str
    document_count: int
    completed_exams: int
    average_score: Optional[float] = None
    accuracy_rate: Optional[float] = None
    flashcards_total: int
    flashcards_remembered: int
    weak_topics: List[str] = []


class ActivityHistoryItem(BaseModel):
    activity_type: str  # DOCUMENT_UPLOAD | CHAT | EXAM | SUMMARY
    title: str
    detail: str
    created_at: datetime


class ProgressHistoryResponse(BaseModel):
    recent_exams: List[ExamSummaryResponse]
    recent_activities: List[ActivityHistoryItem]
