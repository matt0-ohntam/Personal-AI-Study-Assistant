# THEO DÕI TIẾN ĐỘ TRIỂN KHAI (IMPLEMENTATION PROGRESS)
**Dự án:** Personal AI Study Assistant – Mobile RAG  
**Cập nhật lần cuối:** 05/12/2026 (Hoàn thành toàn bộ dự án: Phase 0 → Phase 9)

---

## Checklist Tổng Thể Các Phase

- [x] Phase 0 – Khảo sát Workspace và Lập kế hoạch
- [x] Phase 1 – Khởi tạo Android Studio
- [x] Phase 2 – Database và Storage
- [x] Phase 3 – Backend và API
- [x] Phase 4 – Tích hợp Mobile với Backend
- [x] Phase 5 – Xây dựng Mobile RAG
- [x] Phase 6 – Chat AI và Tóm tắt
- [x] Phase 7 – Thi thử và Flashcard
- [x] Phase 8 – Dashboard và Tiến độ
- [x] Phase 9 – Kiểm thử và Hoàn thiện

---

## Nhật Ký Chi Tiết Từng Phase

### Phase 0 – Khảo sát Workspace và Lập kế hoạch
- **Trạng thái**: Hoàn thành (`[x]`)
- **Các file đã tạo**: `docs/PROJECT_PLAN.md`, `docs/TECH_STACK.md`, `docs/ARCHITECTURE.md`, `docs/IMPLEMENTATION_PROGRESS.md`.

### Phase 1 – Khởi tạo Android Studio
- **Trạng thái**: Hoàn thành (`[x]`)
- **Kết quả**: Project Android Native 100% Java + XML (`0` file `.kt`), `SplashActivity`, `LoginActivity`, `RegisterActivity`, `MainActivity` (5 Fragment + `BottomNavigationView`), `SettingsActivity`.

### Phase 2 – Database và Storage
- **Trạng thái**: Hoàn thành (`[x]`)
- **Kết quả**: `DatabaseHelper extends SQLiteOpenHelper` (9 bảng, 10 index), 9 lớp Model, 7 lớp Repository CRUD tham số `?`, `FileStorageHelper` (SAF + `Internal Storage` + SHA-256), `SubjectListActivity`, `SubjectDetailActivity`, `DocumentUploadActivity`, `DocumentDetailActivity`.

### Phase 3 – Backend và API
- **Trạng thái**: Hoàn thành (`[x]`) – Đã kiểm thử bằng `pytest` gọi thực tế Gemini API (`gemini-2.5-flash` & `gemini-embedding-001`) và kiểm chứng chạy thực tế máy chủ `uvicorn` + Swagger UI (`/docs`).
- **Công việc đã thực hiện**:
  1. Khởi tạo `backend/` với Python `3.11.9` `.venv`, `requirements.txt`, `.gitignore`, `.env.example`, `.env` (lưu khóa API an toàn ngoài mã nguồn).
  2. Thiết kế CSDL Backend riêng biệt (`SQLAlchemy 2.0` + `storage/backend_app.db`) gồm 11 thực thể ORM (`User`, `RefreshToken`, `Subject`, `Document`, `DocumentChunk`, `Conversation`, `Message`, `Summary`, `Exam`, `ExamQuestion`, `Flashcard`).
  3. Xây dựng Core Security (`bcrypt` password hashing, JWT `access_token` + `refresh_token` có Token Rotation & thu hồi phiên) và phân quyền chặt theo `current_user.id`.
  4. Xây dựng tầng Services (`document_service`, `embedding_service`, `retrieval_service`, `reranking_service`, `rag_service`, `quiz_service`, `flashcard_service`) và đầy đủ 8 nhóm RESTful API Routers (`auth`, `subjects`, `documents`, `chat`, `summaries`, `exams`, `flashcards`, `progress`).
  5. Tạo tài liệu `docs/API_DOCUMENTATION.md`, `backend/README.md` và vượt qua 100% kiểm thử tích hợp `pytest` (`3 passed`) cũng như kiểm chứng máy chủ thực `uvicorn` tại `/api/health` và `/docs`.
- **Bước tiếp theo**: Triển khai **Phase 4 – Tích hợp Mobile Android với Backend REST API**.

### Phase 4 – Tích hợp Mobile với Backend
- **Trạng thái**: Hoàn thành (`[x]`) – Đã biên dịch thành công (`0` file `.kt`/`.kts`), pass 15/15 JUnit JVM tests, pass 6/6 Android Instrumented Tests kết nối thực tế tới FastAPI Backend qua `http://10.0.2.2:8000`, và kiểm chứng trực tiếp trên UI Emulator `Pixel_4` (`0` crash).
- **Công việc đã thực hiện**:
  1. Bổ sung `OkHttp3` (`4.12.0`) và `Gson` (`2.11.0`) trong `android-app/app/build.gradle`.
  2. Xây dựng tầng mạng Java thuần chạy bất đồng bộ qua `AppExecutors` (không chặn Main Thread): `ApiClient` (gắn `BearerAuthInterceptor` & `TokenRefreshAuthenticator` tự làm mới JWT qua `/api/auth/refresh`), `ApiCallback`, `ApiErrorParser` (hiển thị lỗi HTTP/mạng tiếng Việt, không fake dữ liệu), và các lớp DTO `AuthDtos`, `StudyDtos`.
  3. Xây dựng `AuthRepository` và nâng cấp `SubjectRepository`, `DocumentRepository` đồng bộ hai chiều Backend <-> SQLite cục bộ, hỗ trợ upload multipart với `CallHolder` hủy giữa chừng và polling `/api/documents/{id}/status`.
  4. Kết nối đầy đủ các màn hình `LoginActivity`, `RegisterActivity`, `MainActivity`, `SettingsActivity`, `ProfileFragment` (thêm sửa hồ sơ & đổi mật khẩu), `SubjectListActivity`, `SubjectDetailActivity`, `DocumentsFragment`, `DocumentUploadActivity`, `DocumentDetailActivity`; đồng thời bổ sung `DateTimeUtils.toDisplay()` quy đổi chuẩn giờ UTC từ Backend sang giờ địa phương.
  5. Loại bỏ helper tạm `BackendAuthProbe.java`, viết bộ kiểm thử `ApiErrorParserUnitTest`, `DateTimeUtilsUnitTest`, và `MobileBackendIntegrationInstrumentedTest` và xác minh chạy thành công cùng `DatabaseStorageInstrumentedTest`.
- **Bước tiếp theo**: Triển khai **Phase 5 – Xây dựng & Kiểm định chuyên sâu Mobile RAG**.

### Phase 5 – Xây dựng và Kiểm định Mobile RAG
- **Trạng thái**: Hoàn thành (`[x]`) – Đã nâng cấp trọn vẹn pipeline trích xuất (PDF/DOCX/PPTX/TXT + Vision OCR), Hybrid Retrieval (Gemini Embeddings + BM25 + RRF + Reranking lọc stopwords), chống Hallucination/Prompt Injection và vượt qua 100% kiểm thử (`5 passed in 114.49s` gồm bộ benchmark RAG đa định dạng).
- **Công việc đã thực hiện**:
  1. Tối ưu hóa [document_service.py](file:///c:/PersonalAIStudyAssistant/backend/app/services/document_service.py): chuẩn hóa làm sạch tiếng Việt (`NFC`, ký tự đầu dòng, zero-width), bổ sung dự phòng OCR đa tầng (Tesseract + Gemini Vision OCR cho trang PDF ảnh scan hoặc slide ít chữ chứa hình lớn như trang 13 slide SQLite), giữ nguyên thứ tự đoạn văn & bảng biểu cho DOCX, đọc nhóm shape + bảng + Speaker Notes cho PPTX.
  2. Tối ưu hóa [embedding_service.py](file:///c:/PersonalAIStudyAssistant/backend/app/services/embedding_service.py): sử dụng `task_type` chuyên biệt (`RETRIEVAL_DOCUMENT` khi nạp tài liệu và `RETRIEVAL_QUERY` khi truy vấn) cùng cơ chế retry an toàn khi Gemini API gặp quá tải nhất thời (`429`/`5xx`).
  3. Nâng cấp [reranking_service.py](file:///c:/PersonalAIStudyAssistant/backend/app/services/reranking_service.py) và [retrieval_service.py](file:///c:/PersonalAIStudyAssistant/backend/app/services/retrieval_service.py): bổ sung bộ lọc hư từ (stopwords) tiếng Việt/Anh cho BM25 và Reranker, khớp cụm bigram & tiêu đề/tên tệp, đồng thời sửa đóng kết nối SQLite chuẩn bằng `@contextmanager` trong `VectorIndexStore`.
  4. Gia cố [rag_service.py](file:///c:/PersonalAIStudyAssistant/backend/app/services/rag_service.py): hiệu chỉnh ngưỡng từ chối ngoài phạm vi theo thực nghiệm (`semantic_score < 0.54` khi không có `bm25`/`keyword_overlap`), kiểm tra chéo từ chối và xác thực 100% `cited_chunk_ids`.
  5. Tạo bộ kiểm thử đánh giá đa định dạng & Benchmark RAG tại [test_rag_evaluation.py](file:///c:/PersonalAIStudyAssistant/backend/tests/test_rag_evaluation.py) (đạt `DocHit@5=1.00`, `PageHit@5=1.00`, `MRR=1.00`, `AnswerPass=1.00`, `GroundedCitation=1.00`, `Refusal=1.00`, `Unsupported=0.00`).
- **Bước tiếp theo**: Triển khai **Phase 6 – Hoàn thiện Chat AI (lịch sử hội thoại, chọn phạm vi tài liệu, nguồn trích dẫn) và Tóm tắt tài liệu trên Android**.

### Phase 6 – Chat AI và Tóm tắt
- **Trạng thái**: Hoàn thành (`[x]`) – Đã biên dịch thành công (`0` file `.kt`/`.kts`), pass 15/15 JUnit JVM tests, pass 7/7 Android Instrumented Tests trên `Pixel_4` kết nối thực tế tới FastAPI RAG + Summary API, và kiểm chứng trực tiếp giao diện AI Chat / Lịch sử / Tóm tắt trên Emulator (`0` crash).
- **Công việc đã thực hiện**:
  1. Tạo [RagDtos.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/network/dto/RagDtos.java) và bổ sung `findLocalIdByRemoteId`, `getCompletedDocumentsForUser` trong [DocumentRepository.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/repositories/DocumentRepository.java).
  2. Nâng cấp [ConversationRepository.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/repositories/ConversationRepository.java) hỗ trợ gửi câu hỏi `POST /api/chat`, tiếp tục hội thoại cũ đa lượt, đồng bộ `GET /api/conversations` & `/messages`, và xóa đồng bộ hai chiều Backend ↔ SQLite.
  3. Hoàn thiện [ChatFragment.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/fragments/ChatFragment.java), [ChatMessageAdapter.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/adapters/ChatMessageAdapter.java), [ChatHistoryActivity.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/activities/ChatHistoryActivity.java) và [ConversationAdapter.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/adapters/ConversationAdapter.java) (chọn phạm vi môn học & đa tài liệu COMPLETED, bong bóng chat User/AI, thẻ trích dẫn nguồn có thể chạm xem đoạn gốc và mở tài liệu nguồn).
  4. Nâng cấp [SummaryRepository.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/repositories/SummaryRepository.java) và xây dựng [SummaryActivity.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/activities/SummaryActivity.java), [SummaryAdapter.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/adapters/SummaryAdapter.java) hỗ trợ 6 chế độ tóm tắt, lọc theo chương/chủ đề/trang, lưu xem offline trong SQLite và kết nối nút mở từ `DocumentDetailActivity` & `StudyHubFragment`.
  5. Viết và chạy thành công bộ kiểm thử thực tế [ChatAndSummaryInstrumentedTest.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/androidTest/java/com/example/studyassistant/ChatAndSummaryInstrumentedTest.java).
- **Bước tiếp theo**: Triển khai **Phase 7 – Thi thử và Flashcard trên Android** (`ExamConfigActivity`, `ExamTakingActivity`, `ExamResultActivity`, `FlashcardListActivity`, `FlashcardStudyActivity`).

### Phase 7 – Thi thử và Flashcard
- **Trạng thái**: Hoàn thành (`[x]`) – Đã biên dịch thành công (`0` file `.kt`/`.kts`), pass 15/15 JUnit JVM tests, pass 8/8 Android Instrumented Tests kết nối thực tế tới FastAPI Exam/Flashcard API trên `Pixel_4`, và kiểm chứng trực tiếp trọn bộ giao diện Tạo đề, Làm bài, Xem kết quả/Giải thích & Quản lý/Học lật thẻ Flashcard trên Emulator (`0` crash).
- **Công việc đã thực hiện**:
  1. Tạo [ExamAndFlashcardDtos.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/network/dto/ExamAndFlashcardDtos.java) và nâng cấp [ExamRepository.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/repositories/ExamRepository.java), [FlashcardRepository.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/repositories/FlashcardRepository.java) đồng bộ hai chiều Backend ↔ SQLite trong Transaction.
  2. Xây dựng trọn bộ luồng Thi thử AI: [ExamConfigActivity.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/activities/ExamConfigActivity.java), [ExamTakingActivity.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/activities/ExamTakingActivity.java), [ExamResultActivity.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/activities/ExamResultActivity.java) cùng [ExamHistoryAdapter.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/adapters/ExamHistoryAdapter.java) và [ExamResultAdapter.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/adapters/ExamResultAdapter.java) (hỗ trợ đủ 4 dạng `SINGLE_CHOICE`, `MULTIPLE_CHOICE`, `TRUE_FALSE`, `ESSAY`, bộ đếm thời gian `CountDownTimer`, nộp bài chấm điểm & giải thích AI kèm nguồn trang).
  3. Xây dựng trọn bộ luồng Flashcard & Spaced Repetition: [FlashcardListActivity.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/activities/FlashcardListActivity.java), [FlashcardStudyActivity.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/activities/FlashcardStudyActivity.java) và [FlashcardAdapter.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/adapters/FlashcardAdapter.java) (sinh thẻ từ tài liệu AI, thêm/sửa/xóa thủ công, lọc theo môn học, hiệu ứng lật thẻ 2 mặt và cập nhật lịch ôn tập Spaced Repetition).
  4. Kết nối toàn bộ 3 module (Tóm tắt, Thi thử, Flashcard) trong [StudyHubFragment.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/fragments/StudyHubFragment.java), khai báo Activity trong [AndroidManifest.xml](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/AndroidManifest.xml) và vượt qua [ExamAndFlashcardInstrumentedTest.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/androidTest/java/com/example/studyassistant/ExamAndFlashcardInstrumentedTest.java).
- **Bước tiếp theo**: Triển khai **Phase 8 – Dashboard và Tiến độ học tập** (`HomeFragment`, `LearningProgressActivity`, `LearningStatsRepository` đồng bộ `/api/progress/*` + SQLite thực tế).

### Phase 8 – Dashboard và Tiến độ
- **Trạng thái**: Hoàn thành (`[x]`) – Đã biên dịch thành công (`0` file `.kt`/`.kts`), pass 15/15 JUnit JVM tests, pass 9/9 Android Instrumented Tests trên `Pixel_4` (gồm kiểm chứng tài khoản mới 100% số liệu `0`/`--` và kiểm chứng 100% số liệu hoạt động thật từ Backend + SQLite), đồng thời kiểm chứng trực tiếp giao diện Dashboard & Tiến độ trên Emulator (`0` crash).
- **Công việc đã thực hiện**:
  1. Tạo [ProgressDtos.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/network/dto/ProgressDtos.java) và nâng cấp toàn diện [LearningStatsRepository.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/repositories/LearningStatsRepository.java) hỗ trợ đồng bộ `/api/progress/overview`, `/api/progress/subjects/{id}`, `/api/progress/history`, cập nhật bảng `study_progress` và tự động fallback tính toán chuẩn từ SQLite khi ngoại tuyến.
  2. Nâng cấp [HomeFragment.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/fragments/HomeFragment.java) và [fragment_home.xml](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/res/layout/fragment_home.xml) hiển thị đầy đủ 8 chỉ số Module 8 (`Môn học`, `Tài liệu`, `Bài thi`, `Điểm TB`, `Tỷ lệ câu đúng`, `Câu hỏi AI đã hỏi`, `Flashcard đã học`, `Chủ đề cần ôn lại`) kèm thẻ cảnh báo các chủ đề trả lời sai từ kết quả thi thực tế.
  3. Xây dựng [LearningProgressActivity.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/activities/LearningProgressActivity.java), [ActivityHistoryAdapter.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/adapters/ActivityHistoryAdapter.java) cùng [activity_learning_progress.xml](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/res/layout/activity_learning_progress.xml) và [item_activity_history.xml](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/res/layout/item_activity_history.xml) cho phép xem thống kê theo từng môn, chủ đề yếu, lối tắt luyện đề/ôn thẻ và dòng thời gian lịch sử hoạt động.
  4. Cập nhật [StudyHubFragment.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/java/com/example/studyassistant/fragments/StudyHubFragment.java), [fragment_study_hub.xml](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/res/layout/fragment_study_hub.xml), [AndroidManifest.xml](file:///c:/PersonalAIStudyAssistant/android-app/app/src/main/AndroidManifest.xml) và vượt qua kiểm thử [ProgressAnalyticsInstrumentedTest.java](file:///c:/PersonalAIStudyAssistant/android-app/app/src/androidTest/java/com/example/studyassistant/ProgressAnalyticsInstrumentedTest.java).
- **Bước tiếp theo**: Triển khai **Phase 9 – Kiểm thử toàn diện & Hoàn thiện dự án** (regression tổng thể Backend + Android + edge cases, hoàn thiện `docs/SRS.md`, `docs/TEST_REPORT.md`, `docs/USER_GUIDE.md` và `README.md` gốc).

### Phase 9 – Kiểm thử và Hoàn thiện
- **Trạng thái**: Hoàn thành (`[x]`) – Đã hoàn tất kiểm toán mã nguồn (`0` file `.kt`/`.kts`, `0` TODO/FIXME, `0` rò rỉ khóa API, 100% SQL tham số `?`), vượt qua toàn bộ 31 bài kiểm thử tự động thực tế (`15/15` Android JUnit, `9/9` Android Instrumented Tests trên `Pixel_4`, `7/7` Backend `pytest` gồm Security Edge Cases & RAG Benchmark) và bàn giao đầy đủ hồ sơ tài liệu dự án.
- **Công việc đã thực hiện**:
  1. Bổ sung bộ kiểm thử bảo mật và tình huống biên [test_edge_cases_security.py](file:///c:/PersonalAIStudyAssistant/backend/tests/test_edge_cases_security.py) (kiểm chứng băm mật khẩu `bcrypt`, chặn truy cập không JWT, chặn tệp trùng `SHA-256` `409`, xử lý PDF lỗi sang trạng thái `FAILED`, dọn sạch `VectorIndexStore` khi xóa tài liệu và chống truy cập chéo đa người dùng).
  2. Chạy hồi quy toàn diện trên cả Backend (`7 passed in 101.60s`) và Android (`15/15` Unit Tests, `9/9` Instrumented Tests `OK` trong `50.29s` trên `Pixel_4` Emulator).
  3. Biên soạn đầy đủ bộ tài liệu bàn giao cuối cùng: [SRS.md](file:///c:/PersonalAIStudyAssistant/docs/SRS.md), [TEST_REPORT.md](file:///c:/PersonalAIStudyAssistant/docs/TEST_REPORT.md), [USER_GUIDE.md](file:///c:/PersonalAIStudyAssistant/docs/USER_GUIDE.md) và [README.md](file:///c:/PersonalAIStudyAssistant/README.md) hướng dẫn chi tiết chạy độc lập Backend, chạy trên Android Emulator (`10.0.2.2:8000`) và thiết bị Android thật qua mạng Wi-Fi LAN.
- **Kết luận**: Dự án **Personal AI Study Assistant – Mobile RAG** đã hoàn thành trọn vẹn cả 10 giai đoạn (Phase 0 → Phase 9), sẵn sàng vận hành và bảo vệ đồ án.
