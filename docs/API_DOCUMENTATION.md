# TÀI LIỆU ĐẶC TẢ REST API (API DOCUMENTATION)
**Dự án:** Personal AI Study Assistant – Mobile RAG  
**Framework:** FastAPI (OpenAPI 3.1 / Swagger UI tại `/docs`)  
**Base URL (Máy tính phát triển):** `http://127.0.0.1:8000`  
**Base URL (Android Emulator):** `http://10.0.2.2:8000`

---

## 1. Cơ chế Xác thực & Phân quyền
- Ngoại trừ `/api/health`, `/api/auth/register`, `/api/auth/login`, `/api/auth/refresh`, toàn bộ endpoint yêu cầu Header:
  ```http
  Authorization: Bearer <access_token>
  ```
- Mọi truy vấn dữ liệu SQL và Vector Index đều lọc bắt buộc theo `current_user.id` trích xuất từ JWT. Truy cập tài nguyên không thuộc quyền sở hữu trả về `404 Not Found` hoặc `403/400`.
- Các mã trạng thái chuẩn:
  - `200 OK` / `201 Created`: Thành công.
  - `400 Bad Request` / `422 Unprocessable Entity`: Dữ liệu đầu vào không hợp lệ hoặc trạng thái tài liệu chưa sẵn sàng.
  - `401 Unauthorized`: Thiếu token, sai thông tin đăng nhập hoặc token hết hạn.
  - `404 Not Found`: Không tìm thấy tài nguyên thuộc người dùng hiện tại.
  - `409 Conflict`: Trùng email đăng ký, trùng tên môn học hoặc trùng nội dung tài liệu (SHA-256).
  - `413 Payload Too Large`: Tệp tải lên vượt quá giới hạn `MAX_UPLOAD_SIZE_MB` (mặc định 25 MB).
  - `503 Service Unavailable`: Chưa cấu hình `GEMINI_API_KEY` trong `.env`.

---

## 2. Chi tiết Các Nhóm Endpoint

### 2.1. Authentication (`/api/auth`)
| Phương thức | Endpoint | Mô tả | Request Body chính |
| :---: | :--- | :--- | :--- |
| `POST` | `/api/auth/register` | Đăng ký tài khoản mới (hash mật khẩu `bcrypt`) | `{full_name, email, password}` |
| `POST` | `/api/auth/login` | Đăng nhập nhận cặp `access_token` & `refresh_token` | `{email, password}` |
| `POST` | `/api/auth/refresh` | Đổi `refresh_token` lấy cặp token mới (Token Rotation) | `{refresh_token}` |
| `GET` | `/api/auth/me` | Xem thông tin tài khoản hiện tại | *(Bearer Token)* |
| `PUT` | `/api/auth/me` | Cập nhật họ tên hiển thị | `{full_name}` |
| `POST` | `/api/auth/change-password` | Đổi mật khẩu & thu hồi các refresh token cũ | `{current_password, new_password}` |
| `POST` | `/api/auth/logout` | Đăng xuất và thu hồi `refresh_token` | `{refresh_token}` |

### 2.2. Subjects (`/api/subjects`)
| Phương thức | Endpoint | Mô tả |
| :---: | :--- | :--- |
| `GET` | `/api/subjects` | Danh sách môn học của user kèm `document_count` và `completed_exam_count`. |
| `POST` | `/api/subjects` | Tạo môn học mới (`{name, description}`). |
| `GET` | `/api/subjects/{id}` | Chi tiết một môn học. |
| `PUT` | `/api/subjects/{id}` | Cập nhật tên và mô tả môn học. |
| `DELETE` | `/api/subjects/{id}` | Xóa môn học kèm dọn sạch tệp vật lý, vector embeddings và dữ liệu phụ thuộc. |

### 2.3. Documents (`/api/documents`)
| Phương thức | Endpoint | Mô tả |
| :---: | :--- | :--- |
| `POST` | `/api/documents/upload` | `multipart/form-data` gồm `subject_id`, `file` (`PDF`, `DOCX`, `PPTX`, `TXT` <= 25MB). Kiểm tra SHA-256 chống trùng và kích hoạt pipeline RAG bất đồng bộ (`BackgroundTasks`). |
| `GET` | `/api/documents` | Danh sách tài liệu (hỗ trợ query `?subject_id=`). |
| `GET` | `/api/documents/{id}` | Chi tiết metadata tài liệu. |
| `GET` | `/api/documents/{id}/status` | Kiểm tra tiến trình xử lý (`PROCESSING`, `COMPLETED`, `FAILED`, `total_pages`, `processing_error`). |
| `DELETE` | `/api/documents/{id}` | Xóa đồng bộ bản ghi SQL, các đoạn Chunk, Vector trong Vector Store và tệp trên đĩa. |

### 2.4. Chat & Core RAG (`/api`)
| Phương thức | Endpoint | Mô tả |
| :---: | :--- | :--- |
| `POST` | `/api/chat` | Đặt câu hỏi tiếng Việt (`{subject_id, document_ids?, conversation_id?, question}`). Thực hiện Hybrid Retrieval + Reranking + Gemini Generation kèm danh sách trích dẫn `sources` (`document_id`, `file_name`, `page_number`, `chunk_id`, `excerpt`). |
| `GET` | `/api/conversations` | Danh sách các cuộc hội thoại cũ (lọc theo `subject_id` tùy chọn). |
| `GET` | `/api/conversations/{id}` | Thông tin cuộc hội thoại. |
| `GET` | `/api/conversations/{id}/messages` | Toàn bộ lịch sử tin nhắn `USER` / `AI` và nguồn tham chiếu của hội thoại. |
| `DELETE` | `/api/conversations/{id}` | Xóa cuộc hội thoại và tin nhắn thuộc hội thoại. |

### 2.5. Summaries (`/api/summaries`)
| Phương thức | Endpoint | Mô tả |
| :---: | :--- | :--- |
| `POST` | `/api/summaries/generate` | Sinh bản tóm tắt (`SHORT`, `DETAILED`, `BULLET`, `OUTLINE`, `CONCEPTS`, `STUDY_NOTES`) theo toàn bài, trang (`start_page`, `end_page`) hoặc chủ đề (`chapter_or_topic`). |
| `GET` | `/api/summaries` | Danh sách các bản tóm tắt đã lưu (`?document_id=`, `?subject_id=`). |
| `GET` | `/api/summaries/{id}` | Xem chi tiết bản tóm tắt kèm nguồn tham chiếu. |
| `DELETE` | `/api/summaries/{id}` | Xóa bản tóm tắt. |

### 2.6. Exams (`/api/exams`)
| Phương thức | Endpoint | Mô tả |
| :---: | :--- | :--- |
| `POST` | `/api/exams/generate` | Sinh đề thi từ tài liệu (`SINGLE_CHOICE`, `MULTIPLE_CHOICE`, `TRUE_FALSE`, `ESSAY`). Phản hồi **ẩn** `correct_answer` và `explanation`. |
| `GET` | `/api/exams` | Danh sách đề thi và lịch sử điểm số. |
| `GET` | `/api/exams/{id}` | Lấy đề thi để làm bài (không lộ đáp án). |
| `POST` | `/api/exams/{id}/submit` | Nộp bài làm (`{answers: [{question_id, answer}], time_spent_seconds}`). Chấm tự động trắc nghiệm + nhận xét tự luận bằng AI. |
| `GET` | `/api/exams/{id}/result` | Xem điểm số, đáp án đúng, giải thích chi tiết và trang tài liệu nguồn (chỉ mở khóa sau khi đã nộp bài). |

### 2.7. Flashcards (`/api/flashcards`)
| Phương thức | Endpoint | Mô tả |
| :---: | :--- | :--- |
| `POST` | `/api/flashcards/generate` | Tự động tạo bộ thẻ Flashcard từ tài liệu bằng AI. |
| `POST` | `/api/flashcards` | Tạo thẻ Flashcard thủ công (`{subject_id, document_id?, front_content, back_content, difficulty}`). |
| `GET` | `/api/flashcards` | Danh sách thẻ (`?subject_id=`, `?document_id=`, `?due_only=true`). |
| `PUT` | `/api/flashcards/{id}` | Sửa nội dung thẻ hoặc gửi kết quả học (`review_result: REMEMBERED | NOT_REMEMBERED`) để tính `next_review_date` theo Spaced Repetition. |
| `DELETE` | `/api/flashcards/{id}` | Xóa thẻ Flashcard. |

### 2.8. Progress (`/api/progress`)
| Phương thức | Endpoint | Mô tả |
| :---: | :--- | :--- |
| `GET` | `/api/progress/overview` | Thống kê thực tế toàn hệ thống: số môn, tài liệu, câu hỏi AI, bài thi đã nộp, điểm TB, tỷ lệ đúng, thẻ đã học, danh sách `weak_topics`. |
| `GET` | `/api/progress/subjects/{id}` | Tiến độ chi tiết của từng môn học. |
| `GET` | `/api/progress/history` | Lịch sử các bài thi và hoạt động học tập gần nhất. |
