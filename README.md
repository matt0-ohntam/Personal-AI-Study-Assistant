# Personal AI Study Assistant – Mobile RAG

Hệ thống **Trợ lý Học tập & Ôn thi Cá nhân hóa trên Thiết bị Di động (Mobile RAG)** xây dựng theo kiến trúc **Client–Server**:
- **Android Client (`android-app/`)**: 100% **Android Native Java + XML Layout + SQLiteOpenHelper + SharedPreferences + Internal Storage** (tuyệt đối `0` tệp Kotlin, không Jetpack Compose, không WebView).
- **Backend & RAG Engine (`backend/`)**: **Python 3.11 + FastAPI + SQLAlchemy 2.0 + Hybrid RAG** (`gemini-embedding-001` Vector Index + `BM25Okapi` + `Reciprocal Rank Fusion` + Reranking + `gemini-2.5-flash` + Vision OCR fallback).

---

## 1. Cấu Trúc Thư Mục Dự Án

```text
c:\PersonalAIStudyAssistant
├── android-app/                     # Ứng dụng Android Studio (100% Java + XML)
│   ├── app/src/main/java/com/example/studyassistant/
│   │   ├── activities/              # 14 Activity độc lập (Splash, Auth, Môn học, Tài liệu, Tóm tắt, Đề thi, Flashcard, Tiến độ, Cài đặt)
│   │   ├── fragments/               # 5 Fragment điều hướng chính (Home, Documents, Chat, StudyHub, Profile)
│   │   ├── adapters/                # 9 lớp BaseAdapter cho ListView
│   │   ├── database/                # Singleton DatabaseHelper extends SQLiteOpenHelper (9 bảng, 10 chỉ mục)
│   │   ├── models/                  # 9 thực thể dữ liệu Serializable
│   │   ├── network/                 # OkHttp3 + Gson ApiClient, JWT Refresh Authenticator, DTOs
│   │   ├── repositories/            # 8 Repository đồng bộ hai chiều Backend <-> SQLite (truy vấn tham số ?)
│   │   └── utils/                   # SessionManager, FileStorageHelper (SAF + SHA-256), AppExecutors, DateTimeUtils
│   ├── app/src/main/res/            # XML Layouts, Drawables, Themes, Menus, Strings, Colors
│   ├── app/src/test/                # JUnit 4 JVM Unit Tests (15 tests)
│   └── app/src/androidTest/         # Android Instrumented Tests tích hợp thật với Backend (9 tests)
├── backend/                         # Máy chủ FastAPI & Mobile RAG Pipeline
│   ├── app/
│   │   ├── api/                     # 8 nhóm RESTful API Routers (/api/auth, /subjects, /documents, /chat, /summaries, /exams, /flashcards, /progress)
│   │   ├── core/                    # Cấu hình .env & Bảo mật JWT + bcrypt
│   │   ├── database/                # SQLAlchemy Session (storage/backend_app.db)
│   │   ├── models/                  # 11 thực thể ORM cô lập theo user_id
│   │   ├── schemas/                 # Pydantic v2 Request/Response Schemas
│   │   └── services/                # Extraction + OCR, Embedding, Hybrid Retrieval, Reranking, RAG, Quiz, Flashcard
│   ├── tests/                       # Bộ kiểm thử tích hợp, Benchmark RAG & Bảo mật (pytest)
│   ├── .env.example                 # Mẫu cấu hình biến môi trường (không chứa khóa thật)
│   └── requirements.txt             # Danh sách thư viện Python
└── docs/                            # Hồ sơ tài liệu kỹ thuật đầy đủ
    ├── SRS.md                       # Đặc tả yêu cầu phần mềm
    ├── ARCHITECTURE.md              # Kiến trúc hệ thống & luồng dữ liệu
    ├── TECH_STACK.md                # Công nghệ sử dụng & lý do lựa chọn
    ├── DATABASE_DESIGN.md           # Thiết kế cơ sở dữ liệu Android SQLite & Backend
    ├── API_DOCUMENTATION.md         # Đặc tả đầy đủ các REST API
    ├── PROJECT_PLAN.md              # Kế hoạch triển khai 10 Phase (Phase 0 -> Phase 9)
    ├── IMPLEMENTATION_PROGRESS.md   # Nhật ký & checklist hoàn thành thực tế từng Phase
    ├── TEST_REPORT.md               # Báo cáo kiểm thử tổng thể (Unit, Instrumented, RAG Benchmark, Security)
    └── USER_GUIDE.md                # Hướng dẫn sử dụng chi tiết cho người học
```

---

## 2. Dịch Vụ AI Bên Ngoài & Cấu Hình Khóa API

Hệ thống sử dụng dịch vụ **Google Gemini API** (thông qua SDK chính thức `google-genai`) trên tầng Backend cho các tác vụ:
1. **Embedding tiếng Việt & đa ngôn ngữ**: `gemini-embedding-001` (`3072` chiều, chuẩn hóa L2, phân tách `RETRIEVAL_DOCUMENT` và `RETRIEVAL_QUERY`).
2. **Sinh câu trả lời RAG, Tóm tắt, Tạo đề, Chấm tự luận & Sinh Flashcard**: `gemini-2.5-flash`.
3. **OCR dự phòng cho PDF scan / Slide ảnh**: Tự động dùng `Tesseract OCR` (nếu máy chủ có cài đặt `tesseract`) hoặc chuyển sang **Gemini Vision OCR** (`gemini-2.5-flash`).

> **Nguyên tắc bảo mật bắt buộc**: Khóa `GEMINI_API_KEY` **chỉ** được đặt trong tệp `backend/.env` trên máy chủ (đã được loại trừ khỏi Git qua `backend/.gitignore`), tuyệt đối không nhúng vào mã nguồn Android hay bất kỳ tài liệu nào.

---

## 3. Hướng Dẫn Cài Đặt & Chạy Độc Lập Backend

Mở **Windows PowerShell** tại thư mục `backend`:

```powershell
cd c:\PersonalAIStudyAssistant\backend

# 1. Tạo môi trường ảo Python 3.11+ (nếu chưa tạo)
python -m venv .venv

# 2. Cài đặt toàn bộ thư viện
.\.venv\Scripts\pip.exe install -r requirements.txt

# 3. Tạo tệp cấu hình .env từ mẫu .env.example
Copy-Item .env.example .env
```

Mở tệp `c:\PersonalAIStudyAssistant\backend\.env` và điền khóa Gemini API hợp lệ cùng chuỗi bí mật JWT:

```env
GEMINI_API_KEY=YOUR_GEMINI_API_KEY_HERE
GEMINI_GENERATION_MODEL=gemini-2.5-flash
GEMINI_EMBEDDING_MODEL=gemini-embedding-001
JWT_SECRET_KEY=CHANGE_THIS_TO_A_RANDOM_SECRET_AT_LEAST_32_CHARS
```

Khởi chạy máy chủ FastAPI lắng nghe trên toàn mạng nội bộ (`0.0.0.0:8000`):

```powershell
.\.venv\Scripts\uvicorn.exe app.main:app --host 0.0.0.0 --port 8000
```

- Kiểm tra trạng thái máy chủ: `http://127.0.0.1:8000/api/health`
- Tài liệu tương tác **Swagger UI / OpenAPI**: `http://127.0.0.1:8000/docs`

---

## 4. Hướng Dẫn Chạy Ứng Dụng Android

### Cách A: Chạy trên Android Emulator qua Android Studio
1. Đảm bảo Backend FastAPI đang chạy tại cổng `8000` trên máy tính phát triển.
2. Mở **Android Studio** → chọn **Open** → trỏ tới thư mục `c:\PersonalAIStudyAssistant\android-app`.
3. Chờ **Gradle Sync** hoàn tất (dự án sử dụng JBR đi kèm Android Studio, `compileSdk 37`, `minSdk 24`, `targetSdk 36`, thuần Java).
4. Khởi động máy ảo Android (ví dụ `Pixel_4`) và nhấn **Run ('app')**.
5. Ứng dụng mặc định kết nối tới máy chủ phát triển qua địa chỉ chuẩn của Android Emulator là **`http://10.0.2.2:8000`**.

### Cách B: Chạy trên Thiết Bị Android Thật (Qua Mạng Wi-Fi LAN)
Địa chỉ `10.0.2.2` chỉ dành riêng cho Android Emulator và **không** hoạt động trên điện thoại thật. Để chạy trên điện thoại thật:
1. Kết nối điện thoại Android và máy tính chạy Backend vào **cùng một mạng Wi-Fi (LAN)**.
2. Khởi chạy Backend với `--host 0.0.0.0 --port 8000` và cho phép cổng `8000` qua Windows Firewall (nếu được hỏi).
3. Xem địa chỉ IPv4 của máy tính bằng lệnh `ipconfig` trên PowerShell (ví dụ: `192.168.1.15`).
4. Bật **USB Debugging** trên điện thoại, cắm cáp USB và nhấn **Run ('app')** từ Android Studio (hoặc cài tệp `android-app/app/build/outputs/apk/debug/app-debug.apk`).
5. Tại màn hình **Đăng nhập** của ứng dụng (hoặc vào mục **Cài đặt**), nhấn **"Cấu hình Backend API URL"** và nhập:
   ```text
   http://192.168.1.15:8000
   ```
6. Nhấn **Lưu** và đăng ký/đăng nhập sử dụng bình thường.

---

## 5. Hướng Dẫn Chạy Bộ Kiểm Thử Tự Động

### Kiểm thử Backend & Đánh giá Mobile RAG (`pytest`)
```powershell
cd c:\PersonalAIStudyAssistant\backend
.\.venv\Scripts\pytest.exe -v -s
```

### Kiểm thử Android Unit Test & Build APK
```powershell
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
cd c:\PersonalAIStudyAssistant\android-app
.\gradlew.bat assembleDebug assembleDebugAndroidTest testDebugUnitTest
```

### Kiểm thử Tích hợp Android ↔ Backend trên Thiết bị / Emulator
*(Yêu cầu máy ảo đang bật và Backend đang chạy tại cổng `8000`)*
```powershell
adb install -r -t app\build\outputs\apk\debug\app-debug.apk
adb install -r -t app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
adb shell am instrument -w com.example.studyassistant.test/androidx.test.runner.AndroidJUnitRunner
```

---

## 6. Tài Liệu Chi Tiết Đính Kèm
- [Đặc tả Yêu cầu Phần mềm (SRS)](docs/SRS.md)
- [Kiến trúc Hệ thống & RAG Pipeline](docs/ARCHITECTURE.md)
- [Thiết kế Cơ sở dữ liệu](docs/DATABASE_DESIGN.md)
- [Tài liệu Đặc tả REST API](docs/API_DOCUMENTATION.md)
- [Báo cáo Kiểm thử Toàn diện](docs/TEST_REPORT.md)
- [Hướng dẫn Sử dụng](docs/USER_GUIDE.md)
- [Tiến độ Triển khai 10 Phase](docs/IMPLEMENTATION_PROGRESS.md)
