package com.example.studyassistant.repositories;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.example.studyassistant.database.DatabaseHelper;
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.network.ApiClient;
import com.example.studyassistant.network.ApiErrorParser;
import com.example.studyassistant.network.dto.StudyDtos;
import com.example.studyassistant.utils.AppExecutors;
import com.example.studyassistant.utils.DateTimeUtils;
import com.google.gson.reflect.TypeToken;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Repository quản lý CRUD Môn học kết hợp đồng bộ hai chiều giữa SQLite và FastAPI Backend (Module 2).
 */
public class SubjectRepository {

    private final DatabaseHelper dbHelper;
    private final ApiClient apiClient;
    private final AppExecutors executors;

    public SubjectRepository(Context context) {
        Context appCtx = context.getApplicationContext();
        this.dbHelper = DatabaseHelper.getInstance(appCtx);
        this.apiClient = ApiClient.getInstance(appCtx);
        this.executors = AppExecutors.getInstance();
    }

    public boolean existsByName(String userId, String name, long excludeId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT id FROM " + DatabaseHelper.TABLE_SUBJECTS
                + " WHERE user_id = ? AND LOWER(TRIM(name)) = LOWER(TRIM(?)) AND id != ? LIMIT 1";
        try (Cursor cursor = db.rawQuery(sql, new String[]{
                userId, name, String.valueOf(excludeId)
        })) {
            return cursor.moveToFirst();
        }
    }

    public long createSubject(String userId, String name, String description) {
        return createSubjectInternal(userId, null, name, description, null, null);
    }

    private long createSubjectInternal(String userId, String remoteId, String name,
                                       String description, String createdAt, String updatedAt) {
        String now = DateTimeUtils.nowIsoString();
        SQLiteDatabase db = dbHelper.getWritableDatabase();

        ContentValues values = new ContentValues();
        if (remoteId != null && !remoteId.isEmpty()) {
            values.put("remote_id", remoteId);
        }
        values.put("user_id", userId);
        values.put("name", name.trim());
        values.put("description", description != null ? description.trim() : "");
        values.put("created_at", createdAt != null ? createdAt : now);
        values.put("updated_at", updatedAt != null ? updatedAt : now);

        return db.insert(DatabaseHelper.TABLE_SUBJECTS, null, values);
    }

    public int updateSubject(long subjectId, String userId, String name, String description) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();

        ContentValues values = new ContentValues();
        values.put("name", name.trim());
        values.put("description", description != null ? description.trim() : "");
        values.put("updated_at", DateTimeUtils.nowIsoString());

        return db.update(
                DatabaseHelper.TABLE_SUBJECTS,
                values,
                "id = ? AND user_id = ?",
                new String[]{String.valueOf(subjectId), userId}
        );
    }

    public Long findLocalIdByRemoteId(String userId, String remoteId) {
        if (remoteId == null || remoteId.isEmpty()) {
            return null;
        }
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT id FROM " + DatabaseHelper.TABLE_SUBJECTS
                        + " WHERE user_id = ? AND remote_id = ? LIMIT 1",
                new String[]{userId, remoteId})) {
            if (c.moveToFirst()) {
                return c.getLong(0);
            }
        }
        return null;
    }

    /**
     * Đồng bộ danh sách môn học từ Backend về SQLite cục bộ.
     */
    public void syncSubjectsFromBackend(String userId, ApiCallback<List<Subject>> callback) {
        executors.executeNetwork(() -> {
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/subjects"))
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

                Type listType = new TypeToken<List<StudyDtos.SubjectDto>>() {}.getType();
                List<StudyDtos.SubjectDto> remoteList = apiClient.getGson().fromJson(raw, listType);
                if (remoteList != null) {
                    reconcileRemoteSubjectsToSqlite(userId, remoteList);
                }
                List<Subject> merged = getAllSubjectsForUser(userId);
                executors.postMain(() -> callback.onSuccess(merged));
            } catch (Exception e) {
                String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                executors.postMain(() -> callback.onError(-1, err));
            }
        });
    }

    private void reconcileRemoteSubjectsToSqlite(String userId,
                                                 List<StudyDtos.SubjectDto> remoteList) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        Set<String> activeRemoteIds = new HashSet<>();

        db.beginTransaction();
        try {
            for (StudyDtos.SubjectDto dto : remoteList) {
                String remoteIdStr = String.valueOf(dto.id);
                activeRemoteIds.add(remoteIdStr);

                Long existingLocalId = findLocalIdByRemoteId(userId, remoteIdStr);
                if (existingLocalId != null) {
                    ContentValues cv = new ContentValues();
                    cv.put("name", dto.name);
                    cv.put("description", dto.description != null ? dto.description : "");
                    cv.put("updated_at", dto.updatedAt != null ? dto.updatedAt : DateTimeUtils.nowIsoString());
                    db.update(DatabaseHelper.TABLE_SUBJECTS, cv,
                            "id = ? AND user_id = ?",
                            new String[]{String.valueOf(existingLocalId), userId});
                } else {
                    // Kiểm tra xem có môn trùng tên tạo lúc offline chưa có remote_id không
                    Long unlinkedLocalId = null;
                    try (Cursor c = db.rawQuery(
                            "SELECT id FROM " + DatabaseHelper.TABLE_SUBJECTS
                                    + " WHERE user_id = ? AND remote_id IS NULL AND LOWER(name) = LOWER(?) LIMIT 1",
                            new String[]{userId, dto.name})) {
                        if (c.moveToFirst()) {
                            unlinkedLocalId = c.getLong(0);
                        }
                    }
                    if (unlinkedLocalId != null) {
                        ContentValues cv = new ContentValues();
                        cv.put("remote_id", remoteIdStr);
                        cv.put("description", dto.description != null ? dto.description : "");
                        cv.put("updated_at", dto.updatedAt != null ? dto.updatedAt : DateTimeUtils.nowIsoString());
                        db.update(DatabaseHelper.TABLE_SUBJECTS, cv,
                                "id = ?", new String[]{String.valueOf(unlinkedLocalId)});
                    } else {
                        ContentValues cv = new ContentValues();
                        cv.put("remote_id", remoteIdStr);
                        cv.put("user_id", userId);
                        cv.put("name", dto.name);
                        cv.put("description", dto.description != null ? dto.description : "");
                        cv.put("created_at", dto.createdAt != null ? dto.createdAt : DateTimeUtils.nowIsoString());
                        cv.put("updated_at", dto.updatedAt != null ? dto.updatedAt : DateTimeUtils.nowIsoString());
                        db.insert(DatabaseHelper.TABLE_SUBJECTS, null, cv);
                    }
                }
            }

            // Xóa các môn học có remote_id nhưng đã bị xóa trên Backend
            List<Long> staleLocalIds = new ArrayList<>();
            try (Cursor c = db.rawQuery(
                    "SELECT id, remote_id FROM " + DatabaseHelper.TABLE_SUBJECTS
                            + " WHERE user_id = ? AND remote_id IS NOT NULL",
                    new String[]{userId})) {
                while (c.moveToNext()) {
                    long locId = c.getLong(0);
                    String rId = c.getString(1);
                    if (rId != null && !activeRemoteIds.contains(rId)) {
                        staleLocalIds.add(locId);
                    }
                }
            }
            for (Long staleId : staleLocalIds) {
                db.delete(DatabaseHelper.TABLE_SUBJECTS, "id = ?",
                        new String[]{String.valueOf(staleId)});
            }

            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public void createSubjectSynced(String userId, boolean isRemoteSession,
                                    String name, String description,
                                    ApiCallback<Subject> callback) {
        executors.executeNetwork(() -> {
            if (!isRemoteSession) {
                long localId = createSubject(userId, name, description);
                Subject created = getSubjectById(localId, userId);
                executors.postMain(() -> callback.onSuccess(created));
                return;
            }

            StudyDtos.SubjectUpsertRequest payload =
                    new StudyDtos.SubjectUpsertRequest(name, description);
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/subjects"))
                    .post(apiClient.toJsonBody(payload))
                    .build();

            try (Response resp = apiClient.getHttpClient().newCall(req).execute()) {
                ResponseBody body = resp.body();
                String raw = body != null ? body.string() : "";
                if (resp.isSuccessful()) {
                    StudyDtos.SubjectDto dto =
                            apiClient.getGson().fromJson(raw, StudyDtos.SubjectDto.class);
                    long localId = createSubjectInternal(
                            userId,
                            String.valueOf(dto.id),
                            dto.name,
                            dto.description,
                            dto.createdAt,
                            dto.updatedAt
                    );
                    Subject saved = getSubjectById(localId, userId);
                    executors.postMain(() -> callback.onSuccess(saved));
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

    public void updateSubjectSynced(Subject subject, String userId, boolean isRemoteSession,
                                    String newName, String newDescription,
                                    ApiCallback<Subject> callback) {
        executors.executeNetwork(() -> {
            if (!isRemoteSession || subject.getRemoteId() == null || subject.getRemoteId().isEmpty()) {
                updateSubject(subject.getId(), userId, newName, newDescription);
                Subject updated = getSubjectById(subject.getId(), userId);
                executors.postMain(() -> callback.onSuccess(updated));
                return;
            }

            StudyDtos.SubjectUpsertRequest payload =
                    new StudyDtos.SubjectUpsertRequest(newName, newDescription);
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/subjects/" + subject.getRemoteId()))
                    .put(apiClient.toJsonBody(payload))
                    .build();

            try (Response resp = apiClient.getHttpClient().newCall(req).execute()) {
                ResponseBody body = resp.body();
                String raw = body != null ? body.string() : "";
                if (resp.isSuccessful()) {
                    updateSubject(subject.getId(), userId, newName, newDescription);
                    Subject updated = getSubjectById(subject.getId(), userId);
                    executors.postMain(() -> callback.onSuccess(updated));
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

    public void deleteSubjectSynced(Subject subject, String userId, boolean isRemoteSession,
                                    ApiCallback<Boolean> callback) {
        executors.executeNetwork(() -> {
            if (isRemoteSession
                    && subject.getRemoteId() != null
                    && !subject.getRemoteId().isEmpty()) {
                Request req = new Request.Builder()
                        .url(apiClient.buildUrl("/api/subjects/" + subject.getRemoteId()))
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

            boolean ok = deleteSubjectWithRelatedData(subject.getId(), userId);
            executors.postMain(() -> callback.onSuccess(ok));
        });
    }

    /**
     * Đảm bảo môn học cục bộ đã có remote_id trên Backend trước khi upload tài liệu (chạy trên Background Thread).
     */
    public long ensureSubjectSyncedBlocking(Subject localSubject, String userId) throws IOException {
        if (localSubject.getRemoteId() != null && !localSubject.getRemoteId().isEmpty()) {
            return Long.parseLong(localSubject.getRemoteId());
        }

        StudyDtos.SubjectUpsertRequest payload = new StudyDtos.SubjectUpsertRequest(
                localSubject.getName(), localSubject.getDescription());
        Request req = new Request.Builder()
                .url(apiClient.buildUrl("/api/subjects"))
                .post(apiClient.toJsonBody(payload))
                .build();

        try (Response resp = apiClient.getHttpClient().newCall(req).execute()) {
            ResponseBody body = resp.body();
            String raw = body != null ? body.string() : "";
            if (resp.isSuccessful()) {
                StudyDtos.SubjectDto dto =
                        apiClient.getGson().fromJson(raw, StudyDtos.SubjectDto.class);
                String remoteIdStr = String.valueOf(dto.id);
                SQLiteDatabase db = dbHelper.getWritableDatabase();
                ContentValues cv = new ContentValues();
                cv.put("remote_id", remoteIdStr);
                db.update(DatabaseHelper.TABLE_SUBJECTS, cv, "id = ?",
                        new String[]{String.valueOf(localSubject.getId())});
                localSubject.setRemoteId(remoteIdStr);
                return dto.id;
            }
            throw new IOException(ApiErrorParser.parseHttpError(resp.code(), raw));
        }
    }

    public boolean deleteSubjectWithRelatedData(long subjectId, String userId) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        List<String> localPathsToDelete = new ArrayList<>();

        try (Cursor c = db.rawQuery(
                "SELECT local_path FROM " + DatabaseHelper.TABLE_DOCUMENTS
                        + " WHERE subject_id = ? AND user_id = ?",
                new String[]{String.valueOf(subjectId), userId})) {
            while (c.moveToNext()) {
                String path = c.getString(0);
                if (path != null && !path.isEmpty()) {
                    localPathsToDelete.add(path);
                }
            }
        }

        int deletedRows;
        db.beginTransaction();
        try {
            String[] whereArgs = new String[]{String.valueOf(subjectId), userId};
            db.delete(DatabaseHelper.TABLE_SUMMARIES, "subject_id = ? AND user_id = ?", whereArgs);
            db.delete(DatabaseHelper.TABLE_FLASHCARDS, "subject_id = ? AND user_id = ?", whereArgs);
            db.delete(DatabaseHelper.TABLE_STUDY_PROGRESS, "subject_id = ? AND user_id = ?", whereArgs);
            db.delete(DatabaseHelper.TABLE_CONVERSATIONS, "subject_id = ? AND user_id = ?", whereArgs);
            db.delete(DatabaseHelper.TABLE_EXAMS, "subject_id = ? AND user_id = ?", whereArgs);
            db.delete(DatabaseHelper.TABLE_DOCUMENTS, "subject_id = ? AND user_id = ?", whereArgs);

            deletedRows = db.delete(
                    DatabaseHelper.TABLE_SUBJECTS,
                    "id = ? AND user_id = ?",
                    whereArgs
            );
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }

        if (deletedRows > 0) {
            for (String path : localPathsToDelete) {
                File f = new File(path);
                if (f.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
            return true;
        }
        return false;
    }

    public List<Subject> getAllSubjectsForUser(String userId) {
        List<Subject> result = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();

        String sql = "SELECT s.id, s.remote_id, s.user_id, s.name, s.description, "
                + "s.created_at, s.updated_at, "
                + "COUNT(DISTINCT d.id) AS doc_count, "
                + "COUNT(DISTINCT CASE WHEN e.submitted_at IS NOT NULL THEN e.id END) AS exam_count "
                + "FROM " + DatabaseHelper.TABLE_SUBJECTS + " s "
                + "LEFT JOIN " + DatabaseHelper.TABLE_DOCUMENTS + " d "
                + "ON d.subject_id = s.id AND d.user_id = s.user_id "
                + "LEFT JOIN " + DatabaseHelper.TABLE_EXAMS + " e "
                + "ON e.subject_id = s.id AND e.user_id = s.user_id "
                + "WHERE s.user_id = ? "
                + "GROUP BY s.id "
                + "ORDER BY s.updated_at DESC, s.id DESC";

        try (Cursor cursor = db.rawQuery(sql, new String[]{userId})) {
            while (cursor.moveToNext()) {
                result.add(mapCursorToSubject(cursor));
            }
        }
        return result;
    }

    public Subject getSubjectById(long subjectId, String userId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT s.id, s.remote_id, s.user_id, s.name, s.description, "
                + "s.created_at, s.updated_at, "
                + "COUNT(DISTINCT d.id) AS doc_count, "
                + "COUNT(DISTINCT CASE WHEN e.submitted_at IS NOT NULL THEN e.id END) AS exam_count "
                + "FROM " + DatabaseHelper.TABLE_SUBJECTS + " s "
                + "LEFT JOIN " + DatabaseHelper.TABLE_DOCUMENTS + " d "
                + "ON d.subject_id = s.id AND d.user_id = s.user_id "
                + "LEFT JOIN " + DatabaseHelper.TABLE_EXAMS + " e "
                + "ON e.subject_id = s.id AND e.user_id = s.user_id "
                + "WHERE s.id = ? AND s.user_id = ? "
                + "GROUP BY s.id";

        try (Cursor cursor = db.rawQuery(sql, new String[]{String.valueOf(subjectId), userId})) {
            if (cursor.moveToFirst()) {
                return mapCursorToSubject(cursor);
            }
        }
        return null;
    }

    public int countSubjectsForUser(String userId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT COUNT(*) FROM " + DatabaseHelper.TABLE_SUBJECTS + " WHERE user_id = ?",
                new String[]{userId})) {
            if (c.moveToFirst()) {
                return c.getInt(0);
            }
        }
        return 0;
    }

    private Subject mapCursorToSubject(Cursor cursor) {
        Subject subject = new Subject();
        subject.setId(cursor.getLong(0));
        subject.setRemoteId(cursor.getString(1));
        subject.setUserId(cursor.getString(2));
        subject.setName(cursor.getString(3));
        subject.setDescription(cursor.getString(4));
        subject.setCreatedAt(cursor.getString(5));
        subject.setUpdatedAt(cursor.getString(6));
        subject.setDocumentCount(cursor.getInt(7));
        subject.setCompletedExamCount(cursor.getInt(8));
        return subject;
    }
}
