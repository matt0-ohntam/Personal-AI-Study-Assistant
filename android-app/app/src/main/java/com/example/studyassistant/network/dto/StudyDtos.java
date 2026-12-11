package com.example.studyassistant.network.dto;

import com.google.gson.annotations.SerializedName;

/**
 * Các lớp DTO JSON phục vụ đồng bộ Môn học và Tài liệu (Module 2 & Module 3).
 */
public final class StudyDtos {

    private StudyDtos() {
    }

    public static class SubjectUpsertRequest {
        @SerializedName("name")
        public final String name;
        @SerializedName("description")
        public final String description;

        public SubjectUpsertRequest(String name, String description) {
            this.name = name;
            this.description = description;
        }
    }

    public static class SubjectDto {
        @SerializedName("id")
        public long id;
        @SerializedName("user_id")
        public long userId;
        @SerializedName("name")
        public String name;
        @SerializedName("description")
        public String description;
        @SerializedName("document_count")
        public int documentCount;
        @SerializedName("completed_exam_count")
        public int completedExamCount;
        @SerializedName("created_at")
        public String createdAt;
        @SerializedName("updated_at")
        public String updatedAt;
    }

    public static class DocumentDto {
        @SerializedName("id")
        public long id;
        @SerializedName("user_id")
        public long userId;
        @SerializedName("subject_id")
        public long subjectId;
        @SerializedName("subject_name")
        public String subjectName;
        @SerializedName("file_name")
        public String fileName;
        @SerializedName("file_type")
        public String fileType;
        @SerializedName("file_size")
        public long fileSize;
        @SerializedName("total_pages")
        public int totalPages;
        @SerializedName("processing_status")
        public String processingStatus;
        @SerializedName("processing_error")
        public String processingError;
        @SerializedName("uploaded_at")
        public String uploadedAt;
    }

    public static class DocumentStatusDto {
        @SerializedName("id")
        public long id;
        @SerializedName("processing_status")
        public String processingStatus;
        @SerializedName("total_pages")
        public int totalPages;
        @SerializedName("processing_error")
        public String processingError;
    }
}
