package com.example.studyassistant.network.dto;

import com.google.gson.annotations.SerializedName;

import java.util.List;

/**
 * Các lớp DTO JSON cho Module 6 (Đề thi & Chấm điểm) và Module 7 (Flashcard & Spaced Repetition).
 */
public final class ExamAndFlashcardDtos {

    private ExamAndFlashcardDtos() {
    }

    // ==================== EXAMS ====================

    public static class ExamGenerateRequest {
        @SerializedName("subject_id")
        public final long subjectId;
        @SerializedName("document_ids")
        public final List<Long> documentIds;
        @SerializedName("topic")
        public final String topic;
        @SerializedName("num_questions")
        public final int numQuestions;
        @SerializedName("difficulty")
        public final String difficulty;
        @SerializedName("question_types")
        public final List<String> questionTypes;
        @SerializedName("duration_minutes")
        public final int durationMinutes;
        @SerializedName("title")
        public final String title;

        public ExamGenerateRequest(long subjectId, List<Long> documentIds, String topic,
                                   int numQuestions, String difficulty, List<String> questionTypes,
                                   int durationMinutes, String title) {
            this.subjectId = subjectId;
            this.documentIds = documentIds;
            this.topic = topic;
            this.numQuestions = numQuestions;
            this.difficulty = difficulty;
            this.questionTypes = questionTypes;
            this.durationMinutes = durationMinutes;
            this.title = title;
        }
    }

    public static class ExamSummaryDto {
        @SerializedName("id")
        public long id;
        @SerializedName("user_id")
        public long userId;
        @SerializedName("subject_id")
        public long subjectId;
        @SerializedName("title")
        public String title;
        @SerializedName("total_questions")
        public int totalQuestions;
        @SerializedName("correct_count")
        public int correctCount;
        @SerializedName("score")
        public Double score;
        @SerializedName("duration_minutes")
        public int durationMinutes;
        @SerializedName("status")
        public String status;
        @SerializedName("created_at")
        public String createdAt;
        @SerializedName("submitted_at")
        public String submittedAt;
    }

    public static class ExamQuestionForTakingDto {
        @SerializedName("question_id")
        public long questionId;
        @SerializedName("question_text")
        public String questionText;
        @SerializedName("question_type")
        public String questionType;
        @SerializedName("options")
        public List<String> options;
        @SerializedName("difficulty")
        public String difficulty;
    }

    public static class ExamTakingDetailResponse {
        @SerializedName("exam")
        public ExamSummaryDto exam;
        @SerializedName("questions")
        public List<ExamQuestionForTakingDto> questions;
    }

    public static class AnswerSubmissionItem {
        @SerializedName("question_id")
        public final long questionId;
        @SerializedName("answer")
        public final String answer;

        public AnswerSubmissionItem(long questionId, String answer) {
            this.questionId = questionId;
            this.answer = answer;
        }
    }

    public static class ExamSubmitRequest {
        @SerializedName("answers")
        public final List<AnswerSubmissionItem> answers;
        @SerializedName("time_spent_seconds")
        public final int timeSpentSeconds;

        public ExamSubmitRequest(List<AnswerSubmissionItem> answers, int timeSpentSeconds) {
            this.answers = answers;
            this.timeSpentSeconds = timeSpentSeconds;
        }
    }

    public static class ExamQuestionGradedDto {
        @SerializedName("question_id")
        public long questionId;
        @SerializedName("question_text")
        public String questionText;
        @SerializedName("question_type")
        public String questionType;
        @SerializedName("options")
        public List<String> options;
        @SerializedName("correct_answer")
        public String correctAnswer;
        @SerializedName("user_answer")
        public String userAnswer;
        @SerializedName("is_correct")
        public Boolean isCorrect;
        @SerializedName("score_earned")
        public double scoreEarned;
        @SerializedName("ai_feedback")
        public String aiFeedback;
        @SerializedName("explanation")
        public String explanation;
        @SerializedName("difficulty")
        public String difficulty;
        @SerializedName("topic_tag")
        public String topicTag;
        @SerializedName("source_document")
        public String sourceDocument;
        @SerializedName("source_page")
        public Integer sourcePage;
    }

    public static class ExamResultResponse {
        @SerializedName("exam")
        public ExamSummaryDto exam;
        @SerializedName("questions")
        public List<ExamQuestionGradedDto> questions;
    }

    // ==================== FLASHCARDS ====================

    public static class FlashcardGenerateRequest {
        @SerializedName("subject_id")
        public final long subjectId;
        @SerializedName("document_id")
        public final long documentId;
        @SerializedName("count")
        public final int count;
        @SerializedName("topic")
        public final String topic;

        public FlashcardGenerateRequest(long subjectId, long documentId, int count, String topic) {
            this.subjectId = subjectId;
            this.documentId = documentId;
            this.count = count;
            this.topic = topic;
        }
    }

    public static class FlashcardCreateManualRequest {
        @SerializedName("subject_id")
        public final long subjectId;
        @SerializedName("document_id")
        public final Long documentId;
        @SerializedName("front_content")
        public final String frontContent;
        @SerializedName("back_content")
        public final String backContent;
        @SerializedName("difficulty")
        public final String difficulty;

        public FlashcardCreateManualRequest(long subjectId, Long documentId, String frontContent,
                                            String backContent, String difficulty) {
            this.subjectId = subjectId;
            this.documentId = documentId;
            this.frontContent = frontContent;
            this.backContent = backContent;
            this.difficulty = difficulty;
        }
    }

    public static class FlashcardUpdateRequest {
        @SerializedName("front_content")
        public String frontContent;
        @SerializedName("back_content")
        public String backContent;
        @SerializedName("difficulty")
        public String difficulty;
        @SerializedName("review_result")
        public String reviewResult;
    }

    public static class FlashcardDto {
        @SerializedName("id")
        public long id;
        @SerializedName("user_id")
        public long userId;
        @SerializedName("subject_id")
        public long subjectId;
        @SerializedName("document_id")
        public Long documentId;
        @SerializedName("front_content")
        public String frontContent;
        @SerializedName("back_content")
        public String backContent;
        @SerializedName("difficulty")
        public String difficulty;
        @SerializedName("review_status")
        public String reviewStatus;
        @SerializedName("interval_days")
        public int intervalDays;
        @SerializedName("next_review_date")
        public String nextReviewDate;
        @SerializedName("created_at")
        public String createdAt;
        @SerializedName("updated_at")
        public String updatedAt;
    }
}

