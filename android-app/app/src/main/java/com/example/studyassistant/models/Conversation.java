package com.example.studyassistant.models;

import java.io.Serializable;

/**
 * Thực thể Cuộc hội thoại AI RAG (Bảng conversations).
 */
public class Conversation implements Serializable {

    private long id;
    private String remoteId;
    private String userId;
    private long subjectId;
    private String documentIdsJson;
    private String title;
    private String createdAt;
    private String updatedAt;

    public Conversation() {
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

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public long getSubjectId() {
        return subjectId;
    }

    public void setSubjectId(long subjectId) {
        this.subjectId = subjectId;
    }

    public String getDocumentIdsJson() {
        return documentIdsJson;
    }

    public void setDocumentIdsJson(String documentIdsJson) {
        this.documentIdsJson = documentIdsJson;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    public String getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }
}

