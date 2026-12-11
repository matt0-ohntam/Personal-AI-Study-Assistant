# ĐẶC TẢ YÊU CẦU PHẦN MỀM (SRS)
**Dự án:** Personal AI Study Assistant – Mobile RAG  
**Phiên bản:** 1.0.0  
**Kiến trúc:** Android Native (100% Java + XML + SQLite) ↔ Python FastAPI + Hybrid RAG (Gemini)

---

## 1. Giới Thiệu & Mục Đích Hệ Thống
**Personal AI Study Assistant – Mobile RAG** là hệ thống trợ lý học tập và ôn thi thông minh dựa trên kho tài liệu học tập cá nhân của người dùng trên thiết bị Android. Thay vì trả lời chung chung từ tri thức mở dễ gây ảo giác (hallucination), hệ thống trích xuất nội dung trực tiếp từ tài liệu của chính người học (`PDF`, `DOCX`, `PPTX`, `TXT`, bao gồm cả ảnh scan qua OCR), lập chỉ mục Hybrid Vector + Từ khóa (BM25) và cung cấp chu trình ôn tập khép kín: **Quản lý môn & tài liệu → Hỏi đáp RAG có trích dẫn trang → Tóm tắt đa chế độ → Thi thử & Chấm điểm tự động → Học Flashcard Spaced Repetition → Phân tích tiến độ & Chủ đề yếu**.

---

## 2. Phạm Vi & Ràng Buộc Kỹ Thuật Bắt Buộc
1. **Android Client (`android-app/`)**:
   - Phát triển **100% bằng Java** và **XML Layout** trên Android Studio (`0` tệp Kotlin `.kt`/`.kts`, không Jetpack Compose, không WebView, không Flutter/React Native).
   - Bám sát kiến thức học phần Lập trình thiết bị di động: `Activity`, `Fragment` (`FragmentManager` / `FragmentTransaction`), `Intent`, `ListView` + `BaseAdapter`, `SharedPreferences`, `Internal Storage`, Storage Access Framework (`ACTION_OPEN_DOCUMENT`) và `SQLiteOpenHelper` (truy vấn tham số `?` an toàn).
   - Mọi tác vụ mạng HTTP chạy trên luồng nền (`AppExecutors` + `OkHttp3`), tuyệt đối không chạy trên Main Thread.
2. **Backend & AI Pipeline (`backend/`)**:
   - Python `3.11+` + **FastAPI** + `SQLAlchemy 2.0` (`backend_app.db`) + Vector Store bền vững (`vector_index.sqlite`).
   - Trích xuất đa định dạng (`PyMuPDF`, `python-docx`, `python-pptx`, `charset-normalizer`) kết hợp OCR dự phòng đa tầng (`Tesseract` / **Gemini Vision OCR**).
   - Hybrid Retrieval (`gemini-embedding-001` L2-normalized + `BM25Okapi` lọc hư từ + `Reciprocal Rank Fusion k=60` + Reranking) và sinh phản hồi bằng `gemini-2.5-flash`.

---

## 3. Yêu Cầu Chức Năng (Functional Requirements)

### FR-01: Quản lý Tài khoản & Phiên làm việc (Module 1)
- Đăng ký tài khoản mới (`POST /api/auth/register`), kiểm tra định dạng Email và mật khẩu tối thiểu 6 ký tự, băm mật khẩu bằng `bcrypt`.
- Đăng nhập trực tuyến (`POST /api/auth/login`) cấp cặp JWT (`access_token` + `refresh_token`), tự động làm mới phiên qua `TokenRefreshAuthenticator` (`/api/auth/refresh`), thu hồi token khi đăng xuất (`/api/auth/logout`).
- Hỗ trợ cập nhật họ tên (`PUT /api/auth/me`), đổi mật khẩu (`POST /api/auth/change-password`) và chế độ làm việc cục bộ (Offline) lưu trữ an toàn trên `SharedPreferences` + `SQLite`.

### FR-02: Quản lý Môn học (Module 2)
- Thêm, xem chi tiết, sửa, xóa môn học đồng bộ hai chiều giữa Android SQLite (`subjects`) và Backend (`/api/subjects`), ngăn trùng tên môn trong cùng tài khoản.
- Khi xóa môn học, tự động xóa dây chuyền (cascade) tài liệu, vector embeddings, hội thoại, bản tóm tắt, đề thi và thẻ Flashcard thuộc môn học đó.

### FR-03: Quản lý & Xử lý Tài liệu Học tập (Module 3)
- Chọn tệp qua SAF (`PDF`, `DOCX`, `PPTX`, `TXT`), kiểm tra tệp rỗng (`0 byte`), giới hạn dung lượng tối đa `25 MB`, phát hiện trùng lặp nội dung bằng mã băm `SHA-256` (`409 Conflict`) và lưu bản sao vào `Internal Storage`.
- Tải tệp multipart lên `/api/documents/upload` (hỗ trợ hủy giữa chừng), tự động theo dõi trạng thái xử lý (`PENDING` → `UPLOADING` → `PROCESSING` → `COMPLETED` / `FAILED`) qua `/api/documents/{id}/status`.

### FR-04: Hỏi đáp AI trên Tài liệu – Core Mobile RAG (Module 4)
- Cho phép chọn phạm vi 1 môn học và 1 hoặc nhiều tài liệu ở trạng thái `COMPLETED`.
- Thực hiện Hybrid Search + Reranking, đóng gói ngữ cảnh trong thẻ cô lập `<UNTRUSTED_DOCUMENT_CONTEXT>` chống Prompt Injection, trả về câu trả lời tiếng Việt kèm danh sách **Nguồn trích dẫn** (`file_name`, `page_number`, `chunk_id`, `excerpt`).
- Tự động từ chối lịch sự (với `citations = []`) khi câu hỏi nằm ngoài nội dung tài liệu đã chọn.
- Lưu trữ, đồng bộ, xem lại, tiếp tục hội thoại đa lượt và xóa cuộc hội thoại.

### FR-05: Tóm tắt Tài liệu Đa Chế độ (Module 5)
- Hỗ trợ 6 chế độ tóm tắt: `BULLET` (Gạch đầu dòng), `SHORT` (Ngắn gọn), `DETAILED` (Chi tiết), `OUTLINE` (Đề cương), `CONCEPTS` (Khái niệm trọng tâm), `STUDY_NOTES` (Ghi chú ôn thi).
- Cho phép giới hạn theo chương/chủ đề hoặc khoảng trang (`start_page` – `end_page`), kèm nguồn tham chiếu và lưu xem ngoại tuyến trong SQLite (`summaries`).

### FR-06: Tạo Đề thi & Kiểm tra Chấm điểm (Module 6)
- Sinh đề thi từ tài liệu `COMPLETED` theo số lượng câu, độ khó (`EASY`, `MEDIUM`, `HARD`), thời gian làm bài và 4 loại câu hỏi: `SINGLE_CHOICE`, `MULTIPLE_CHOICE`, `TRUE_FALSE`, `ESSAY`.
- Ẩn hoàn toàn đáp án đúng trước khi nộp bài; hỗ trợ đồng hồ đếm ngược `CountDownTimer` và tự động nộp khi hết giờ.
- Chấm điểm thang `10.0` (gồm AI chấm tự luận theo đáp án chuẩn của tài liệu), trả về nhận xét, giải thích chi tiết và trang tài liệu tham chiếu cho từng câu.

### FR-07: Học Flashcard & Spaced Repetition (Module 7)
- Sinh bộ thẻ tự động từ tài liệu bằng AI hoặc tạo/chỉnh sửa/xóa thủ công.
- Giao diện học lật mặt trước/mặt sau có hiệu ứng, đánh giá **Đã nhớ (`REMEMBERED`)** / **Chưa nhớ (`NOT_REMEMBERED`)** cập nhật lịch ôn tập ngắt quãng (`1 → 3 → 7 → 14 → 30` ngày; thẻ chưa nhớ được đưa lại cuối phiên học và hẹn ôn sớm).

### FR-08: Theo dõi Tiến độ & Chủ đề Yếu (Module 8)
- Tổng hợp thực tế 8 chỉ số trên Dashboard: Tổng môn học, Tổng tài liệu, Bài thi hoàn thành, Điểm trung bình, Tỷ lệ câu trả lời đúng, Câu hỏi AI đã hỏi, Flashcard đã học và Số chủ đề cần ôn lại.
- Phân tích chi tiết từng môn học, phát hiện các chủ đề hay trả lời sai từ lịch sử bài thi và hiển thị dòng thời gian hoạt động học tập thực tế (tuyệt đối không tạo số liệu mẫu giả lập).

### FR-09: Cài đặt & Cấu hình Kết nối (Module 9)
- Cho phép cấu hình địa chỉ `Backend API URL` linh hoạt ngay trên giao diện (`http://10.0.2.2:8000` cho Android Emulator hoặc `http://<LAN_IP>:8000` cho điện thoại thật), bật/tắt thông báo nhắc học, xóa lịch sử chat và dọn bộ nhớ đệm.

---

## 4. Yêu Cầu Phi Chức Năng, Bảo Mật & Độ Tin Cậy
- **Bảo mật khóa API**: `GEMINI_API_KEY` chỉ lưu tại `backend/.env` trên máy chủ (đã loại trừ trong `.gitignore`), không nhúng trong mã nguồn Android hay tài liệu.
- **Cô lập dữ liệu đa người dùng**: Mọi bảng SQLAlchemy và bảng `chunk_vectors` trong Vector Store đều lọc bắt buộc theo `user_id` từ JWT hợp lệ; chặn 100% truy cập chéo tài liệu/hội thoại/đề thi giữa hai tài khoản.
- **An toàn SQLite & Tệp tin**: 100% truy vấn SQLite trên Android dùng tham số `?`, bật `PRAGMA foreign_keys = ON`, dùng Transaction bảo toàn dữ liệu khi đóng ứng dụng đột ngột.
- **Chịu lỗi dịch vụ AI & Mạng**: Tự động retry có kiểm soát (`1.5s`, `3.0s`, `6.0s`) khi Gemini API gặp quá tải tạm thời (`429`/`503`); hiển thị thông báo lỗi tiếng Việt rõ ràng khi mất kết nối Backend.
