# CÔNG NGHỆ SỬ DỤNG (TECH STACK)
**Dự án:** Personal AI Study Assistant – Mobile RAG  
**Nguyên tắc cốt lõi:** Android Native 100% Java + XML + SQLiteOpenHelper (tuân thủ nghiêm ngặt slide bài giảng PTIT) kết hợp Backend Python FastAPI + Modular RAG.

---

## 1. Android Application (`android-app/`)

### 1.1. Công nghệ & Thành phần cốt lõi (Tuân thủ 100% Slide Bài Giảng)

| Hạng mục | Lựa chọn kỹ thuật | Đối chiếu Slide Bài Giảng | Ghi chú triển khai |
| :--- | :--- | :--- | :--- |
| **IDE & Build System** | Android Studio + Gradle Wrapper (`gradlew`) | Chương 1 | Mở và chạy trực tiếp trên Android Studio; biên dịch ra APK chuẩn. |
| **Ngôn ngữ lập trình** | **Java** (100% `.java`) | Chương 1 – 6 | **Tuyệt đối không dùng Kotlin**, không dùng Jetpack Compose, Flutter, React Native hay WebView. |
| **SDK cấu hình** | `minSdk = 24` (Android 7.0), `targetSdk = 36`, `compileSdk = 37` | Chương 1 | Tương thích trực tiếp với `platforms\android-37.0` và `build-tools\36.0.0` sẵn có trên máy phát triển, đồng thời chạy trên >98% thiết bị thật và cả 2 AVD (`Medium_Phone`, `Pixel_4`). |
| **Giao diện người dùng** | **XML Layout** (`LinearLayout`, `RelativeLayout`, `FrameLayout`, `TableLayout`, `ConstraintLayout`, `ScrollView`) | Chương 3 | Tuân thủ quy tắc không lồng `LinearLayout` quá sâu, đặt tên tài nguyên chữ thường + dấu `_`. |
| **Widgets & Danh sách** | `TextView`, `EditText`, `Button`, `ImageView`, `ImageButton`, `CheckBox`, `RadioGroup`/`RadioButton`, `Switch`, `Spinner`, `ProgressBar`, `ListView`, `GridView` | Chương 3 | Sử dụng `ArrayAdapter` và custom `BaseAdapter` (kèm kỹ thuật tái sử dụng `convertView` / `ViewHolder` và `notifyDataSetChanged()`) theo đúng Chương 3 & Chương 6. |
| **Tài nguyên đồ họa** | XML Drawable (`<shape>`, `<selector>` StateListDrawable, `<vector>`) | Chương 3 | Thiết kế nút bấm có trạng thái `state_pressed`, `state_enabled`, góc bo tròn, tông màu Xanh dương (`#1565C0` / `#1E88E5`) và Trắng (`#FFFFFF`). |
| **Điều hướng & Thành phần** | `Activity` (`AppCompatActivity`), `Fragment`, `FragmentManager`, `FragmentTransaction`, `Intent` (Explicit & Implicit), `Bundle`, `Parcelable` / `Serializable`, giao tiếp qua `Interface` | Chương 2 & Chương 4.1 | Giữ số lượng `Activity` gọn gàng; dùng `MainActivity` chứa `FrameLayout` nạp 5 `Fragment` chính, và các `Activity` chuyên biệt cho luồng độc lập (Auth, Làm bài thi, Học Flashcard, Chi tiết). |
| **Lưu trữ cài đặt & phiên** | `SharedPreferences` (`Context.MODE_PRIVATE`) | Chương 5 | Lưu token phiên đăng nhập, thông tin tóm tắt user hiện tại, địa chỉ Backend API URL (môi trường dev), cấu hình thông báo. Không lưu mật khẩu plaintext hay tài liệu lớn. |
| **Lưu trữ file tài liệu** | `Internal Storage` (`getFilesDir()`, `getCacheDir()`, `FileInputStream`/`FileOutputStream`) + chọn file hệ thống | Chương 5 | Lưu bản sao tài liệu người dùng chọn vào thư mục riêng tư của ứng dụng (`files/documents/`) để quản lý và upload ổn định. |
| **Cơ sở dữ liệu cục bộ** | **SQLite** thông qua lớp kế thừa **`SQLiteOpenHelper`** (`SQLiteDatabase`, `ContentValues`, `Cursor`) | Chương 6 | **Không dùng Room ORM**. Tự quản lý `DATABASE_VERSION`, `onCreate()`, `onUpgrade()`, `onOpen()` (`PRAGMA foreign_keys = ON`), transaction ACID và truy vấn tham số `?` (`selectionArgs`) chống SQL Injection. |

---

### 1.2. Các thư viện/kỹ thuật bổ trợ ngoài Slide (Giải trình bắt buộc theo Mục II.2 của `Promt.md`)

Theo nguyên tắc tại Mục II.2: chỉ bổ sung thư viện ngoài slide khi thật sự cần thiết cho nghiệp vụ (giao diện điều hướng chuẩn hiện đại, gọi REST API upload file đa phần và chọn file an toàn trên Android mới), đảm bảo 100% viết bằng Java và giữ nguyên kiến trúc Android Native.

1. **`androidx.appcompat:appcompat` & `androidx.constraintlayout:constraintlayout`**
   - **Lý do**: Bản nâng cấp namespace chuẩn của `android.support.v7.app.AppCompatActivity` và `ConstraintLayout` đã xuất hiện trực tiếp trong slide Chương 1 (trang 47–48) và Chương 3 (trang 34–35), bắt buộc trên Android SDK hiện đại (API 31–37).
   - **Chức năng**: Cung cấp `AppCompatActivity`, `FragmentManager` ổn định, `AlertDialog`, `ConstraintLayout`.
   - **Tương thích Java**: 100% tương thích Java.

2. **`com.google.android.material:material` (Material Components cho XML)**
   - **Lý do**: `Promt.md` (Mục VIII, dòng 744 & 784) yêu cầu thiết kế phong cách Material Design tương thích Java/XML và gợi ý sử dụng `BottomNavigationView` chuyển giữa 5 phân khu chính (Trang chủ, Tài liệu, AI Chat, Ôn tập, Cá nhân).
   - **Chức năng**: Cung cấp `BottomNavigationView`, `SwipeRefreshLayout` (cùng gói `androidx.swiperefreshlayout` nếu cần kéo làm mới trạng thái tài liệu), `TabLayout` và các thành phần giao diện XML đồng bộ.
   - **Tương thích Java**: 100% tương thích Java và XML Layout truyền thống (không liên quan Jetpack Compose).

3. **`com.squareup.okhttp3:okhttp` + `com.google.code.gson:gson`**
   - **Lý do**: Slide từ Chương 1 đến Chương 6 chưa trình bày chi tiết thư viện HTTP nâng cao. Trong dự án này, ứng dụng phải upload file nhị phân lớn (`multipart/form-data` cho PDF/DOCX/PPTX), đính kèm JWT Header, tự động làm mới token khi hết hạn (`401 Unauthorized`), cấu hình timeout riêng cho tác vụ AI RAG, hỗ trợ hủy tải lên giữa chừng (`Call.cancel()`) và parse JSON phức tạp (danh sách trích dẫn, câu hỏi đề thi). Việc tự viết multipart parser thô trên `HttpURLConnection` rất dễ phát sinh lỗi biên bộ nhớ và lỗi encoding tiếng Việt.
   - **Chức năng**: `OkHttp3` quản lý kết nối HTTP/REST, connection pool, timeout, hủy request và multipart upload; `Gson` chuyển đổi hai chiều giữa JSON và Java Model (`POJO`).
   - **Tương thích Java**: Thư viện chuẩn cho Java trên Android, gọi bất đồng bộ qua `java.util.concurrent.ExecutorService` và trả kết quả về UI Thread bằng `android.os.Handler(Looper.getMainLooper())` (không dùng Kotlin Coroutines).

4. **Storage Access Framework (`Intent.ACTION_OPEN_DOCUMENT` + `ContentResolver`)**
   - **Lý do**: Slide Chương 5 minh họa đọc thẻ nhớ qua `Environment.getExternalStorageDirectory()` vốn đã bị hệ điều hành Android 10+ (Scoped Storage) hạn chế, đồng thời `Promt.md` (Mục III.3.B) yêu cầu rõ: *"Sử dụng cơ chế chọn file của Android để người dùng cấp quyền truy cập tài liệu. Không giả định rằng ứng dụng có quyền đọc toàn bộ bộ nhớ điện thoại."*
   - **Chức năng**: Mở trình chọn tài liệu gốc của Android (lọc MIME type PDF, DOCX, PPTX, TXT), đọc tên/kích thước file qua `ContentResolver` (`OpenableColumns`) và đọc luồng dữ liệu bằng `InputStream` để lưu vào `Internal Storage`.
   - **Tương thích Java**: Là API gốc của Android SDK (`android.content.Intent`, `android.content.ContentResolver`), 100% Java.

---

## 2. Backend & AI RAG Pipeline (`backend/`)

| Thành phần | Công nghệ / Thư viện | Vai trò cụ thể |
| :--- | :--- | :--- |
| **Ngôn ngữ** | Python `3.11.9` | Ngôn ngữ xử lý Backend và hệ sinh thái AI/NLP. |
| **Web Framework** | `FastAPI` + `Uvicorn` | Xây dựng RESTful API hiệu năng cao, hỗ trợ `BackgroundTasks`, tự động sinh tài liệu OpenAPI / Swagger UI (`/docs`). |
| **Validation & Config** | `Pydantic v2` + `pydantic-settings` + `python-dotenv` | Kiểm tra chặt chẽ schema Request/Response, đọc cấu hình từ `.env` an toàn. |
| **Bảo mật & Xác thực** | `PyJWT` (`python-jose` / `PyJWT`) + `bcrypt` | Băm mật khẩu an toàn, cấp phát & xác thực `access_token` và `refresh_token`, kiểm soát quyền truy cập theo `user_id`. |
| **Relational Database** | `SQLAlchemy 2.0` + `SQLite` (`backend_app.db`) | Lưu trữ bền vững tài khoản người dùng, môn học, metadata tài liệu, lịch sử chat, bản tóm tắt, đề thi, câu hỏi, kết quả làm bài và Flashcard ở phía Server. (Có thể chuyển đổi sang PostgreSQL dễ dàng qua biến `DATABASE_URL`). |
| **Trích xuất văn bản** | `PyMuPDF` (`fitz`), `python-docx`, `python-pptx`, `charset-normalizer` | Trích xuất nội dung từ PDF (giữ chính xác `page_number`), DOCX (đoạn văn & bảng biểu), PPTX (giữ `slide_number`), TXT (hỗ trợ tiếng Việt UTF-8). |
| **OCR (khi trang PDF là ảnh scan)** | `pytesseract` + `Pillow` (kèm cơ chế kiểm tra động engine) | Tự động phát hiện trang PDF ít hoặc không có lớp văn bản để trích xuất chữ bằng OCR khi môi trường đã cài Tesseract (`vie+eng`), và ghi log/cảnh báo rõ ràng nếu chưa cài. |
| **Chia đoạn & Xử lý tiếng Việt** | Custom Paragraph/Heading-Aware Recursive Chunker + chuẩn hóa Unicode `NFC` | Giữ nguyên mạch câu tiếng Việt, tiêu đề chương/mục, độ dài chunk cấu hình được (mặc định ~700 ký tự, overlap ~140 ký tự). |
| **Embedding Model (Pluggable)** | Mặc định local: `sentence-transformers` (`paraphrase-multilingual-MiniLM-L12-v2` hoặc `intfloat/multilingual-e5-small`)<br>Tùy chọn API qua `.env`: Gemini Embedding / OpenAI Embedding | Tạo vector biểu diễn ngữ nghĩa hỗ trợ tốt tiếng Việt mà không bắt buộc dịch vụ trả phí ngay từ đầu; dễ dàng đổi model qua cấu hình `.env`. |
| **Vector Database** | `ChromaDB` (Persistent Local Client tại `backend/storage/vectordb/`) | Lưu trữ vector + nội dung chunk + metadata (`user_id`, `subject_id`, `document_id`, `page_number`), hỗ trợ lọc metadata chính xác và xóa toàn bộ vector khi xóa tài liệu/môn học. |
| **Hybrid Retrieval & Reranking** | Semantic Search (`ChromaDB`) + Lexical Search (`rank-bm25`) kết hợp Reciprocal Rank Fusion (RRF) + Pluggable Reranker | Đảm bảo tìm đúng cả khái niệm ngữ nghĩa lẫn thuật ngữ chuyên ngành chính xác (ví dụ: `"QuickSort"`, `"SQLiteOpenHelper"`, tên định lý/công thức). |
| **LLM Provider (Pluggable)** | Giao diện `BaseLLMProvider` hỗ trợ:<br>1) **Google Gemini API** (`google-genai` / REST)<br>2) **OpenAI-compatible API** (OpenAI, Groq, OpenRouter...)<br>3) **Ollama Local** (`http://localhost:11434`) | Không phụ thuộc cứng vào 1 nhà cung cấp; cấu hình hoàn toàn qua `.env` (`LLM_PROVIDER`, `LLM_API_KEY`, `LLM_MODEL`), ép kiểu đầu ra JSON có cấu trúc cho Trích dẫn, Đề thi và Flashcard. |
| **Kiểm thử Backend** | `pytest` + `httpx` | Kiểm thử tự động toàn bộ API, xác thực, phân quyền chéo và luồng xử lý tài liệu/RAG. |

---

## 3. Công cụ Quản lý & Quy chuẩn Môi trường Mạng

- **Android Emulator → Backend trên máy tính phát triển**: Sử dụng địa chỉ mặc định `http://10.0.2.2:8000` (loopback alias của Android Emulator trỏ về `127.0.0.1` của máy host), kết hợp `android:usesCleartextTraffic="true"` (hoặc `network_security_config.xml` giới hạn cho môi trường phát triển cục bộ).
- **Thiết bị Android thật → Backend cùng mạng Wi-Fi/LAN**: Người dùng có thể nhập trực tiếp địa chỉ LAN IP của máy tính (ví dụ `http://192.168.1.x:8000`) ngay trong màn hình **Cài đặt (Settings)** hoặc màn hình **Đăng nhập** mà không cần build lại ứng dụng.
