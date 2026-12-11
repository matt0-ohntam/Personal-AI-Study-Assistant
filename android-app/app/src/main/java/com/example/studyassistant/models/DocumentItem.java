package com.example.studyassistant.models;

import java.io.Serializable;
import java.util.Locale;

/**
 * Thực thể Tài liệu cá nhân (Module 3) cài đặt Serializable.
 */
public class DocumentItem implements Serializable {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_UPLOADING = "UPLOADING";
    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_FAILED = "FAILED";

    private long id;
    private String remoteId;
    private String userId;
    private long subjectId;
    private String subjectName;
    private String fileName;
    private String fileType;
    private long fileSize;
    private String fileHash;
    private String localUri;
    private String localPath;
    private int totalPages;
    private String processingStatus;
    private String uploadedAt;
    private String errorMessage;

    public DocumentItem() {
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

    public String getSubjectName() {
        return subjectName;
    }

    public void setSubjectName(String subjectName) {
        this.subjectName = subjectName;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getFileType() {
        return fileType;
    }

    public void setFileType(String fileType) {
        this.fileType = fileType;
    }

    public long getFileSize() {
        return fileSize;
    }

    public void setFileSize(long fileSize) {
        this.fileSize = fileSize;
    }

    public String getFileHash() {
        return fileHash;
    }

    public void setFileHash(String fileHash) {
        this.fileHash = fileHash;
    }

    public String getLocalUri() {
        return localUri;
    }

    public void setLocalUri(String localUri) {
        this.localUri = localUri;
    }

    public String getLocalPath() {
        return localPath;
    }

    public void setLocalPath(String localPath) {
        this.localPath = localPath;
    }

    public int getTotalPages() {
        return totalPages;
    }

    public void setTotalPages(int totalPages) {
        this.totalPages = totalPages;
    }

    public String getProcessingStatus() {
        return processingStatus;
    }

    public void setProcessingStatus(String processingStatus) {
        this.processingStatus = processingStatus;
    }

    public String getUploadedAt() {
        return uploadedAt;
    }

    public void setUploadedAt(String uploadedAt) {
        this.uploadedAt = uploadedAt;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public String getFormattedSize() {
        if (fileSize < 1024L) {
            return fileSize + " B";
        }
        double kb = fileSize / 1024.0;
        if (kb < 1024.0) {
            return String.format(Locale.US, "%.1f KB", kb);
        }
        double mb = kb / 1024.0;
        return String.format(Locale.US, "%.2f MB", mb);
    }

    public String getStatusLabelVi() {
        if (STATUS_COMPLETED.equals(processingStatus)) {
            return "Đã xử lý (COMPLETED)";
        }
        if (STATUS_PROCESSING.equals(processingStatus)) {
            return "Đang xử lý RAG (PROCESSING)";
        }
        if (STATUS_UPLOADING.equals(processingStatus)) {
            return "Đang tải lên (UPLOADING)";
        }
        if (STATUS_FAILED.equals(processingStatus)) {
            return "Lỗi xử lý (FAILED)";
        }
        return "Chờ đồng bộ Backend (PENDING)";
    }
}

