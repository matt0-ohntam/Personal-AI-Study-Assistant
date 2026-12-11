package com.example.studyassistant.repositories;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.example.studyassistant.database.DatabaseHelper;
import com.example.studyassistant.models.DocumentItem;
import com.example.studyassistant.models.SummaryItem;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.network.ApiClient;
import com.example.studyassistant.network.ApiErrorParser;
import com.example.studyassistant.network.dto.RagDtos;
import com.example.studyassistant.utils.AppExecutors;
import com.example.studyassistant.utils.DateTimeUtils;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Repository quản lý Tóm tắt tài liệu AI (Module 5): đồng bộ Backend <-> SQLite cục bộ.
 */
public class SummaryRepository {

    private final DatabaseHelper dbHelper;
    private final ApiClient apiClient;
    private final SubjectRepository subjectRepository;
    private final DocumentRepository documentRepository;
    private final AppExecutors executors;

    public SummaryRepository(Context context) {
        Context appCtx = context.getApplicationContext();
        this.dbHelper = DatabaseHelper.getInstance(appCtx);
        this.apiClient = ApiClient.getInstance(appCtx);
        this.subjectRepository = new SubjectRepository(appCtx);
        this.documentRepository = new DocumentRepository(appCtx);
        this.executors = AppExecutors.getInstance();
    }

    public long saveSummary(SummaryItem item) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("remote_id", item.getRemoteId());
        values.put("user_id", item.getUserId());
        if (item.getSubjectId() > 0) {
            values.put("subject_id", item.getSubjectId());
        }
        if (item.getDocumentId() > 0) {
            values.put("document_id", item.getDocumentId());
        }
        values.put("summary_type", item.getSummaryType());
        values.put("scope_info", item.getScopeInfo());
        values.put("title", item.getTitle());
        values.put("content", item.getContent());
        values.put("sources_json", item.getSourcesJson());
        values.put("created_at", item.getCreatedAt() != null
                ? item.getCreatedAt() : DateTimeUtils.nowIsoString());

        return db.insert(DatabaseHelper.TABLE_SUMMARIES, null, values);
    }

    public SummaryItem getSummaryById(long summaryId, String userId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT id, remote_id, user_id, subject_id, document_id, summary_type, "
                + "scope_info, title, content, sources_json, created_at "
                + "FROM " + DatabaseHelper.TABLE_SUMMARIES
                + " WHERE id = ? AND user_id = ? LIMIT 1";
        try (Cursor c = db.rawQuery(sql, new String[]{String.valueOf(summaryId), userId})) {
            if (c.moveToFirst()) {
                return mapCursor(c);
            }
        }
        return null;
    }

    public List<SummaryItem> getSummariesForUser(String userId, Long documentId) {
        List<SummaryItem> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql;
        String[] args;
        if (documentId != null && documentId > 0) {
            sql = "SELECT id, remote_id, user_id, subject_id, document_id, summary_type, "
                    + "scope_info, title, content, sources_json, created_at "
                    + "FROM " + DatabaseHelper.TABLE_SUMMARIES
                    + " WHERE user_id = ? AND document_id = ? ORDER BY id DESC";
            args = new String[]{userId, String.valueOf(documentId)};
        } else {
            sql = "SELECT id, remote_id, user_id, subject_id, document_id, summary_type, "
                    + "scope_info, title, content, sources_json, created_at "
                    + "FROM " + DatabaseHelper.TABLE_SUMMARIES
                    + " WHERE user_id = ? ORDER BY id DESC";
            args = new String[]{userId};
        }

        try (Cursor c = db.rawQuery(sql, args)) {
            while (c.moveToNext()) {
                list.add(mapCursor(c));
            }
        }
        return list;
    }

    public int deleteSummary(long summaryId, String userId) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        return db.delete(DatabaseHelper.TABLE_SUMMARIES,
                "id = ? AND user_id = ?",
                new String[]{String.valueOf(summaryId), userId});
    }

    /**
     * Gọi POST /api/summaries/generate sinh bản tóm tắt AI và lưu vào SQLite.
     */
    public void generateSummarySynced(
            String userId,
            DocumentItem localDoc,
            String summaryMode,
            String chapterOrTopic,
            Integer startPage,
            Integer endPage,
            ApiCallback<SummaryItem> callback
    ) {
        executors.executeNetwork(() -> {
            if (localDoc == null || localDoc.getRemoteId() == null
                    || localDoc.getRemoteId().isEmpty()) {
                executors.postMain(() -> callback.onError(400,
                        "Tài liệu chưa được tải lên Backend để tóm tắt AI."));
                return;
            }
            long remoteDocId;
            try {
                remoteDocId = Long.parseLong(localDoc.getRemoteId());
            } catch (NumberFormatException e) {
                executors.postMain(() -> callback.onError(400, "Mã tài liệu máy chủ không hợp lệ."));
                return;
            }

            String cleanedTopic = (chapterOrTopic != null && !chapterOrTopic.trim().isEmpty())
                    ? chapterOrTopic.trim() : null;
            RagDtos.SummaryGenerateRequest payload = new RagDtos.SummaryGenerateRequest(
                    remoteDocId, summaryMode, cleanedTopic, startPage, endPage);

            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/summaries/generate"))
                    .post(apiClient.toJsonBody(payload))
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

                RagDtos.SummaryDto dto =
                        apiClient.getGson().fromJson(raw, RagDtos.SummaryDto.class);
                if (dto == null || dto.content == null || dto.content.isEmpty()) {
                    executors.postMain(() -> callback.onError(resp.code(),
                            "Dữ liệu bản tóm tắt trả về từ máy chủ không hợp lệ."));
                    return;
                }

                SummaryItem item = new SummaryItem();
                item.setRemoteId(String.valueOf(dto.id));
                item.setUserId(userId);
                item.setSubjectId(localDoc.getSubjectId());
                item.setDocumentId(localDoc.getId());
                item.setSummaryType(dto.summaryType);
                item.setScopeInfo(dto.scopeInfo);
                item.setTitle(dto.title);
                item.setContent(dto.content);
                item.setSourcesJson(dto.sources != null
                        ? apiClient.getGson().toJson(dto.sources) : "[]");
                item.setCreatedAt(dto.createdAt != null
                        ? dto.createdAt : DateTimeUtils.nowIsoString());

                long newId = saveSummary(item);
                SummaryItem saved = getSummaryById(newId, userId);
                executors.postMain(() -> callback.onSuccess(saved != null ? saved : item));
            } catch (Exception e) {
                String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                executors.postMain(() -> callback.onError(-1, err));
            }
        });
    }

    /**
     * Đồng bộ danh sách bản tóm tắt từ GET /api/summaries về SQLite cục bộ.
     */
    public void syncSummariesFromBackend(
            String userId, Long filterLocalDocId, ApiCallback<List<SummaryItem>> callback) {
        executors.executeNetwork(() -> {
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/summaries"))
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

                Type listType = new TypeToken<List<RagDtos.SummaryDto>>() {}.getType();
                List<RagDtos.SummaryDto> remoteList = apiClient.getGson().fromJson(raw, listType);
                if (remoteList != null) {
                    reconcileRemoteSummaries(userId, remoteList);
                }
                List<SummaryItem> updated = getSummariesForUser(userId, filterLocalDocId);
                executors.postMain(() -> callback.onSuccess(updated));
            } catch (Exception e) {
                String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                executors.postMain(() -> callback.onError(-1, err));
            }
        });
    }

    public void deleteSummarySynced(
            SummaryItem item, String userId, boolean isRemoteSession, ApiCallback<Boolean> callback) {
        executors.executeNetwork(() -> {
            if (isRemoteSession && item.getRemoteId() != null && !item.getRemoteId().isEmpty()) {
                Request req = new Request.Builder()
                        .url(apiClient.buildUrl("/api/summaries/" + item.getRemoteId()))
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
            int deleted = deleteSummary(item.getId(), userId);
            executors.postMain(() -> callback.onSuccess(deleted > 0));
        });
    }

    private void reconcileRemoteSummaries(String userId, List<RagDtos.SummaryDto> remoteList) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        Set<String> activeRemoteIds = new HashSet<>();

        db.beginTransaction();
        try {
            for (RagDtos.SummaryDto dto : remoteList) {
                String remoteId = String.valueOf(dto.id);
                activeRemoteIds.add(remoteId);

                Long localDocId = documentRepository.findLocalIdByRemoteId(
                        userId, String.valueOf(dto.documentId));
                Long localSubjectId = subjectRepository.findLocalIdByRemoteId(
                        userId, String.valueOf(dto.subjectId));
                if (localDocId == null || localSubjectId == null) {
                    continue;
                }

                Long existingLocalId = null;
                try (Cursor c = db.rawQuery(
                        "SELECT id FROM " + DatabaseHelper.TABLE_SUMMARIES
                                + " WHERE user_id = ? AND remote_id = ? LIMIT 1",
                        new String[]{userId, remoteId})) {
                    if (c.moveToFirst()) {
                        existingLocalId = c.getLong(0);
                    }
                }

                ContentValues cv = new ContentValues();
                cv.put("remote_id", remoteId);
                cv.put("subject_id", localSubjectId);
                cv.put("document_id", localDocId);
                cv.put("summary_type", dto.summaryType);
                cv.put("scope_info", dto.scopeInfo);
                cv.put("title", dto.title);
                cv.put("content", dto.content);
                cv.put("sources_json", dto.sources != null
                        ? apiClient.getGson().toJson(dto.sources) : "[]");
                if (dto.createdAt != null) {
                    cv.put("created_at", dto.createdAt);
                }

                if (existingLocalId != null) {
                    db.update(DatabaseHelper.TABLE_SUMMARIES, cv,
                            "id = ? AND user_id = ?",
                            new String[]{String.valueOf(existingLocalId), userId});
                } else {
                    cv.put("user_id", userId);
                    if (!cv.containsKey("created_at")) {
                        cv.put("created_at", DateTimeUtils.nowIsoString());
                    }
                    db.insert(DatabaseHelper.TABLE_SUMMARIES, null, cv);
                }
            }

            List<Long> removedIds = new ArrayList<>();
            try (Cursor c = db.rawQuery(
                    "SELECT id, remote_id FROM " + DatabaseHelper.TABLE_SUMMARIES
                            + " WHERE user_id = ? AND remote_id IS NOT NULL",
                    new String[]{userId})) {
                while (c.moveToNext()) {
                    String rId = c.getString(1);
                    if (rId != null && !activeRemoteIds.contains(rId)) {
                        removedIds.add(c.getLong(0));
                    }
                }
            }
            for (Long remId : removedIds) {
                db.delete(DatabaseHelper.TABLE_SUMMARIES, "id = ?",
                        new String[]{String.valueOf(remId)});
            }

            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private SummaryItem mapCursor(Cursor c) {
        SummaryItem s = new SummaryItem();
        s.setId(c.getLong(0));
        s.setRemoteId(c.getString(1));
        s.setUserId(c.getString(2));
        s.setSubjectId(c.getLong(3));
        s.setDocumentId(c.getLong(4));
        s.setSummaryType(c.getString(5));
        s.setScopeInfo(c.getString(6));
        s.setTitle(c.getString(7));
        s.setContent(c.getString(8));
        s.setSourcesJson(c.getString(9));
        s.setCreatedAt(c.getString(10));
        return s;
    }
}
