# THIẾT KẾ CƠ SỞ DỮ LIỆU CỤC BỘ ANDROID (DATABASE DESIGN)
**Dự án:** Personal AI Study Assistant – Mobile RAG  
**Hệ quản trị CSDL cục bộ:** SQLite thông qua `SQLiteOpenHelper` (Android Native Java – Chương 6)  
**Tên file Database:** `study_assistant.db`  
**Phiên bản hiện tại:** `DATABASE_VERSION = 1`

---

## 1. Nguyên tắc Thiết kế

1. **Quản lý tập trung qua Singleton `DatabaseHelper`**: Chỉ khởi tạo duy nhất một thể hiện `DatabaseHelper(applicationContext)` trong suốt vòng đời ứng dụng, tuyệt đối không tạo lại database mới mỗi lần mở màn hình.
2. **Toàn vẹn tham chiếu (Foreign Keys & Transactions)**:
   - Bật `db.setForeignKeyConstraintsEnabled(true)` (`PRAGMA foreign_keys = ON`) trong `onConfigure()`.
   - Sử dụng `ON DELETE CASCADE` kết hợp `db.beginTransaction()` / `db.setTransactionSuccessful()` / `db.endTransaction()` cho các thao tác nhiều bảng và dọn file vật lý đi kèm.
3. **Cô lập dữ liệu đa người dùng trên cùng thiết bị**: Tất cả các bảng nghiệp vụ gốc đều có trường `user_id TEXT NOT NULL` để khi đăng xuất và đăng nhập tài khoản khác trên cùng điện thoại, dữ liệu không bị trộn lẫn.
4. **Chống SQL Injection tuyệt đối**: 100% câu lệnh `query`, `rawQuery`, `update`, `delete` sử dụng tham số `?` (`selectionArgs`) và `ContentValues`.
5. **Nâng cấp Schema không mất dữ liệu (`onUpgrade`)**: Áp dụng chiến lược nâng cấp lũy tiến theo từng mốc version (`if (oldVersion < 2) { ALTER TABLE ... }`), không dùng `DROP TABLE` xóa trắng dữ liệu người dùng.

---

## 2. Sơ đồ Quan hệ Thực thể (ERD)

```mermaid
erDiagram
    SUBJECTS ||--o{ DOCUMENTS : contains
    SUBJECTS ||--o{ CONVERSATIONS : scopes
    SUBJECTS ||--o{ SUMMARIES : groups
    SUBJECTS ||--o{ EXAMS : evaluates
    SUBJECTS ||--o{ FLASHCARDS : organizes
    SUBJECTS ||--o| STUDY_PROGRESS : tracks
    CONVERSATIONS ||--o{ MESSAGES : has
    DOCUMENTS ||--o{ SUMMARIES : summarizes
    DOCUMENTS ||--o{ FLASHCARDS : generates
    EXAMS ||--o{ EXAM_QUESTIONS : includes

    SUBJECTS {
        INTEGER id PK
        TEXT remote_id
        TEXT user_id
        TEXT name
        TEXT description
        TEXT created_at
        TEXT updated_at
    }
    DOCUMENTS {
        INTEGER id PK
        TEXT remote_id
        TEXT user_id
        INTEGER subject_id FK
        TEXT file_name
        TEXT file_type
        INTEGER file_size
        TEXT file_hash
        TEXT local_uri
        TEXT local_path
        INTEGER total_pages
        TEXT processing_status
        TEXT uploaded_at
        TEXT error_message
    }
    CONVERSATIONS {
        INTEGER id PK
        TEXT remote_id
        TEXT user_id
        INTEGER subject_id FK
        TEXT document_ids_json
        TEXT title
        TEXT created_at
        TEXT updated_at
    }
    MESSAGES {
        INTEGER id PK
        TEXT remote_id
        INTEGER conversation_id FK
        TEXT sender
        TEXT content
        TEXT sources_json
        TEXT created_at
    }
    SUMMARIES {
        INTEGER id PK
        TEXT remote_id
        TEXT user_id
        INTEGER subject_id FK
        INTEGER document_id FK
        TEXT summary_type
        TEXT scope_info
        TEXT title
        TEXT content
        TEXT sources_json
        TEXT created_at
    }
    EXAMS {
        INTEGER id PK
        TEXT remote_id
        TEXT user_id
        INTEGER subject_id FK
        TEXT title
        TEXT exam_config_json
        INTEGER total_questions
        INTEGER correct_count
        REAL score
        INTEGER duration
        TEXT status
        TEXT created_at
        TEXT submitted_at
    }
    EXAM_QUESTIONS {
        INTEGER id PK
        TEXT remote_id
        INTEGER exam_id FK
        TEXT question_text
        TEXT question_type
        TEXT options_json
        TEXT correct_answer
        TEXT user_answer
        INTEGER is_correct
        TEXT ai_feedback
        TEXT explanation
        TEXT difficulty
        TEXT source_document
        INTEGER source_page
    }
    FLASHCARDS {
        INTEGER id PK
        TEXT remote_id
        TEXT user_id
        INTEGER subject_id FK
        INTEGER document_id FK
        TEXT front_content
        TEXT back_content
        TEXT difficulty
        TEXT review_status
        TEXT next_review_date
        TEXT created_at
        TEXT updated_at
    }
    STUDY_PROGRESS {
        INTEGER id PK
        TEXT user_id
        INTEGER subject_id FK
        INTEGER total_questions
        INTEGER correct_answers
        INTEGER total_study_time
        TEXT updated_at
    }
```

---

## 3. Đặc tả Chi tiết Các Bảng

### 3.1. Bảng `subjects` (Môn học)
| Cột | Kiểu SQLite | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `INTEGER` | `PRIMARY KEY AUTOINCREMENT` | Khóa chính cục bộ |
| `remote_id` | `TEXT` | Nullable | ID đồng bộ từ Backend |
| `user_id` | `TEXT` | `NOT NULL` | Định danh người dùng sở hữu |
| `name` | `TEXT` | `NOT NULL` | Tên môn học |
| `description` | `TEXT` | Nullable | Mô tả môn học |
| `created_at` | `TEXT` | `NOT NULL` | Thời điểm tạo (`YYYY-MM-DD HH:MM:SS`) |
| `updated_at` | `TEXT` | `NOT NULL` | Thời điểm cập nhật gần nhất |

### 3.2. Bảng `documents` (Tài liệu cá nhân)
| Cột | Kiểu SQLite | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `INTEGER` | `PRIMARY KEY AUTOINCREMENT` | Khóa chính cục bộ |
| `remote_id` | `TEXT` | Nullable | ID tài liệu trên Backend |
| `user_id` | `TEXT` | `NOT NULL` | Định danh người dùng sở hữu |
| `subject_id` | `INTEGER` | `NOT NULL, FK -> subjects(id) ON DELETE CASCADE` | Môn học chứa tài liệu |
| `file_name` | `TEXT` | `NOT NULL` | Tên file gốc |
| `file_type` | `TEXT` | `NOT NULL` | Định dạng (`PDF`, `DOCX`, `PPTX`, `TXT`) |
| `file_size` | `INTEGER` | `NOT NULL` | Kích thước tính bằng byte |
| `file_hash` | `TEXT` | Nullable | Mã băm SHA-256 phát hiện trùng lặp |
| `local_uri` | `TEXT` | Nullable | Chuỗi URI gốc khi chọn file |
| `local_path` | `TEXT` | Nullable | Đường dẫn bản sao trong `Internal Storage` |
| `total_pages` | `INTEGER` | `DEFAULT 0` | Tổng số trang/slide (nếu xác định được) |
| `processing_status` | `TEXT` | `NOT NULL` | `PENDING`, `UPLOADING`, `PROCESSING`, `COMPLETED`, `FAILED` |
| `uploaded_at` | `TEXT` | `NOT NULL` | Thời gian thêm/tải lên |
| `error_message` | `TEXT` | Nullable | Chi tiết lỗi xử lý (nếu `FAILED`) |

### 3.3. Bảng `conversations` & `messages` (Lịch sử Chat AI RAG)
- `conversations`: `id`, `remote_id`, `user_id`, `subject_id` (FK `ON DELETE CASCADE`), `document_ids_json`, `title`, `created_at`, `updated_at`.
- `messages`: `id`, `remote_id`, `conversation_id` (FK -> `conversations(id) ON DELETE CASCADE`), `sender` (`USER` / `AI`), `content`, `sources_json` (JSON danh sách nguồn tham chiếu + số trang), `created_at`.

### 3.4. Bảng `summaries` *(Bảng chuẩn hóa bổ sung 1 – Lưu bản tóm tắt)*
- **Lý do bổ sung**: Đáp ứng yêu cầu Module 5 (*"Có thể lưu bản tóm tắt để xem lại"*).
- Các cột: `id`, `remote_id`, `user_id`, `subject_id` (FK `ON DELETE CASCADE`), `document_id` (FK `ON DELETE CASCADE`), `summary_type` (`SHORT`, `DETAILED`, `BULLET`, `OUTLINE`, `CONCEPTS`), `scope_info`, `title`, `content`, `sources_json`, `created_at`.

### 3.5. Bảng `exams` & `exam_questions` *(Bảng chuẩn hóa bổ sung 2 – Đề thi & Câu hỏi)*
- **Lý do bổ sung `exam_questions`**: Đáp ứng yêu cầu Module 6 (*"Lưu câu hỏi và đáp án đã đồng bộ, lưu lịch sử làm bài, xem lại đáp án sau khi nộp và thống kê chủ đề hay sai"*).
- `exams`: `id`, `remote_id`, `user_id`, `subject_id` (FK `ON DELETE CASCADE`), `title`, `exam_config_json`, `total_questions`, `correct_count`, `score`, `duration`, `status`, `created_at`, `submitted_at`.
- `exam_questions`: `id`, `remote_id`, `exam_id` (FK -> `exams(id) ON DELETE CASCADE`), `question_text`, `question_type`, `options_json`, `correct_answer`, `user_answer`, `is_correct` (`0`/`1`), `ai_feedback`, `explanation`, `difficulty`, `source_document`, `source_page`.

### 3.6. Bảng `flashcards` (Thẻ ghi nhớ & Spaced Repetition)
- Các cột: `id`, `remote_id`, `user_id`, `subject_id` (FK `ON DELETE CASCADE`), `document_id` (FK `ON DELETE SET NULL`), `front_content`, `back_content`, `difficulty`, `review_status` (`NEW`, `LEARNING`, `REMEMBERED`), `next_review_date`, `created_at`, `updated_at`.

### 3.7. Bảng `study_progress` (Tiến độ học tập theo môn)
- Các cột: `id`, `user_id`, `subject_id` (FK `ON DELETE CASCADE`), `total_questions`, `correct_answers`, `total_study_time`, `updated_at`, kèm ràng buộc `UNIQUE(user_id, subject_id)`.

---

## 4. Danh sách Chỉ mục (Indexes) Tối ưu Truy vấn
- `idx_subjects_user`: `subjects(user_id)`
- `idx_documents_user_subject`: `documents(user_id, subject_id)`
- `idx_documents_status`: `documents(processing_status)`
- `idx_conversations_user_subject`: `conversations(user_id, subject_id)`
- `idx_messages_conversation`: `messages(conversation_id)`
- `idx_summaries_user_doc`: `summaries(user_id, document_id)`
- `idx_exams_user_subject`: `exams(user_id, subject_id)`
- `idx_exam_questions_exam`: `exam_questions(exam_id)`
- `idx_flashcards_user_subject`: `flashcards(user_id, subject_id)`
- `idx_flashcards_next_review`: `flashcards(user_id, next_review_date)`

