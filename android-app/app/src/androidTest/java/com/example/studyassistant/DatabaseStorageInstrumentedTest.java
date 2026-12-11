package com.example.studyassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.studyassistant.database.DatabaseHelper;
import com.example.studyassistant.models.DocumentItem;
import com.example.studyassistant.models.Subject;
import com.example.studyassistant.repositories.DocumentRepository;
import com.example.studyassistant.repositories.LearningStatsRepository;
import com.example.studyassistant.repositories.SubjectRepository;
import com.example.studyassistant.utils.FileStorageHelper;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Kiểm thử thực tế trên thiết bị/máy ảo Android cho toàn bộ tiêu chí nghiệm thu Phase 2:
 * 1. Singleton DatabaseHelper (không tạo database trùng lặp).
 * 2. CRUD Môn học (Thêm, Sửa, Xóa kèm cascade tài liệu & xóa file vật lý).
 * 3. Lưu tệp vào Internal Storage từ Uri, phát hiện trùng SHA-256, xem & lọc tài liệu.
 * 4. Bảo toàn dữ liệu khi nâng cấp schema (onUpgrade).
 */
@RunWith(AndroidJUnit4.class)
public class DatabaseStorageInstrumentedTest {

    private static final String TEST_USER_ID = "test_phase2_user";

    private Context appContext;
    private SubjectRepository subjectRepository;
    private DocumentRepository documentRepository;
    private LearningStatsRepository statsRepository;

    @Before
    public void setUp() {
        appContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        subjectRepository = new SubjectRepository(appContext);
        documentRepository = new DocumentRepository(appContext);
        statsRepository = new LearningStatsRepository(appContext);

        // Dọn dữ liệu riêng của user kiểm thử trước mỗi lần chạy
        List<Subject> oldSubjects = subjectRepository.getAllSubjectsForUser(TEST_USER_ID);
        for (Subject s : oldSubjects) {
            subjectRepository.deleteSubjectWithRelatedData(s.getId(), TEST_USER_ID);
        }
    }

    @Test
    public void databaseHelper_isSingletonAndCreatesSingleDatabaseFile() {
        DatabaseHelper first = DatabaseHelper.getInstance(appContext);
        DatabaseHelper second = DatabaseHelper.getInstance(appContext);
        assertSame(first, second);

        SQLiteDatabase db = first.getWritableDatabase();
        assertTrue(db.isOpen());

        File dbFile = appContext.getDatabasePath(DatabaseHelper.DATABASE_NAME);
        assertTrue(dbFile.exists());
    }

    @Test
    public void subjectAndDocumentCrud_persistsUpdatesDeletesAndCleansInternalStorage() throws Exception {
        // 1. Tạo môn học
        long subjectId = subjectRepository.createSubject(
                TEST_USER_ID, "Lập trình Thiết bị Di động", "Java, XML, SQLite");
        assertTrue(subjectId > 0);
        assertTrue(subjectRepository.existsByName(
                TEST_USER_ID, "Lập trình Thiết bị Di động", -1L));

        // 2. Sửa môn học
        int updated = subjectRepository.updateSubject(
                subjectId, TEST_USER_ID, "Lập trình Android Native", "Chuẩn PTIT Chương 1-6");
        assertEquals(1, updated);

        Subject fetched = subjectRepository.getSubjectById(subjectId, TEST_USER_ID);
        assertNotNull(fetched);
        assertEquals("Lập trình Android Native", fetched.getName());

        // 3. Tạo file nguồn tạm thời và sao chép vào Internal Storage qua FileStorageHelper
        File sourceTemp = new File(appContext.getCacheDir(), "sample_sqlite_notes.txt");
        try (FileOutputStream fos = new FileOutputStream(sourceTemp)) {
            fos.write("Nội dung ôn tập SQLiteOpenHelper và SharedPreferences.".getBytes(StandardCharsets.UTF_8));
        }
        Uri sourceUri = Uri.fromFile(sourceTemp);

        FileStorageHelper.SavedFileResult saved = FileStorageHelper.copyUriToInternalStorage(
                appContext, TEST_USER_ID, sourceUri, "sample_sqlite_notes.txt", new AtomicBoolean(false));
        assertTrue(saved.savedFile.exists());
        assertTrue(saved.actualBytes > 0);

        // 4. Lưu metadata tài liệu vào SQLite
        DocumentItem doc = new DocumentItem();
        doc.setUserId(TEST_USER_ID);
        doc.setSubjectId(subjectId);
        doc.setFileName("sample_sqlite_notes.txt");
        doc.setFileType("TXT");
        doc.setFileSize(saved.actualBytes);
        doc.setFileHash(saved.sha256Hash);
        doc.setLocalUri(sourceUri.toString());
        doc.setLocalPath(saved.savedFile.getAbsolutePath());
        doc.setProcessingStatus(DocumentItem.STATUS_PENDING);

        long docId = documentRepository.insertDocument(doc);
        assertTrue(docId > 0);

        // 5. Phát hiện trùng lặp SHA-256 trong cùng môn học
        assertTrue(documentRepository.isDuplicateInSubject(
                TEST_USER_ID, subjectId, saved.sha256Hash, "other_name.txt", saved.actualBytes));

        // 6. Kiểm tra thống kê thực tế & số lượng tài liệu gắn với môn học
        LearningStatsRepository.OverviewStats overview = statsRepository.loadRealOverview(TEST_USER_ID);
        assertEquals(1, overview.totalSubjects);
        assertEquals(1, overview.totalDocuments);

        Subject subjectWithCount = subjectRepository.getSubjectById(subjectId, TEST_USER_ID);
        assertEquals(1, subjectWithCount.getDocumentCount());

        // 7. Nâng cấp schema giả lập (onUpgrade) không làm mất dữ liệu hiện có
        SQLiteDatabase writableDb = DatabaseHelper.getInstance(appContext).getWritableDatabase();
        DatabaseHelper.getInstance(appContext).onUpgrade(writableDb, 1, 2);

        DocumentItem afterUpgrade = documentRepository.getDocumentById(docId, TEST_USER_ID);
        assertNotNull(afterUpgrade);
        assertEquals("sample_sqlite_notes.txt", afterUpgrade.getFileName());

        // 8. Xóa môn học -> phải xóa đồng bộ cả tài liệu trong SQLite lẫn file vật lý trong Internal Storage
        boolean deletedSubject = subjectRepository.deleteSubjectWithRelatedData(subjectId, TEST_USER_ID);
        assertTrue(deletedSubject);
        assertNull(documentRepository.getDocumentById(docId, TEST_USER_ID));
        assertFalse(saved.savedFile.exists());

        //noinspection ResultOfMethodCallIgnored
        sourceTemp.delete();
    }
}

