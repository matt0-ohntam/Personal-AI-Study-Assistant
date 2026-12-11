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
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.network.dto.AuthDtos;
import com.example.studyassistant.network.dto.StudyDtos;
import com.example.studyassistant.repositories.AuthRepository;
import com.example.studyassistant.repositories.DocumentRepository;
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
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Kiểm thử tích hợp THẬT giữa Android và Backend FastAPI (Phase 4).
 * Yêu cầu Backend đang chạy tại http://10.0.2.2:8000 (Emulator) với Gemini API hợp lệ.
 * Không mock bất kỳ phản hồi nào.
 */
@RunWith(AndroidJUnit4.class)
public class MobileBackendIntegrationInstrumentedTest {

    private static final long TIMEOUT_SEC = 60;
    private static final String PASSWORD = "Phase4Pass!123";

    private Context appContext;
    private SessionManager sessionManager;
    private AuthRepository authRepository;
    private SubjectRepository subjectRepository;
    private DocumentRepository documentRepository;

    /** Kết quả bất đồng bộ từ ApiCallback. */
    private static final class Result<T> {
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<T> value = new AtomicReference<>();
        final AtomicReference<String> error = new AtomicReference<>();
        final AtomicReference<Integer> code = new AtomicReference<>();

        ApiCallback<T> callback() {
            return new ApiCallback<T>() {
                @Override
                public void onSuccess(T data) {
                    value.set(data);
                    latch.countDown();
                }

                @Override
                public void onError(int httpCode, String message) {
                    code.set(httpCode);
                    error.set(message);
                    latch.countDown();
                }
            };
        }

        T await() throws InterruptedException {
            assertTrue("Hết thời gian chờ phản hồi Backend", latch.await(TIMEOUT_SEC, TimeUnit.SECONDS));
            assertNull("Backend trả lỗi: " + error.get(), error.get());
            return value.get();
        }

        String awaitError() throws InterruptedException {
            assertTrue("Hết thời gian chờ phản hồi Backend", latch.await(TIMEOUT_SEC, TimeUnit.SECONDS));
            assertNotNull("Mong đợi lỗi nhưng Backend trả thành công", error.get());
            return error.get();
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
    }

    @After
    public void tearDown() {
        sessionManager.clearSession();
    }

    private String uniqueEmail() {
        return "phase4_" + System.currentTimeMillis() + "@example.com";
    }

    @Test
    public void healthCheck_backendReachableFromDevice() throws Exception {
        okhttp3.Request req = new okhttp3.Request.Builder()
                .url(com.example.studyassistant.network.ApiClient.getInstance(appContext)
                        .buildUrl("/api/health"))
                .get()
                .build();
        try (okhttp3.Response resp = com.example.studyassistant.network.ApiClient
                .getInstance(appContext).getHttpClient().newCall(req).execute()) {
            assertEquals(200, resp.code());
            String body = resp.body() != null ? resp.body().string() : "";
            assertTrue(body.contains("\"status\":\"ok\""));
        }
    }

    @Test
    public void authFlow_registerLoginWrongPasswordAndProfileUpdate() throws Exception {
        String email = uniqueEmail();

        Result<AuthDtos.UserDto> reg = new Result<>();
        authRepository.register("Sinh Viên Phase Bốn", email, PASSWORD, reg.callback());
        AuthDtos.UserDto user = reg.await();
        assertNotNull(user);
        assertEquals(email, user.email);
        assertTrue(sessionManager.isRemoteSession());
        assertFalse(sessionManager.getAccessToken().isEmpty());
        assertFalse(sessionManager.getRefreshToken().isEmpty());

        // Đăng ký trùng email phải bị Backend từ chối
        Result<AuthDtos.UserDto> dup = new Result<>();
        authRepository.register("Trùng", email, PASSWORD, dup.callback());
        dup.awaitError();

        // Sai mật khẩu → 401
        sessionManager.clearSession();
        Result<AuthDtos.UserDto> wrong = new Result<>();
        authRepository.login(email, "SaiMatKhau999", true, wrong.callback());
        wrong.awaitError();
        assertEquals(Integer.valueOf(401), wrong.code.get());
        assertFalse(sessionManager.isLoggedIn());

        // Đăng nhập đúng
        Result<AuthDtos.UserDto> login = new Result<>();
        authRepository.login(email, PASSWORD, true, login.callback());
        assertEquals(email, login.await().email);
        assertTrue(sessionManager.isRemoteSession());

        // Cập nhật hồ sơ qua JWT
        Result<AuthDtos.UserDto> upd = new Result<>();
        authRepository.updateProfile("Tên Đã Đổi", upd.callback());
        assertEquals("Tên Đã Đổi", upd.await().fullName);
        assertEquals("Tên Đã Đổi", sessionManager.getUserFullName());

        // Đổi mật khẩu rồi đăng nhập bằng mật khẩu mới
        Result<Boolean> chg = new Result<>();
        authRepository.changePassword(PASSWORD, PASSWORD + "x", chg.callback());
        assertTrue(chg.await());
        sessionManager.clearSession();
        Result<AuthDtos.UserDto> relogin = new Result<>();
        authRepository.login(email, PASSWORD + "x", true, relogin.callback());
        assertEquals(email, relogin.await().email);
    }

    @Test
    public void subjectAndDocumentFlow_createUploadPollSyncDelete() throws Exception {
        Result<AuthDtos.UserDto> reg = new Result<>();
        authRepository.register("Sinh Viên Upload", uniqueEmail(), PASSWORD, reg.callback());
        reg.await();
        String userId = sessionManager.getUserId();

        // 1. Tạo môn học đồng bộ Backend → SQLite có remote_id
        Result<Subject> subjRes = new Result<>();
        subjectRepository.createSubjectSynced(userId, true, "Lập trình Mobile",
                "Môn kiểm thử tích hợp Phase 4", subjRes.callback());
        Subject subject = subjRes.await();
        assertNotNull(subject);
        assertNotNull(subject.getRemoteId());
        assertFalse(subject.getRemoteId().isEmpty());

        // 2. Đồng bộ danh sách môn học từ Backend
        Result<List<Subject>> syncSubj = new Result<>();
        subjectRepository.syncSubjectsFromBackend(userId, syncSubj.callback());
        List<Subject> subjects = syncSubj.await();
        assertEquals(1, subjects.size());

        // 3. Tạo tệp học liệu thật trong Internal Storage và bản ghi SQLite
        String content = "Chương 3: Activity và vòng đời Activity trong Android.\n"
                + "Activity là một thành phần ứng dụng cung cấp màn hình để người dùng tương tác.\n"
                + "Vòng đời gồm các phương thức onCreate, onStart, onResume, onPause, onStop, onDestroy.\n"
                + "onCreate được gọi khi Activity được tạo lần đầu, dùng để gọi setContentView và khởi tạo giao diện.\n"
                + "onPause được gọi khi Activity mất tiêu điểm; nên lưu dữ liệu tạm thời tại đây.\n"
                + "Intent dùng để khởi động Activity khác: startActivity(new Intent(this, Other.class)).\n";
        File dir = new File(appContext.getFilesDir(), "documents");
        assertTrue(dir.exists() || dir.mkdirs());
        File file = new File(dir, "phase4_activity_" + System.currentTimeMillis() + ".txt");
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        }

        DocumentItem doc = new DocumentItem();
        doc.setUserId(userId);
        doc.setSubjectId(subject.getId());
        doc.setFileName("vong_doi_activity.txt");
        doc.setFileType("TXT");
        doc.setFileSize(file.length());
        doc.setLocalPath(file.getAbsolutePath());
        doc.setProcessingStatus(DocumentItem.STATUS_PENDING);
        doc.setUploadedAt(DateTimeUtils.nowIsoString());
        long localDocId = documentRepository.insertDocument(doc);
        assertTrue(localDocId > 0);

        // 4. Upload multipart thật (chạy trên background thread của test, không phải Main Thread)
        StudyDtos.DocumentDto uploaded = documentRepository.uploadFileToBackendBlocking(
                localDocId, userId, Long.parseLong(subject.getRemoteId()),
                file, "vong_doi_activity.txt", null);
        assertNotNull(uploaded);
        assertTrue(uploaded.id > 0);

        // 5. Poll trạng thái tới khi COMPLETED/FAILED
        DocumentItem current = documentRepository.getDocumentById(localDocId, userId);
        assertEquals(String.valueOf(uploaded.id), current.getRemoteId());
        long deadline = System.currentTimeMillis() + 180_000L;
        while (System.currentTimeMillis() < deadline) {
            Result<DocumentItem> poll = new Result<>();
            documentRepository.pollDocumentStatus(current, userId, poll.callback());
            current = poll.await();
            String st = current.getProcessingStatus();
            if (DocumentItem.STATUS_COMPLETED.equals(st) || DocumentItem.STATUS_FAILED.equals(st)) {
                break;
            }
            Thread.sleep(2000);
        }
        assertEquals("Lỗi xử lý: " + current.getErrorMessage(),
                DocumentItem.STATUS_COMPLETED, current.getProcessingStatus());
        assertTrue(current.getTotalPages() >= 1);

        // 6. Đồng bộ danh sách tài liệu từ Backend (không tạo bản ghi trùng)
        Result<List<DocumentItem>> syncDocs = new Result<>();
        documentRepository.syncDocumentsFromBackend(userId, subject.getId(), syncDocs.callback());
        List<DocumentItem> docs = syncDocs.await();
        assertEquals(1, docs.size());
        assertEquals(DocumentItem.STATUS_COMPLETED, docs.get(0).getProcessingStatus());

        // 7. Xóa tài liệu trên cả Backend và SQLite
        Result<Boolean> del = new Result<>();
        documentRepository.deleteDocumentSynced(current, userId, true, del.callback());
        assertTrue(del.await());
        assertNull(documentRepository.getDocumentById(localDocId, userId));
        Result<List<DocumentItem>> afterDel = new Result<>();
        documentRepository.syncDocumentsFromBackend(userId, subject.getId(), afterDel.callback());
        assertTrue(afterDel.await().isEmpty());

        // 8. Xóa môn học trên cả hai phía
        Result<Boolean> delSubj = new Result<>();
        subjectRepository.deleteSubjectSynced(subject, userId, true, delSubj.callback());
        assertTrue(delSubj.await());
        Result<List<Subject>> afterSubj = new Result<>();
        subjectRepository.syncSubjectsFromBackend(userId, afterSubj.callback());
        assertTrue(afterSubj.await().isEmpty());
    }

    @Test
    public void unreachableBackend_returnsRealErrorWithoutFakeData() throws Exception {
        sessionManager.setBackendUrl("http://10.0.2.2:8999");
        Result<AuthDtos.UserDto> login = new Result<>();
        new AuthRepository(appContext).login("x@y.z", "whatever123", false, login.callback());
        String err = login.awaitError();
        assertTrue(err.contains("8999"));
        assertFalse(sessionManager.isLoggedIn());
        sessionManager.setBackendUrl(SessionManager.DEFAULT_EMULATOR_BACKEND_URL);
    }
}
