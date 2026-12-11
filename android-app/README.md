# Personal AI Study Assistant – Android Client

Ứng dụng Android Native (100% **Java + XML Layout + SQLiteOpenHelper + SharedPreferences**) thuộc hệ thống **Personal AI Study Assistant – Mobile RAG**.

## Công nghệ & Kiến trúc
- **Ngôn ngữ**: Java (không sử dụng Kotlin, không sử dụng Jetpack Compose).
- **Giao diện**: XML Layout, `AppCompatActivity`, `Fragment`, `BottomNavigationView`, XML Drawable (`shape`, `selector`, `vector`).
- ** SDK**: `minSdk = 24`, `targetSdk = 36`, `compileSdk = 37`.
- **Cấu hình mạng mặc định cho Emulator**: `http://10.0.2.2:8000` (có thể chỉnh sửa trực tiếp trong màn hình Đăng nhập hoặc Cài đặt khi chạy trên điện thoại thật qua mạng LAN).

## Cách mở và chạy trên Android Studio
1. Mở **Android Studio** -> **Open** -> chọn thư mục `C:\PersonalAIStudyAssistant\android-app`.
2. Đợi **Gradle Sync** hoàn tất.
3. Chọn máy ảo Android (ví dụ `Medium_Phone` hoặc `Pixel_4`) và nhấn **Run 'app'**.

## Build từ dòng lệnh
```powershell
cd C:\PersonalAIStudyAssistant\android-app
.\gradlew.bat assembleDebug testDebugUnitTest
```
