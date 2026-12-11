package com.example.studyassistant.repositories;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.example.studyassistant.database.DatabaseHelper;
import com.example.studyassistant.models.DocumentItem;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.network.ApiClient;
import com.example.studyassistant.network.ApiErrorParser;
import com.example.studyassistant.network.dto.StudyDtos;
import com.example.studyassistant.utils.AppExecutors;
import com.example.studyassistant.utils.DateTimeUtils;
import com.google.gson.reflect.TypeToken;

import java.io.File;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Repository quản lý CRUD Tài liệu cá nhân, Upload Multipart lên Backend và Đồng bộ trạng thái RAG (Module 3).
 */
public class DocumentRepository {

    private final DatabaseHelper dbHelper;
    private final ApiClient apiClient;
    private final SubjectRepository subjectRepository;
    private final AppExecutors executors;

    public DocumentRepository(Context context) {
        Context appCtx = context.getApplicationContext();
        this.dbHelper = DatabaseHelper.getInstance(appCtx);
        this.apiClient = ApiClient.getInstance(appCtx);
        this.subjectRepository = new SubjectRepository(appCtx);
        this.executors = AppExecutors.getInstance();
    }

    public boolean isDuplicateInSubject(String userId, long subjectId,
                                        String fileHash, String fileName, long fileSize) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        if (fileHash != null && !fileHash.isEmpty()) {
            String sqlHash = "SELECT id FROM " + DatabaseHelper.TABLE_DOCUMENTS
                    + " WHERE user_id = ? AND subject_id = ? AND file_hash = ? LIMIT 1";
            try (Cursor c = db.rawQuery(sqlHash, new String[]{
                    userId, String.valueOf(subjectId), fileHash
            })) {
                if (c.moveToFirst()) {
                    return true;
                }
            }
        }

        String sqlNameSize = "SELECT id FROM " + DatabaseHelper.TABLE_DOCUMENTS
                + " WHERE user_id = ? AND subject_id = ? AND LOWER(file_name) = LOWER(?) AND file_size = ? LIMIT 1";
        try (Cursor c = db.rawQuery(sqlNameSize, new String[]{
                userId, String.valueOf(subjectId), fileName, String.valueOf(fileSize)
        })) {
            return c.moveToFirst();
        }
    }

    public long insertDocument(DocumentItem doc) {
        String now = DateTimeUtils.nowIsoString();
        SQLiteDatabase db = dbHelper.getWritableDatabase();

        long insertedId;
        db.beginTransaction();
        try {
            ContentValues values = new ContentValues();
            values.put("remote_id", doc.getRemoteId());
            values.put("user_id", doc.getUserId());
            values.put("subject_id", doc.getSubjectId());
            values.put("file_name", doc.getFileName());
            values.put("file_type", doc.getFileType());
            values.put("file_size", doc.getFileSize());
            values.put("file_hash", doc.getFileHash());
            values.put("local_uri", doc.getLocalUri());
            values.put("local_path", doc.getLocalPath());
            values.put("total_pages", doc.getTotalPages());
            values.put("processing_status", doc.getProcessingStatus() != null
                    ? doc.getProcessingStatus() : DocumentItem.STATUS_PENDING);
            values.put("uploaded_at", doc.getUploadedAt() != null ? doc.getUploadedAt() : now);
            values.put("error_message", doc.getErrorMessage());

            insertedId = db.insert(DatabaseHelper.TABLE_DOCUMENTS, null, values);

            if (insertedId != -1) {
                ContentValues subjectUpdate = new ContentValues();
                subjectUpdate.put("updated_at", now);
                db.update(DatabaseHelper.TABLE_SUBJECTS, subjectUpdate,
                        "id = ? AND user_id = ?",
                        new String[]{String.valueOf(doc.getSubjectId()), doc.getUserId()});
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return insertedId;
    }

    public int updateProcessingStatus(long documentId, String userId, String remoteId,
                                      String status, int totalPages, String errorMessage) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues values = new ContentValues();
        if (remoteId != null && !remoteId.isEmpty()) {
            values.put("remote_id", remoteId);
        }
        values.put("processing_status", status);
        if (totalPages > 0) {
            values.put("total_pages", totalPages);
        }
        values.put("error_message", errorMessage);

        return db.update(
                DatabaseHelper.TABLE_DOCUMENTS,
                values,
                "id = ? AND user_id = ?",
                new String[]{String.valueOf(documentId), userId}
        );
    }

    /**
     * Tải tệp tài liệu thực tế lên Backend qua Multipart HTTP POST (chạy đồng bộ trên Background Thread,
     * trả về Call qua listener để hỗ trợ người dùng bấm Hủy tải lên giữa chừng).
     */
    public interface CallHolder {
        void onCallCreated(Call activeCall);
    }

    public StudyDtos.DocumentDto uploadFileToBackendBlocking(
            long localDocumentId,
            String userId,
            long remoteSubjectId,
            File fileOnDisk,
            String originalFileName,
            CallHolder callHolder
    ) throws Exception {
        updateProcessingStatus(
                localDocumentId, userId, null, DocumentItem.STATUS_UPLOADING, 0, null);

        RequestBody fileBody = RequestBody.create(
                fileOnDisk, MediaType.parse("application/octet-stream"));

        MultipartBody multipartBody = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("subject_id", String.valueOf(remoteSubjectId))
                .addFormDataPart("file", originalFileName, fileBody)
                .build();

        Request req = new Request.Builder()
                .url(apiClient.buildUrl("/api/documents/upload"))
                .post(multipartBody)
                .build();

        Call call = apiClient.getHttpClient().newCall(req);
        if (callHolder != null) {
            callHolder.onCallCreated(call);
        }

        try (Response resp = call.execute()) {
            ResponseBody body = resp.body();
            String raw = body != null ? body.string() : "";
            if (resp.isSuccessful()) {
                StudyDtos.DocumentDto dto =
                        apiClient.getGson().fromJson(raw, StudyDtos.DocumentDto.class);
                updateProcessingStatus(
                        localDocumentId,
                        userId,
                        String.valueOf(dto.id),
                        dto.processingStatus,
                        dto.totalPages,
                        dto.processingError
                );
                return dto;
            } else {
                String errMsg = ApiErrorParser.parseHttpError(resp.code(), raw);
                updateProcessingStatus(
                        localDocumentId, userId, null, DocumentItem.STATUS_FAILED, 0, errMsg);
                throw new IllegalStateException(errMsg);
            }
        } catch (Exception e) {
            if (call.isCanceled()) {
                updateProcessingStatus(
                        localDocumentId,
                        userId,
                        null,
                        DocumentItem.STATUS_PENDING,
                        0,
                        "Đã hủy tải lên máy chủ."
                );
            } else if (!(e instanceof IllegalStateException)) {
                String netMsg = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                updateProcessingStatus(
                        localDocumentId, userId, null, DocumentItem.STATUS_PENDING, 0, netMsg);
            }
            throw e;
        }
    }

    /**
     * Đồng bộ trạng thái xử lý của 1 tài liệu từ endpoint GET /api/documents/{id}/status.
     */
    public void pollDocumentStatus(DocumentItem doc, String userId,
                                   ApiCallback<DocumentItem> callback) {
        if (doc.getRemoteId() == null || doc.getRemoteId().isEmpty()) {
            callback.onSuccess(doc);
            return;
        }
        executors.executeNetwork(() -> {
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/documents/" + doc.getRemoteId() + "/status"))
                    .get()
                    .build();

            try (Response resp = apiClient.getHttpClient().newCall(req).execute()) {
                ResponseBody body = resp.body();
                String raw = body != null ? body.string() : "";
                if (resp.isSuccessful()) {
                    StudyDtos.DocumentStatusDto statusDto =
                            apiClient.getGson().fromJson(raw, StudyDtos.DocumentStatusDto.class);
                    updateProcessingStatus(
                            doc.getId(),
                            userId,
                            doc.getRemoteId(),
                            statusDto.processingStatus,
                            statusDto.totalPages,
                            statusDto.processingError
                    );
                    DocumentItem refreshed = getDocumentById(doc.getId(), userId);
                    executors.postMain(() -> callback.onSuccess(refreshed));
                } else {
                    int code = resp.code();
                    String err = ApiErrorParser.parseHttpError(code, raw);
                    executors.postMain(() -> callback.onError(code, err));
                }
            } catch (Exception e) {
                String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                executors.postMain(() -> callback.onError(-1, err));
            }
        });
    }

    /**
     * Đồng bộ danh sách tài liệu từ Backend về SQLite cục bộ.
     */
    public void syncDocumentsFromBackend(String userId, Long filterLocalSubjectId,
                                         ApiCallback<List<DocumentItem>> callback) {
        executors.executeNetwork(() -> {
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/documents"))
                    .get()
                    .build();

            try (Response resp = apiClient.getHttpClient().newCall(req).execute()) {
                ResponseBody body = resp.body();
                String raw = body != null ? body.string() : "";
                if (!resp.isSuccessful()) {
                    int code = resp.code();
                    String err = ApiErrorParser.parseHttpError(code, raw);
                    executors.postMain(() -> callback.onError(code, err));
                    return;
                }

                Type listType = new TypeToken<List<StudyDtos.DocumentDto>>() {}.getType();
                List<StudyDtos.DocumentDto> remoteDocs = apiClient.getGson().fromJson(raw, listType);
                if (remoteDocs != null) {
                    reconcileRemoteDocumentsToSqlite(userId, remoteDocs);
                }
                List<DocumentItem> updatedList = getDocumentsForUser(userId, filterLocalSubjectId);
                executors.postMain(() -> callback.onSuccess(updatedList));
            } catch (Exception e) {
                String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                executors.postMain(() -> callback.onError(-1, err));
            }
        });
    }

    private void reconcileRemoteDocumentsToSqlite(String userId,
                                                  List<StudyDtos.DocumentDto> remoteDocs) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        Set<String> activeRemoteDocIds = new HashSet<>();

        db.beginTransaction();
        try {
            for (StudyDtos.DocumentDto dto : remoteDocs) {
                String remoteDocId = String.valueOf(dto.id);
                activeRemoteDocIds.add(remoteDocId);

                Long localSubjectId = subjectRepository.findLocalIdByRemoteId(
                        userId, String.valueOf(dto.subjectId));
                if (localSubjectId == null) {
                    continue;
                }

                Long existingDocLocalId = null;
                try (Cursor c = db.rawQuery(
                        "SELECT id FROM " + DatabaseHelper.TABLE_DOCUMENTS
                                + " WHERE user_id = ? AND remote_id = ? LIMIT 1",
                        new String[]{userId, remoteDocId})) {
                    if (c.moveToFirst()) {
                        existingDocLocalId = c.getLong(0);
                    }
                }

                ContentValues cv = new ContentValues();
                cv.put("remote_id", remoteDocId);
                cv.put("subject_id", localSubjectId);
                cv.put("file_name", dto.fileName);
                cv.put("file_type", dto.fileType);
                cv.put("file_size", dto.fileSize);
                cv.put("total_pages", dto.totalPages);
                cv.put("processing_status", dto.processingStatus);
                cv.put("error_message", dto.processingError);
                if (dto.uploadedAt != null) {
                    cv.put("uploaded_at", dto.uploadedAt);
                }

                if (existingDocLocalId != null) {
                    db.update(DatabaseHelper.TABLE_DOCUMENTS, cv,
                            "id = ? AND user_id = ?",
                            new String[]{String.valueOf(existingDocLocalId), userId});
                } else {
                    cv.put("user_id", userId);
                    db.insert(DatabaseHelper.TABLE_DOCUMENTS, null, cv);
                }
            }

            // Xóa các bản ghi đã có remote_id nhưng không còn trên Backend
            List<Long> removedIds = new ArrayList<>();
            try (Cursor c = db.rawQuery(
                    "SELECT id, remote_id FROM " + DatabaseHelper.TABLE_DOCUMENTS
                            + " WHERE user_id = ? AND remote_id IS NOT NULL",
                    new String[]{userId})) {
                while (c.moveToNext()) {
                    long locId = c.getLong(0);
                    String rId = c.getString(1);
                    if (rId != null && !activeRemoteDocIds.contains(rId)) {
                        removedIds.add(locId);
                    }
                }
            }
            for (Long remId : removedIds) {
                db.delete(DatabaseHelper.TABLE_DOCUMENTS, "id = ?",
                        new String[]{String.valueOf(remId)});
            }

            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public void deleteDocumentSynced(DocumentItem doc, String userId, boolean isRemoteSession,
                                     ApiCallback<Boolean> callback) {
        executors.executeNetwork(() -> {
            if (isRemoteSession
                    && doc.getRemoteId() != null
                    && !doc.getRemoteId().isEmpty()) {
                Request req = new Request.Builder()
                        .url(apiClient.buildUrl("/api/documents/" + doc.getRemoteId()))
                        .delete()
                        .build();
                try (Response resp = apiClient.getHttpClient().newCall(req).execute()) {
                    if (!resp.isSuccessful() && resp.code() != 404) {
                        ResponseBody body = resp.body();
                        String raw = body != null ? body.string() : "";
                        int code = resp.code();
                        String err = ApiErrorParser.parseHttpError(code, raw);
                        executors.postMain(() -> callback.onError(code, err));
                        return;
                    }
                } catch (Exception e) {
                    String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                    executors.postMain(() -> callback.onError(-1, err));
                    return;
                }
            }
            boolean ok = deleteDocumentWithLocalFile(doc.getId(), userId);
            executors.postMain(() -> callback.onSuccess(ok));
        });
    }

    public boolean deleteDocumentWithLocalFile(long documentId, String userId) {
        DocumentItem existing = getDocumentById(documentId, userId);
        if (existing == null) {
            return false;
        }

        SQLiteDatabase db = dbHelper.getWritableDatabase();
        int rows;
        db.beginTransaction();
        try {
            rows = db.delete(
                    DatabaseHelper.TABLE_DOCUMENTS,
                    "id = ? AND user_id = ?",
                    new String[]{String.valueOf(documentId), userId}
            );
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }

        if (rows > 0 && existing.getLocalPath() != null && !existing.getLocalPath().isEmpty()) {
            File localFile = new File(existing.getLocalPath());
            if (localFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                localFile.delete();
            }
        }
        return rows > 0;
    }

    public List<DocumentItem> getDocumentsForUser(String userId, Long filterSubjectId) {
        List<DocumentItem> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();

        StringBuilder sql = new StringBuilder();
        sql.append("SELECT d.id, d.remote_id, d.user_id, d.subject_id, s.name AS subject_name, ")
                .append("d.file_name, d.file_type, d.file_size, d.file_hash, d.local_uri, ")
                .append("d.local_path, d.total_pages, d.processing_status, d.uploaded_at, d.error_message ")
                .append("FROM ").append(DatabaseHelper.TABLE_DOCUMENTS).append(" d ")
                .append("LEFT JOIN ").append(DatabaseHelper.TABLE_SUBJECTS).append(" s ")
                .append("ON d.subject_id = s.id ")
                .append("WHERE d.user_id = ? ");

        String[] args;
        if (filterSubjectId != null && filterSubjectId > 0) {
            sql.append("AND d.subject_id = ? ");
            args = new String[]{userId, String.valueOf(filterSubjectId)};
        } else {
            args = new String[]{userId};
        }
        sql.append("ORDER BY d.id DESC");

        try (Cursor cursor = db.rawQuery(sql.toString(), args)) {
            while (cursor.moveToNext()) {
                list.add(mapCursorToDocument(cursor));
            }
        }
        return list;
    }

    public DocumentItem getDocumentById(long documentId, String userId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT d.id, d.remote_id, d.user_id, d.subject_id, s.name AS subject_name, "
                + "d.file_name, d.file_type, d.file_size, d.file_hash, d.local_uri, "
                + "d.local_path, d.total_pages, d.processing_status, d.uploaded_at, d.error_message "
                + "FROM " + DatabaseHelper.TABLE_DOCUMENTS + " d "
                + "LEFT JOIN " + DatabaseHelper.TABLE_SUBJECTS + " s ON d.subject_id = s.id "
                + "WHERE d.id = ? AND d.user_id = ?";

        try (Cursor cursor = db.rawQuery(sql, new String[]{String.valueOf(documentId), userId})) {
            if (cursor.moveToFirst()) {
                return mapCursorToDocument(cursor);
            }
        }
        return null;
    }

    public Long findLocalIdByRemoteId(String userId, String remoteId) {
        if (remoteId == null || remoteId.trim().isEmpty()) {
            return null;
        }
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT id FROM " + DatabaseHelper.TABLE_DOCUMENTS
                        + " WHERE user_id = ? AND remote_id = ? LIMIT 1",
                new String[]{userId, remoteId})) {
            if (c.moveToFirst()) {
                return c.getLong(0);
            }
        }
        return null;
    }

    public List<DocumentItem> getCompletedDocumentsForUser(String userId, Long filterSubjectId) {
        List<DocumentItem> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        StringBuilder sql = new StringBuilder();
        sql.append("SELECT d.id, d.remote_id, d.user_id, d.subject_id, s.name AS subject_name, ")
                .append("d.file_name, d.file_type, d.file_size, d.file_hash, d.local_uri, ")
                .append("d.local_path, d.total_pages, d.processing_status, d.uploaded_at, d.error_message ")
                .append("FROM ").append(DatabaseHelper.TABLE_DOCUMENTS).append(" d ")
                .append("LEFT JOIN ").append(DatabaseHelper.TABLE_SUBJECTS).append(" s ")
                .append("ON d.subject_id = s.id ")
                .append("WHERE d.user_id = ? AND d.processing_status = ? ");

        String[] args;
        if (filterSubjectId != null && filterSubjectId > 0) {
            sql.append("AND d.subject_id = ? ");
            args = new String[]{userId, DocumentItem.STATUS_COMPLETED, String.valueOf(filterSubjectId)};
        } else {
            args = new String[]{userId, DocumentItem.STATUS_COMPLETED};
        }
        sql.append("ORDER BY d.id DESC");

        try (Cursor cursor = db.rawQuery(sql.toString(), args)) {
            while (cursor.moveToNext()) {
                list.add(mapCursorToDocument(cursor));
            }
        }
        return list;
    }

    public int countDocumentsForUser(String userId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT COUNT(*) FROM " + DatabaseHelper.TABLE_DOCUMENTS + " WHERE user_id = ?",
                new String[]{userId})) {
            if (c.moveToFirst()) {
                return c.getInt(0);
            }
        }
        return 0;
    }

    public int countCompletedDocumentsForUser(String userId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT COUNT(*) FROM " + DatabaseHelper.TABLE_DOCUMENTS
                        + " WHERE user_id = ? AND processing_status = ?",
                new String[]{userId, DocumentItem.STATUS_COMPLETED})) {
            if (c.moveToFirst()) {
                return c.getInt(0);
            }
        }
        return 0;
    }

    private DocumentItem mapCursorToDocument(Cursor cursor) {
        DocumentItem item = new DocumentItem();
        item.setId(cursor.getLong(0));
        item.setRemoteId(cursor.getString(1));
        item.setUserId(cursor.getString(2));
        item.setSubjectId(cursor.getLong(3));
        item.setSubjectName(cursor.getString(4));
        item.setFileName(cursor.getString(5));
        item.setFileType(cursor.getString(6));
        item.setFileSize(cursor.getLong(7));
        item.setFileHash(cursor.getString(8));
        item.setLocalUri(cursor.getString(9));
        item.setLocalPath(cursor.getString(10));
        item.setTotalPages(cursor.getInt(11));
        item.setProcessingStatus(cursor.getString(12));
        item.setUploadedAt(cursor.getString(13));
        item.setErrorMessage(cursor.getString(14));
        return item;
    }
}
