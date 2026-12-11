package com.example.studyassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import com.example.studyassistant.models.DocumentItem;
import com.example.studyassistant.utils.FileStorageHelper;

import org.junit.Test;

/**
 * Kiểm thử đơn vị cho kiểm tra định dạng, kích thước tệp và hiển thị thông tin tài liệu (Module 3).
 */
public class FileStorageHelperUnitTest {

    @Test
    public void extractUppercaseExtension_parsesSupportedFormats() {
        assertEquals("PDF", FileStorageHelper.extractUppercaseExtension("BaiGiang_Chuong1.pdf"));
        assertEquals("DOCX", FileStorageHelper.extractUppercaseExtension("DeCuongOnTap.Docx"));
        assertEquals("PPTX", FileStorageHelper.extractUppercaseExtension("Slide_SQLite.PPTX"));
        assertEquals("TXT", FileStorageHelper.extractUppercaseExtension("ghi_chu.txt"));
        assertEquals("", FileStorageHelper.extractUppercaseExtension("khong_co_duoi"));
    }

    @Test
    public void validateFileAttributes_acceptsValidFilesAndRejectsInvalidCases() {
        assertNull(FileStorageHelper.validateFileAttributes("Chuong6_SQLite.pdf", "PDF", 1024L));
        assertNull(FileStorageHelper.validateFileAttributes("Note.txt", "TXT", 15L));

        // Từ chối định dạng lạ
        assertNotNull(FileStorageHelper.validateFileAttributes("malware.exe", "EXE", 2048L));
        // Từ chối file rỗng 0 byte
        assertNotNull(FileStorageHelper.validateFileAttributes("empty.pdf", "PDF", 0L));
        // Từ chối file vượt quá 25 MB
        assertNotNull(FileStorageHelper.validateFileAttributes(
                "huge.pdf", "PDF", FileStorageHelper.MAX_FILE_SIZE_BYTES + 1L));
    }

    @Test
    public void documentItem_formatsSizeAndVietnameseStatusAccurately() {
        DocumentItem doc = new DocumentItem();
        doc.setFileSize(1536L * 1024L); // 1.5 MB
        doc.setProcessingStatus(DocumentItem.STATUS_PENDING);

        assertEquals("1.50 MB", doc.getFormattedSize());
        assertEquals("Chờ đồng bộ Backend (PENDING)", doc.getStatusLabelVi());
    }
}
