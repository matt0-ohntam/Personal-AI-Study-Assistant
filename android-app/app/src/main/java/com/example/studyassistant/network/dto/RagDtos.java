package com.example.studyassistant.network.dto;

import com.google.gson.annotations.SerializedName;

import java.util.List;

/**
 * Các lớp DTO JSON phục vụ Chat AI RAG (Module 4) và Tóm tắt tài liệu (Module 5).
 */
public final class RagDtos {

    private RagDtos() {
    }

    public static class CitationDto {
        @SerializedName("document_id")
        public long documentId;
        @SerializedName("file_name")
        public String fileName;
        @SerializedName("page_number")
        public int pageNumber;
        @SerializedName("chunk_id")
        public long chunkId;
        @SerializedName("excerpt")
        public String excerpt;
    }

    public static class ChatRequest {
        @SerializedName("subject_id")
        public final long subjectId;
        @SerializedName("document_ids")
        public final List<Long> documentIds;
        @SerializedName("conversation_id")
        public final Long conversationId;
        @SerializedName("question")
        public final String question;

        public ChatRequest(long subjectId, List<Long> documentIds,
                           Long conversationId, String question) {
            this.subjectId = subjectId;
            this.documentIds = documentIds;
            this.conversationId = conversationId;
            this.question = question;
        }
    }

    public static class ConversationDto {
        @SerializedName("id")
        public long id;
        @SerializedName("user_id")
        public long userId;
        @SerializedName("subject_id")
        public Long subjectId;
        @SerializedName("document_ids")
        public List<Long> documentIds;
        @SerializedName("title")
        public String title;
        @SerializedName("created_at")
        public String createdAt;
        @SerializedName("updated_at")
        public String updatedAt;
    }

    public static class MessageDto {
        @SerializedName("id")
        public long id;
        @SerializedName("conversation_id")
        public long conversationId;
        @SerializedName("sender")
        public String sender;
        @SerializedName("content")
        public String content;
        @SerializedName("sources")
        public List<CitationDto> sources;
        @SerializedName("created_at")
        public String createdAt;
    }

    public static class ChatTurnResponse {
        @SerializedName("conversation")
        public ConversationDto conversation;
        @SerializedName("user_message")
        public MessageDto userMessage;
        @SerializedName("ai_message")
        public MessageDto aiMessage;
    }

    public static class SummaryGenerateRequest {
        @SerializedName("document_id")
        public final long documentId;
        @SerializedName("summary_mode")
        public final String summaryMode;
        @SerializedName("chapter_or_topic")
        public final String chapterOrTopic;
        @SerializedName("start_page")
        public final Integer startPage;
        @SerializedName("end_page")
        public final Integer endPage;

        public SummaryGenerateRequest(long documentId, String summaryMode,
                                      String chapterOrTopic, Integer startPage, Integer endPage) {
            this.documentId = documentId;
            this.summaryMode = summaryMode;
            this.chapterOrTopic = chapterOrTopic;
            this.startPage = startPage;
            this.endPage = endPage;
        }
    }

    public static class SummaryDto {
        @SerializedName("id")
        public long id;
        @SerializedName("user_id")
        public long userId;
        @SerializedName("subject_id")
        public long subjectId;
        @SerializedName("document_id")
        public long documentId;
        @SerializedName("summary_type")
        public String summaryType;
        @SerializedName("scope_info")
        public String scopeInfo;
        @SerializedName("title")
        public String title;
        @SerializedName("content")
        public String content;
        @SerializedName("sources")
        public List<CitationDto> sources;
        @SerializedName("created_at")
        public String createdAt;
    }
}
