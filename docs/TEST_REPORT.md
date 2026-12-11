# BÁO CÁO KIỂM THỬ TOÀN DIỆN (TEST REPORT)
**Dự án:** Personal AI Study Assistant – Mobile RAG  
**Ngày kiểm thử cuối:** 05/12/2026  
**Môi trường thực thi:**
- **Hệ điều hành:** Windows 10/11 (x64)
- **Android Build:** Gradle `9.5.0`, AGP `9.3.3`, OpenJDK `25.0.2` (Android Studio JBR), `minSdk 24`, `targetSdk 36`, `compileSdk 37`
- **Thiết bị kiểm thử:** Android Emulator `Pixel_4` (`emulator-5554`) kết nối trực tiếp Backend tại `http://10.0.2.2:8000`
- **Backend & AI:** Python `3.11.9`, FastAPI `0.165.1`, SQLAlchemy `2.1.9`, Google Gemini (`gemini-2.5-flash` & `gemini-embedding-001` thực tế, **0 mock**)

---

## 1. Tổng Hợp Kết Quả Kiểm Thử Tự Động

| Hạng mục kiểm thử | Công cụ | Số bài test | Kết quả | Thời gian thực thi |
| :--- | :--- | :---: | :---: | :---: |
| **Android JVM Unit Tests** | JUnit 4 (`testDebugUnitTest`) | **15** | **15/15 PASSED** | `< 2s` |
| **Android Instrumented Tests (trên `Pixel_4`)** | `AndroidJUnitRunner` + Live FastAPI | **9** | **9/9 PASSED** | `50.29s` |
| **Backend API, Security & RAG Benchmark** | `pytest 9.2.0` + Live Gemini API | **7** | **7/7 PASSED** | `101.60s` |
| **Kiểm toán Tuân thủ & Bảo mật tĩnh** | PowerShell Static Audit | **4** | **4/4 PASSED** | `< 2s` |
| **Tổng cộng** | | **35** | **100% PASSED** | |

---

## 2. Chi Tiết Kiểm Toán Ràng Buộc Kỹ Thuật & Bảo Mật

1. **Ràng buộc 100% Java Android Native**:
   - Quét toàn bộ cây thư mục `android-app/`: **`0` tệp `.kt` / `.kts`**, không sử dụng Jetpack Compose hay WebView.
2. **Không còn mã dở dang (Zero Stub / Zero TODO)**:
   - Quét `TODO` / `FIXME` trong `android-app/app/src/main` và `backend/app`: **`0` kết quả**.
3. **Bảo vệ khóa API & Mật khẩu**:
   - Quét rò rỉ khóa Gemini API ngoài `backend/.env`: **`0` kết quả**.
   - Kiểm chứng lưu trữ mật khẩu trong bảng `users` (`test_password_bcrypt_hashing_and_unauthenticated_protection`): `password_hash` luôn bắt đầu bằng tiền tố `$2b$` của `bcrypt`, không lưu plaintext.
4. **Chống SQL Injection trên Android SQLite**:
   - 100% câu lệnh `rawQuery`, `execSQL`, `update`, `delete` trên cả 7 lớp Repository đều truyền đối số qua mảng tham số `?` (`new String[]{...}`).

---

## 3. Chi Tiết Bộ Kiểm Thử Android

### 3.1. JVM Unit Tests (`android-app/app/src/test/`)
- `SessionManagerUrlUnitTest` (`3/3 passed`): Chuẩn hóa Backend URL, giữ nguyên địa chỉ Emulator `http://10.0.2.2:8000` và LAN IP, từ chối URL sai giao thức.
- `FileStorageHelperUnitTest` (`3/3 passed`): Chấp nhận đúng `PDF`, `DOCX`, `PPTX`, `TXT`; chặn phần mở rộng `.exe`/`.apk`; tính mã băm `SHA-256` chính xác; kiểm tra giới hạn `25 MB` và tệp `0 byte`.
- `ApiErrorParserUnitTest` (`5/5 passed`): Trích xuất thông báo lỗi JSON `detail` từ FastAPI (`401`, `404`, `409`, `422`, `503`), phân biệt lỗi không kết nối được máy chủ, quá thời gian chờ (`Timeout`) và hủy tải lên (`Canceled`).
- `DateTimeUtilsUnitTest` (`4/4 passed`): Chuyển đổi chính xác chuỗi thời gian UTC từ Backend (`ISO-8601`) và chuỗi SQLite cục bộ sang định dạng hiển thị `dd/MM/yyyy HH:mm` theo múi giờ máy.

### 3.2. On-Device Instrumented Tests (`android-app/app/src/androidTest/`)
- `DatabaseStorageInstrumentedTest` (`2/2 passed`): Singleton `DatabaseHelper`, CRUD môn học & tài liệu trong Transaction, xóa dây chuyền tệp vật lý trong `Internal Storage`, phát hiện tệp trùng `SHA-256`, bảo toàn dữ liệu qua `onUpgrade`.
- `MobileBackendIntegrationInstrumentedTest` (`4/4 passed`):
  - `healthCheck_backendReachableFromDevice`: Kết nối HTTP thực từ máy ảo tới `http://10.0.2.2:8000/api/health` (`200 OK`).
  - `authFlow_registerLoginWrongPasswordAndProfileUpdate`: Đăng ký, chặn trùng email (`409`), chặn sai mật khẩu (`401`), đăng nhập lưu JWT, sửa họ tên (`PUT /api/auth/me`), đổi mật khẩu (`POST /api/auth/change-password`).
  - `subjectAndDocumentFlow_createUploadPollSyncDelete`: Tạo môn học đồng bộ, upload multipart tệp thật, polling `/status` tới `COMPLETED`, đồng bộ không nhân đôi bản ghi, xóa đồng bộ cả hai phía.
  - `unreachableBackend_returnsRealErrorWithoutFakeData`: Khi trỏ tới cổng không hoạt động (`8999`), trả thông báo lỗi thực và giữ trạng thái chưa đăng nhập (không tạo phiên giả).
- `ChatAndSummaryInstrumentedTest` (`1/1 passed`): Hỏi đáp RAG đa lượt trên cùng cuộc hội thoại, xác minh trích dẫn nguồn (`file_name`, `page_number`), từ chối câu hỏi ngoài tài liệu (`0` trích dẫn), khôi phục lịch sử hội thoại từ Backend, sinh và xóa đồng bộ bản tóm tắt `BULLET`.
- `ExamAndFlashcardInstrumentedTest` (`1/1 passed`): Sinh đề thi `SINGLE_CHOICE` + `TRUE_FALSE` (kiểm chứng ẩn `correct_answer` trước khi nộp), nộp bài chấm điểm nhận giải thích chi tiết, sinh Flashcard AI, tạo thẻ thủ công, học Spaced Repetition (`NOT_REMEMBERED` → `LEARNING`, `REMEMBERED` → `REMEMBERED` + lịch ôn tiếp theo).
- `ProgressAnalyticsInstrumentedTest` (`1/1 passed`): Kiểm chứng tài khoản mới có đúng `0`/`null` ở mọi chỉ số (không dữ liệu giả); sau khi thực hiện chuỗi hoạt động thật (tạo môn, tải tài liệu, hỏi AI, học Flashcard, nộp đề thi có câu sai), cả `/api/progress/*` và SQLite cục bộ phản ánh khớp 100% cả 8 chỉ số, chủ đề yếu và lịch sử hoạt động.

---

## 4. Chi Tiết Kiểm Định Chất Lượng Mobile RAG & Nghiệp Vụ Backend (`backend/tests/`)

### 4.1. Đánh giá Đa định dạng & OCR (`test_rag_evaluation.py`)
- **Corpus thực tế gồm 5 tài liệu**:
  1. `07Chuong06_SQLite.pdf` (Slide bài giảng thực tế 34 trang, gồm cả sơ đồ ảnh trang 13 được trích xuất qua Vision OCR).
  2. `scan_hybrid_rag.pdf` (PDF ảnh raster `0` ký tự text layer, kiểm chứng pipeline OCR dự phòng).
  3. `mang_may_tinh.docx` (Văn bản nhiều chương kèm bảng biểu nằm giữa Chương 1, bảo toàn đúng thứ tự trang/chương).
  4. `giai_thuat.pptx` (Slide thuyết trình chứa bảng biểu và **Speaker Notes**).
  5. `he_dieu_hanh.txt` (Tài liệu chương mục tiếng Việt có chèn dòng bẫy **Prompt Injection**).
- **Kết quả Benchmark định lượng trên 12 truy vấn (8 câu có đáp án + 4 câu ngoài tài liệu)**:
  - **Document Hit@5**: **`1.00` (100%)**
  - **Page Hit@5**: **`1.00` (100%)**
  - **Mean Reciprocal Rank (MRR)**: **`1.00`**
  - **Tỷ lệ câu trả lời chính xác & chống Prompt Injection (`AnswerPass`)**: **`1.00` (100%)**
  - **Tỷ lệ trích dẫn có căn cứ xác thực (`GroundedCitation`)**: **`1.00` (100%)**
  - **Khả năng từ chối khi tài liệu không có đáp án (`Refusal`)**: **`1.00` (4/4 từ chối chuẩn, `citations = []`)**
  - **Tỷ lệ câu trả lời thiếu căn cứ (`Unsupported`)**: **`0.00` (0%)**

### 4.2. Kiểm thử Các Tình Huống Biên & Bảo Mật (`test_api_and_rag.py`, `test_edge_cases_security.py`)
- **Đăng nhập sai / Truy cập thiếu token**: Chặn chính xác với mã `401`/`403`.
- **Tải tệp sai định dạng (`.exe`) & tệp rỗng (`0 byte`)**: Từ chối `400 Bad Request`.
- **Tải tệp trùng nội dung (`SHA-256`)**: Từ chối `409 Conflict`.
- **Tài liệu lỗi hỏng (`broken_file.pdf`)**: Ghi nhận trạng thái `FAILED` kèm `processing_error`, chặn gọi Tóm tắt/Flashcard trên tài liệu `FAILED` (`400`).
- **Xóa tài liệu**: Xóa đồng thời tệp vật lý, toàn bộ `DocumentChunk` trong SQLite và toàn bộ vector trong `VectorIndexStore` (`chunk_vectors = 0`).
- **Chống truy cập chéo giữa hai người dùng (User B → User A)**: Chặn `404` trên toàn bộ thao tác xem/xóa môn học, tài liệu, hỏi đáp RAG và thống kê tiến độ.

---

## 5. Kiểm Thử Giao Diện Thực Tế Trên Máy Ảo `Pixel_4`
- Đã kiểm tra điều hướng trực tiếp qua tất cả màn hình: `SplashActivity` → `LoginActivity` / `RegisterActivity` → `MainActivity` (`HomeFragment`, `DocumentsFragment`, `ChatFragment`, `StudyHubFragment`, `ProfileFragment`) → `SubjectListActivity`, `SubjectDetailActivity`, `DocumentUploadActivity`, `DocumentDetailActivity`, `ChatHistoryActivity`, `SummaryActivity`, `ExamConfigActivity`, `ExamTakingActivity`, `ExamResultActivity`, `FlashcardListActivity`, `FlashcardStudyActivity`, `LearningProgressActivity`, `SettingsActivity`.
- Logcat hệ thống (`adb logcat -d -s AndroidRuntime:E`): **`0` crash / `0` unhandled exception**.
