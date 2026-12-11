package com.example.studyassistant.repositories;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.example.studyassistant.database.DatabaseHelper;
import com.example.studyassistant.models.DocumentItem;
import com.example.studyassistant.models.Exam;
import com.example.studyassistant.models.ExamQuestion;
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.network.ApiClient;
import com.example.studyassistant.network.ApiErrorParser;
import com.example.studyassistant.network.dto.ExamAndFlashcardDtos;
import com.example.studyassistant.utils.AppExecutors;
import com.example.studyassistant.utils.DateTimeUtils;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Repository quản lý Đề thi & Câu hỏi (Module 6):
 * CRUD SQLite trong Transaction + đồng bộ tạo đề, nộp bài, chấm điểm với
 * Backend FastAPI.
 */
public class ExamRepository {

    public static class ExamDetailBundle {
        public final Exam exam;
        public final List<ExamQuestion> questions;

        public ExamDetailBundle(Exam exam, List<ExamQuestion> questions) {
            this.exam = exam;
            this.questions = questions;
        }
    }

    private final DatabaseHelper dbHelper;
    private final ApiClient apiClient;
    private final SubjectRepository subjectRepository;
    private final AppExecutors executors;

    public ExamRepository(Context context) {
        Context appCtx = context.getApplicationContext();
        this.dbHelper = DatabaseHelper.getInstance(appCtx);
        this.apiClient = ApiClient.getInstance(appCtx);
        this.subjectRepository = new SubjectRepository(appCtx);
        this.executors = AppExecutors.getInstance();
    }

    public long saveExamWithQuestions(Exam exam, List<ExamQuestion> questions) {
        String now = DateTimeUtils.nowIsoString();
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        long examId;

        db.beginTransaction();
        try {
            ContentValues examVals = new ContentValues();
            examVals.put("remote_id", exam.getRemoteId());
            examVals.put("user_id", exam.getUserId());
            if (exam.getSubjectId() > 0) {
                examVals.put("subject_id", exam.getSubjectId());
            }
            examVals.put("title", exam.getTitle());
            examVals.put("exam_config_json", exam.getExamConfigJson());
            examVals.put("total_questions", questions != null ? questions.size() : exam.getTotalQuestions());
            examVals.put("correct_count", exam.getCorrectCount());
            if (exam.getScore() != null) {
                examVals.put("score", exam.getScore());
            }
            examVals.put("duration", exam.getDuration());
            examVals.put("status", exam.getStatus() != null ? exam.getStatus() : "CREATED");
            examVals.put("created_at", exam.getCreatedAt() != null ? exam.getCreatedAt() : now);
            examVals.put("submitted_at", exam.getSubmittedAt());

            examId = db.insert(DatabaseHelper.TABLE_EXAMS, null, examVals);

            if (examId != -1 && questions != null) {
                for (ExamQuestion q : questions) {
                    insertQuestionRow(db, examId, q);
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return examId;
    }

    public Exam getExamById(long examId, String userId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT id, remote_id, user_id, subject_id, title, exam_config_json, "
                + "total_questions, correct_count, score, duration, status, created_at, submitted_at "
                + "FROM " + DatabaseHelper.TABLE_EXAMS
                + " WHERE id = ? AND user_id = ? LIMIT 1";
        try (Cursor c = db.rawQuery(sql, new String[] { String.valueOf(examId), userId })) {
            if (c.moveToFirst()) {
                return mapExamCursor(c);
            }
        }
        return null;
    }

    public List<Exam> getExamsForUser(String userId, Long subjectId) {
        List<Exam> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql;
        String[] args;
        if (subjectId != null && subjectId > 0) {
            sql = "SELECT id, remote_id, user_id, subject_id, title, exam_config_json, "
                    + "total_questions, correct_count, score, duration, status, created_at, submitted_at "
                    + "FROM " + DatabaseHelper.TABLE_EXAMS
                    + " WHERE user_id = ? AND subject_id = ? ORDER BY id DESC";
            args = new String[] { userId, String.valueOf(subjectId) };
        } else {
            sql = "SELECT id, remote_id, user_id, subject_id, title, exam_config_json, "
                    + "total_questions, correct_count, score, duration, status, created_at, submitted_at "
                    + "FROM " + DatabaseHelper.TABLE_EXAMS
                    + " WHERE user_id = ? ORDER BY id DESC";
            args = new String[] { userId };
        }

        try (Cursor c = db.rawQuery(sql, args)) {
            while (c.moveToNext()) {
                list.add(mapExamCursor(c));
            }
        }
        return list;
    }

    public List<ExamQuestion> getQuestionsForExam(long examId) {
        List<ExamQuestion> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT id, remote_id, exam_id, question_text, question_type, options_json, "
                + "correct_answer, user_answer, is_correct, ai_feedback, explanation, "
                + "difficulty, source_document, source_page "
                + "FROM " + DatabaseHelper.TABLE_EXAM_QUESTIONS
                + " WHERE exam_id = ? ORDER BY id ASC";
        try (Cursor c = db.rawQuery(sql, new String[] { String.valueOf(examId) })) {
            while (c.moveToNext()) {
                list.add(mapQuestionCursor(c));
            }
        }
        return list;
    }

    /**
     * Gọi POST /api/exams/generate sinh đề thi từ tài liệu thực tế và lưu vào
     * SQLite.
     */
    public void generateExamSynced(
            String userId,
            Subject localSubject,
            List<DocumentItem> selectedDocs,
            String topic,
            int numQuestions,
            String difficulty,
            List<String> questionTypes,
            int durationMinutes,
            String customTitle,
            ApiCallback<ExamDetailBundle> callback) {
        executors.executeNetwork(() -> {
            if (localSubject == null || localSubject.getRemoteId() == null
                    || localSubject.getRemoteId().isEmpty()) {
                executors.postMain(() -> callback.onError(400,
                        "Môn học chưa được đồng bộ lên Backend."));
                return;
            }
            long remoteSubjectId;
            try {
                remoteSubjectId = Long.parseLong(localSubject.getRemoteId());
            } catch (NumberFormatException e) {
                executors.postMain(() -> callback.onError(400, "Mã môn học máy chủ không hợp lệ."));
                return;
            }

            List<Long> remoteDocIds = null;
            if (selectedDocs != null && !selectedDocs.isEmpty()) {
                remoteDocIds = new ArrayList<>();
                for (DocumentItem d : selectedDocs) {
                    if (d.getRemoteId() != null && !d.getRemoteId().isEmpty()) {
                        try {
                            remoteDocIds.add(Long.parseLong(d.getRemoteId()));
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
            }

            String cleanedTopic = (topic != null && !topic.trim().isEmpty()) ? topic.trim() : null;
            String cleanedTitle = (customTitle != null && !customTitle.trim().isEmpty())
                    ? customTitle.trim()
                    : null;

            ExamAndFlashcardDtos.ExamGenerateRequest payload = new ExamAndFlashcardDtos.ExamGenerateRequest(
                    remoteSubjectId,
                    remoteDocIds,
                    cleanedTopic,
                    numQuestions,
                    difficulty,
                    questionTypes,
                    durationMinutes,
                    cleanedTitle);

            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/exams/generate"))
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

                ExamAndFlashcardDtos.ExamTakingDetailResponse dto = apiClient.getGson()
                        .fromJson(raw, ExamAndFlashcardDtos.ExamTakingDetailResponse.class);
                if (dto == null || dto.exam == null || dto.questions == null) {
                    executors.postMain(() -> callback.onError(resp.code(),
                            "Dữ liệu đề thi trả về từ máy chủ không hợp lệ."));
                    return;
                }

                ExamDetailBundle bundle = persistGeneratedExam(userId, localSubject.getId(), dto);
                executors.postMain(() -> callback.onSuccess(bundle));
            } catch (Exception e) {
                String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                executors.postMain(() -> callback.onError(-1, err));
            }
        });
    }

    /**
     * Nộp bài thi lên POST /api/exams/{id}/submit, nhận kết quả chấm điểm và cập
     * nhật SQLite.
     */
    public void submitExamSynced(
            Exam localExam,
            String userId,
            List<ExamQuestion> questions,
            Map<Long, String> answersByLocalQid,
            int timeSpentSeconds,
            ApiCallback<ExamDetailBundle> callback) {
        executors.executeNetwork(() -> {
            if (localExam == null || localExam.getRemoteId() == null
                    || localExam.getRemoteId().isEmpty()) {
                executors.postMain(() -> callback.onError(400,
                        "Đề thi chưa có mã đồng bộ từ Backend."));
                return;
            }

            List<ExamAndFlashcardDtos.AnswerSubmissionItem> answerItems = new ArrayList<>();
            for (ExamQuestion q : questions) {
                if (q.getRemoteId() == null || q.getRemoteId().isEmpty())
                    continue;
                try {
                    long remoteQid = Long.parseLong(q.getRemoteId());
                    String ans = answersByLocalQid.get(q.getId());
                    answerItems.add(new ExamAndFlashcardDtos.AnswerSubmissionItem(
                            remoteQid, ans != null ? ans : ""));
                } catch (NumberFormatException ignored) {
                }
            }

            ExamAndFlashcardDtos.ExamSubmitRequest payload = new ExamAndFlashcardDtos.ExamSubmitRequest(answerItems,
                    timeSpentSeconds);
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/exams/" + localExam.getRemoteId() + "/submit"))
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

                ExamAndFlashcardDtos.ExamResultResponse dto = apiClient.getGson()
                        .fromJson(raw, ExamAndFlashcardDtos.ExamResultResponse.class);
                if (dto == null || dto.exam == null) {
                    executors.postMain(() -> callback.onError(resp.code(),
                            "Dữ liệu kết quả chấm bài không hợp lệ."));
                    return;
                }

                ExamDetailBundle updated = persistGradedExamResult(localExam.getId(), userId, dto);
                executors.postMain(() -> callback.onSuccess(updated));
            } catch (Exception e) {
                String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                executors.postMain(() -> callback.onError(-1, err));
            }
        });
    }

    /**
     * Đồng bộ câu hỏi đề thi chưa nộp từ GET /api/exams/{id} nếu cục bộ chưa có đủ
     * câu hỏi.
     */
    public void loadExamForTakingSynced(
            long localExamId, String userId, boolean isRemoteSession,
            ApiCallback<ExamDetailBundle> callback) {
        executors.executeNetwork(() -> {
            Exam exam = getExamById(localExamId, userId);
            if (exam == null) {
                executors.postMain(() -> callback.onError(404, "Không tìm thấy đề thi."));
                return;
            }
            List<ExamQuestion> existingQs = getQuestionsForExam(localExamId);
            if (!existingQs.isEmpty() || !isRemoteSession
                    || exam.getRemoteId() == null || exam.getRemoteId().isEmpty()) {
                executors.postMain(() -> callback.onSuccess(new ExamDetailBundle(exam, existingQs)));
                return;
            }

            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/exams/" + exam.getRemoteId()))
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
                ExamAndFlashcardDtos.ExamTakingDetailResponse dto = apiClient.getGson()
                        .fromJson(raw, ExamAndFlashcardDtos.ExamTakingDetailResponse.class);
                if (dto != null && dto.questions != null) {
                    ExamDetailBundle bundle = persistGeneratedExam(userId, exam.getSubjectId(), dto);
                    executors.postMain(() -> callback.onSuccess(bundle));
                } else {
                    executors.postMain(() -> callback.onSuccess(new ExamDetailBundle(exam, existingQs)));
                }
            } catch (Exception e) {
                String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                executors.postMain(() -> callback.onError(-1, err));
            }
        });
    }

    /**
     * Lấy kết quả & giải thích đề thi đã nộp (ưu tiên đồng bộ từ GET
     * /api/exams/{id}/result nếu online).
     */
    public void loadExamResultSynced(
            long localExamId, String userId, boolean isRemoteSession,
            ApiCallback<ExamDetailBundle> callback) {
        executors.executeNetwork(() -> {
            Exam exam = getExamById(localExamId, userId);
            if (exam == null) {
                executors.postMain(() -> callback.onError(404, "Không tìm thấy đề thi."));
                return;
            }
            List<ExamQuestion> existingQs = getQuestionsForExam(localExamId);
            if (!isRemoteSession || exam.getRemoteId() == null || exam.getRemoteId().isEmpty()) {
                executors.postMain(() -> callback.onSuccess(new ExamDetailBundle(exam, existingQs)));
                return;
            }

            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/exams/" + exam.getRemoteId() + "/result"))
                    .get()
                    .build();
            try (Response resp = apiClient.getHttpClient().newCall(req).execute()) {
                ResponseBody body = resp.body();
                String raw = body != null ? body.string() : "";
                if (!resp.isSuccessful()) {
                    if (!existingQs.isEmpty()) {
                        executors.postMain(() -> callback.onSuccess(new ExamDetailBundle(exam, existingQs)));
                        return;
                    }
                    int code = resp.code();
                    String err = ApiErrorParser.parseHttpError(code, raw);
                    executors.postMain(() -> callback.onError(code, err));
                    return;
                }
                ExamAndFlashcardDtos.ExamResultResponse dto = apiClient.getGson()
                        .fromJson(raw, ExamAndFlashcardDtos.ExamResultResponse.class);
                ExamDetailBundle updated = persistGradedExamResult(localExamId, userId, dto);
                executors.postMain(() -> callback.onSuccess(updated));
            } catch (Exception e) {
                if (!existingQs.isEmpty()) {
                    executors.postMain(() -> callback.onSuccess(new ExamDetailBundle(exam, existingQs)));
                } else {
                    String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                    executors.postMain(() -> callback.onError(-1, err));
                }
            }
        });
    }

    /**
     * Đồng bộ danh sách lịch sử đề thi từ GET /api/exams về SQLite cục bộ.
     */
    public void syncExamsFromBackend(String userId, Long filterLocalSubjectId,
            ApiCallback<List<Exam>> callback) {
        executors.executeNetwork(() -> {
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/exams"))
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
                Type listType = new TypeToken<List<ExamAndFlashcardDtos.ExamSummaryDto>>() {
                }.getType();
                List<ExamAndFlashcardDtos.ExamSummaryDto> remoteList = apiClient.getGson().fromJson(raw, listType);
                if (remoteList != null) {
                    reconcileRemoteExamSummaries(userId, remoteList);
                }
                List<Exam> updated = getExamsForUser(userId, filterLocalSubjectId);
                executors.postMain(() -> callback.onSuccess(updated));
            } catch (Exception e) {
                String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                executors.postMain(() -> callback.onError(-1, err));
            }
        });
    }

    private ExamDetailBundle persistGeneratedExam(
            String userId, long localSubjectId, ExamAndFlashcardDtos.ExamTakingDetailResponse dto) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        String remoteExamId = String.valueOf(dto.exam.id);
        Long existingExamId = findLocalExamIdByRemoteId(db, userId, remoteExamId);

        db.beginTransaction();
        long localExamId;
        try {
            ContentValues ev = new ContentValues();
            ev.put("remote_id", remoteExamId);
            ev.put("subject_id", localSubjectId);
            ev.put("title", dto.exam.title);
            ev.put("total_questions", dto.exam.totalQuestions);
            ev.put("correct_count", dto.exam.correctCount);
            if (dto.exam.score != null) {
                ev.put("score", dto.exam.score);
            }
            ev.put("duration", dto.exam.durationMinutes);
            ev.put("status", dto.exam.status != null ? dto.exam.status : "CREATED");
            ev.put("submitted_at", dto.exam.submittedAt);

            if (existingExamId != null) {
                localExamId = existingExamId;
                db.update(DatabaseHelper.TABLE_EXAMS, ev,
                        "id = ? AND user_id = ?",
                        new String[] { String.valueOf(localExamId), userId });
                db.delete(DatabaseHelper.TABLE_EXAM_QUESTIONS,
                        "exam_id = ?", new String[] { String.valueOf(localExamId) });
            } else {
                ev.put("user_id", userId);
                ev.put("created_at", dto.exam.createdAt != null
                        ? dto.exam.createdAt
                        : DateTimeUtils.nowIsoString());
                localExamId = db.insert(DatabaseHelper.TABLE_EXAMS, null, ev);
            }

            if (dto.questions != null) {
                for (ExamAndFlashcardDtos.ExamQuestionForTakingDto qDto : dto.questions) {
                    ExamQuestion q = new ExamQuestion();
                    q.setRemoteId(String.valueOf(qDto.questionId));
                    q.setQuestionText(qDto.questionText);
                    q.setQuestionType(qDto.questionType);
                    q.setOptionsJson(apiClient.getGson().toJson(
                            qDto.options != null ? qDto.options : new ArrayList<>()));
                    q.setDifficulty(qDto.difficulty);
                    insertQuestionRow(db, localExamId, q);
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return new ExamDetailBundle(getExamById(localExamId, userId), getQuestionsForExam(localExamId));
    }

    private ExamDetailBundle persistGradedExamResult(
            long localExamId, String userId, ExamAndFlashcardDtos.ExamResultResponse dto) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues ev = new ContentValues();
            ev.put("correct_count", dto.exam.correctCount);
            if (dto.exam.score != null) {
                ev.put("score", dto.exam.score);
            }
            ev.put("status", dto.exam.status != null ? dto.exam.status : "SUBMITTED");
            ev.put("submitted_at", dto.exam.submittedAt != null
                    ? dto.exam.submittedAt
                    : DateTimeUtils.nowIsoString());
            db.update(DatabaseHelper.TABLE_EXAMS, ev,
                    "id = ? AND user_id = ?",
                    new String[] { String.valueOf(localExamId), userId });

            Map<String, Long> localQidByRemote = new HashMap<>();
            try (Cursor c = db.rawQuery(
                    "SELECT id, remote_id FROM " + DatabaseHelper.TABLE_EXAM_QUESTIONS
                            + " WHERE exam_id = ?",
                    new String[] { String.valueOf(localExamId) })) {
                while (c.moveToNext()) {
                    if (c.getString(1) != null) {
                        localQidByRemote.put(c.getString(1), c.getLong(0));
                    }
                }
            }

            if (dto.questions != null) {
                for (ExamAndFlashcardDtos.ExamQuestionGradedDto gDto : dto.questions) {
                    String rQid = String.valueOf(gDto.questionId);
                    ContentValues qv = new ContentValues();
                    qv.put("remote_id", rQid);
                    qv.put("exam_id", localExamId);
                    qv.put("question_text", gDto.questionText);
                    qv.put("question_type", gDto.questionType);
                    qv.put("options_json", apiClient.getGson().toJson(
                            gDto.options != null ? gDto.options : new ArrayList<>()));
                    qv.put("correct_answer", gDto.correctAnswer);
                    qv.put("user_answer", gDto.userAnswer);
                    qv.put("is_correct", Boolean.TRUE.equals(gDto.isCorrect) ? 1 : 0);
                    qv.put("ai_feedback", gDto.aiFeedback);
                    qv.put("explanation", gDto.explanation);
                    qv.put("difficulty", gDto.difficulty);
                    qv.put("source_document", gDto.sourceDocument);
                    qv.put("source_page", gDto.sourcePage != null ? gDto.sourcePage : 0);

                    Long existingQid = localQidByRemote.get(rQid);
                    if (existingQid != null) {
                        db.update(DatabaseHelper.TABLE_EXAM_QUESTIONS, qv,
                                "id = ?", new String[] { String.valueOf(existingQid) });
                    } else {
                        db.insert(DatabaseHelper.TABLE_EXAM_QUESTIONS, null, qv);
                    }
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return new ExamDetailBundle(getExamById(localExamId, userId), getQuestionsForExam(localExamId));
    }

    private void reconcileRemoteExamSummaries(
            String userId, List<ExamAndFlashcardDtos.ExamSummaryDto> remoteList) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        Set<String> activeRemoteIds = new HashSet<>();

        db.beginTransaction();
        try {
            for (ExamAndFlashcardDtos.ExamSummaryDto dto : remoteList) {
                String remoteId = String.valueOf(dto.id);
                activeRemoteIds.add(remoteId);
                Long localSubjectId = subjectRepository.findLocalIdByRemoteId(
                        userId, String.valueOf(dto.subjectId));
                if (localSubjectId == null) {
                    continue;
                }

                Long existingId = findLocalExamIdByRemoteId(db, userId, remoteId);
                ContentValues cv = new ContentValues();
                cv.put("remote_id", remoteId);
                cv.put("subject_id", localSubjectId);
                cv.put("title", dto.title);
                cv.put("total_questions", dto.totalQuestions);
                cv.put("correct_count", dto.correctCount);
                if (dto.score != null) {
                    cv.put("score", dto.score);
                }
                cv.put("duration", dto.durationMinutes);
                cv.put("status", dto.status);
                cv.put("submitted_at", dto.submittedAt);

                if (existingId != null) {
                    db.update(DatabaseHelper.TABLE_EXAMS, cv,
                            "id = ? AND user_id = ?",
                            new String[] { String.valueOf(existingId), userId });
                } else {
                    cv.put("user_id", userId);
                    cv.put("created_at", dto.createdAt != null
                            ? dto.createdAt
                            : DateTimeUtils.nowIsoString());
                    db.insert(DatabaseHelper.TABLE_EXAMS, null, cv);
                }
            }

            List<Long> removedIds = new ArrayList<>();
            try (Cursor c = db.rawQuery(
                    "SELECT id, remote_id FROM " + DatabaseHelper.TABLE_EXAMS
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
                db.delete(DatabaseHelper.TABLE_EXAMS, "id = ?", new String[] { String.valueOf(remId) });
            }

            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private void insertQuestionRow(SQLiteDatabase db, long localExamId, ExamQuestion q) {
        ContentValues qVals = new ContentValues();
        qVals.put("remote_id", q.getRemoteId());
        qVals.put("exam_id", localExamId);
        qVals.put("question_text", q.getQuestionText());
        qVals.put("question_type", q.getQuestionType());
        qVals.put("options_json", q.getOptionsJson());
        qVals.put("correct_answer", q.getCorrectAnswer());
        qVals.put("user_answer", q.getUserAnswer());
        qVals.put("is_correct", q.isCorrect() ? 1 : 0);
        qVals.put("ai_feedback", q.getAiFeedback());
        qVals.put("explanation", q.getExplanation());
        qVals.put("difficulty", q.getDifficulty());
        qVals.put("source_document", q.getSourceDocument());
        qVals.put("source_page", q.getSourcePage());
        db.insert(DatabaseHelper.TABLE_EXAM_QUESTIONS, null, qVals);
    }

    private Long findLocalExamIdByRemoteId(SQLiteDatabase db, String userId, String remoteId) {
        try (Cursor c = db.rawQuery(
                "SELECT id FROM " + DatabaseHelper.TABLE_EXAMS
                        + " WHERE user_id = ? AND remote_id = ? LIMIT 1",
                new String[] { userId, remoteId })) {
            if (c.moveToFirst()) {
                return c.getLong(0);
            }
        }
        return null;
    }

    private Exam mapExamCursor(Cursor c) {
        Exam e = new Exam();
        e.setId(c.getLong(0));
        e.setRemoteId(c.getString(1));
        e.setUserId(c.getString(2));
        e.setSubjectId(c.getLong(3));
        e.setTitle(c.getString(4));
        e.setExamConfigJson(c.getString(5));
        e.setTotalQuestions(c.getInt(6));
        e.setCorrectCount(c.getInt(7));
        if (!c.isNull(8)) {
            e.setScore(c.getDouble(8));
        }
        e.setDuration(c.getInt(9));
        e.setStatus(c.getString(10));
        e.setCreatedAt(c.getString(11));
        e.setSubmittedAt(c.getString(12));
        return e;
    }

    private ExamQuestion mapQuestionCursor(Cursor c) {
        ExamQuestion q = new ExamQuestion();
        q.setId(c.getLong(0));
        q.setRemoteId(c.getString(1));
        q.setExamId(c.getLong(2));
        q.setQuestionText(c.getString(3));
        q.setQuestionType(c.getString(4));
        q.setOptionsJson(c.getString(5));
        q.setCorrectAnswer(c.getString(6));
        q.setUserAnswer(c.getString(7));
        q.setCorrect(c.getInt(8) == 1);
        q.setAiFeedback(c.getString(9));
        q.setExplanation(c.getString(10));
        q.setDifficulty(c.getString(11));
        q.setSourceDocument(c.getString(12));
        q.setSourcePage(c.getInt(13));
        return q;
    }
}
