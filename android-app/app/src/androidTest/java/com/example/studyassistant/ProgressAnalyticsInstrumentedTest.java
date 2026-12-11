package com.example.studyassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.studyassistant.models.DocumentItem;
import com.example.studyassistant.models.ExamQuestion;
import com.example.studyassistant.models.Flashcard;
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.network.dto.AuthDtos;
import com.example.studyassistant.repositories.AuthRepository;
import com.example.studyassistant.repositories.ConversationRepository;
import com.example.studyassistant.repositories.DocumentRepository;
import com.example.studyassistant.repositories.ExamRepository;
import com.example.studyassistant.repositories.FlashcardRepository;
import com.example.studyassistant.repositories.LearningStatsRepository;
import com.example.studyassistant.repositories.SubjectRepository;
import com.example.studyassistant.utils.DateTimeUtils;
import com.example.studyassistant.utils.SessionManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Kiểm thử tích hợp THẬT cho Phase 8 (Dashboard & Tiến độ học tập):
 * 1. Đảm bảo tài khoản mới 100% có số liệu = 0 / null (tuyệt đối không số liệu giả).
 * 2. Sau khi phát sinh hoạt động thật (Môn học, Tài liệu, Chat, Đề thi, Flashcard),
 *    cả Backend (/api/progress/*) lẫn SQLite cục bộ phản ánh đúng 100% số liệu, tỷ lệ đúng, chủ đề yếu & lịch sử.
 */
@RunWith(AndroidJUnit4.class)
public class ProgressAnalyticsInstrumentedTest {

    private static final long TIMEOUT_SEC = 120;

    private Context appContext;
    private SessionManager sessionManager;
    private AuthRepository authRepository;
    private SubjectRepository subjectRepository;
    private DocumentRepository documentRepository;
    private ConversationRepository conversationRepository;
    private ExamRepository examRepository;
    private FlashcardRepository flashcardRepository;
    private LearningStatsRepository statsRepository;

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
            assertTrue("Timeout chờ Backend Progress", latch.await(TIMEOUT_SEC, TimeUnit.SECONDS));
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
        examRepository = new ExamRepository(appContext);
        flashcardRepository = new FlashcardRepository(appContext);
        statsRepository = new LearningStatsRepository(appContext);
    }

    @After
    public void tearDown() {
        sessionManager.clearSession();
    }

    @Test
    public void dashboardAndProgress_zeroFakeDataThenAccurateRealMetrics() throws Exception {
        // 1. Tài khoản mới hoàn toàn -> Mọi thống kê phải bằng 0 / null
        AsyncBox<AuthDtos.UserDto> reg = new AsyncBox<>();
        authRepository.register("Sinh Viên Phase Tám",
                "phase8_" + System.currentTimeMillis() + "@example.com",
                "Phase8Pass!123", reg.cb());
        reg.await();
        String userId = sessionManager.getUserId();

        AsyncBox<LearningStatsRepository.OverviewStats> zeroBox = new AsyncBox<>();
        statsRepository.fetchOverviewSynced(userId, true, zeroBox.cb());
        LearningStatsRepository.OverviewStats zeroStats = zeroBox.await();
        assertEquals(0, zeroStats.totalSubjects);
        assertEquals(0, zeroStats.totalDocuments);
        assertEquals(0, zeroStats.completedExams);
        assertNull(zeroStats.averageScore);
        assertNull(zeroStats.accuracyRate);
        assertEquals(0, zeroStats.flashcardsStudied);
        assertEquals(0, zeroStats.questionsAsked);
        assertTrue(zeroStats.weakTopics.isEmpty());

        // 2. Tạo hoạt động học tập thật: 1 Môn + 1 Tài liệu COMPLETED + 1 Câu hỏi Chat + 1 Flashcard đã học + 1 Bài thi nộp điểm 0 (tạo weak topic)
        AsyncBox<Subject> subjBox = new AsyncBox<>();
        subjectRepository.createSubjectSynced(userId, true,
                "Kiến trúc Fragment", "Ôn tập FragmentManager", subjBox.cb());
        Subject subject = subjBox.await();

        String text = "Chương 4: Fragment và FragmentManager.\n\n"
                + "Fragment đại diện cho một phần giao diện tái sử dụng nằm trong Activity.\n"
                + "FragmentTransaction dùng để thêm, thay thế (replace) hoặc gỡ bỏ Fragment lúc chạy và kết thúc bằng commit().\n";
        File dir = new File(appContext.getFilesDir(), "documents");
        assertTrue(dir.exists() || dir.mkdirs());
        File file = new File(dir, "phase8_fragment_" + System.currentTimeMillis() + ".txt");
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(text.getBytes(StandardCharsets.UTF_8));
        }

        DocumentItem localDoc = new DocumentItem();
        localDoc.setUserId(userId);
        localDoc.setSubjectId(subject.getId());
        localDoc.setFileName("chuong4_fragment.txt");
        localDoc.setFileType("TXT");
        localDoc.setFileSize(file.length());
        localDoc.setLocalPath(file.getAbsolutePath());
        localDoc.setProcessingStatus(DocumentItem.STATUS_PENDING);
        localDoc.setUploadedAt(DateTimeUtils.nowIsoString());
        long localDocId = documentRepository.insertDocument(localDoc);

        documentRepository.uploadFileToBackendBlocking(
                localDocId, userId, Long.parseLong(subject.getRemoteId()),
                file, "chuong4_fragment.txt", null);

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

        // Hỏi 1 câu AI Chat
        AsyncBox<ConversationRepository.ChatTurnResult> chatBox = new AsyncBox<>();
        conversationRepository.sendChatQuestionSynced(
                userId, subject, Collections.singletonList(readyDoc), null,
                "FragmentTransaction dùng để làm gì?", chatBox.cb());
        chatBox.await();

        // Tạo 1 Flashcard và đánh dấu REMEMBERED
        AsyncBox<Flashcard> fcBox = new AsyncBox<>();
        flashcardRepository.createManualFlashcardSynced(
                userId, true, subject, readyDoc,
                "FragmentTransaction", "Quản lý thao tác replace/add Fragment", "MEDIUM", fcBox.cb());
        Flashcard fc = fcBox.await();
        AsyncBox<Flashcard> revBox = new AsyncBox<>();
        flashcardRepository.updateOrReviewFlashcardSynced(
                fc, userId, true, null, null, null, "REMEMBERED", revBox.cb());
        revBox.await();

        // Tạo 1 Đề thi 2 câu và cố tình nộp rỗng để kiểm chứng phát hiện chủ đề trả lời sai (weak_topics)
        AsyncBox<ExamRepository.ExamDetailBundle> genExam = new AsyncBox<>();
        examRepository.generateExamSynced(
                userId, subject, Collections.singletonList(readyDoc),
                "FragmentManager", 2, "EASY", Collections.singletonList("SINGLE_CHOICE"),
                10, "Đề kiểm tra Fragment", genExam.cb());
        ExamRepository.ExamDetailBundle examBundle = genExam.await();

        Map<Long, String> blankAnswers = new HashMap<>();
        for (ExamQuestion q : examBundle.questions) {
            blankAnswers.put(q.getId(), "");
        }
        AsyncBox<ExamRepository.ExamDetailBundle> subExam = new AsyncBox<>();
        examRepository.submitExamSynced(
                examBundle.exam, userId, examBundle.questions, blankAnswers, 20, subExam.cb());
        subExam.await();

        // 3. Kiểm chứng số liệu thực từ cả Backend (/api/progress/overview) lẫn SQLite cục bộ
        AsyncBox<LearningStatsRepository.OverviewStats> remoteOvBox = new AsyncBox<>();
        statsRepository.fetchOverviewSynced(userId, true, remoteOvBox.cb());
        LearningStatsRepository.OverviewStats remoteOv = remoteOvBox.await();

        assertEquals(1, remoteOv.totalSubjects);
        assertEquals(1, remoteOv.totalDocuments);
        assertEquals(1, remoteOv.completedDocuments);
        assertEquals(1, remoteOv.questionsAsked);
        assertEquals(1, remoteOv.completedExams);
        assertEquals(Double.valueOf(0.0), remoteOv.averageScore);
        assertEquals(Double.valueOf(0.0), remoteOv.accuracyRate);
        assertEquals(1, remoteOv.flashcardsStudied);
        assertEquals(1, remoteOv.totalFlashcards);
        assertFalse("Phải phát hiện chủ đề trả lời sai", remoteOv.weakTopics.isEmpty());

        LearningStatsRepository.OverviewStats localOv = statsRepository.loadRealOverview(userId);
        assertEquals(1, localOv.totalSubjects);
        assertEquals(1, localOv.totalDocuments);
        assertEquals(1, localOv.completedExams);
        assertEquals(1, localOv.questionsAsked);
        assertEquals(1, localOv.flashcardsStudied);
        assertFalse(localOv.weakTopics.isEmpty());

        // 4. Kiểm chứng Tiến độ theo môn (/api/progress/subjects/{id}) và Lịch sử (/api/progress/history)
        AsyncBox<LearningStatsRepository.SubjectProgressStat> subjProgBox = new AsyncBox<>();
        statsRepository.fetchSubjectProgressSynced(subject, userId, true, subjProgBox.cb());
        LearningStatsRepository.SubjectProgressStat subjProg = subjProgBox.await();
        assertEquals(1, subjProg.documentCount);
        assertEquals(1, subjProg.completedExams);
        assertEquals(1, subjProg.flashcardsRemembered);
        assertFalse(subjProg.weakTopics.isEmpty());

        AsyncBox<List<LearningStatsRepository.ActivityItem>> histBox = new AsyncBox<>();
        statsRepository.fetchActivityHistorySynced(userId, true, histBox.cb());
        List<LearningStatsRepository.ActivityItem> hist = histBox.await();
        assertTrue("Lịch sử phải ghi nhận >= 3 hoạt động (Upload, Chat, Exam)", hist.size() >= 3);

        // Dọn dẹp môn học sau kiểm thử
        AsyncBox<Boolean> delSubj = new AsyncBox<>();
        subjectRepository.deleteSubjectSynced(subject, userId, true, delSubj.cb());
        assertTrue(delSubj.await());
    }
}
