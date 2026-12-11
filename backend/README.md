# Personal AI Study Assistant – Backend & Mobile RAG API

Backend Python **FastAPI** cung cấp hệ thống xác thực JWT, quản lý môn học, xử lý tài liệu đa định dạng (`PDF`, `DOCX`, `PPTX`, `TXT`), Vector Indexing, Hybrid Retrieval (`Vector + BM25`), Reranking, Hỏi đáp RAG chống Hallucination, Tóm tắt, Đề thi và Flashcard.

## 1. Yêu cầu hệ thống
- Python `3.11+`
- Khóa API Gemini cấu hình trong tệp `.env` (sao chép từ `.env.example`, tuyệt đối không hardcode vào mã nguồn).

## 2. Cài đặt và Chạy độc lập

```powershell
cd C:\PersonalAIStudyAssistant\backend
python -m venv .venv
.\.venv\Scripts\activate
pip install -r requirements.txt

# Tạo file .env từ mẫu nếu chưa có:
Copy-Item .env.example .env
# Mở .env và điền GEMINI_API_KEY, JWT_SECRET_KEY

# Khởi chạy máy chủ phát triển (lắng nghe trên 0.0.0.0:8000 cho cả Emulator 10.0.2.2 và thiết bị LAN)
.\.venv\Scripts\uvicorn.exe app.main:app --host 0.0.0.0 --port 8000 --reload
```

- **Swagger UI (OpenAPI)**: `http://127.0.0.1:8000/docs`
- **Health Check**: `http://127.0.0.1:8000/api/health`
- **Địa chỉ gọi từ Android Emulator**: `http://10.0.2.2:8000`

## 3. Chạy Kiểm thử Tự động
```powershell
cd C:\PersonalAIStudyAssistant\backend
.\.venv\Scripts\pytest.exe -v
```
