package com.example.studyassistant.utils;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Tiện ích quản lý chọn file tài liệu qua ContentResolver (Storage Access Framework)
 * và lưu trữ bản sao riêng tư trong Internal Storage (Tuân thủ Chương 5 & Module 3).
 */
public class FileStorageHelper {

    public static final long MAX_FILE_SIZE_BYTES = 25L * 1024L * 1024L; // 25 MB

    private static final Set<String> SUPPORTED_EXTENSIONS = new HashSet<>(
            Arrays.asList("PDF", "DOCX", "PPTX", "TXT")
    );

    public static final String[] SUPPORTED_MIME_TYPES = new String[]{
            "application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "text/plain"
    };

    public static class PickedFileMeta {
        public final String displayName;
        public final String fileType;
        public final long sizeBytes;
        public final boolean valid;
        public final String validationError;

        public PickedFileMeta(String displayName, String fileType, long sizeBytes,
                              boolean valid, String validationError) {
            this.displayName = displayName;
            this.fileType = fileType;
            this.sizeBytes = sizeBytes;
            this.valid = valid;
            this.validationError = validationError;
        }
    }

    public static class SavedFileResult {
        public final File savedFile;
        public final long actualBytes;
        public final String sha256Hash;

        public SavedFileResult(File savedFile, long actualBytes, String sha256Hash) {
            this.savedFile = savedFile;
            this.actualBytes = actualBytes;
            this.sha256Hash = sha256Hash;
        }
    }

    public static PickedFileMeta inspectPickedUri(Context context, Uri uri) {
        if (uri == null) {
            return new PickedFileMeta("", "", 0L, false, "Không tìm thấy đường dẫn tài liệu.");
        }
        ContentResolver resolver = context.getContentResolver();
        String displayName = "";
        long size = -1L;

        try (Cursor cursor = resolver.query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                    displayName = cursor.getString(nameIndex);
                }
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    size = cursor.getLong(sizeIndex);
                }
            }
        } catch (Exception e) {
            return new PickedFileMeta("", "", 0L, false,
                    "Không thể đọc thông tin tệp: " + e.getMessage());
        }

        if (displayName == null || displayName.trim().isEmpty()) {
            String lastSegment = uri.getLastPathSegment();
            displayName = lastSegment != null ? lastSegment : "document";
        }

        String ext = extractUppercaseExtension(displayName);
        if (ext.isEmpty()) {
            // Thử suy luận từ MIME type của ContentResolver nếu tên file thiếu đuôi
            String mime = resolver.getType(uri);
            ext = mapMimeToExtension(mime);
            if (!ext.isEmpty()) {
                displayName = displayName + "." + ext.toLowerCase(Locale.US);
            }
        }

        String error = validateFileAttributes(displayName, ext, size);
        return new PickedFileMeta(
                displayName,
                ext,
                Math.max(size, 0L),
                error == null,
                error
        );
    }

    /**
     * Kiểm tra tính hợp lệ của định dạng và kích thước tài liệu (có thể kiểm thử độc lập bằng JUnit).
     *
     * @return null nếu hợp lệ, hoặc chuỗi thông báo lỗi tiếng Việt nếu không hợp lệ.
     */
    public static String validateFileAttributes(String fileName, String uppercaseExt, long sizeBytes) {
        if (fileName == null || fileName.trim().isEmpty()) {
            return "Tên tài liệu không hợp lệ.";
        }
        if (uppercaseExt == null || !SUPPORTED_EXTENSIONS.contains(uppercaseExt.toUpperCase(Locale.US))) {
            return "Định dạng không hỗ trợ. Chỉ chấp nhận: PDF, DOCX, PPTX, TXT.";
        }
        if (sizeBytes == 0L) {
            return "Tệp tài liệu đang trống (0 byte). Vui lòng chọn tệp có nội dung.";
        }
        if (sizeBytes > MAX_FILE_SIZE_BYTES) {
            return "Tệp vượt quá giới hạn dung lượng 25 MB.";
        }
        return null;
    }

    public static String extractUppercaseExtension(String fileName) {
        if (fileName == null) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(dot + 1).trim().toUpperCase(Locale.US);
    }

    public static String sanitizeFileName(String rawName) {
        if (rawName == null || rawName.trim().isEmpty()) {
            return "document.txt";
        }
        String cleaned = rawName.trim().replaceAll("[^a-zA-Z0-9._\\-\\p{L}]", "_");
        if (cleaned.length() > 100) {
            cleaned = cleaned.substring(cleaned.length() - 100);
        }
        return cleaned;
    }

    /**
     * Sao chép luồng dữ liệu từ Uri vào thư mục Internal Storage riêng tư của người dùng,
     * đồng thời tính mã băm SHA-256 và hỗ trợ hủy giữa chừng (AtomicBoolean).
     */
    public static SavedFileResult copyUriToInternalStorage(Context context,
                                                           String userId,
                                                           Uri sourceUri,
                                                           String originalFileName,
                                                           AtomicBoolean cancelFlag) throws Exception {
        File userDocsDir = getUserDocumentsDir(context, userId);
        if (!userDocsDir.exists() && !userDocsDir.mkdirs()) {
            throw new IllegalStateException("Không thể khởi tạo thư mục lưu trữ nội bộ.");
        }

        String safeName = System.currentTimeMillis() + "_" + sanitizeFileName(originalFileName);
        File targetFile = new File(userDocsDir, safeName);

        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        long totalBytes = 0L;
        byte[] buffer = new byte[8192];

        try (InputStream in = context.getContentResolver().openInputStream(sourceUri);
             FileOutputStream out = new FileOutputStream(targetFile)) {

            if (in == null) {
                throw new IllegalArgumentException("Không mở được luồng đọc tệp từ thiết bị.");
            }

            int read;
            while ((read = in.read(buffer)) != -1) {
                if (cancelFlag != null && cancelFlag.get()) {
                    out.close();
                    //noinspection ResultOfMethodCallIgnored
                    targetFile.delete();
                    throw new InterruptedException("Người dùng đã hủy quá trình sao lưu tài liệu.");
                }
                totalBytes += read;
                if (totalBytes > MAX_FILE_SIZE_BYTES) {
                    out.close();
                    //noinspection ResultOfMethodCallIgnored
                    targetFile.delete();
                    throw new IllegalArgumentException("Tệp vượt quá giới hạn dung lượng 25 MB.");
                }
                out.write(buffer, 0, read);
                digest.update(buffer, 0, read);
            }
            out.flush();
        } catch (Exception e) {
            if (targetFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                targetFile.delete();
            }
            throw e;
        }

        if (totalBytes == 0L) {
            //noinspection ResultOfMethodCallIgnored
            targetFile.delete();
            throw new IllegalArgumentException("Tệp tài liệu rỗng (0 byte).");
        }

        StringBuilder hexHash = new StringBuilder();
        for (byte b : digest.digest()) {
            hexHash.append(String.format("%02x", b));
        }

        return new SavedFileResult(targetFile, totalBytes, hexHash.toString());
    }

    public static File getUserDocumentsDir(Context context, String userId) {
        String safeUser = (userId == null || userId.trim().isEmpty()) ? "local_default" : userId.trim();
        File root = new File(context.getFilesDir(), "documents");
        return new File(root, safeUser);
    }

    private static String mapMimeToExtension(String mime) {
        if (mime == null) {
            return "";
        }
        switch (mime.toLowerCase(Locale.US)) {
            case "application/pdf":
                return "PDF";
            case "application/vnd.openxmlformats-officedocument.wordprocessingml.document":
                return "DOCX";
            case "application/vnd.openxmlformats-officedocument.presentationml.presentation":
                return "PPTX";
            case "text/plain":
                return "TXT";
            default:
                return "";
        }
    }
}
