package com.example.studyassistant.repositories;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.example.studyassistant.database.DatabaseHelper;
import com.example.studyassistant.models.ChatMessage;
import com.example.studyassistant.models.Conversation;
import com.example.studyassistant.models.DocumentItem;
import com.example.studyassistant.models.Subject;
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
 * Repository quản lý Lịch sử Hội thoại và Tin nhắn AI RAG (Module 4 & Module 9),
 * hỗ trợ đồng bộ hai chiều với FastAPI Backend và lưu trữ offline trong SQLite.
 */
public class ConversationRepository {

    public static class ChatTurnResult {
        public final Conversation conversation;
        public final ChatMessage userMessage;
        public final ChatMessage aiMessage;

        public ChatTurnResult(Conversation conversation, ChatMessage userMessage, ChatMessage aiMessage) {
            this.conversation = conversation;
            this.userMessage = userMessage;
            this.aiMessage = aiMessage;
        }
    }

    private final DatabaseHelper dbHelper;
    private final ApiClient apiClient;
    private final SubjectRepository subjectRepository;
    private final DocumentRepository documentRepository;
    private final AppExecutors executors;

    public ConversationRepository(Context context) {
        Context appCtx = context.getApplicationContext();
        this.dbHelper = DatabaseHelper.getInstance(appCtx);
        this.apiClient = ApiClient.getInstance(appCtx);
        this.subjectRepository = new SubjectRepository(appCtx);
        this.documentRepository = new DocumentRepository(appCtx);
        this.executors = AppExecutors.getInstance();
    }

    public long createConversation(String userId, Long subjectId, String documentIdsJson, String title) {
        String now = DateTimeUtils.nowIsoString();
        SQLiteDatabase db = dbHelper.getWritableDatabase();

        ContentValues values = new ContentValues();
        values.put("user_id", userId);
        if (subjectId != null && subjectId > 0) {
            values.put("subject_id", subjectId);
        }
        values.put("document_ids_json", documentIdsJson);
        values.put("title", title);
        values.put("created_at", now);
        values.put("updated_at", now);

        return db.insert(DatabaseHelper.TABLE_CONVERSATIONS, null, values);
    }

    public long addMessage(long conversationId, String sender, String content, String sourcesJson) {
        String now = DateTimeUtils.nowIsoString();
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        long msgId;
        db.beginTransaction();
        try {
            ContentValues values = new ContentValues();
            values.put("conversation_id", conversationId);
            values.put("sender", sender);
            values.put("content", content);
            values.put("sources_json", sourcesJson);
            values.put("created_at", now);
            msgId = db.insert(DatabaseHelper.TABLE_MESSAGES, null, values);

            ContentValues convUpdate = new ContentValues();
            convUpdate.put("updated_at", now);
            db.update(DatabaseHelper.TABLE_CONVERSATIONS, convUpdate,
                    "id = ?", new String[]{String.valueOf(conversationId)});

            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return msgId;
    }

    public Conversation getConversationById(long conversationId, String userId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT id, remote_id, user_id, subject_id, document_ids_json, title, created_at, updated_at "
                + "FROM " + DatabaseHelper.TABLE_CONVERSATIONS
                + " WHERE id = ? AND user_id = ? LIMIT 1";
        try (Cursor c = db.rawQuery(sql, new String[]{String.valueOf(conversationId), userId})) {
            if (c.moveToFirst()) {
                return mapConversationCursor(c);
            }
        }
        return null;
    }

    public List<Conversation> getConversationsForUser(String userId) {
        List<Conversation> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT id, remote_id, user_id, subject_id, document_ids_json, title, created_at, updated_at "
                + "FROM " + DatabaseHelper.TABLE_CONVERSATIONS
                + " WHERE user_id = ? ORDER BY updated_at DESC, id DESC";
        try (Cursor c = db.rawQuery(sql, new String[]{userId})) {
            while (c.moveToNext()) {
                list.add(mapConversationCursor(c));
            }
        }
        return list;
    }

    public List<ChatMessage> getMessagesForConversation(long conversationId) {
        List<ChatMessage> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT id, remote_id, conversation_id, sender, content, sources_json, created_at "
                + "FROM " + DatabaseHelper.TABLE_MESSAGES
                + " WHERE conversation_id = ? ORDER BY id ASC";
        try (Cursor c = db.rawQuery(sql, new String[]{String.valueOf(conversationId)})) {
            while (c.moveToNext()) {
                list.add(mapMessageCursor(c));
            }
        }
        return list;
    }

    public boolean deleteConversationLocally(long conversationId, String userId) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        int rows = db.delete(
                DatabaseHelper.TABLE_CONVERSATIONS,
                "id = ? AND user_id = ?",
                new String[]{String.valueOf(conversationId), userId}
        );
        return rows > 0;
    }

    public int clearAllChatHistoryForUser(String userId) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        int deletedConversations;
        db.beginTransaction();
        try {
            db.execSQL("DELETE FROM " + DatabaseHelper.TABLE_MESSAGES
                    + " WHERE conversation_id IN (SELECT id FROM "
                    + DatabaseHelper.TABLE_CONVERSATIONS + " WHERE user_id = ?)",
                    new Object[]{userId});
            deletedConversations = db.delete(
                    DatabaseHelper.TABLE_CONVERSATIONS,
                    "user_id = ?",
                    new String[]{userId}
            );
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return deletedConversations;
    }

    public int countUserQuestionsAsked(String userId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT COUNT(m.id) FROM " + DatabaseHelper.TABLE_MESSAGES + " m "
                + "INNER JOIN " + DatabaseHelper.TABLE_CONVERSATIONS + " c "
                + "ON m.conversation_id = c.id "
                + "WHERE c.user_id = ? AND m.sender = ?";
        try (Cursor c = db.rawQuery(sql, new String[]{userId, ChatMessage.SENDER_USER})) {
            if (c.moveToFirst()) {
                return c.getInt(0);
            }
        }
        return 0;
    }

    /**
     * Gửi câu hỏi RAG thực tế lên POST /api/chat và lưu đồng bộ Hội thoại + Tin nhắn vào SQLite.
     */
    public void sendChatQuestionSynced(
            String userId,
            Subject localSubject,
            List<DocumentItem> selectedLocalDocs,
            Conversation existingLocalConv,
            String question,
            ApiCallback<ChatTurnResult> callback
    ) {
        executors.executeNetwork(() -> {
            if (localSubject == null || localSubject.getRemoteId() == null
                    || localSubject.getRemoteId().isEmpty()) {
                executors.postMain(() -> callback.onError(400,
                        "Môn học được chọn chưa đồng bộ với Backend. Hãy đồng bộ tài liệu trước."));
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
            List<Long> localDocIds = new ArrayList<>();
            if (selectedLocalDocs != null && !selectedLocalDocs.isEmpty()) {
                remoteDocIds = new ArrayList<>();
                for (DocumentItem doc : selectedLocalDocs) {
                    localDocIds.add(doc.getId());
                    if (doc.getRemoteId() != null && !doc.getRemoteId().isEmpty()) {
                        try {
                            remoteDocIds.add(Long.parseLong(doc.getRemoteId()));
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
                if (remoteDocIds.isEmpty()) {
                    executors.postMain(() -> callback.onError(400,
                            "Các tài liệu được chọn chưa đồng bộ với Backend."));
                    return;
                }
            }

            Long remoteConvId = null;
            if (existingLocalConv != null && existingLocalConv.getRemoteId() != null
                    && !existingLocalConv.getRemoteId().isEmpty()) {
                try {
                    remoteConvId = Long.parseLong(existingLocalConv.getRemoteId());
                } catch (NumberFormatException ignored) {
                }
            }

            RagDtos.ChatRequest payload = new RagDtos.ChatRequest(
                    remoteSubjectId, remoteDocIds, remoteConvId, question);
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/chat"))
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

                RagDtos.ChatTurnResponse dto =
                        apiClient.getGson().fromJson(raw, RagDtos.ChatTurnResponse.class);
                if (dto == null || dto.conversation == null
                        || dto.userMessage == null || dto.aiMessage == null) {
                    executors.postMain(() -> callback.onError(resp.code(),
                            "Dữ liệu phản hồi RAG từ máy chủ không hợp lệ."));
                    return;
                }

                ChatTurnResult saved = persistChatTurnToSqlite(
                        userId,
                        localSubject.getId(),
                        localDocIds,
                        existingLocalConv != null ? existingLocalConv.getId() : null,
                        dto
                );
                executors.postMain(() -> callback.onSuccess(saved));
            } catch (Exception e) {
                String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                executors.postMain(() -> callback.onError(-1, err));
            }
        });
    }

    /**
     * Đồng bộ danh sách hội thoại từ GET /api/conversations về SQLite cục bộ.
     */
    public void syncConversationsFromBackend(String userId, ApiCallback<List<Conversation>> callback) {
        executors.executeNetwork(() -> {
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/conversations"))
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

                Type listType = new TypeToken<List<RagDtos.ConversationDto>>() {}.getType();
                List<RagDtos.ConversationDto> remoteConvs = apiClient.getGson().fromJson(raw, listType);
                if (remoteConvs != null) {
                    reconcileRemoteConversations(userId, remoteConvs);
                }
                List<Conversation> updated = getConversationsForUser(userId);
                executors.postMain(() -> callback.onSuccess(updated));
            } catch (Exception e) {
                String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                executors.postMain(() -> callback.onError(-1, err));
            }
        });
    }

    /**
     * Đồng bộ lịch sử tin nhắn của một cuộc hội thoại từ GET /api/conversations/{id}/messages.
     */
    public void syncConversationMessagesFromBackend(
            Conversation conv, String userId, ApiCallback<List<ChatMessage>> callback) {
        if (conv == null || conv.getRemoteId() == null || conv.getRemoteId().isEmpty()) {
            callback.onSuccess(conv != null ? getMessagesForConversation(conv.getId()) : new ArrayList<>());
            return;
        }
        executors.executeNetwork(() -> {
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/conversations/" + conv.getRemoteId() + "/messages"))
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

                Type listType = new TypeToken<List<RagDtos.MessageDto>>() {}.getType();
                List<RagDtos.MessageDto> remoteMsgs = apiClient.getGson().fromJson(raw, listType);
                if (remoteMsgs != null) {
                    reconcileRemoteMessages(conv.getId(), remoteMsgs);
                }
                List<ChatMessage> updated = getMessagesForConversation(conv.getId());
                executors.postMain(() -> callback.onSuccess(updated));
            } catch (Exception e) {
                String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                executors.postMain(() -> callback.onError(-1, err));
            }
        });
    }

    public void deleteConversationSynced(
            Conversation conv, String userId, boolean isRemoteSession, ApiCallback<Boolean> callback) {
        executors.executeNetwork(() -> {
            if (isRemoteSession && conv.getRemoteId() != null && !conv.getRemoteId().isEmpty()) {
                Request req = new Request.Builder()
                        .url(apiClient.buildUrl("/api/conversations/" + conv.getRemoteId()))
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
            boolean ok = deleteConversationLocally(conv.getId(), userId);
            executors.postMain(() -> callback.onSuccess(ok));
        });
    }

    private ChatTurnResult persistChatTurnToSqlite(
            String userId,
            long localSubjectId,
            List<Long> localDocIds,
            Long existingLocalConvId,
            RagDtos.ChatTurnResponse dto
    ) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        String remoteConvId = String.valueOf(dto.conversation.id);
        String docIdsJson = apiClient.getGson().toJson(localDocIds);

        long localConvId = -1L;
        db.beginTransaction();
        try {
            if (existingLocalConvId != null && existingLocalConvId > 0) {
                localConvId = existingLocalConvId;
            } else {
                Long matched = findLocalConversationByRemoteId(db, userId, remoteConvId);
                if (matched != null) {
                    localConvId = matched;
                }
            }

            ContentValues convValues = new ContentValues();
            convValues.put("remote_id", remoteConvId);
            convValues.put("subject_id", localSubjectId);
            convValues.put("document_ids_json", docIdsJson);
            convValues.put("title", dto.conversation.title != null
                    ? dto.conversation.title : dto.userMessage.content);
            convValues.put("updated_at", dto.conversation.updatedAt != null
                    ? dto.conversation.updatedAt : DateTimeUtils.nowIsoString());

            if (localConvId > 0) {
                db.update(DatabaseHelper.TABLE_CONVERSATIONS, convValues,
                        "id = ? AND user_id = ?",
                        new String[]{String.valueOf(localConvId), userId});
            } else {
                convValues.put("user_id", userId);
                convValues.put("created_at", dto.conversation.createdAt != null
                        ? dto.conversation.createdAt : DateTimeUtils.nowIsoString());
                localConvId = db.insert(DatabaseHelper.TABLE_CONVERSATIONS, null, convValues);
            }

            long userMsgId = upsertMessageRow(db, localConvId, dto.userMessage);
            long aiMsgId = upsertMessageRow(db, localConvId, dto.aiMessage);

            db.setTransactionSuccessful();

            Conversation conv = getConversationById(localConvId, userId);
            ChatMessage userMsg = getMessageById(db, userMsgId);
            ChatMessage aiMsg = getMessageById(db, aiMsgId);
            return new ChatTurnResult(conv, userMsg, aiMsg);
        } finally {
            db.endTransaction();
        }
    }

    private void reconcileRemoteConversations(String userId, List<RagDtos.ConversationDto> remoteConvs) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        Set<String> activeRemoteIds = new HashSet<>();

        db.beginTransaction();
        try {
            for (RagDtos.ConversationDto dto : remoteConvs) {
                String remoteId = String.valueOf(dto.id);
                activeRemoteIds.add(remoteId);

                Long localSubjectId = dto.subjectId != null
                        ? subjectRepository.findLocalIdByRemoteId(userId, String.valueOf(dto.subjectId))
                        : null;
                if (localSubjectId == null) {
                    continue;
                }

                List<Long> mappedDocIds = new ArrayList<>();
                if (dto.documentIds != null) {
                    for (Long rDocId : dto.documentIds) {
                        Long locDocId = documentRepository.findLocalIdByRemoteId(
                                userId, String.valueOf(rDocId));
                        if (locDocId != null) {
                            mappedDocIds.add(locDocId);
                        }
                    }
                }

                Long existingLocalId = findLocalConversationByRemoteId(db, userId, remoteId);
                ContentValues cv = new ContentValues();
                cv.put("remote_id", remoteId);
                cv.put("subject_id", localSubjectId);
                cv.put("document_ids_json", apiClient.getGson().toJson(mappedDocIds));
                cv.put("title", dto.title);
                cv.put("updated_at", dto.updatedAt != null
                        ? dto.updatedAt : DateTimeUtils.nowIsoString());

                if (existingLocalId != null) {
                    db.update(DatabaseHelper.TABLE_CONVERSATIONS, cv,
                            "id = ? AND user_id = ?",
                            new String[]{String.valueOf(existingLocalId), userId});
                } else {
                    cv.put("user_id", userId);
                    cv.put("created_at", dto.createdAt != null
                            ? dto.createdAt : DateTimeUtils.nowIsoString());
                    db.insert(DatabaseHelper.TABLE_CONVERSATIONS, null, cv);
                }
            }

            List<Long> removedIds = new ArrayList<>();
            try (Cursor c = db.rawQuery(
                    "SELECT id, remote_id FROM " + DatabaseHelper.TABLE_CONVERSATIONS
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
                db.delete(DatabaseHelper.TABLE_CONVERSATIONS, "id = ?",
                        new String[]{String.valueOf(remId)});
            }

            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private void reconcileRemoteMessages(long localConvId, List<RagDtos.MessageDto> remoteMsgs) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            for (RagDtos.MessageDto dto : remoteMsgs) {
                upsertMessageRow(db, localConvId, dto);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private long upsertMessageRow(SQLiteDatabase db, long localConvId, RagDtos.MessageDto dto) {
        String remoteId = String.valueOf(dto.id);
        Long existingMsgId = null;
        try (Cursor c = db.rawQuery(
                "SELECT id FROM " + DatabaseHelper.TABLE_MESSAGES
                        + " WHERE conversation_id = ? AND remote_id = ? LIMIT 1",
                new String[]{String.valueOf(localConvId), remoteId})) {
            if (c.moveToFirst()) {
                existingMsgId = c.getLong(0);
            }
        }

        String sourcesJson = dto.sources != null
                ? apiClient.getGson().toJson(dto.sources)
                : "[]";
        ContentValues cv = new ContentValues();
        cv.put("remote_id", remoteId);
        cv.put("conversation_id", localConvId);
        cv.put("sender", dto.sender);
        cv.put("content", dto.content);
        cv.put("sources_json", sourcesJson);

        if (existingMsgId != null) {
            db.update(DatabaseHelper.TABLE_MESSAGES, cv,
                    "id = ?", new String[]{String.valueOf(existingMsgId)});
            return existingMsgId;
        } else {
            cv.put("created_at", dto.createdAt != null
                    ? dto.createdAt : DateTimeUtils.nowIsoString());
            return db.insert(DatabaseHelper.TABLE_MESSAGES, null, cv);
        }
    }

    private Long findLocalConversationByRemoteId(SQLiteDatabase db, String userId, String remoteId) {
        try (Cursor c = db.rawQuery(
                "SELECT id FROM " + DatabaseHelper.TABLE_CONVERSATIONS
                        + " WHERE user_id = ? AND remote_id = ? LIMIT 1",
                new String[]{userId, remoteId})) {
            if (c.moveToFirst()) {
                return c.getLong(0);
            }
        }
        return null;
    }

    private ChatMessage getMessageById(SQLiteDatabase db, long msgId) {
        try (Cursor c = db.rawQuery(
                "SELECT id, remote_id, conversation_id, sender, content, sources_json, created_at "
                        + "FROM " + DatabaseHelper.TABLE_MESSAGES + " WHERE id = ? LIMIT 1",
                new String[]{String.valueOf(msgId)})) {
            if (c.moveToFirst()) {
                return mapMessageCursor(c);
            }
        }
        return null;
    }

    private Conversation mapConversationCursor(Cursor c) {
        Conversation item = new Conversation();
        item.setId(c.getLong(0));
        item.setRemoteId(c.getString(1));
        item.setUserId(c.getString(2));
        item.setSubjectId(c.getLong(3));
        item.setDocumentIdsJson(c.getString(4));
        item.setTitle(c.getString(5));
        item.setCreatedAt(c.getString(6));
        item.setUpdatedAt(c.getString(7));
        return item;
    }

    private ChatMessage mapMessageCursor(Cursor c) {
        ChatMessage msg = new ChatMessage();
        msg.setId(c.getLong(0));
        msg.setRemoteId(c.getString(1));
        msg.setConversationId(c.getLong(2));
        msg.setSender(c.getString(3));
        msg.setContent(c.getString(4));
        msg.setSourcesJson(c.getString(5));
        msg.setCreatedAt(c.getString(6));
        return msg;
    }
}
