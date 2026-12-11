package com.example.studyassistant.models;

import java.io.Serializable;

/**
 * Thực thể Tin nhắn trong hội thoại RAG (Bảng messages).
 */
public class ChatMessage implements Serializable {

    public static final String SENDER_USER = "USER";
    public static final String SENDER_AI = "AI";

    private long id;
    private String remoteId;
    private long conversationId;
    private String sender;
    private String content;
    private String sourcesJson;
    private String createdAt;

    public ChatMessage() {
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getRemoteId() {
        return remoteId;
    }

    public void setRemoteId(String remoteId) {
        this.remoteId = remoteId;
    }

    public long getConversationId() {
        return conversationId;
    }

    public void setConversationId(long conversationId) {
        this.conversationId = conversationId;
    }

    public String getSender() {
        return sender;
    }

    public void setSender(String sender) {
        this.sender = sender;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getSourcesJson() {
        return sourcesJson;
    }

    public void setSourcesJson(String sourcesJson) {
        this.sourcesJson = sourcesJson;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }
}

