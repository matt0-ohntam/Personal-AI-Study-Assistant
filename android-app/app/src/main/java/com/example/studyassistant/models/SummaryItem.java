package com.example.studyassistant.models;

import java.io.Serializable;

/**
 * Thực thể Bản tóm tắt tài liệu (Bảng summaries - Module 5).
 */
public class SummaryItem implements Serializable {

    private long id;
    private String remoteId;
    private String userId;
    private long subjectId;
    private long documentId;
    private String summaryType;
    private String scopeInfo;
    private String title;
    private String content;
    private String sourcesJson;
    private String createdAt;

    public SummaryItem() {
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

    public long getDocumentId() {
        return documentId;
    }

    public void setDocumentId(long documentId) {
        this.documentId = documentId;
    }

    public String getSummaryType() {
        return summaryType;
    }

    public void setSummaryType(String summaryType) {
        this.summaryType = summaryType;
    }

    public String getScopeInfo() {
        return scopeInfo;
    }

    public void setScopeInfo(String scopeInfo) {
        this.scopeInfo = scopeInfo;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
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
