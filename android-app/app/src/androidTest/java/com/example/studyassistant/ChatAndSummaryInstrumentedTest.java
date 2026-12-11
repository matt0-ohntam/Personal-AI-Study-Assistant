package com.example.studyassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.studyassistant.models.ChatMessage;
import com.example.studyassistant.models.Conversation;
import com.example.studyassistant.models.DocumentItem;
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.models.SummaryItem;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.network.dto.AuthDtos;
import com.example.studyassistant.network.dto.RagDtos;
import com.example.studyassistant.network.dto.StudyDtos;
import com.example.studyassistant.repositories.AuthRepository;
import com.example.studyassistant.repositories.ConversationRepository;
import com.example.studyassistant.repositories.DocumentRepository;
import com.example.studyassistant.repositories.SubjectRepository;
import com.example.studyassistant.repositories.SummaryRepository;
import com.example.studyassistant.utils.DateTimeUtils;
import com.example.studyassistant.utils.SessionManager;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Kiểm thử tích hợp THẬT cho Phase 6 trên thiết bị/Emulator Android:
 * - Chat AI RAG đa lượt, trích dẫn nguồn (Citation), từ chối ngoài tài liệu, đồng bộ & xóa hội thoại.
 * - Tóm tắt tài liệu AI (generate, đồng bộ, xem offline SQLite, xóa đồng bộ).
 */
@RunWith(AndroidJUnit4.class)
public class ChatAndSummaryInstrumentedTest {

    private static final long TIMEOUT_SEC = 90;

    private Context appContext;
    private SessionManager sessionManager;
    private AuthRepository authRepository;
    private SubjectRepository subjectRepository;
    private DocumentRepository documentRepository;
    private ConversationRepository conversationRepository;
    private SummaryRepository summaryRepository;

    private static final class AsyncBox<T> {
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<T> value = new AtomicReference<>();
        final AtomicReference<String> error = new AtomicReference<>();

        ApiCallback<T> cb() {
            return new ApiCallback<T>() {
                @Override
                public void onSuccess(T result) {
                    value.set(result);
                    latch.countDown();
                }

                @Override
                public void onError(int statusCode, String message) {
                    error.set("HTTP " + statusCode + ": " + message);
                    latch.countDown();
                }
            };
        }

        T await() throws InterruptedException {
            assertTrue("Timeout chờ Backend RAG", latch.await(TIMEOUT_SEC, TimeUnit.SECONDS));
            assertNull("Backend trả lỗi: " + error.get(), error.get());
            return value.get();
        }
    }

    @Before
    public void setUp() {
        appContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        sessionManager = new SessionManager(appContext);
        sessionManager.clearSession();
        sessionManager.setBackendUrl(SessionManager.DEFAULT_EMULATOR_BACKEND_URL);
        authRepository = new AuthRepository(appContext);
        subjectRepository = new SubjectRepository(appContext);
        documentRepository = new DocumentRepository(appContext);
        conversationRepository = new ConversationRepository(appContext);
        summaryRepository = new SummaryRepository(appContext);
    }

    @After
    public void tearDown() {
        sessionManager.clearSession();
    }

    @Test
    public void chatRagAndSummaryFullFlow_withRealBackendAndSqlite() throws Exception {
        // 1. Đăng ký tài khoản mới + tạo môn học + upload tài liệu COMPLETED
        AsyncBox<AuthDtos.UserDto> reg = new AsyncBox<>();
        authRepository.register("Sinh Viên Phase Sáu",
                "phase6_" + System.currentTimeMillis() + "@example.com",
                "Phase6Pass!123", reg.cb());
        reg.await();
        String userId = sessionManager.getUserId();

        AsyncBox<Subject> subjBox = new AsyncBox<>();
        subjectRepository.createSubjectSynced(userId, true,
                "Cơ sở dữ liệu SQLite", "Bài giảng SQLiteOpenHelper", subjBox.cb());
        Subject subject = subjBox.await();

        String studyText = "Chương 6: SQLiteOpenHelper trong Android.\n\n"
                + "Lớp SQLiteOpenHelper hỗ trợ tạo và nâng cấp cơ sở dữ liệu SQLite cục bộ.\n"
                + "Phương thức onCreate(SQLiteDatabase db) được gọi duy nhất lần đầu khi cơ sở dữ liệu được tạo, dùng để tạo bảng bằng CREATE TABLE.\n"
                + "Phương thức onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) được gọi tự động khi DATABASE_VERSION tăng lên.\n"
                + "Phương thức getWritableDatabase() mở hoặc tạo CSDL cho phép ghi dữ liệu.\n";

        File dir = new File(appContext.getFilesDir(), "documents");
        assertTrue(dir.exists() || dir.mkdirs());
        File file = new File(dir, "phase6_sqlite_" + System.currentTimeMillis() + ".txt");
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(studyText.getBytes(StandardCharsets.UTF_8));
        }

        DocumentItem localDoc = new DocumentItem();
        localDoc.setUserId(userId);
        localDoc.setSubjectId(subject.getId());
        localDoc.setFileName("chuong6_sqlite.txt");
        localDoc.setFileType("TXT");
        localDoc.setFileSize(file.length());
        localDoc.setLocalPath(file.getAbsolutePath());
        localDoc.setProcessingStatus(DocumentItem.STATUS_PENDING);
        localDoc.setUploadedAt(DateTimeUtils.nowIsoString());
        long localDocId = documentRepository.insertDocument(localDoc);

        StudyDtos.DocumentDto uploaded = documentRepository.uploadFileToBackendBlocking(
                localDocId, userId, Long.parseLong(subject.getRemoteId()),
                file, "chuong6_sqlite.txt", null);
        assertNotNull(uploaded);

        DocumentItem readyDoc = documentRepository.getDocumentById(localDocId, userId);
        long deadline = System.currentTimeMillis() + 180_000L;
        while (System.currentTimeMillis() < deadline) {
            AsyncBox<DocumentItem> poll = new AsyncBox<>();
            documentRepository.pollDocumentStatus(readyDoc, userId, poll.cb());
            readyDoc = poll.await();
            if (DocumentItem.STATUS_COMPLETED.equals(readyDoc.getProcessingStatus())
                    || DocumentItem.STATUS_FAILED.equals(readyDoc.getProcessingStatus())) {
                break;
            }
            Thread.sleep(1500);
        }
        assertEquals(DocumentItem.STATUS_COMPLETED, readyDoc.getProcessingStatus());

        // 2. Chat AI RAG lượt 1: hỏi câu có đáp án trong tài liệu
        AsyncBox<ConversationRepository.ChatTurnResult> turn1 = new AsyncBox<>();
        conversationRepository.sendChatQuestionSynced(
                userId, subject, Collections.singletonList(readyDoc), null,
                "Phương thức onUpgrade trong SQLiteOpenHelper được gọi khi nào?",
                turn1.cb());
        ConversationRepository.ChatTurnResult res1 = turn1.await();
        assertNotNull(res1.conversation);
        assertNotNull(res1.aiMessage);
        String ans1 = res1.aiMessage.getContent().toLowerCase();
        assertTrue("Câu trả lời thiếu ý version: " + ans1,
                ans1.contains("version") || ans1.contains("nâng") || ans1.contains("tăng"));

        Type citType = new TypeToken<List<RagDtos.CitationDto>>() {}.getType();
        List<RagDtos.CitationDto> cits1 = new Gson().fromJson(res1.aiMessage.getSourcesJson(), citType);
        assertNotNull(cits1);
        assertFalse("Phải có nguồn trích dẫn", cits1.isEmpty());
        assertEquals("chuong6_sqlite.txt", cits1.get(0).fileName);
        assertTrue(cits1.get(0).pageNumber >= 1);

        // 3. Tiếp tục hội thoại lượt 2 trên cùng Conversation
        AsyncBox<ConversationRepository.ChatTurnResult> turn2 = new AsyncBox<>();
        conversationRepository.sendChatQuestionSynced(
                userId, subject, Collections.singletonList(readyDoc), res1.conversation,
                "Còn onCreate dùng để làm gì?",
                turn2.cb());
        ConversationRepository.ChatTurnResult res2 = turn2.await();
        assertEquals(res1.conversation.getId(), res2.conversation.getId());

        List<ChatMessage> localMsgs = conversationRepository.getMessagesForConversation(
                res1.conversation.getId());
        assertEquals(4, localMsgs.size());

        // 4. Đồng bộ hội thoại & tin nhắn từ Backend sau khi xóa cục bộ
        assertTrue(conversationRepository.deleteConversationLocally(res1.conversation.getId(), userId));
        AsyncBox<List<Conversation>> syncConvs = new AsyncBox<>();
        conversationRepository.syncConversationsFromBackend(userId, syncConvs.cb());
        List<Conversation> restoredConvs = syncConvs.await();
        assertEquals(1, restoredConvs.size());

        AsyncBox<List<ChatMessage>> syncMsgs = new AsyncBox<>();
        conversationRepository.syncConversationMessagesFromBackend(
                restoredConvs.get(0), userId, syncMsgs.cb());
        assertEquals(4, syncMsgs.await().size());

        // 5. Câu hỏi ngoài tài liệu -> AI phải từ chối và không có citation
        AsyncBox<ConversationRepository.ChatTurnResult> outScope = new AsyncBox<>();
        conversationRepository.sendChatQuestionSynced(
                userId, subject, Collections.singletonList(readyDoc), null,
                "Giá cổ phiếu Tesla hôm nay là bao nhiêu USD?",
                outScope.cb());
        ConversationRepository.ChatTurnResult resOut = outScope.await();
        List<RagDtos.CitationDto> outCits =
                new Gson().fromJson(resOut.aiMessage.getSourcesJson(), citType);
        assertTrue("Câu ngoài phạm vi phải có 0 trích dẫn", outCits == null || outCits.isEmpty());

        // 6. Tóm tắt tài liệu AI + lưu SQLite + đồng bộ + xóa
        AsyncBox<SummaryItem> sumBox = new AsyncBox<>();
        summaryRepository.generateSummarySynced(
                userId, readyDoc, "BULLET", null, 1, 1, sumBox.cb());
        SummaryItem createdSummary = sumBox.await();
        assertNotNull(createdSummary);
        assertFalse(createdSummary.getContent().trim().isEmpty());
        assertEquals("BULLET", createdSummary.getSummaryType());

        List<SummaryItem> localSummaries = summaryRepository.getSummariesForUser(userId, readyDoc.getId());
        assertEquals(1, localSummaries.size());

        AsyncBox<List<SummaryItem>> syncSums = new AsyncBox<>();
        summaryRepository.syncSummariesFromBackend(userId, readyDoc.getId(), syncSums.cb());
        assertEquals(1, syncSums.await().size());

        AsyncBox<Boolean> delSum = new AsyncBox<>();
        summaryRepository.deleteSummarySynced(createdSummary, userId, true, delSum.cb());
        assertTrue(delSum.await());
        assertTrue(summaryRepository.getSummariesForUser(userId, readyDoc.getId()).isEmpty());

        // 7. Dọn dẹp hội thoại & môn học trên Backend
        for (Conversation c : conversationRepository.getConversationsForUser(userId)) {
            AsyncBox<Boolean> delConv = new AsyncBox<>();
            conversationRepository.deleteConversationSynced(c, userId, true, delConv.cb());
            assertTrue(delConv.await());
        }
        AsyncBox<Boolean> delSubj = new AsyncBox<>();
        subjectRepository.deleteSubjectSynced(subject, userId, true, delSubj.cb());
        assertTrue(delSubj.await());
    }
}
