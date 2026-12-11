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
import com.example.studyassistant.models.Exam;
import com.example.studyassistant.models.ExamQuestion;
import com.example.studyassistant.models.Flashcard;
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.network.dto.AuthDtos;
import com.example.studyassistant.network.dto.StudyDtos;
import com.example.studyassistant.repositories.AuthRepository;
import com.example.studyassistant.repositories.DocumentRepository;
import com.example.studyassistant.repositories.ExamRepository;
import com.example.studyassistant.repositories.FlashcardRepository;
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
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Kiểm thử tích hợp THẬT cho Phase 7 trên Android Emulator:
 * - Tạo đề thi AI (SINGLE_CHOICE, TRUE_FALSE), nộp bài, chấm điểm, giải thích & đồng bộ SQLite.
 * - Sinh Flashcard AI, tạo/sửa/xóa thẻ thủ công, học Spaced Repetition & đồng bộ SQLite.
 */
@RunWith(AndroidJUnit4.class)
public class ExamAndFlashcardInstrumentedTest {

    private static final long TIMEOUT_SEC = 120;

    private Context appContext;
    private SessionManager sessionManager;
    private AuthRepository authRepository;
    private SubjectRepository subjectRepository;
    private DocumentRepository documentRepository;
    private ExamRepository examRepository;
    private FlashcardRepository flashcardRepository;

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
            assertTrue("Timeout chờ Backend Exam/Flashcard", latch.await(TIMEOUT_SEC, TimeUnit.SECONDS));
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
        examRepository = new ExamRepository(appContext);
        flashcardRepository = new FlashcardRepository(appContext);
    }

    @After
    public void tearDown() {
        sessionManager.clearSession();
    }

    @Test
    public void examAndFlashcardFullFlow_withRealBackendAndSqlite() throws Exception {
        // 1. Đăng ký user, tạo môn học, upload tài liệu COMPLETED
        AsyncBox<AuthDtos.UserDto> reg = new AsyncBox<>();
        authRepository.register("Sinh Viên Phase Bảy",
                "phase7_" + System.currentTimeMillis() + "@example.com",
                "Phase7Pass!123", reg.cb());
        reg.await();
        String userId = sessionManager.getUserId();

        AsyncBox<Subject> subjBox = new AsyncBox<>();
        subjectRepository.createSubjectSynced(userId, true,
                "Lưu trữ Android", "SharedPreferences và SQLite", subjBox.cb());
        Subject subject = subjBox.await();

        String studyText = "Chương 5: SharedPreferences và Internal Storage.\n\n"
                + "SharedPreferences lưu trữ dữ liệu dạng cặp Key-Value phục vụ cấu hình nhẹ như trạng thái đăng nhập hoặc cài đặt người dùng.\n"
                + "Để ghi dữ liệu vào SharedPreferences cần gọi phương thức edit() để lấy đối tượng SharedPreferences.Editor, "
                + "sau đó gọi putString/putBoolean và kết thúc bằng apply() hoặc commit().\n"
                + "Internal Storage lưu tệp tin riêng tư bên trong bộ nhớ ứng dụng, chỉ chính ứng dụng đó được phép đọc ghi qua openFileOutput và openFileInput.\n";

        File dir = new File(appContext.getFilesDir(), "documents");
        assertTrue(dir.exists() || dir.mkdirs());
        File file = new File(dir, "phase7_storage_" + System.currentTimeMillis() + ".txt");
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(studyText.getBytes(StandardCharsets.UTF_8));
        }

        DocumentItem localDoc = new DocumentItem();
        localDoc.setUserId(userId);
        localDoc.setSubjectId(subject.getId());
        localDoc.setFileName("chuong5_storage.txt");
        localDoc.setFileType("TXT");
        localDoc.setFileSize(file.length());
        localDoc.setLocalPath(file.getAbsolutePath());
        localDoc.setProcessingStatus(DocumentItem.STATUS_PENDING);
        localDoc.setUploadedAt(DateTimeUtils.nowIsoString());
        long localDocId = documentRepository.insertDocument(localDoc);

        StudyDtos.DocumentDto uploaded = documentRepository.uploadFileToBackendBlocking(
                localDocId, userId, Long.parseLong(subject.getRemoteId()),
                file, "chuong5_storage.txt", null);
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

        // 2. Tạo đề thi AI (SINGLE_CHOICE + TRUE_FALSE)
        AsyncBox<ExamRepository.ExamDetailBundle> genExam = new AsyncBox<>();
        examRepository.generateExamSynced(
                userId,
                subject,
                Collections.singletonList(readyDoc),
                "SharedPreferences",
                3,
                "EASY",
                Arrays.asList("SINGLE_CHOICE", "TRUE_FALSE"),
                10,
                "Đề ôn SharedPreferences",
                genExam.cb()
        );
        ExamRepository.ExamDetailBundle createdBundle = genExam.await();
        assertNotNull(createdBundle.exam);
        assertEquals("CREATED", createdBundle.exam.getStatus());
        assertFalse(createdBundle.questions.isEmpty());
        // Bảo đảm đề thi trước khi nộp KHÔNG chứa correct_answer
        for (ExamQuestion q : createdBundle.questions) {
            assertNull(q.getCorrectAnswer());
        }

        // 3. Nộp bài thi & kiểm tra chấm điểm + giải thích + đồng bộ SQLite
        Map<Long, String> userAnswers = new HashMap<>();
        for (ExamQuestion q : createdBundle.questions) {
            userAnswers.put(q.getId(), "A");
        }
        AsyncBox<ExamRepository.ExamDetailBundle> submitBox = new AsyncBox<>();
        examRepository.submitExamSynced(
                createdBundle.exam, userId, createdBundle.questions, userAnswers, 45, submitBox.cb());
        ExamRepository.ExamDetailBundle gradedBundle = submitBox.await();
        assertEquals("SUBMITTED", gradedBundle.exam.getStatus());
        assertNotNull(gradedBundle.exam.getScore());
        for (ExamQuestion gq : gradedBundle.questions) {
            assertNotNull(gq.getCorrectAnswer());
            assertNotNull(gq.getExplanation());
            assertFalse(gq.getExplanation().trim().isEmpty());
        }

        AsyncBox<List<Exam>> syncExams = new AsyncBox<>();
        examRepository.syncExamsFromBackend(userId, subject.getId(), syncExams.cb());
        assertEquals(1, syncExams.await().size());

        // 4. Sinh Flashcard bằng AI + Tạo thủ công + Sửa + Học Spaced Repetition + Xóa
        AsyncBox<List<Flashcard>> genCards = new AsyncBox<>();
        flashcardRepository.generateFlashcardsSynced(userId, subject, readyDoc, 3, null, genCards.cb());
        List<Flashcard> aiCards = genCards.await();
        assertFalse(aiCards.isEmpty());

        AsyncBox<Flashcard> manualCardBox = new AsyncBox<>();
        flashcardRepository.createManualFlashcardSynced(
                userId, true, subject, readyDoc,
                "openFileOutput dùng làm gì?",
                "Mở luồng ghi tệp tin riêng tư trong Internal Storage",
                "EASY",
                manualCardBox.cb());
        Flashcard manualCard = manualCardBox.await();
        assertNotNull(manualCard.getRemoteId());

        // Đánh dấu NOT_REMEMBERED -> LEARNING
        AsyncBox<Flashcard> revNot = new AsyncBox<>();
        flashcardRepository.updateOrReviewFlashcardSynced(
                manualCard, userId, true, null, null, null, "NOT_REMEMBERED", revNot.cb());
        Flashcard afterNot = revNot.await();
        assertEquals(Flashcard.STATUS_LEARNING, afterNot.getReviewStatus());

        // Đánh dấu REMEMBERED -> REMEMBERED + cập nhật lịch ôn tập
        AsyncBox<Flashcard> revOk = new AsyncBox<>();
        flashcardRepository.updateOrReviewFlashcardSynced(
                afterNot, userId, true, null, null, null, "REMEMBERED", revOk.cb());
        Flashcard afterOk = revOk.await();
        assertEquals(Flashcard.STATUS_REMEMBERED, afterOk.getReviewStatus());
        assertNotNull(afterOk.getNextReviewDate());

        // Xóa thẻ thủ công
        AsyncBox<Boolean> delCard = new AsyncBox<>();
        flashcardRepository.deleteFlashcardSynced(afterOk, userId, true, delCard.cb());
        assertTrue(delCard.await());

        // Đồng bộ danh sách thẻ còn lại
        AsyncBox<List<Flashcard>> syncCards = new AsyncBox<>();
        flashcardRepository.syncFlashcardsFromBackend(userId, subject.getId(), syncCards.cb());
        assertEquals(aiCards.size(), syncCards.await().size());

        // Dọn dẹp môn học (cascade backend)
        AsyncBox<Boolean> delSubj = new AsyncBox<>();
        subjectRepository.deleteSubjectSynced(subject, userId, true, delSubj.cb());
        assertTrue(delSubj.await());
    }
}
