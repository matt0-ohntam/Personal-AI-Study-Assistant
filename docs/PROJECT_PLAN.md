# KẾ HOẠCH DỰ ÁN (PROJECT PLAN)
**Dự án:** Personal AI Study Assistant – Mobile RAG  
**Mô hình:** Client – Server (Android Native Java/XML/SQLite + Python FastAPI RAG Backend)  
**Ngày lập kế hoạch:** 03/12/2026  

---

## 1. Mục tiêu dự án

Xây dựng hoàn chỉnh hệ thống **Personal AI Study Assistant – Mobile RAG** hỗ trợ sinh viên và người học ôn thi trực tiếp trên kho tài liệu cá nhân của mình (PDF, DOCX, PPTX, TXT), bao gồm đầy đủ 9 module nghiệp vụ thực tế:
1. **Quản lý người dùng (Authentication & Profile)**: Đăng ký, đăng nhập, đăng xuất, làm mới phiên (JWT), đổi mật khẩu, quản lý hồ sơ.
2. **Quản lý môn học (Subject Management)**: Thêm, sửa, xóa đồng bộ (cascade dữ liệu liên quan), thống kê số lượng tài liệu và tiến độ từng môn.
3. **Quản lý tài liệu cá nhân (Document Management)**: Chọn file qua cơ chế hệ thống Android, kiểm tra định dạng/dung lượng, lưu bản sao cục bộ vào Internal Storage, tải lên Backend, theo dõi trạng thái xử lý (`PENDING`, `UPLOADING`, `PROCESSING`, `COMPLETED`, `FAILED`), xóa đồng bộ Vector DB.
4. **Chat với tài liệu – Core RAG**: Hỏi đáp tiếng Việt theo phạm vi môn học/tài liệu, Hybrid Retrieval + Reranking, chống Hallucination nghiêm ngặt, hiển thị trích dẫn nguồn (tên file, số trang/slide) và lưu lịch sử hội thoại.
5. **Tóm tắt tài liệu (Document Summary)**: Tóm tắt toàn bộ/theo chương/trang, danh sách khái niệm quan trọng, ghi chú ôn tập (ngắn, chi tiết, gạch đầu dòng, đề cương), lưu xem lại offline.
6. **Tạo đề thi và kiểm tra (Exam & Assessment)**: Cấu hình đề thi tùy chỉnh (môn, tài liệu, chủ đề, số câu, độ khó, loại câu hỏi: trắc nghiệm 1 đáp án, nhiều đáp án, Đúng/Sai, tự luận), làm bài có đồng hồ đếm giờ, chấm điểm tự động (trắc nghiệm) & nhận xét AI (tự luận), giải thích đáp án kèm nguồn trang, lưu lịch sử thi.
7. **Flashcard & Spaced Repetition**: Sinh Flashcard tự động bằng AI từ tài liệu hoặc tạo thủ công, lật thẻ học tập, đánh dấu Đã nhớ / Chưa nhớ, tính ngày ôn tập tiếp theo (thuật toán SM-2 rút gọn).
8. **Theo dõi tiến độ học tập (Learning Analytics)**: Thống kê từ dữ liệu thực tế (số môn, tài liệu, câu hỏi chat, bài thi, điểm trung bình, tỷ lệ đúng, Flashcard đã học, chủ đề hay sai).
9. **Cài đặt (Settings)**: Cấu hình Backend API URL (Emulator `10.0.2.2` / LAN IP cho máy thật), thông báo ôn tập, dọn cache/lịch sử cục bộ, quản lý phiên.

---

## 2. Kết quả khảo sát hiện trạng Workspace (Phase 0)

### 2.1. Thành phần đã có trong Workspace (`C:\PersonalAIStudyAssistant`)
- `Promt.md`: Tài liệu đặc tả yêu cầu nghiệp vụ, kiến trúc và lộ trình triển khai chi tiết.
- `docs/reference/`: Bộ 6 slide bài giảng môn **Lập trình trên thiết bị di động** (ThS. Nguyễn Trung Hiếu – PTIT):
  - `02Chuong01_GioithieuAndroid.pdf`: Kiến trúc Android, Android Studio, cấu trúc project Java/XML/Gradle.
  - `03Chuong02_TPCoBanAndroid.pdf`: `Activity`, `Service`, `ContentProvider`, `BroadcastReceiver`, `Intent` (Explicit/Implicit), `Context`, Task/Back Stack, vòng đời `Activity`, truyền dữ liệu qua `Bundle` (`Parcelable`, `Serializable`).
  - `04Chuong03_Layout.pdf`: `View`/`ViewGroup`, `LinearLayout`, `RelativeLayout`, `FrameLayout`, `TableLayout`, `ConstraintLayout`, các Widget (`TextView`, `Button`, `EditText`, `ImageView`, `CheckBox`, `RadioButton`/`RadioGroup`, `Switch`, `ListView`, `GridView`), `ArrayAdapter` & custom `BaseAdapter`, `Drawable` (`shape`, `selector`, `vector`).
  - `05Chuong04_1_Fragment.pdf`: Vòng đời `Fragment`, gắn động vào `FrameLayout` bằng `FragmentManager` & `FragmentTransaction`, giao tiếp Fragment qua `Activity` và `Interface`.
  - `06Chuong05_Storage_Shared Preferences.pdf`: `Internal Storage` (`openFileOutput`, `openFileInput`, `getCacheDir`), `External Storage`, `SharedPreferences` (`MODE_PRIVATE`, `Editor`).
  - `07Chuong06_SQLite.pdf`: Kiểu dữ liệu SQLite (`NULL`, `INTEGER`, `REAL`, `TEXT`, `BLOB`), `SQLiteOpenHelper` (`onCreate`, `onUpgrade`, `onOpen`), thao tác CRUD với `SQLiteDatabase`, `ContentValues`, `Cursor` kết hợp `BaseAdapter` hiển thị lên `ListView`.

### 2.2. Thành phần chưa có (cần xây dựng mới hoàn toàn)
- `android-app/`: Chưa có project Android Studio.
- `backend/`: Chưa có project Python FastAPI và pipeline RAG.
- Bộ tài liệu kỹ thuật chi tiết (`SRS.md`, `DATABASE_DESIGN.md`, `API_DOCUMENTATION.md`, `USER_GUIDE.md`, `TEST_REPORT.md`, `README.md`).

### 2.3. Hiện trạng môi trường máy phát triển
| Thành phần | Trạng thái trên máy | Chi tiết ghi nhận |
| :--- | :--- | :--- |
| Hệ điều hành | Sẵn sàng | Windows 10/11 (Build 26200) |
| JDK hệ thống (`JAVA_HOME`) | Sẵn sàng (cần lưu ý version) | Oracle JDK `24.0.2` (`C:\Program Files\Java\jdk-24`) |
| JDK 17 LTS | Sẵn sàng | Eclipse Adoptium `17.0.16.8-hotspot` |
| Android Studio JBR | Sẵn sàng | OpenJDK `25.0.2` (`C:\Program Files\Android\Android Studio\jbr`) |
| Gradle & AGP trong cache | Sẵn sàng | `gradle-9.5.0-bin`, Android Gradle Plugin `9.3.3` |
| Android SDK | Sẵn sàng | `C:\Users\Thai Tue\AppData\Local\Android\Sdk` (`platforms\android-37.0`, `build-tools\36.0.0`, `adb 37.0.1`) |
| Android Emulator (AVD) | Sẵn sàng | 2 máy ảo đã tạo: `Medium_Phone`, `Pixel_4` |
| Python & pip | Sẵn sàng | Python `3.11.9`, `pip 26.2.1` |
| Local LLM / OCR CLI | Chưa cài sẵn trên PATH | Chưa có `ollama` hoặc `tesseract` trên PATH |

---

## 3. Lộ trình triển khai 10 Phase và Tiêu chí nghiệm thu

### Phase 0 – Khảo sát Workspace và Lập kế hoạch (Hiện tại)
- **Công việc**: Khảo sát thư mục, đọc hiểu 6 slide bài giảng, kiểm tra môi trường SDK/JDK/Python, phân tích rủi ro kỹ thuật, thiết kế kiến trúc tổng thể.
- **Đầu ra**: `docs/PROJECT_PLAN.md`, `docs/TECH_STACK.md`, `docs/ARCHITECTURE.md`, `docs/IMPLEMENTATION_PROGRESS.md`.
- **Tiêu chí hoàn thành**: Báo cáo đầy đủ kết quả khảo sát và được xác nhận trước khi viết code Phase 1.

### Phase 1 – Khởi tạo Android Studio Project & Khung Giao Diện Chính
- **Công việc**:
  - Khởi tạo `android-app/` chuẩn Android Studio (100% Java + XML, không Kotlin, không Compose).
  - Cấu hình `settings.gradle`, `build.gradle`, `gradle-wrapper.properties`, `local.properties`, `AndroidManifest.xml`.
  - Xây dựng bộ màu xanh dương – trắng, style, drawable shapes/selectors chuẩn Chương 3.
  - Tạo `SplashActivity`, `LoginActivity`, `RegisterActivity`, `MainActivity` (với `BottomNavigationView` + `FrameLayout` nạp 5 Fragment chính bằng `FragmentManager`/`FragmentTransaction` chuẩn Chương 4.1: `HomeFragment`, `DocumentsFragment`, `ChatFragment`, `StudyHubFragment`, `ProfileFragment`) cùng `SettingsActivity`.
- **Tiêu chí hoàn thành**: `./gradlew assembleDebug` thành công 0 lỗi, kiểm tra không tồn tại file `.kt` hay dependency Compose, chạy thực tế trên Emulator và điều hướng mượt mà.

### Phase 2 – Database Cục Bộ (SQLiteOpenHelper) & Storage (Internal/SAF/SharedPreferences)
- **Công việc**:
  - Xây dựng `DatabaseHelper extends SQLiteOpenHelper` (chuẩn Chương 6) với `PRAGMA foreign_keys = ON`, index, transaction và truy vấn tham số `?` (`selectionArgs`).
  - Tạo đầy đủ các bảng: `subjects`, `documents`, `conversations`, `messages`, `summaries`, `exams`, `exam_questions`, `flashcards`, `study_progress` và tài liệu `docs/DATABASE_DESIGN.md`.
  - Tạo các lớp Model (`Parcelable`/`Serializable` chuẩn Chương 2) và DAO/Repository cho từng bảng.
  - Tích hợp `SessionManager` & `AppPreferences` dùng `SharedPreferences` (chuẩn Chương 5).
  - Xây dựng `FileStorageHelper` chọn file qua `Intent.ACTION_OPEN_DOCUMENT` và sao chép an toàn vào `Internal Storage` (`getFilesDir()/documents/`), kiểm tra định dạng (PDF, DOCX, PPTX, TXT), file rỗng, giới hạn dung lượng.
  - Hoàn thiện UI + nghiệp vụ CRUD cục bộ cho Môn học (`SubjectListActivity`/`SubjectDetailActivity`) và chọn/quản lý Tài liệu cục bộ.
- **Tiêu chí hoàn thành**: Thêm/sửa/xóa môn học và tài liệu trên ứng dụng thật, đóng mở lại app dữ liệu vẫn toàn vẹn, nâng cấp version DB không mất dữ liệu.

### Phase 3 – Xây dựng Backend FastAPI & Hệ Thống API Nghiệp Vụ
- **Công việc**:
  - Khởi tạo `backend/` với Python `venv`, `requirements.txt`, `.env.example`.
  - Thiết kế Database Backend (SQLAlchemy + SQLite `backend_app.db`) tách biệt hoàn toàn với Android.
  - Xây dựng JWT Authentication (`register`, `login`, `refresh`, `me`, `logout`, `change-password`, `update-profile`) với mật khẩu băm `bcrypt`.
  - Xây dựng đầy đủ nhóm RESTful API có phân quyền chặt theo `user_id`: Subjects, Documents, Chat/Conversations, Summaries, Exams, Flashcards, Progress, cùng tài liệu `docs/API_DOCUMENTATION.md`.
- **Tiêu chí hoàn thành**: Server FastAPI khởi chạy thành công, kiểm thử tự động (`pytest` + HTTP client) và kiểm tra OpenAPI/Swagger xác nhận xác thực, validation và chống truy cập chéo tài khoản.

### Phase 4 – Tích hợp Mobile Android với Backend REST API
- **Công việc**:
  - Xây dựng tầng `network/` bằng Java (`ApiClient` với `OkHttp3` + `Gson`, Auth Interceptor, Token Refresh tự động, cấu hình URL linh hoạt `10.0.2.2` cho Emulator và LAN IP cho máy thật trong Settings).
  - Xử lý bất đồng bộ bằng `ExecutorService` + `Handler(Looper.getMainLooper())` (không gọi mạng trên Main Thread).
  - Kết nối thật các luồng: Đăng ký/Đăng nhập/Đăng xuất, Đồng bộ Môn học, Upload Tài liệu multipart (có hủy tải lên, xử lý lỗi mạng/file trùng), Polling/Đồng bộ trạng thái xử lý tài liệu.
- **Tiêu chí hoàn thành**: Android Emulator giao tiếp thực tế với Backend FastAPI trên máy host qua `http://10.0.2.2:8000`, đồng bộ dữ liệu hai chiều giữa Backend và SQLite cục bộ.

### Phase 5 – Xây dựng Pipeline Mobile RAG Thực Tế
- **Công việc**:
  - Triển khai trích xuất văn bản đa định dạng: PDF (`PyMuPDF` theo từng trang), DOCX (`python-docx`), PPTX (`python-pptx` theo từng slide), TXT (UTF-8/encoding detection) + nhánh OCR dự phòng cho trang scan.
  - Làm sạch văn bản tiếng Việt (chuẩn hóa Unicode NFC, loại bỏ ký tự rác, giữ cấu trúc chương/mục).
  - Chia đoạn (`Chunking`) có overlap và gắn đầy đủ metadata (`user_id`, `subject_id`, `document_id`, `file_name`, `page_number`, `chunk_index`).
  - Tích hợp Embedding hỗ trợ tiếng Việt (mô hình đa ngôn ngữ local `sentence-transformers` hoặc Gemini/OpenAI Embedding qua `.env`) + lưu trữ Vector Database (`ChromaDB`) có xóa đồng bộ theo `document_id`.
  - Xây dựng **Hybrid Retrieval** (Vector Search + BM25 tiếng Việt) + **Reranking** + **LLM Generation** kèm quy tắc chống Hallucination, chống Prompt Injection từ tài liệu và trích dẫn chính xác nguồn trang.
- **Tiêu chí hoàn thành**: Kiểm thử bằng bộ tài liệu tiếng Việt thực tế (bao gồm chính các slide PDF trong workspace hoặc tài liệu mẫu học thuật), đánh giá độ chính xác trích dẫn và khả năng từ chối khi tài liệu không có thông tin.

### Phase 6 – Hoàn thiện AI Chat & Tóm Tắt Tài Liệu trên Android
- **Công việc**:
  - Hoàn thiện `ChatFragment`, `ChatHistoryActivity`, `MessageAdapter` hiển thị tin nhắn User/AI, trạng thái đang suy nghĩ, lỗi mạng, danh sách tài liệu đang chọn và thẻ nguồn trích dẫn (bấm xem chi tiết trang/đoạn trích).
  - Lưu lịch sử hội thoại vào bảng `conversations` & `messages` trong SQLite, tạo mới / tiếp tục / xóa hội thoại.
  - Xây dựng `SummaryActivity` (chọn chế độ tóm tắt ngắn, chi tiết, gạch đầu dòng, đề cương, khái niệm quan trọng; phạm vi toàn bài/chương/trang) và lưu bản tóm tắt vào bảng `summaries`.
- **Tiêu chí hoàn thành**: Hỏi đáp và tóm tắt hoạt động trực tiếp trên tài liệu đã upload `COMPLETED`, hiển thị nguồn tham chiếu thật.

### Phase 7 – Thi Thử (Exam) & Flashcard Ôn Tập
- **Công việc**:
  - Xây dựng `ExamConfigActivity`, `ExamTakingActivity`, `ExamResultActivity` hỗ trợ câu hỏi trắc nghiệm 1 đáp án (`RadioGroup`), nhiều đáp án (`CheckBox`), Đúng/Sai (`RadioGroup`), tự luận (`EditText`).
  - Không lộ đáp án trước khi nộp; chấm điểm tự động trắc nghiệm + chấm/nhận xét tự luận bằng AI (ghi rõ đánh giá tự động), hiển thị giải thích và nguồn trang sau khi nộp, lưu vào `exams` & `exam_questions`.
  - Xây dựng `FlashcardListActivity`, `FlashcardStudyActivity` (tạo tự động từ tài liệu bằng AI + thêm/sửa/xóa thủ công, lật thẻ mặt trước/sau, đánh giá Đã nhớ/Chưa nhớ, cập nhật `next_review_date` theo Spaced Repetition).
- **Tiêu chí hoàn thành**: Đề thi sinh đúng schema từ nội dung tài liệu, chấm điểm chính xác, lưu lịch sử xem lại được, Flashcard học và lọc thẻ cần ôn tập hoạt động thực tế.

### Phase 8 – Dashboard & Thống Kê Tiến Độ Học Tập
- **Công việc**:
  - Hoàn thiện `HomeFragment` (Main Dashboard) và `LearningProgressActivity` tổng hợp số liệu thực tế từ SQLite + Backend API (`study_progress`, `exams`, `exam_questions`, `flashcards`, `messages`, `documents`).
  - Tính toán điểm trung bình, tỷ lệ trả lời đúng, số Flashcard đã thuộc, tiến độ từng môn và thống kê các chủ đề/tài liệu người dùng thường trả lời sai để gợi ý ôn lại.
- **Tiêu chí hoàn thành**: 100% con số trên Dashboard phản ánh đúng hoạt động thật (tài khoản mới hiển thị 0 và empty state rõ ràng, sau khi học/thi cập nhật tức thời).

### Phase 9 – Kiểm Thử Toàn Diện, Đóng Gói Tài Liệu & Bàn Giao
- **Công việc**:
  - Kiểm thử toàn diện Android (Gradle Sync, Build APK, điều hướng, SQLite, SharedPreferences, SAF File Picker, Upload, Offline/Online sync).
  - Kiểm thử toàn diện Backend & kịch bản biên/nghiệp vụ (đăng nhập sai, token hết hạn, upload file rỗng/sai định dạng/quá dung lượng/trùng lặp, mất mạng, xóa tài liệu không còn xuất hiện trong RAG, cô lập dữ liệu giữa 2 user khác nhau, AI từ chối câu hỏi ngoài tài liệu).
  - Biên soạn đầy đủ `docs/SRS.md`, `docs/TEST_REPORT.md`, `docs/USER_GUIDE.md`, `README.md` gốc, `android-app/README.md`, `backend/README.md`.
- **Tiêu chí hoàn thành**: Tất cả bài kiểm thử vượt qua có bằng chứng thực tế, tài liệu hướng dẫn chạy độc lập rõ ràng cho cả Emulator và điện thoại Android thật.

---

## 4. Phân tích rủi ro kỹ thuật và Giải pháp giảm thiểu

| STT | Rủi ro kỹ thuật | Mức độ | Nguyên nhân phát sinh | Giải pháp xử lý chủ động |
| :---: | :--- | :---: | :--- | :--- |
| 1 | **Tương thích phiên bản JDK – Gradle – AGP trên máy hiện tại** | Cao | Máy đang đặt `JAVA_HOME` là JDK 24, trong khi cache có Gradle `9.5.0`, AGP `9.3.3`, Android SDK `android-37.0` và JBR `25.0.2` (cũng có JDK 17). Nếu cấu hình lệch version hoặc truyền flag Kotlin mặc định của AGP 9 sẽ lỗi build hoặc dính Kotlin. | Cấu hình `gradle.properties` trỏ `org.gradle.java.home` về JBR của Android Studio (hoặc JDK tương thích với AGP đã chọn), cấu hình `compileOptions` Java 11/17 cho mã nguồn Java thuần, tắt hoàn toàn Kotlin nếu AGP 9 tự bật built-in Kotlin hoặc dùng cấu hình Java-only chuẩn và kiểm chứng ngay bằng `./gradlew assembleDebug` ở Phase 1. |
| 2 | **Biến môi trường `ANDROID_HOME` chưa được khai báo trên Windows** | Trung bình | Khảo sát cho thấy SDK nằm ở `C:\Users\Thai Tue\AppData\Local\Android\Sdk` nhưng biến môi trường hệ thống `ANDROID_HOME` đang trống. | Tự động tạo `android-app/local.properties` khai báo chính xác `sdk.dir` (và thêm `local.properties` vào `.gitignore`) để cả CLI Gradle và Android Studio đều nhận diện ngay lập tức. |
| 3 | **Chưa có API Key LLM trả phí hoặc công cụ Ollama/Tesseract cài sẵn** | Cao | Người dùng chưa cung cấp `.env` chứa API key LLM, máy cũng chưa cài `ollama` hay `tesseract` trên PATH. | 1) Dùng mô hình Embedding đa ngôn ngữ miễn phí chạy local (`sentence-transformers`) làm mặc định để pipeline trích xuất + chunk + vector search hoạt động độc lập không tốn phí.<br>2) Thiết kế `LLMService` đa provider (`gemini`, `openai`, `ollama`) cấu hình qua `.env` kèm thông báo lỗi chuẩn hóa (`503 LLM_NOT_CONFIGURED`) khi thiếu key, tuyệt đối không sinh câu trả lời giả.<br>3) Với OCR: dùng `PyMuPDF` cho PDF văn bản số; kiểm tra động `pytesseract`/Tesseract và hướng dẫn cài đặt rõ trong `README.md`. |
| 4 | **Giới hạn Scoped Storage trên Android 10–17 (API 29–37)** | Trung bình | Slide bài giảng Chương 5 minh họa `Environment.getExternalStorageDirectory()`, nhưng trên Android hiện đại (API 37 trên máy) truy cập trực tiếp đường dẫn thẻ nhớ bị chặn. | Sử dụng chuẩn Storage Access Framework (`Intent.ACTION_OPEN_DOCUMENT`) nhận `Uri`, đọc qua `ContentResolver.openInputStream(uri)` và lưu bản sao quản lý vào `Internal Storage` (`Context.getFilesDir()`) đúng kiến thức Chương 5 và đúng yêu cầu Mục III.3.B của `Promt.md`. |
| 5 | **Timeout khi xử lý tài liệu lớn hoặc sinh đề thi bằng AI** | Trung bình | Quá trình trích xuất PDF nhiều trang, tạo Embedding và gọi LLM có thể mất 10–60 giây. | 1) Tách việc xử lý tài liệu ở Backend sang `BackgroundTasks` của FastAPI: API upload lưu file trả về ngay trạng thái `PROCESSING`, Android polling/làm mới qua `GET /api/documents/{id}/status`.<br>2) Cấu hình read timeout hợp lý (60–90s) trên HTTP Client cho các tác vụ sinh câu trả lời/đề thi/flashcard kèm UI Loading & nút Hủy. |
| 6 | **Hallucination & rò rỉ dữ liệu chéo giữa các tài khoản trong RAG** | Cao | Nếu Vector DB chỉ tìm theo ngữ nghĩa mà quên lọc metadata `user_id`/`subject_id`, người dùng A có thể truy xuất nhầm tài liệu của người dùng B. | Bắt buộc gắn `user_id`, `subject_id`, `document_id` vào mọi bản ghi SQL và mọi vector metadata trong ChromaDB; mọi truy vấn retrieval đều truyền bộ lọc cứng `where={"user_id": current_user.id, ...}` và kiểm tra quyền sở hữu tài liệu trước khi đưa vào context LLM. |
