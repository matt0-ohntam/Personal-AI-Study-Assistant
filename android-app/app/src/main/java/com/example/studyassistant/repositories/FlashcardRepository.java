package com.example.studyassistant.repositories;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.example.studyassistant.database.DatabaseHelper;
import com.example.studyassistant.models.DocumentItem;
import com.example.studyassistant.models.Flashcard;
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.network.ApiClient;
import com.example.studyassistant.network.ApiErrorParser;
import com.example.studyassistant.network.dto.ExamAndFlashcardDtos;
import com.example.studyassistant.utils.AppExecutors;
import com.example.studyassistant.utils.DateTimeUtils;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Repository quản lý Flashcard (Module 7):
 * CRUD SQLite + tạo từ AI, thêm/sửa/xóa thủ công và Spaced Repetition đồng bộ
 * với Backend FastAPI.
 */
public class FlashcardRepository {

    private final DatabaseHelper dbHelper;
    private final ApiClient apiClient;
    private final SubjectRepository subjectRepository;
    private final DocumentRepository documentRepository;
    private final AppExecutors executors;

    public FlashcardRepository(Context context) {
        Context appCtx = context.getApplicationContext();
        this.dbHelper = DatabaseHelper.getInstance(appCtx);
        this.apiClient = ApiClient.getInstance(appCtx);
        this.subjectRepository = new SubjectRepository(appCtx);
        this.documentRepository = new DocumentRepository(appCtx);
        this.executors = AppExecutors.getInstance();
    }

    public long createFlashcard(Flashcard card) {
        String now = DateTimeUtils.nowIsoString();
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("remote_id", card.getRemoteId());
        values.put("user_id", card.getUserId());
        if (card.getSubjectId() > 0) {
            values.put("subject_id", card.getSubjectId());
        }
        if (card.getDocumentId() != null && card.getDocumentId() > 0) {
            values.put("document_id", card.getDocumentId());
        }
        values.put("front_content", card.getFrontContent());
        values.put("back_content", card.getBackContent());
        values.put("difficulty", card.getDifficulty() != null ? card.getDifficulty() : "MEDIUM");
        values.put("review_status", card.getReviewStatus() != null
                ? card.getReviewStatus()
                : Flashcard.STATUS_NEW);
        values.put("next_review_date", card.getNextReviewDate() != null
                ? card.getNextReviewDate()
                : now);
        values.put("created_at", card.getCreatedAt() != null ? card.getCreatedAt() : now);
        values.put("updated_at", card.getUpdatedAt() != null ? card.getUpdatedAt() : now);

        return db.insert(DatabaseHelper.TABLE_FLASHCARDS, null, values);
    }

    public int updateFlashcardReview(long cardId, String userId,
            String reviewStatus, String nextReviewDate) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("review_status", reviewStatus);
        values.put("next_review_date", nextReviewDate);
        values.put("updated_at", DateTimeUtils.nowIsoString());

        return db.update(DatabaseHelper.TABLE_FLASHCARDS, values,
                "id = ? AND user_id = ?",
                new String[] { String.valueOf(cardId), userId });
    }

    public int deleteFlashcard(long cardId, String userId) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        return db.delete(DatabaseHelper.TABLE_FLASHCARDS,
                "id = ? AND user_id = ?",
                new String[] { String.valueOf(cardId), userId });
    }

    public Flashcard getFlashcardById(long cardId, String userId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT id, remote_id, user_id, subject_id, document_id, front_content, "
                + "back_content, difficulty, review_status, next_review_date, created_at, updated_at "
                + "FROM " + DatabaseHelper.TABLE_FLASHCARDS
                + " WHERE id = ? AND user_id = ? LIMIT 1";
        try (Cursor c = db.rawQuery(sql, new String[] { String.valueOf(cardId), userId })) {
            if (c.moveToFirst()) {
                return mapCursor(c);
            }
        }
        return null;
    }

    public List<Flashcard> getFlashcardsForUser(String userId, Long subjectId) {
        List<Flashcard> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql;
        String[] args;
        if (subjectId != null && subjectId > 0) {
            sql = "SELECT id, remote_id, user_id, subject_id, document_id, front_content, "
                    + "back_content, difficulty, review_status, next_review_date, created_at, updated_at "
                    + "FROM " + DatabaseHelper.TABLE_FLASHCARDS
                    + " WHERE user_id = ? AND subject_id = ? ORDER BY id DESC";
            args = new String[] { userId, String.valueOf(subjectId) };
        } else {
            sql = "SELECT id, remote_id, user_id, subject_id, document_id, front_content, "
                    + "back_content, difficulty, review_status, next_review_date, created_at, updated_at "
                    + "FROM " + DatabaseHelper.TABLE_FLASHCARDS
                    + " WHERE user_id = ? ORDER BY id DESC";
            args = new String[] { userId };
        }

        try (Cursor c = db.rawQuery(sql, args)) {
            while (c.moveToNext()) {
                list.add(mapCursor(c));
            }
        }
        return list;
    }

    public List<Flashcard> getDueFlashcardsForUser(String userId, Long subjectId) {
        List<Flashcard> all = getFlashcardsForUser(userId, subjectId);
        List<Flashcard> due = new ArrayList<>();
        for (Flashcard c : all) {
            if (!Flashcard.STATUS_REMEMBERED.equals(c.getReviewStatus())) {
                due.add(c);
            } else if (isDueNow(c.getNextReviewDate())) {
                due.add(c);
            }
        }
        return due;
    }

    private boolean isDueNow(String nextReviewDate) {
        if (nextReviewDate == null || nextReviewDate.trim().isEmpty()) {
            return true;
        }
        String norm = nextReviewDate.trim().replace('T', ' ');
        int dot = norm.indexOf('.');
        if (dot > 0)
            norm = norm.substring(0, dot);
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
            Date d = sdf.parse(norm);
            return d == null || d.getTime() <= System.currentTimeMillis();
        } catch (Exception e) {
            return true;
        }
    }

    /**
     * Gọi POST /api/flashcards/generate tạo bộ thẻ từ tài liệu AI và lưu vào
     * SQLite.
     */
    public void generateFlashcardsSynced(
            String userId,
            Subject localSubject,
            DocumentItem localDoc,
            int count,
            String topic,
            ApiCallback<List<Flashcard>> callback) {
        executors.executeNetwork(() -> {
            if (localSubject == null || localSubject.getRemoteId() == null
                    || localDoc == null || localDoc.getRemoteId() == null) {
                executors.postMain(() -> callback.onError(400,
                        "Môn học hoặc tài liệu chưa được đồng bộ với Backend."));
                return;
            }
            long remoteSubjId = Long.parseLong(localSubject.getRemoteId());
            long remoteDocId = Long.parseLong(localDoc.getRemoteId());
            String cleanedTopic = (topic != null && !topic.trim().isEmpty()) ? topic.trim() : null;

            ExamAndFlashcardDtos.FlashcardGenerateRequest payload = new ExamAndFlashcardDtos.FlashcardGenerateRequest(
                    remoteSubjId, remoteDocId, count, cleanedTopic);
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/flashcards/generate"))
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

                Type listType = new TypeToken<List<ExamAndFlashcardDtos.FlashcardDto>>() {
                }.getType();
                List<ExamAndFlashcardDtos.FlashcardDto> dtos = apiClient.getGson().fromJson(raw, listType);
                List<Flashcard> savedList = new ArrayList<>();
                if (dtos != null) {
                    for (ExamAndFlashcardDtos.FlashcardDto dto : dtos) {
                        Flashcard card = fromDto(dto, userId, localSubject.getId(), localDoc.getId());
                        long id = createFlashcard(card);
                        Flashcard stored = getFlashcardById(id, userId);
                        savedList.add(stored != null ? stored : card);
                    }
                }
                executors.postMain(() -> callback.onSuccess(savedList));
            } catch (Exception e) {
                String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                executors.postMain(() -> callback.onError(-1, err));
            }
        });
    }

    /**
     * Tạo thẻ Flashcard thủ công (đồng bộ Backend khi online hoặc lưu cục bộ khi
     * offline).
     */
    public void createManualFlashcardSynced(
            String userId,
            boolean isRemoteSession,
            Subject localSubject,
            DocumentItem localDoc,
            String frontContent,
            String backContent,
            String difficulty,
            ApiCallback<Flashcard> callback) {
        executors.executeNetwork(() -> {
            if (!isRemoteSession || localSubject == null || localSubject.getRemoteId() == null) {
                Flashcard card = new Flashcard();
                card.setUserId(userId);
                card.setSubjectId(localSubject != null ? localSubject.getId() : 0L);
                card.setDocumentId(localDoc != null ? localDoc.getId() : null);
                card.setFrontContent(frontContent);
                card.setBackContent(backContent);
                card.setDifficulty(difficulty);
                card.setReviewStatus(Flashcard.STATUS_NEW);
                long id = createFlashcard(card);
                Flashcard saved = getFlashcardById(id, userId);
                executors.postMain(() -> callback.onSuccess(saved));
                return;
            }

            long remoteSubjId = Long.parseLong(localSubject.getRemoteId());
            Long remoteDocId = (localDoc != null && localDoc.getRemoteId() != null
                    && !localDoc.getRemoteId().isEmpty())
                            ? Long.parseLong(localDoc.getRemoteId())
                            : null;

            ExamAndFlashcardDtos.FlashcardCreateManualRequest payload = new ExamAndFlashcardDtos.FlashcardCreateManualRequest(
                    remoteSubjId, remoteDocId, frontContent, backContent, difficulty);
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/flashcards"))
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
                ExamAndFlashcardDtos.FlashcardDto dto = apiClient.getGson()
                        .fromJson(raw, ExamAndFlashcardDtos.FlashcardDto.class);
                Flashcard card = fromDto(dto, userId, localSubject.getId(),
                        localDoc != null ? localDoc.getId() : null);
                long id = createFlashcard(card);
                Flashcard saved = getFlashcardById(id, userId);
                executors.postMain(() -> callback.onSuccess(saved != null ? saved : card));
            } catch (Exception e) {
                String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                executors.postMain(() -> callback.onError(-1, err));
            }
        });
    }

    /**
     * Cập nhật nội dung thẻ hoặc ghi nhận kết quả học Spaced Repetition
     * ("REMEMBERED" / "NOT_REMEMBERED").
     */
    public void updateOrReviewFlashcardSynced(
            Flashcard card,
            String userId,
            boolean isRemoteSession,
            String newFront,
            String newBack,
            String newDifficulty,
            String reviewResult,
            ApiCallback<Flashcard> callback) {
        executors.executeNetwork(() -> {
            if (isRemoteSession && card.getRemoteId() != null && !card.getRemoteId().isEmpty()) {
                ExamAndFlashcardDtos.FlashcardUpdateRequest payload = new ExamAndFlashcardDtos.FlashcardUpdateRequest();
                payload.frontContent = newFront;
                payload.backContent = newBack;
                payload.difficulty = newDifficulty;
                payload.reviewResult = reviewResult;

                Request req = new Request.Builder()
                        .url(apiClient.buildUrl("/api/flashcards/" + card.getRemoteId()))
                        .put(apiClient.toJsonBody(payload))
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
                    ExamAndFlashcardDtos.FlashcardDto dto = apiClient.getGson()
                            .fromJson(raw, ExamAndFlashcardDtos.FlashcardDto.class);
                    updateLocalCardRow(card.getId(), userId, dto.frontContent, dto.backContent,
                            dto.difficulty, dto.reviewStatus, dto.nextReviewDate);
                    Flashcard refreshed = getFlashcardById(card.getId(), userId);
                    executors.postMain(() -> callback.onSuccess(refreshed));
                    return;
                } catch (Exception e) {
                    String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                    executors.postMain(() -> callback.onError(-1, err));
                    return;
                }
            }

            // Offline fallback: cập nhật Spaced Repetition hoặc nội dung trực tiếp trên
            // SQLite
            String nextStatus = card.getReviewStatus();
            String nextReview = card.getNextReviewDate();
            if ("REMEMBERED".equals(reviewResult)) {
                nextStatus = Flashcard.STATUS_REMEMBERED;
                nextReview = formatFutureIso(24);
            } else if ("NOT_REMEMBERED".equals(reviewResult)) {
                nextStatus = Flashcard.STATUS_LEARNING;
                nextReview = formatFutureIso(6);
            }
            updateLocalCardRow(
                    card.getId(),
                    userId,
                    newFront != null ? newFront : card.getFrontContent(),
                    newBack != null ? newBack : card.getBackContent(),
                    newDifficulty != null ? newDifficulty : card.getDifficulty(),
                    nextStatus,
                    nextReview);
            Flashcard refreshed = getFlashcardById(card.getId(), userId);
            executors.postMain(() -> callback.onSuccess(refreshed));
        });
    }

    public void deleteFlashcardSynced(
            Flashcard card, String userId, boolean isRemoteSession, ApiCallback<Boolean> callback) {
        executors.executeNetwork(() -> {
            if (isRemoteSession && card.getRemoteId() != null && !card.getRemoteId().isEmpty()) {
                Request req = new Request.Builder()
                        .url(apiClient.buildUrl("/api/flashcards/" + card.getRemoteId()))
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
            int deleted = deleteFlashcard(card.getId(), userId);
            executors.postMain(() -> callback.onSuccess(deleted > 0));
        });
    }

    public void syncFlashcardsFromBackend(
            String userId, Long filterLocalSubjectId, ApiCallback<List<Flashcard>> callback) {
        executors.executeNetwork(() -> {
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/flashcards"))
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

                Type listType = new TypeToken<List<ExamAndFlashcardDtos.FlashcardDto>>() {
                }.getType();
                List<ExamAndFlashcardDtos.FlashcardDto> remoteList = apiClient.getGson().fromJson(raw, listType);
                if (remoteList != null) {
                    reconcileRemoteFlashcards(userId, remoteList);
                }
                List<Flashcard> updated = getFlashcardsForUser(userId, filterLocalSubjectId);
                executors.postMain(() -> callback.onSuccess(updated));
            } catch (Exception e) {
                String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                executors.postMain(() -> callback.onError(-1, err));
            }
        });
    }

    private void reconcileRemoteFlashcards(
            String userId, List<ExamAndFlashcardDtos.FlashcardDto> remoteList) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        Set<String> activeRemoteIds = new HashSet<>();

        db.beginTransaction();
        try {
            for (ExamAndFlashcardDtos.FlashcardDto dto : remoteList) {
                String remoteId = String.valueOf(dto.id);
                activeRemoteIds.add(remoteId);
                Long localSubjectId = subjectRepository.findLocalIdByRemoteId(
                        userId, String.valueOf(dto.subjectId));
                if (localSubjectId == null) {
                    continue;
                }
                Long localDocId = dto.documentId != null
                        ? documentRepository.findLocalIdByRemoteId(userId, String.valueOf(dto.documentId))
                        : null;

                Long existingLocalId = null;
                try (Cursor c = db.rawQuery(
                        "SELECT id FROM " + DatabaseHelper.TABLE_FLASHCARDS
                                + " WHERE user_id = ? AND remote_id = ? LIMIT 1",
                        new String[] { userId, remoteId })) {
                    if (c.moveToFirst()) {
                        existingLocalId = c.getLong(0);
                    }
                }

                ContentValues cv = new ContentValues();
                cv.put("remote_id", remoteId);
                cv.put("subject_id", localSubjectId);
                if (localDocId != null) {
                    cv.put("document_id", localDocId);
                }
                cv.put("front_content", dto.frontContent);
                cv.put("back_content", dto.backContent);
                cv.put("difficulty", dto.difficulty);
                cv.put("review_status", dto.reviewStatus);
                cv.put("next_review_date", dto.nextReviewDate);
                cv.put("updated_at", dto.updatedAt != null
                        ? dto.updatedAt
                        : DateTimeUtils.nowIsoString());

                if (existingLocalId != null) {
                    db.update(DatabaseHelper.TABLE_FLASHCARDS, cv,
                            "id = ? AND user_id = ?",
                            new String[] { String.valueOf(existingLocalId), userId });
                } else {
                    cv.put("user_id", userId);
                    cv.put("created_at", dto.createdAt != null
                            ? dto.createdAt
                            : DateTimeUtils.nowIsoString());
                    db.insert(DatabaseHelper.TABLE_FLASHCARDS, null, cv);
                }
            }

            List<Long> removedIds = new ArrayList<>();
            try (Cursor c = db.rawQuery(
                    "SELECT id, remote_id FROM " + DatabaseHelper.TABLE_FLASHCARDS
                            + " WHERE user_id = ? AND remote_id IS NOT NULL",
                    new String[] { userId })) {
                while (c.moveToNext()) {
                    String rId = c.getString(1);
                    if (rId != null && !activeRemoteIds.contains(rId)) {
                        removedIds.add(c.getLong(0));
                    }
                }
            }
            for (Long remId : removedIds) {
                db.delete(DatabaseHelper.TABLE_FLASHCARDS, "id = ?",
                        new String[] { String.valueOf(remId) });
            }

            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private void updateLocalCardRow(long cardId, String userId, String front, String back,
            String difficulty, String status, String nextReviewDate) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("front_content", front);
        cv.put("back_content", back);
        cv.put("difficulty", difficulty);
        cv.put("review_status", status);
        cv.put("next_review_date", nextReviewDate);
        cv.put("updated_at", DateTimeUtils.nowIsoString());
        db.update(DatabaseHelper.TABLE_FLASHCARDS, cv,
                "id = ? AND user_id = ?", new String[] { String.valueOf(cardId), userId });
    }

    private Flashcard fromDto(ExamAndFlashcardDtos.FlashcardDto dto, String userId,
            long localSubjId, Long localDocId) {
        Flashcard card = new Flashcard();
        card.setRemoteId(String.valueOf(dto.id));
        card.setUserId(userId);
        card.setSubjectId(localSubjId);
        card.setDocumentId(localDocId);
        card.setFrontContent(dto.frontContent);
        card.setBackContent(dto.backContent);
        card.setDifficulty(dto.difficulty);
        card.setReviewStatus(dto.reviewStatus);
        card.setNextReviewDate(dto.nextReviewDate);
        card.setCreatedAt(dto.createdAt);
        card.setUpdatedAt(dto.updatedAt);
        return card;
    }

    private String formatFutureIso(int addHours) {
        Date target = new Date(System.currentTimeMillis() + addHours * 3600_000L);
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(target);
    }

    private Flashcard mapCursor(Cursor c) {
        Flashcard card = new Flashcard();
        card.setId(c.getLong(0));
        card.setRemoteId(c.getString(1));
        card.setUserId(c.getString(2));
        card.setSubjectId(c.getLong(3));
        if (!c.isNull(4)) {
            card.setDocumentId(c.getLong(4));
        }
        card.setFrontContent(c.getString(5));
        card.setBackContent(c.getString(6));
        card.setDifficulty(c.getString(7));
        card.setReviewStatus(c.getString(8));
        card.setNextReviewDate(c.getString(9));
        card.setCreatedAt(c.getString(10));
        card.setUpdatedAt(c.getString(11));
        return card;
    }
}
