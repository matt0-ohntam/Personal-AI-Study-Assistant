package com.example.studyassistant.models;

import java.io.Serializable;

/**
 * Thực thể Môn học (Module 2) cài đặt Serializable để truyền qua Intent/Bundle (Chương 2).
 */
public class Subject implements Serializable {

    private long id;
    private String remoteId;
    private String userId;
    private String name;
    private String description;
    private String createdAt;
    private String updatedAt;

    // Thuộc tính tổng hợp từ truy vấn thực tế
    private int documentCount;
    private int completedExamCount;

    public Subject() {
    }

    public Subject(String userId, String name, String description, String createdAt, String updatedAt) {
        this.userId = userId;
        this.name = name;
        this.description = description;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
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

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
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

    public int getDocumentCount() {
        return documentCount;
    }

    public void setDocumentCount(int documentCount) {
        this.documentCount = documentCount;
    }

    public int getCompletedExamCount() {
        return completedExamCount;
    }

    public void setCompletedExamCount(int completedExamCount) {
        this.completedExamCount = completedExamCount;
    }

    @Override
    public String toString() {
        return name != null ? name : "";
    }
}

