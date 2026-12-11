from datetime import datetime, timezone
import json
import logging
from typing import Dict, List, Optional, Tuple

from google.genai import types
from sqlalchemy.orm import Session

from app.core.config import settings
from app.models.entities import Document, DocumentChunk, Exam, ExamQuestion
from app.services.embedding_service import generate_content_with_retry
from app.services.rag_service import _parse_json_safely
from app.services.retrieval_service import hybrid_retrieve_chunks

logger = logging.getLogger(__name__)


def _normalize_choice_token(val: str) -> str:
    if not val:
        return ""
    cleaned = val.strip()
    # Nếu dạng "A. Nội dung..." lấy ký tự đáp án hoặc so sánh chuẩn hóa
    if len(cleaned) >= 2 and cleaned[1] in (".", ")", ":") and cleaned[0].isalpha():
        return cleaned[0].upper()
    return cleaned.upper()


def generate_exam_from_documents(
    db: Session,
    user_id: int,
    subject_id: int,
    document_ids: Optional[List[int]],
    topic: Optional[str],
    num_questions: int,
    difficulty: str,
    question_types: List[str],
    duration_minutes: int,
    custom_title: Optional[str] = None,
) -> Exam:
    """
    Sinh đề thi từ tài liệu cá nhân và kiểm tra chặt chẽ cấu trúc từng câu hỏi trước khi lưu.
    """
    if topic and topic.strip():
        candidates = hybrid_retrieve_chunks(
            db=db,
            user_id=user_id,
            subject_id=subject_id,
            query=topic.strip(),
            document_ids=document_ids,
            top_k=min(max(num_questions * 2, 8), 18),
        )
        chunk_records = [
            (c.chunk_id, c.file_name, c.page_number, c.content) for c in candidates
        ]
    else:
        q = (
            db.query(DocumentChunk, Document.file_name)
            .join(Document, DocumentChunk.document_id == Document.id)
            .filter(
                DocumentChunk.user_id == user_id,
                DocumentChunk.subject_id == subject_id,
                Document.processing_status == "COMPLETED",
            )
        )
        if document_ids:
            q = q.filter(DocumentChunk.document_id.in_(document_ids))
        rows = q.order_by(DocumentChunk.chunk_index.asc()).all()
        if len(rows) > 16:
            step = max(len(rows) // 16, 1)
            rows = rows[::step][:16]
        chunk_records = [
            (r[0].id, r[1], r[0].page_number, r[0].content) for r in rows
        ]

    if not chunk_records:
        raise ValueError(
            "Không tìm thấy tài liệu đã xử lý (COMPLETED) trong môn học để tạo đề thi."
        )

    chunk_lookup = {cid: (fname, page) for cid, fname, page, _ in chunk_records}
    context_text = "\n\n---\n\n".join(
        f"[CHUNK_ID={cid} | FILE={fname} | PAGE={page}]\n{content}"
        for cid, fname, page, content in chunk_records
    )

    allowed_types_str = ", ".join(question_types)
    system_prompt = (
        "Bạn là giảng viên ra đề thi đại học dựa trên tài liệu học tập. Quy tắc BẮT BUỘC:\n"
        "1. Mọi câu hỏi và đáp án phải có căn cứ trực tiếp từ <SOURCE_CHUNKS>, không tự bịa kiến thức ngoài.\n"
        "2. Với SINGLE_CHOICE: 'options' phải có đúng 4 lựa chọn dạng [\"A. ...\", \"B. ...\", \"C. ...\", \"D. ...\"], "
        "chỉ có DUY NHẤT 1 đáp án đúng và 'correct_answer' ghi chữ cái \"A\", \"B\", \"C\" hoặc \"D\".\n"
        "3. Với MULTIPLE_CHOICE: 'options' có 4 lựa chọn A, B, C, D; 'correct_answer' ghi các chữ cái đúng phân tách dấu phẩy theo thứ tự ABC, ví dụ \"A,C\".\n"
        "4. Với TRUE_FALSE: 'options' là [\"Đúng\", \"Sai\"], 'correct_answer' là \"Đúng\" hoặc \"Sai\".\n"
        "5. Với ESSAY: 'options' là [], 'correct_answer' là đáp án chuẩn / dàn ý chấm điểm chi tiết từ tài liệu.\n"
        "6. Không được thiếu 'explanation' hoặc 'correct_answer'. Gắn đúng 'chunk_id' nguồn từ <SOURCE_CHUNKS>.\n"
        "7. Trả về JSON theo cấu trúc:\n"
        "{\n"
        "  \"exam_title\": \"Tiêu đề đề thi\",\n"
        "  \"questions\": [\n"
        "    {\n"
        "      \"question_text\": \"...\",\n"
        "      \"question_type\": \"SINGLE_CHOICE|MULTIPLE_CHOICE|TRUE_FALSE|ESSAY\",\n"
        "      \"options\": [\"...\"],\n"
        "      \"correct_answer\": \"...\",\n"
        "      \"explanation\": \"Giải thích chi tiết vì sao đáp án đúng dựa theo tài liệu\",\n"
        "      \"difficulty\": \"EASY|MEDIUM|HARD\",\n"
        "      \"topic_tag\": \"Chủ đề ngắn gọn của câu hỏi\",\n"
        "      \"chunk_id\": 1\n"
        "    }\n"
        "  ]\n"
        "}"
    )

    user_prompt = (
        f"Hãy tạo đúng {num_questions} câu hỏi độ khó {difficulty}.\n"
        f"Các loại câu hỏi được phép sử dụng: {allowed_types_str}.\n"
        + (f"Trọng tâm chủ đề: {topic}\n" if topic else "")
        + f"\n<SOURCE_CHUNKS>\n{context_text}\n</SOURCE_CHUNKS>"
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
    raw_questions = parsed.get("questions") or []
    if not raw_questions:
        raise RuntimeError("Mô hình AI không sinh được danh sách câu hỏi hợp lệ từ tài liệu.")

    default_fname, default_page = chunk_records[0][1], chunk_records[0][2]
    validated_questions: List[ExamQuestion] = []

    for rq in raw_questions[:num_questions]:
        q_text = str(rq.get("question_text") or "").strip()
        q_type = str(rq.get("question_type") or "SINGLE_CHOICE").strip().upper()
        if q_type not in {"SINGLE_CHOICE", "MULTIPLE_CHOICE", "TRUE_FALSE", "ESSAY"}:
            q_type = "SINGLE_CHOICE"

        options = [str(o).strip() for o in (rq.get("options") or []) if str(o).strip()]
        correct_ans = str(rq.get("correct_answer") or "").strip()
        explanation = str(rq.get("explanation") or "").strip()
        q_diff = str(rq.get("difficulty") or difficulty).strip().upper()
        topic_tag = str(rq.get("topic_tag") or (topic or "Kiến thức chung")).strip()[:120]

        if not q_text or not correct_ans or not explanation:
            continue
        if q_type in {"SINGLE_CHOICE", "MULTIPLE_CHOICE"} and len(options) < 2:
            continue
        if q_type == "TRUE_FALSE" and not options:
            options = ["Đúng", "Sai"]

        raw_cid = rq.get("chunk_id")
        try:
            cid_int = int(raw_cid)
        except (TypeError, ValueError):
            cid_int = -1
        src_doc, src_page = chunk_lookup.get(cid_int, (default_fname, default_page))

        validated_questions.append(
            ExamQuestion(
                question_text=q_text,
                question_type=q_type,
                options_json=json.dumps(options, ensure_ascii=False),
                correct_answer=correct_ans,
                explanation=explanation,
                difficulty=q_diff if q_diff in {"EASY", "MEDIUM", "HARD"} else difficulty,
                topic_tag=topic_tag,
                source_document=src_doc,
                source_page=src_page,
            )
        )

    if not validated_questions:
        raise RuntimeError("Các câu hỏi sinh ra không đạt chuẩn kiểm định cấu trúc đáp án.")

    title = (
        custom_title.strip()
        if custom_title and custom_title.strip()
        else str(parsed.get("exam_title") or f"Đề kiểm tra ({difficulty})").strip()
    )

    exam = Exam(
        user_id=user_id,
        subject_id=subject_id,
        title=title,
        exam_config_json=json.dumps(
            {
                "document_ids": document_ids or [],
                "topic": topic,
                "difficulty": difficulty,
                "question_types": question_types,
            },
            ensure_ascii=False,
        ),
        total_questions=len(validated_questions),
        duration_minutes=duration_minutes,
        status="CREATED",
    )
    db.add(exam)
    db.flush()

    for q_entity in validated_questions:
        q_entity.exam_id = exam.id
        db.add(q_entity)

    db.commit()
    db.refresh(exam)
    return exam


def _grade_essay_with_ai(
    question_text: str, reference_answer: str, user_answer: str
) -> Tuple[float, bool, str]:
    if not user_answer or not user_answer.strip():
        return (
            0.0,
            False,
            "[Đánh giá tự động bằng AI] Bạn chưa nhập câu trả lời cho câu tự luận này.",
        )

    system_prompt = (
        "Bạn là trợ lý chấm bài tự luận khách quan dựa trên đáp án chuẩn của tài liệu.\n"
        "Hãy chấm điểm câu trả lời của học viên trên thang 0.0 đến 1.0 và đưa ra nhận xét ngắn gọn.\n"
        "Trả về JSON: {\"score_ratio\": 0.0_to_1.0, \"feedback\": \"Nhận xét tiếng Việt\"}"
    )
    user_prompt = (
        f"Câu hỏi: {question_text}\n"
        f"Đáp án chuẩn từ tài liệu: {reference_answer}\n"
        f"Bài làm của người học: {user_answer}"
    )
    try:
        resp = generate_content_with_retry(
            contents=user_prompt,
            config=types.GenerateContentConfig(
                system_instruction=system_prompt,
                temperature=0.1,
                response_mime_type="application/json",
            ),
        )
        data = _parse_json_safely(resp.text or "{}")
        ratio = max(0.0, min(1.0, float(data.get("score_ratio", 0.0))))
        fb = str(data.get("feedback") or "Đã đối chiếu với đáp án tài liệu.").strip()
        return ratio, ratio >= 0.6, f"[Đánh giá tự động bằng AI] {fb}"
    except Exception as exc:
        logger.warning("Essay AI grading fallback triggered: %s", exc)
        return (
            0.0,
            False,
            f"[Đánh giá tự động bằng AI] Không thể chấm tự động do lỗi kết nối mô hình ({exc}). Vui lòng đối chiếu đáp án chuẩn.",
        )


def grade_exam_submission(
    db: Session,
    exam: Exam,
    answers_map: Dict[int, str],
    time_spent_seconds: int = 0,
) -> Exam:
    """
    Chấm điểm bài thi trên thang điểm 10.0, lưu đáp án người dùng và thời gian nộp bài.
    """
    questions = (
        db.query(ExamQuestion)
        .filter(ExamQuestion.exam_id == exam.id)
        .order_by(ExamQuestion.id.asc())
        .all()
    )
    if not questions:
        raise ValueError("Đề thi không có câu hỏi để chấm điểm.")

    points_per_question = 10.0 / len(questions)
    total_earned = 0.0
    correct_count = 0

    for q in questions:
        raw_user_ans = (answers_map.get(q.id) or "").strip()
        q.user_answer = raw_user_ans

        if q.question_type == "ESSAY":
            ratio, is_ok, feedback = _grade_essay_with_ai(
                q.question_text, q.correct_answer, raw_user_ans
            )
            q.is_correct = is_ok
            q.score_earned = round(points_per_question * ratio, 2)
            q.ai_feedback = feedback
            total_earned += points_per_question * ratio
            if is_ok:
                correct_count += 1

        elif q.question_type == "MULTIPLE_CHOICE":
            expected_set = {
                _normalize_choice_token(tok)
                for tok in q.correct_answer.split(",")
                if tok.strip()
            }
            actual_set = {
                _normalize_choice_token(tok)
                for tok in raw_user_ans.split(",")
                if tok.strip()
            }
            is_ok = bool(expected_set) and (expected_set == actual_set)
            q.is_correct = is_ok
            q.score_earned = round(points_per_question if is_ok else 0.0, 2)
            if is_ok:
                total_earned += points_per_question
                correct_count += 1

        elif q.question_type == "TRUE_FALSE":
            norm_exp = q.correct_answer.strip().lower()
            norm_act = raw_user_ans.strip().lower()
            # Chấp nhận tương đương Đúng/True và Sai/False
            true_aliases = {"đúng", "dung", "true", "t"}
            false_aliases = {"sai", "false", "f"}
            if norm_exp in true_aliases:
                is_ok = norm_act in true_aliases
            elif norm_exp in false_aliases:
                is_ok = norm_act in false_aliases
            else:
                is_ok = norm_exp == norm_act
            q.is_correct = is_ok
            q.score_earned = round(points_per_question if is_ok else 0.0, 2)
            if is_ok:
                total_earned += points_per_question
                correct_count += 1

        else:  # SINGLE_CHOICE
            exp_tok = _normalize_choice_token(q.correct_answer)
            act_tok = _normalize_choice_token(raw_user_ans)
            is_ok = bool(act_tok) and (
                exp_tok == act_tok
                or raw_user_ans.strip().lower() == q.correct_answer.strip().lower()
            )
            q.is_correct = is_ok
            q.score_earned = round(points_per_question if is_ok else 0.0, 2)
            if is_ok:
                total_earned += points_per_question
                correct_count += 1

    exam.correct_count = correct_count
    exam.score = round(total_earned, 2)
    exam.time_spent_seconds = max(0, time_spent_seconds)
    exam.status = "SUBMITTED"
    exam.submitted_at = datetime.now(timezone.utc)

    db.commit()
    db.refresh(exam)
    return exam
