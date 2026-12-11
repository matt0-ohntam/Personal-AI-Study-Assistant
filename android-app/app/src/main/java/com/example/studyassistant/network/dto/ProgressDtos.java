package com.example.studyassistant.network.dto;

import com.google.gson.annotations.SerializedName;

import java.util.List;

/**
 * Các lớp DTO JSON phục vụ Module 8 (Thống kê Dashboard, Tiến độ theo môn, Chủ đề yếu & Lịch sử học tập).
 */
public final class ProgressDtos {

    private ProgressDtos() {
    }

    public static class WeakTopicDto {
        @SerializedName("topic")
        public String topic;
        @SerializedName("wrong_count")
        public int wrongCount;
        @SerializedName("subject_id")
        public long subjectId;
    }

    public static class ProgressOverviewDto {
        @SerializedName("total_subjects")
        public int totalSubjects;
        @SerializedName("total_documents")
        public int totalDocuments;
        @SerializedName("completed_documents")
        public int completedDocuments;
        @SerializedName("total_questions_asked")
        public int totalQuestionsAsked;
        @SerializedName("completed_exams")
        public int completedExams;
        @SerializedName("average_score")
        public Double averageScore;
        @SerializedName("accuracy_rate")
        public Double accuracyRate;
        @SerializedName("flashcards_studied")
        public int flashcardsStudied;
        @SerializedName("total_flashcards")
        public int totalFlashcards;
        @SerializedName("weak_topics")
        public List<WeakTopicDto> weakTopics;
    }

    public static class SubjectProgressDto {
        @SerializedName("subject_id")
        public long subjectId;
        @SerializedName("subject_name")
        public String subjectName;
        @SerializedName("document_count")
        public int documentCount;
        @SerializedName("completed_exams")
        public int completedExams;
        @SerializedName("average_score")
        public Double averageScore;
        @SerializedName("accuracy_rate")
        public Double accuracyRate;
        @SerializedName("flashcards_total")
        public int flashcardsTotal;
        @SerializedName("flashcards_remembered")
        public int flashcardsRemembered;
        @SerializedName("weak_topics")
        public List<String> weakTopics;
    }

    public static class ActivityHistoryDto {
        @SerializedName("activity_type")
        public String activityType;
        @SerializedName("title")
        public String title;
        @SerializedName("detail")
        public String detail;
        @SerializedName("created_at")
        public String createdAt;
    }

    public static class ProgressHistoryDto {
        @SerializedName("recent_exams")
        public List<ExamAndFlashcardDtos.ExamSummaryDto> recentExams;
        @SerializedName("recent_activities")
        public List<ActivityHistoryDto> recentActivities;
    }
}
