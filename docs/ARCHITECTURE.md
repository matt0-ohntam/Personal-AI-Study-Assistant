# KIẾN TRÚC HỆ THỐNG (SYSTEM ARCHITECTURE)
**Dự án:** Personal AI Study Assistant – Mobile RAG  
**Phiên bản kiến trúc:** 1.0 (Phase 0 Baseline)

---

## 1. Sơ đồ Kiến trúc Tổng thể (Client – Server – RAG)

Hệ thống được thiết kế theo mô hình **Client – Server phân tách trách nhiệm rõ ràng**, kết hợp khả năng lưu trữ ngoại tuyến (Offline-capable Cache/History) trên Android và năng lực xử lý tài liệu + trí tuệ nhân tạo (RAG) tập trung trên Backend.

```mermaid
flowchart TB
    subgraph Android["ANDROID CLIENT (Java + XML + SQLite)"]
        UI["UI Layer\nActivities, Fragments, Adapters, XML Layouts"]
        REPO["Repository Layer\nAuth, Subject, Document, Chat, Summary, Exam, Flashcard, Progress"]
        LOCAL_DB[("SQLite Database\nSQLiteOpenHelper")]
        PREFS[("SharedPreferences\nSession Token & Config")]
        INT_STORE[("Internal Storage\nManaged Document Copies")]
        NET["Network Layer\nOkHttp3 + Gson + ExecutorService"]

        UI --> REPO
        REPO --> LOCAL_DB
        REPO --> PREFS
        REPO --> INT_STORE
        REPO --> NET
    end

    subgraph Server["FASTAPI BACKEND (Python 3.11)"]
        API["REST API Routers\nAuth | Subjects | Documents | Chat | Summaries | Exams | Flashcards | Progress"]
        AUTH_MW["Security & Ownership Guard\nJWT Auth + user_id Isolation"]
        SVC["Business & AI Services\nDocumentService | RAGService | QuizService | FlashcardService"]
        DOC_PIPE["Document Processing Pipeline\nExtract (PDF/DOCX/PPTX/TXT) -> OCR -> Clean -> Chunk"]
        HYBRID["Hybrid Retrieval & Reranking\nVector Search + BM25 + RRF + Reranker"]
        REL_DB[("Backend Relational DB\nSQLite / SQLAlchemy")]
        VEC_DB[("Vector Database\nChromaDB Persistent")]
        FILE_STORE[("Server File Storage\nbackend/storage/uploads/")]

        API --> AUTH_MW --> SVC
        SVC --> REL_DB
        SVC --> DOC_PIPE
        DOC_PIPE --> FILE_STORE
        DOC_PIPE --> VEC_DB
        SVC --> HYBRID
        HYBRID --> VEC_DB
    end

    subgraph AIProviders["PLUGGABLE AI PROVIDERS (.env)"]
        EMB["Embedding Provider\nLocal Multilingual / Gemini / OpenAI"]
        LLM["LLM Provider\nGemini / OpenAI-compatible / Ollama"]
    end

    NET <-->|"HTTP REST JSON / Multipart"| API
    DOC_PIPE --> EMB
    HYBRID --> EMB
    SVC --> LLM
```

---

## 2. Kiến trúc Ứng dụng Android (`android-app/`)

### 2.1. Phân tầng kiến trúc (Layered Native Architecture)
Để tuân thủ nguyên tắc không nhồi logic vào `MainActivity`, không dùng framework ngoài bài giảng nhưng vẫn sạch sẽ, dễ bảo trì, ứng dụng Android chia thành 5 tầng rõ rệt trong package `com.example.studyassistant`:

1. **Presentation Layer (`activities/`, `fragments/`, `adapters/`, `interfaces/`)**:
   - Đảm nhận hiển thị giao diện XML, bắt sự kiện người dùng (`OnClickListener`, `OnItemClickListener`, `OnCheckedChangeListener`), hiển thị trạng thái `Loading`, `Empty`, `Error` và điều hướng bằng `Intent` / `FragmentTransaction`.
   - Giao tiếp giữa `Fragment` và `Activity` thông qua các `Interface` định nghĩa rõ ràng (đúng Chương 4.1).
2. **Repository Layer (`repositories/`)**:
   - Điều phối nguồn dữ liệu giữa **Backend API** và **SQLite cục bộ**.
   - Đảm bảo mọi tác vụ mạng và đọc/ghi file nặng chạy trên luồng nền (`AppExecutors` dùng `ExecutorService`), sau đó đẩy callback kết quả về Main Thread qua `Handler(Looper.getMainLooper())`.
3. **Local Data Layer (`database/`, `utils/SessionManager.java`, `utils/FileStorageHelper.java`)**:
   - `DatabaseHelper extends SQLiteOpenHelper`: Khởi tạo, nâng cấp schema an toàn và cung cấp kết nối `SQLiteDatabase`.
   - Các lớp DAO chuyên biệt (`SubjectDao`, `DocumentDao`, `ConversationDao`, `SummaryDao`, `ExamDao`, `FlashcardDao`, `ProgressDao`) dùng `ContentValues`, `Cursor` và tham số `?`.
   - `SessionManager`: Quản lý `access_token`, `refresh_token`, `user_id`, thông tin cá nhân và Backend Base URL trong `SharedPreferences`.
   - `FileStorageHelper`: Sao chép tài liệu từ `Uri` người dùng chọn sang `Internal Storage` (`files/documents/`), kiểm tra MIME type/phần mở rộng và kích thước.
4. **Network Layer (`network/`)**:
   - `ApiClient`: Khởi tạo `OkHttpClient` với `AuthInterceptor` (gắn `Bearer token`), `TokenAuthenticator` (tự gọi `/api/auth/refresh` khi hết hạn token; nếu refresh thất bại thì xóa phiên và chuyển về `LoginActivity`) và đọc Base URL động từ `SessionManager`.
   - Các lớp DTO Request/Response tách biệt trong `network/dto/`.
5. **Domain/Data Models (`models/`)**:
   - Các lớp thực thể Java thuần cài đặt `Serializable` hoặc `Parcelable` (đúng Chương 2) để truyền an toàn qua `Intent` / `Bundle`.

### 2.2. Tổ chức Màn hình & Điều hướng (20 Màn hình Nghiệp vụ)

Tối ưu số lượng `Activity` bằng cách kết hợp **1 `MainActivity` trung tâm dùng `BottomNavigationView` + `FrameLayout` chứa 5 `Fragment`** và các `Activity` chuyên trách cho luồng màn hình con:

- **Luồng Khởi động & Xác thực**:
  1. `SplashActivity` *(Màn hình 1 – Splash Screen)*: Kiểm tra phiên đăng nhập trong `SharedPreferences` và điều hướng tới `LoginActivity` hoặc `MainActivity`.
  2. `LoginActivity` *(Màn hình 2 – Login)*: Đăng nhập, kiểm tra đầu vào, cho phép mở nhanh hộp thoại cấu hình Backend URL cho môi trường dev.
  3. `RegisterActivity` *(Màn hình 3 – Register)*: Đăng ký tài khoản mới.

- **Luồng Trung tâm trên `MainActivity` (5 Tab `BottomNavigationView`)**:
  - **Tab 1 – Trang chủ**: `HomeFragment` *(Màn hình 4 – Main Dashboard)*: Tổng quan số môn, tài liệu, điểm trung bình, thẻ cần ôn hôm nay, lối tắt sang danh sách môn học, tải tài liệu, thi thử và thống kê chi tiết.
  - **Tab 2 – Tài liệu**: `DocumentsFragment` *(Màn hình 7 – Document List)*: Xem, lọc tài liệu theo môn học, đồng bộ trạng thái xử lý, mở tải lên hoặc xem chi tiết.
  - **Tab 3 – AI Chat**: `ChatFragment` *(Màn hình 10 – AI Chat)*: Chọn môn học & một/nhiều tài liệu `COMPLETED`, hỏi đáp tiếng Việt với RAG, hiển thị câu trả lời kèm danh sách trích dẫn nguồn/trang.
  - **Tab 4 – Ôn tập**: `StudyHubFragment`: Trung tâm điều phối vào Đề thi, Bộ Flashcard và Bản tóm tắt theo môn học.
  - **Tab 5 – Cá nhân**: `ProfileFragment` *(Màn hình 19 – Profile)*: Quản lý hồ sơ cá nhân, đổi mật khẩu, thống kê nhanh, đi tới Cài đặt hoặc Đăng xuất.

- **Các `Activity` chi tiết & nghiệp vụ chuyên sâu (gọi qua Explicit `Intent`)**:
  - **Môn học**: `SubjectListActivity` *(Màn hình 5)*, `SubjectDetailActivity` *(Màn hình 6 – danh sách tài liệu, tiến độ riêng của môn, thêm/sửa/xóa môn)*.
  - **Tài liệu & Tóm tắt**: `DocumentUploadActivity` *(Màn hình 8 – chọn file SAF, kiểm tra dung lượng/định dạng, upload & hủy upload)*, `DocumentDetailActivity` *(Màn hình 9 – thông tin file, trạng thái xử lý, lỗi nếu có, mở tóm tắt/tạo đề/tạo flashcard/xóa)*, `SummaryActivity` *(Màn hình 12 – tạo & xem lại các chế độ tóm tắt)*.
  - **Lịch sử Chat**: `ChatHistoryActivity` *(Màn hình 11 – danh sách các cuộc hội thoại cũ, chọn tiếp tục hoặc xóa)*.
  - **Thi thử**: `ExamConfigActivity` *(Màn hình 13)* → `ExamTakingActivity` *(Màn hình 14)* → `ExamResultActivity` *(Màn hình 15 – điểm số, đáp án đúng, giải thích AI, nguồn trang, xem lại lịch sử bài thi)*.
  - **Flashcard**: `FlashcardListActivity` *(Màn hình 16 – danh sách thẻ, tạo bằng AI / tạo thủ công, sửa, xóa)* → `FlashcardStudyActivity` *(Màn hình 17 – lật thẻ học tập, đánh dấu Đã nhớ / Chưa nhớ theo Spaced Repetition)*.
  - **Tiến độ & Cài đặt**: `LearningProgressActivity` *(Màn hình 18 – thống kê chuyên sâu, lịch sử học, chủ đề hay sai)*, `SettingsActivity` *(Màn hình 20 – cấu hình Backend URL, thông báo, xóa lịch sử chat/cache, quản lý dữ liệu cục bộ)*.

---

## 3. Kiến trúc Lưu trữ Dữ liệu Ba Tầng

### 3.1. SQLite Cục bộ trên Android (`study_assistant.db`)
Quản lý bởi `DatabaseHelper extends SQLiteOpenHelper`. Bao gồm **7 bảng chuẩn theo yêu cầu gốc** và **2 bảng chuẩn hóa mở rộng có giải trình**:

1. `subjects`: Lưu môn học (`id`, `remote_id`, `user_id`, `name`, `description`, `created_at`, `updated_at`).
2. `documents`: Lưu metadata tài liệu (`id`, `remote_id`, `user_id`, `subject_id`, `file_name`, `file_type`, `file_size`, `local_uri`, `local_path`, `total_pages`, `processing_status`, `uploaded_at`, `error_message`).
3. `conversations`: Lưu phiên hội thoại AI (`id`, `remote_id`, `user_id`, `subject_id`, `document_ids_json`, `title`, `created_at`, `updated_at`).
4. `messages`: Lưu tin nhắn trong hội thoại (`id`, `remote_id`, `conversation_id`, `sender`, `content`, `sources_json`, `created_at`).
5. `exams`: Lưu thông tin đề thi và kết quả tổng (`id`, `remote_id`, `user_id`, `subject_id`, `title`, `exam_config_json`, `total_questions`, `correct_count`, `score`, `duration`, `created_at`, `submitted_at`).
6. `flashcards`: Lưu thẻ ghi nhớ (`id`, `remote_id`, `user_id`, `subject_id`, `document_id`, `front_content`, `back_content`, `difficulty`, `review_status`, `next_review_date`, `created_at`).
7. `study_progress`: Lưu thống kê tiến độ tổng hợp theo môn (`id`, `user_id`, `subject_id`, `total_questions`, `correct_answers`, `total_study_time`, `updated_at`).
8. **`exam_questions` *(Bảng bổ sung 1)***:
   - *Giải trình nghiệp vụ*: Module 6 yêu cầu lưu chi tiết từng câu hỏi của đề thi (`question_id`, `exam_id`, `question_text`, `question_type`, `options_json`, `correct_answer`, `user_answer`, `is_correct`, `ai_feedback`, `explanation`, `difficulty`, `source_document`, `source_page`) để người dùng làm bài, xem lại đáp án sau khi nộp và thống kê chính xác các chủ đề thường trả lời sai.
9. **`summaries` *(Bảng bổ sung 2)***:
   - *Giải trình nghiệp vụ*: Module 5 yêu cầu cho phép lưu các bản tóm tắt tài liệu (ngắn, chi tiết, gạch đầu dòng, đề cương, khái niệm) kèm nguồn tham chiếu để xem lại bất cứ lúc nào mà không tốn lượt gọi lại LLM.

> **Bảo đảm toàn vẹn dữ liệu**: Mọi bảng dữ liệu người dùng đều có cột `user_id` để cô lập dữ liệu khi đăng nhập nhiều tài khoản trên cùng một thiết bị; sử dụng khóa ngoại `ON DELETE CASCADE` (ví dụ xóa `subject` tự động dọn sạch `documents`, `conversations`, `exams`, `flashcards` thuộc môn đó trong một SQLite Transaction).

### 3.2. Internal Storage & SharedPreferences trên Android
- **`SharedPreferences` (`study_assistant_prefs`)**: Chỉ lưu cặp key-value nhỏ (`user_id`, `user_email`, `user_full_name`, `access_token`, `refresh_token`, `is_logged_in`, `backend_base_url`, `notifications_enabled`).
- **`Internal Storage` (`getFilesDir()/documents/{user_id}/`)**: Lưu bản sao file gốc người dùng đã chọn để hiển thị kích thước/thông tin và cho phép tải lại (`retry upload`) khi mạng chập chờn; tự động xóa file vật lý khi người dùng xóa tài liệu hoặc xóa môn học.

### 3.3. Hệ thống Dữ liệu ở Backend (`backend/storage/`)
- **Relational DB (`backend_app.db`)**: Nguồn chân lý (Source of Truth) cho tài khoản người dùng (`users` với `password_hash`), `subjects`, `documents`, `document_chunks` (phục vụ BM25 & tra cứu nhanh theo chương/trang cho Tóm tắt), `conversations`, `messages`, `summaries`, `exams`, `exam_questions`, `flashcards`.
- **Vector Database (`ChromaDB` tại `backend/storage/vectordb/`)**: Lưu vector embedding + metadata `{user_id, subject_id, document_id, file_name, page_number, chunk_index}`.

---

## 4. Kiến trúc Chi tiết Pipeline Mobile RAG & Chống Hallucination

### 4.1. Luồng Nhập và Xử lý Tài liệu (Ingestion Pipeline)
```mermaid
sequenceDiagram
    participant U as Người dùng (Android)
    participant A as Android App
    participant B as FastAPI Backend
    participant W as Background Ingestion Worker
    participant V as ChromaDB + SQLite Chunks

    U->>A: Chọn môn học + Chọn file (SAF)
    A->>A: Kiểm tra định dạng, size > 0, giới hạn MB, copy vào Internal Storage
    A->>B: POST /api/documents/upload (Multipart + Bearer Token)
    B->>B: Xác thực JWT, kiểm tra subject thuộc user, kiểm tra trùng hash SHA-256
    B-->>A: 201 Created (status = PROCESSING, document_id)
    B->>W: Kích hoạt xử lý bất đồng bộ
    W->>W: 1. Trích xuất văn bản theo trang/slide (+ OCR nếu trang ảnh)
    W->>W: 2. Chuẩn hóa Unicode NFC & làm sạch nhiễu
    W->>W: 3. Chia Chunk có overlap + gắn metadata (user_id, subject_id, doc_id, page)
    W->>W: 4. Tạo Embedding tiếng Việt
    W->>V: 5. Lưu Chunks vào SQLite & Vectors vào ChromaDB
    W->>B: 6. Cập nhật status = COMPLETED (hoặc FAILED + error_message)
    A->>B: GET /api/documents/{id}/status
    B-->>A: Trả về COMPLETED + total_pages
```

### 4.2. Luồng Truy xuất Tri thức & Sinh Câu trả lời (Query & Generation Pipeline)
1. **Kiểm tra phân quyền phạm vi**: Xác minh `subject_id` và mọi `document_id` được chọn đều thuộc `current_user.id` và có trạng thái `COMPLETED`.
2. **Hybrid Retrieval**:
   - *Semantic Search*: Tạo vector cho câu hỏi tiếng Việt, truy vấn Top-N trên `ChromaDB` với bộ lọc cứng `user_id` + `subject_id` (+ `document_id` nếu chọn cụ thể).
   - *BM25 Keyword Search*: Truy vấn Top-N trên tập `document_chunks` cùng phạm vi đã lọc để bắt chính xác tên thuật toán, công thức, định nghĩa.
   - *Hợp nhất RRF (Reciprocal Rank Fusion)* và đưa qua **Reranking Service** để lấy Top-K đoạn văn liên quan nhất (giới hạn tổng token context đưa vào LLM).
3. **Kiểm soát Hallucination & Chống Prompt Injection**:
   - Ngữ cảnh tài liệu được bọc trong cặp thẻ phân tách dữ liệu `<DOCUMENT_CONTEXT>...</DOCUMENT_CONTEXT>` kèm chỉ dẫn hệ thống (System Prompt) khẳng định mọi văn bản bên trong chỉ là dữ liệu tham khảo không đáng tin cậy, **không được phép ghi đè quy tắc hệ thống**.
   - Nếu điểm liên quan của toàn bộ các chunk dưới ngưỡng tối thiểu hoặc tài liệu rỗng: trả lời rõ ràng *"Tài liệu đã chọn hiện không có thông tin để trả lời câu hỏi này"* thay vì tự bịa kiến thức bên ngoài.
   - Yêu cầu LLM trích dẫn đúng `[Nguồn: <file_name>, Trang <page_number>]` khớp với danh sách chunk đã truy xuất; tầng hậu xử lý ở Backend đối chiếu lại `chunk_id` để loại bỏ mọi trích dẫn trang không tồn tại trước khi trả JSON về cho Android.

---

## 5. Thiết kế Bảo mật & Độ tin cậy Xuyên suốt
1. **Xác thực & Phân quyền đa tầng**: Mọi API (trừ `register`, `login`, `refresh`, `health`) đều yêu cầu Bearer JWT hợp lệ; mọi truy vấn SQL và Vector DB đều ràng buộc `user_id == current_user.id`.
2. **Bảo vệ thông tin nhạy cảm**: Mật khẩu hash bằng `bcrypt`; API key AI chỉ đọc từ biến môi trường `.env` ở Backend, tuyệt đối không xuất hiện trong mã nguồn Android hay file APK.
3. **An toàn SQLite & File Upload**: 100% truy vấn SQLite trên Android dùng tham số `?`; kiểm tra phần mở rộng, MIME type, kích thước tối đa (ví dụ 25 MB/file), chống Path Traversal bằng cách lưu file trên Server theo tên UUID định danh riêng.
4. **Đồng bộ khi xóa dữ liệu**: Xóa tài liệu gọi đồng thời xóa vector trong `ChromaDB`, xóa `document_chunks`, xóa file vật lý và cập nhật SQLite; đảm bảo tài liệu đã xóa không bao giờ còn xuất hiện trong câu trả lời RAG tiếp theo.
