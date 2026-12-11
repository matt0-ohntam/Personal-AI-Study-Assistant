# HƯỚNG DẪN SỬ DỤNG ỨNG DỤNG (USER GUIDE)
**Ứng dụng:** Personal AI Study Assistant – Mobile RAG

---

## 1. Bắt Đầu & Cấu Hình Kết Nối Máy Chủ
1. **Màn hình Đăng nhập / Đăng ký**:
   - Nếu chạy trên **Android Emulator**, địa chỉ mặc định đã được cấu hình sẵn là `http://10.0.2.2:8000`.
   - Nếu chạy trên **điện thoại Android thật** cùng mạng Wi-Fi với máy tính chạy Backend, nhấn **"Cấu hình Backend API URL"** ở cuối màn hình Đăng nhập và nhập `http://<IP_LAN_MÁY_TÍNH>:8000` (ví dụ `http://192.168.1.15:8000`).
2. **Tạo tài khoản**: Nhấn **"Chưa có tài khoản? Đăng ký ngay"**, nhập Họ tên, Email và Mật khẩu (tối thiểu 6 ký tự) để đăng ký và tự động đăng nhập.
3. **Chế độ Ngoại tuyến**: Trường hợp chưa bật máy chủ, bạn có thể chọn **"Tiếp tục ở chế độ Ngoại tuyến (Cục bộ)"** để quản lý môn học, lưu tài liệu trên máy và xem lại các bản tóm tắt, lịch sử chat, kết quả bài thi hoặc học Flashcard đã đồng bộ trước đó.

---

## 2. Quản Lý Môn Học & Tải Lên Tài Liệu
1. **Tạo Môn học**:
   - Từ tab **Trang chủ**, nhấn **Quản lý Môn học** → nhấn **+ Thêm môn** → nhập tên môn học (bắt buộc) và mô tả → nhấn **Lưu**.
2. **Tải tài liệu cá nhân**:
   - Mở tab **Tài liệu** (hoặc từ màn hình chi tiết môn học) → nhấn **+ Tải lên**.
   - Chọn Môn học đích → nhấn **Chọn tệp từ thiết bị** và chọn tệp `PDF`, `DOCX`, `PPTX` hoặc `TXT` (dung lượng tối đa `25 MB`).
   - Nhấn **Lưu & Tải lên xử lý RAG**. Hệ thống sẽ sao lưu an toàn vào bộ nhớ ứng dụng, gửi lên Backend trích xuất văn bản (kèm OCR tự động nếu là slide ảnh/PDF scan) và tạo chỉ mục Vector.
3. **Theo dõi trạng thái xử lý**:
   - Chạm vào tài liệu để mở **Chi tiết Tài liệu**. Màn hình tự động cập nhật trạng thái từ `PROCESSING` sang `COMPLETED` (xanh lá) khi sẵn sàng cho AI RAG.

---

## 3. Hỏi Đáp AI Trên Tài Liệu (Mobile RAG)
1. Chuyển sang tab **AI Chat**.
2. Nhấn **Chọn phạm vi** để chọn **Môn học** và tích chọn một hoặc nhiều tài liệu `COMPLETED` muốn tra cứu (bỏ trống tích chọn = tra cứu trên tất cả tài liệu `COMPLETED` của môn).
3. Nhập câu hỏi tiếng Việt vào ô nhập liệu bên dưới và nhấn **Gửi**:
   - AI chỉ trả lời dựa trên kiến thức có trong tài liệu đã chọn và đính kèm các thẻ **Nguồn trích dẫn** (`📄 tên_file • Trang X`).
   - **Chạm vào thẻ nguồn trích dẫn** để đọc nguyên văn đoạn văn bản gốc trong tài liệu hoặc nhấn **Mở tài liệu** để xem thông tin tệp nguồn.
   - Nếu câu hỏi nằm ngoài nội dung tài liệu, AI sẽ thông báo rõ không tìm thấy căn cứ trong tài liệu thay vì suy đoán.
4. Nhấn **+ Chat mới** để tạo phiên hỏi đáp mới, hoặc nhấn **Lịch sử** để mở lại/xóa các cuộc hội thoại trước đó.

---

## 4. Tóm Tắt Tài Liệu Đa Chế Độ
1. Mở từ nút **Tóm tắt tài liệu AI** trong màn hình *Chi tiết Tài liệu* hoặc vào tab **Ôn tập** → **Mở Tóm tắt Tài liệu AI**.
2. Chọn tài liệu `COMPLETED` và chọn 1 trong **6 chế độ**:
   - *Gạch đầu dòng (Ý chính)*, *Tóm tắt ngắn gọn*, *Tóm tắt chi tiết*, *Cấu trúc đề cương*, *Danh sách khái niệm quan trọng*, *Ghi chú ôn thi (Study Notes)*.
3. *(Tùy chọn)* Nhập tên chương/chủ đề hoặc khoảng trang (**Từ trang** – **Đến trang**) rồi nhấn **Tạo bản tóm tắt AI**.
4. Bản tóm tắt sinh ra được lưu tự động vào máy để bạn chạm xem lại bất kỳ lúc nào kể cả khi không có mạng.

---

## 5. Thi Thử & Chấm Điểm Giải Thích Chi Tiết
1. Vào tab **Ôn tập** → **Tạo đề thi & Lịch sử bài thi**.
2. Chọn **Môn học**, nguồn tài liệu, chủ đề ưu tiên (tùy chọn), số lượng câu (`3`/`5`/`10`/`15`), độ khó (`Dễ`/`Trung bình`/`Khó`), thời gian làm bài và tích chọn các dạng câu hỏi:
   - **1 đáp án**, **Nhiều đáp án**, **Đúng / Sai**, **Tự luận (AI chấm)**.
3. Nhấn **Tạo đề thi & Bắt đầu làm bài**:
   - Theo dõi đồng hồ đếm ngược ở góc phải trên, dùng nút **Câu trước** / **Câu tiếp** để di chuyển và nhấn **Nộp bài** khi hoàn thành (hệ thống tự động nộp khi hết giờ).
4. **Màn hình Kết quả**: Xem tổng điểm trên thang `10`, đáp án bạn chọn so với đáp án chuẩn, nhận xét tự động của AI cho câu tự luận, lời giải thích chi tiết và số trang tài liệu tham chiếu.

---

## 6. Học Flashcard Với Spaced Repetition
1. Vào tab **Ôn tập** → **Quản lý & Học Flashcard**.
2. Tạo bộ thẻ bằng nút **+ Sinh thẻ bằng AI** (tự động trích xuất thuật ngữ/câu hỏi từ tài liệu) hoặc **+ Tạo thẻ thủ công**.
3. Nhấn **Ôn thẻ cần nhớ** (chỉ lọc các thẻ mới/đến hạn ôn) hoặc **Học tất cả thẻ**:
   - Chạm vào thẻ (hoặc nhấn **Lật thẻ xem đáp án**) để lật giữa Mặt trước và Mặt sau.
   - Nhấn **Đã nhớ** để tăng chu kỳ lặp lại ngắt quãng (`1 → 3 → 7 → 14 → 30` ngày), hoặc **Chưa nhớ (Ôn lại)** để đưa thẻ quay lại cuối phiên học hiện tại và lên lịch ôn sớm.

---

## 7. Theo Dõi Tiến Độ & Chủ Đề Cần Ôn Lại
1. Mở tab **Trang chủ** để xem nhanh **8 chỉ số thực tế** và danh sách **Kiến thức cần củng cố** (tổng hợp tự động từ các câu bạn trả lời sai trong các đề thi).
2. Nhấn **Xem chi tiết Tiến độ & Lịch sử học tập** để:
   - Xem phân tích sâu theo từng môn học (điểm TB, tỷ lệ câu đúng, tiến độ thuộc Flashcard, chủ đề yếu của riêng môn đó).
   - Xem dòng thời gian các hoạt động học tập gần đây và chuyển nhanh sang luyện đề hoặc ôn thẻ.

---

## 8. Hồ Sơ & Cài Đặt Hệ Thống
- Mở tab **Cá nhân** để đổi tên hiển thị, đổi mật khẩu tài khoản trực tuyến hoặc đăng xuất.
- Nhấn biểu tượng bánh răng **Cài đặt** ở góc trên bên phải để cấu hình lại `Backend API URL`, bật/tắt thông báo nhắc học, xóa toàn bộ lịch sử chat trên thiết bị hoặc dọn dẹp bộ nhớ đệm.
