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
import com.example.studyassistant.network.dto.ProgressDtos;
import com.example.studyassistant.utils.AppExecutors;
import com.example.studyassistant.utils.DateTimeUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Repository tổng hợp số liệu thống kê thực tế cho Dashboard và Tiến độ học tập (Module 8).
 * Đồng bộ trực tiếp với /api/progress/* khi trực tuyến và tính toán chuẩn từ SQLite khi ngoại tuyến.
 * Tuyệt đối không sinh dữ liệu giả lập.
 */
public class LearningStatsRepository {

    public static class WeakTopicStat {
        public final String topic;
        public final int wrongCount;

        public WeakTopicStat(String topic, int wrongCount) {
            this.topic = topic;
            this.wrongCount = wrongCount;
        }
    }

    public static class OverviewStats {
        public final int totalSubjects;
        public final int totalDocuments;
        public final int completedDocuments;
        public final int completedExams;
        public final Double averageScore;
        public final Double accuracyRate;
        public final int flashcardsStudied;
        public final int totalFlashcards;
        public final int questionsAsked;
        public final List<WeakTopicStat> weakTopics;

        public OverviewStats(int totalSubjects, int totalDocuments, int completedDocuments,
                             int completedExams, Double averageScore, Double accuracyRate,
                             int flashcardsStudied, int totalFlashcards, int questionsAsked,
                             List<WeakTopicStat> weakTopics) {
            this.totalSubjects = totalSubjects;
            this.totalDocuments = totalDocuments;
            this.completedDocuments = completedDocuments;
            this.completedExams = completedExams;
            this.averageScore = averageScore;
            this.accuracyRate = accuracyRate;
            this.flashcardsStudied = flashcardsStudied;
            this.totalFlashcards = totalFlashcards;
            this.questionsAsked = questionsAsked;
            this.weakTopics = weakTopics != null ? weakTopics : Collections.emptyList();
        }
    }

    public static class SubjectProgressStat {
        public final String subjectName;
        public final int documentCount;
        public final int completedExams;
        public final Double averageScore;
        public final Double accuracyRate;
        public final int flashcardsTotal;
        public final int flashcardsRemembered;
        public final List<String> weakTopics;

        public SubjectProgressStat(String subjectName, int documentCount, int completedExams,
                                   Double averageScore, Double accuracyRate,
                                   int flashcardsTotal, int flashcardsRemembered,
                                   List<String> weakTopics) {
            this.subjectName = subjectName;
            this.documentCount = documentCount;
            this.completedExams = completedExams;
            this.averageScore = averageScore;
            this.accuracyRate = accuracyRate;
            this.flashcardsTotal = flashcardsTotal;
            this.flashcardsRemembered = flashcardsRemembered;
            this.weakTopics = weakTopics != null ? weakTopics : Collections.emptyList();
        }
    }

    public static class ActivityItem {
        public final String activityType;
        public final String title;
        public final String detail;
        public final String createdAt;

        public ActivityItem(String activityType, String title, String detail, String createdAt) {
            this.activityType = activityType;
            this.title = title;
            this.detail = detail;
            this.createdAt = createdAt;
        }
    }

    private final DatabaseHelper dbHelper;
    private final ApiClient apiClient;
    private final AppExecutors executors;

    public LearningStatsRepository(Context context) {
        Context appCtx = context.getApplicationContext();
        this.dbHelper = DatabaseHelper.getInstance(appCtx);
        this.apiClient = ApiClient.getInstance(appCtx);
        this.executors = AppExecutors.getInstance();
    }

    /**
     * Đọc tổng quan học tập thực tế trực tiếp từ SQLite cục bộ.
     */
    public OverviewStats loadRealOverview(String userId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();

        int subjects = querySingleInt(db,
                "SELECT COUNT(*) FROM " + DatabaseHelper.TABLE_SUBJECTS + " WHERE user_id = ?",
                new String[]{userId});

        int documents = querySingleInt(db,
                "SELECT COUNT(*) FROM " + DatabaseHelper.TABLE_DOCUMENTS + " WHERE user_id = ?",
                new String[]{userId});

        int completedDocs = querySingleInt(db,
                "SELECT COUNT(*) FROM " + DatabaseHelper.TABLE_DOCUMENTS
                        + " WHERE user_id = ? AND processing_status = ?",
                new String[]{userId, DocumentItem.STATUS_COMPLETED});

        int completedExams = querySingleInt(db,
                "SELECT COUNT(*) FROM " + DatabaseHelper.TABLE_EXAMS
                        + " WHERE user_id = ? AND submitted_at IS NOT NULL",
                new String[]{userId});

        Double avgScore = null;
        Double accuracyRate = null;
        if (completedExams > 0) {
            try (Cursor c = db.rawQuery(
                    "SELECT AVG(score), SUM(total_questions), SUM(correct_count) FROM "
                            + DatabaseHelper.TABLE_EXAMS
                            + " WHERE user_id = ? AND submitted_at IS NOT NULL",
                    new String[]{userId})) {
                if (c.moveToFirst()) {
                    if (!c.isNull(0)) {
                        avgScore = Math.round(c.getDouble(0) * 100.0) / 100.0;
                    }
                    int totQ = c.getInt(1);
                    int totC = c.getInt(2);
                    if (totQ > 0) {
                        accuracyRate = Math.round((totC * 10000.0) / totQ) / 100.0;
                    }
                }
            }
        }

        int totalFlashcards = querySingleInt(db,
                "SELECT COUNT(*) FROM " + DatabaseHelper.TABLE_FLASHCARDS + " WHERE user_id = ?",
                new String[]{userId});

        int flashcardsStudied = querySingleInt(db,
                "SELECT COUNT(*) FROM " + DatabaseHelper.TABLE_FLASHCARDS
                        + " WHERE user_id = ? AND review_status != ?",
                new String[]{userId, Flashcard.STATUS_NEW});

        int questionsAsked = querySingleInt(db,
                "SELECT COUNT(m.id) FROM " + DatabaseHelper.TABLE_MESSAGES + " m "
                        + "INNER JOIN " + DatabaseHelper.TABLE_CONVERSATIONS + " c "
                        + "ON m.conversation_id = c.id WHERE c.user_id = ? AND m.sender = 'USER'",
                new String[]{userId});

        List<WeakTopicStat> weakTopics = new ArrayList<>();
        String weakSql = "SELECT COALESCE(q.source_document, 'Kiến thức cần củng cố'), COUNT(q.id) AS cnt "
                + "FROM " + DatabaseHelper.TABLE_EXAM_QUESTIONS + " q "
                + "INNER JOIN " + DatabaseHelper.TABLE_EXAMS + " e ON q.exam_id = e.id "
                + "WHERE e.user_id = ? AND e.submitted_at IS NOT NULL AND q.is_correct = 0 "
                + "GROUP BY COALESCE(q.source_document, 'Kiến thức cần củng cố') "
                + "ORDER BY cnt DESC LIMIT 6";
        try (Cursor c = db.rawQuery(weakSql, new String[]{userId})) {
            while (c.moveToNext()) {
                String label = c.getString(0);
                int cnt = c.getInt(1);
                if (label != null && !label.trim().isEmpty() && cnt > 0) {
                    weakTopics.add(new WeakTopicStat(label, cnt));
                }
            }
        }

        return new OverviewStats(
                subjects,
                documents,
                completedDocs,
                completedExams,
                avgScore,
                accuracyRate,
                flashcardsStudied,
                totalFlashcards,
                questionsAsked,
                weakTopics
        );
    }

    /**
     * Đồng bộ Overview từ GET /api/progress/overview (hoặc đọc SQLite khi ngoại tuyến).
     */
    public void fetchOverviewSynced(String userId, boolean isRemoteSession,
                                    ApiCallback<OverviewStats> callback) {
        executors.executeNetwork(() -> {
            if (!isRemoteSession) {
                OverviewStats local = loadRealOverview(userId);
                executors.postMain(() -> callback.onSuccess(local));
                return;
            }
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/progress/overview"))
                    .get()
                    .build();
            try (Response resp = apiClient.getHttpClient().newCall(req).execute()) {
                ResponseBody body = resp.body();
                String raw = body != null ? body.string() : "";
                if (!resp.isSuccessful()) {
                    OverviewStats local = loadRealOverview(userId);
                    executors.postMain(() -> callback.onSuccess(local));
                    return;
                }
                ProgressDtos.ProgressOverviewDto dto = apiClient.getGson()
                        .fromJson(raw, ProgressDtos.ProgressOverviewDto.class);
                List<WeakTopicStat> weak = new ArrayList<>();
                if (dto.weakTopics != null) {
                    for (ProgressDtos.WeakTopicDto w : dto.weakTopics) {
                        if (w.topic != null && !w.topic.trim().isEmpty()) {
                            weak.add(new WeakTopicStat(w.topic, w.wrongCount));
                        }
                    }
                }
                OverviewStats remoteStats = new OverviewStats(
                        dto.totalSubjects,
                        dto.totalDocuments,
                        dto.completedDocuments,
                        dto.completedExams,
                        dto.averageScore,
                        dto.accuracyRate,
                        dto.flashcardsStudied,
                        dto.totalFlashcards,
                        dto.totalQuestionsAsked,
                        weak
                );
                executors.postMain(() -> callback.onSuccess(remoteStats));
            } catch (Exception e) {
                OverviewStats local = loadRealOverview(userId);
                executors.postMain(() -> callback.onSuccess(local));
            }
        });
    }

    /**
     * Tính toán tiến độ của 1 môn học từ SQLite cục bộ và lưu cache vào bảng study_progress.
     */
    public SubjectProgressStat loadLocalSubjectProgress(String userId, Subject subject) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        String sid = String.valueOf(subject.getId());

        int docCount = querySingleInt(db,
                "SELECT COUNT(*) FROM " + DatabaseHelper.TABLE_DOCUMENTS
                        + " WHERE user_id = ? AND subject_id = ?",
                new String[]{userId, sid});

        int completedExams = querySingleInt(db,
                "SELECT COUNT(*) FROM " + DatabaseHelper.TABLE_EXAMS
                        + " WHERE user_id = ? AND subject_id = ? AND submitted_at IS NOT NULL",
                new String[]{userId, sid});

        Double avgScore = null;
        Double accRate = null;
        int totalQ = 0;
        int totalC = 0;
        if (completedExams > 0) {
            try (Cursor c = db.rawQuery(
                    "SELECT AVG(score), SUM(total_questions), SUM(correct_count) FROM "
                            + DatabaseHelper.TABLE_EXAMS
                            + " WHERE user_id = ? AND subject_id = ? AND submitted_at IS NOT NULL",
                    new String[]{userId, sid})) {
                if (c.moveToFirst()) {
                    if (!c.isNull(0)) {
                        avgScore = Math.round(c.getDouble(0) * 100.0) / 100.0;
                    }
                    totalQ = c.getInt(1);
                    totalC = c.getInt(2);
                    if (totalQ > 0) {
                        accRate = Math.round((totalC * 10000.0) / totalQ) / 100.0;
                    }
                }
            }
        }

        int fcTotal = querySingleInt(db,
                "SELECT COUNT(*) FROM " + DatabaseHelper.TABLE_FLASHCARDS
                        + " WHERE user_id = ? AND subject_id = ?",
                new String[]{userId, sid});
        int fcRemembered = querySingleInt(db,
                "SELECT COUNT(*) FROM " + DatabaseHelper.TABLE_FLASHCARDS
                        + " WHERE user_id = ? AND subject_id = ? AND review_status = ?",
                new String[]{userId, sid, Flashcard.STATUS_REMEMBERED});

        List<String> weakList = new ArrayList<>();
        String weakSql = "SELECT COALESCE(q.source_document, 'Câu trả lời sai'), COUNT(q.id) AS cnt "
                + "FROM " + DatabaseHelper.TABLE_EXAM_QUESTIONS + " q "
                + "INNER JOIN " + DatabaseHelper.TABLE_EXAMS + " e ON q.exam_id = e.id "
                + "WHERE e.user_id = ? AND e.subject_id = ? AND e.submitted_at IS NOT NULL AND q.is_correct = 0 "
                + "GROUP BY COALESCE(q.source_document, 'Câu trả lời sai') ORDER BY cnt DESC LIMIT 5";
        try (Cursor c = db.rawQuery(weakSql, new String[]{userId, sid})) {
            while (c.moveToNext()) {
                weakList.add(c.getString(0) + " (" + c.getInt(1) + " câu sai)");
            }
        }

        // Lưu cập nhật vào bảng study_progress (Module 8 schema)
        upsertStudyProgressRow(db, userId, subject.getId(), totalQ, totalC);

        return new SubjectProgressStat(
                subject.getName(), docCount, completedExams, avgScore, accRate,
                fcTotal, fcRemembered, weakList);
    }

    public void fetchSubjectProgressSynced(
            Subject subject, String userId, boolean isRemoteSession,
            ApiCallback<SubjectProgressStat> callback) {
        executors.executeNetwork(() -> {
            if (!isRemoteSession || subject.getRemoteId() == null || subject.getRemoteId().isEmpty()) {
                SubjectProgressStat local = loadLocalSubjectProgress(userId, subject);
                executors.postMain(() -> callback.onSuccess(local));
                return;
            }
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/progress/subjects/" + subject.getRemoteId()))
                    .get()
                    .build();
            try (Response resp = apiClient.getHttpClient().newCall(req).execute()) {
                ResponseBody body = resp.body();
                String raw = body != null ? body.string() : "";
                if (!resp.isSuccessful()) {
                    SubjectProgressStat local = loadLocalSubjectProgress(userId, subject);
                    executors.postMain(() -> callback.onSuccess(local));
                    return;
                }
                ProgressDtos.SubjectProgressDto dto = apiClient.getGson()
                        .fromJson(raw, ProgressDtos.SubjectProgressDto.class);
                loadLocalSubjectProgress(userId, subject);
                SubjectProgressStat stat = new SubjectProgressStat(
                        dto.subjectName != null ? dto.subjectName : subject.getName(),
                        dto.documentCount,
                        dto.completedExams,
                        dto.averageScore,
                        dto.accuracyRate,
                        dto.flashcardsTotal,
                        dto.flashcardsRemembered,
                        dto.weakTopics
                );
                executors.postMain(() -> callback.onSuccess(stat));
            } catch (Exception e) {
                SubjectProgressStat local = loadLocalSubjectProgress(userId, subject);
                executors.postMain(() -> callback.onSuccess(local));
            }
        });
    }

    /**
     * Lịch sử hoạt động học tập tổng hợp từ SQLite cục bộ (dùng khi ngoại tuyến).
     */
    public List<ActivityItem> loadLocalActivityHistory(String userId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String unionSql = "SELECT * FROM ("
                + "SELECT 'DOCUMENT_UPLOAD' AS type, 'Tải tài liệu: ' || file_name AS title, "
                + "'Trạng thái: ' || processing_status AS detail, uploaded_at AS ts "
                + "FROM " + DatabaseHelper.TABLE_DOCUMENTS + " WHERE user_id = ? "
                + "UNION ALL "
                + "SELECT 'SUMMARY' AS type, title, 'Chế độ: ' || summary_type AS detail, created_at AS ts "
                + "FROM " + DatabaseHelper.TABLE_SUMMARIES + " WHERE user_id = ? "
                + "UNION ALL "
                + "SELECT 'EXAM' AS type, title, "
                + "'Điểm: ' || COALESCE(CAST(score AS TEXT), 'Chưa nộp') || ' (' || correct_count || '/' || total_questions || ' câu)' AS detail, "
                + "COALESCE(submitted_at, created_at) AS ts "
                + "FROM " + DatabaseHelper.TABLE_EXAMS + " WHERE user_id = ? "
                + "UNION ALL "
                + "SELECT 'CHAT' AS type, 'Hỏi đáp AI: ' || title AS title, 'Phiên hội thoại RAG' AS detail, updated_at AS ts "
                + "FROM " + DatabaseHelper.TABLE_CONVERSATIONS + " WHERE user_id = ?"
                + ") ORDER BY ts DESC LIMIT 20";

        List<ActivityItem> items = new ArrayList<>();
        try (Cursor c = db.rawQuery(unionSql, new String[]{userId, userId, userId, userId})) {
            while (c.moveToNext()) {
                items.add(new ActivityItem(
                        c.getString(0),
                        c.getString(1),
                        c.getString(2),
                        c.getString(3)
                ));
            }
        }
        return items;
    }

    public void fetchActivityHistorySynced(
            String userId, boolean isRemoteSession, ApiCallback<List<ActivityItem>> callback) {
        executors.executeNetwork(() -> {
            if (!isRemoteSession) {
                List<ActivityItem> local = loadLocalActivityHistory(userId);
                executors.postMain(() -> callback.onSuccess(local));
                return;
            }
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/progress/history"))
                    .get()
                    .build();
            try (Response resp = apiClient.getHttpClient().newCall(req).execute()) {
                ResponseBody body = resp.body();
                String raw = body != null ? body.string() : "";
                if (!resp.isSuccessful()) {
                    int code = resp.code();
                    String err = ApiErrorParser.parseHttpError(code, raw);
                    List<ActivityItem> fallback = loadLocalActivityHistory(userId);
                    if (!fallback.isEmpty()) {
                        executors.postMain(() -> callback.onSuccess(fallback));
                    } else {
                        executors.postMain(() -> callback.onError(code, err));
                    }
                    return;
                }
                ProgressDtos.ProgressHistoryDto dto = apiClient.getGson()
                        .fromJson(raw, ProgressDtos.ProgressHistoryDto.class);
                List<ActivityItem> items = new ArrayList<>();
                if (dto != null && dto.recentActivities != null) {
                    for (ProgressDtos.ActivityHistoryDto a : dto.recentActivities) {
                        items.add(new ActivityItem(a.activityType, a.title, a.detail, a.createdAt));
                    }
                }
                executors.postMain(() -> callback.onSuccess(items));
            } catch (Exception e) {
                List<ActivityItem> local = loadLocalActivityHistory(userId);
                executors.postMain(() -> callback.onSuccess(local));
            }
        });
    }

    private void upsertStudyProgressRow(SQLiteDatabase db, String userId, long subjectId,
                                        int totalQuestions, int correctAnswers) {
        ContentValues cv = new ContentValues();
        cv.put("user_id", userId);
        cv.put("subject_id", subjectId);
        cv.put("total_questions", totalQuestions);
        cv.put("correct_answers", correctAnswers);
        cv.put("updated_at", DateTimeUtils.nowIsoString());
        db.insertWithOnConflict(DatabaseHelper.TABLE_STUDY_PROGRESS, null, cv,
                SQLiteDatabase.CONFLICT_REPLACE);
    }

    private int querySingleInt(SQLiteDatabase db, String sql, String[] args) {
        try (Cursor c = db.rawQuery(sql, args)) {
            if (c.moveToFirst()) {
                return c.getInt(0);
            }
        }
        return 0;
    }
}
