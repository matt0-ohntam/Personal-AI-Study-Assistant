package com.example.studyassistant.activities;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Patterns;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studyassistant.R;
import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.network.dto.AuthDtos;
import com.example.studyassistant.repositories.AuthRepository;
import com.example.studyassistant.utils.SessionManager;

/**
 * Màn hình Đăng nhập (LoginActivity) kết nối API /api/auth/login thông qua AuthRepository.
 */
public class LoginActivity extends AppCompatActivity {

    public static final String EXTRA_PREFILL_EMAIL = "extra_prefill_email";

    private EditText edtLoginEmail;
    private EditText edtLoginPassword;
    private CheckBox chkRememberSession;
    private TextView tvLoginMessage;
    private ProgressBar progressLogin;
    private Button btnLogin;
    private Button btnOfflineMode;
    private TextView tvGoToRegister;
    private TextView tvCurrentBackendUrl;
    private TextView tvConfigBackendUrl;

    private SessionManager sessionManager;
    private AuthRepository authRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        sessionManager = new SessionManager(this);
        authRepository = new AuthRepository(this);
        bindViews();
        applyPrefillFromIntent();
        refreshBackendUrlDisplay();
        setupListeners();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshBackendUrlDisplay();
    }

    private void bindViews() {
        edtLoginEmail = findViewById(R.id.edtLoginEmail);
        edtLoginPassword = findViewById(R.id.edtLoginPassword);
        chkRememberSession = findViewById(R.id.chkRememberSession);
        tvLoginMessage = findViewById(R.id.tvLoginMessage);
        progressLogin = findViewById(R.id.progressLogin);
        btnLogin = findViewById(R.id.btnLogin);
        btnOfflineMode = findViewById(R.id.btnOfflineMode);
        tvGoToRegister = findViewById(R.id.tvGoToRegister);
        tvCurrentBackendUrl = findViewById(R.id.tvCurrentBackendUrl);
        tvConfigBackendUrl = findViewById(R.id.tvConfigBackendUrl);
    }

    private void applyPrefillFromIntent() {
        Intent incoming = getIntent();
        if (incoming != null) {
            String prefillEmail = incoming.getStringExtra(EXTRA_PREFILL_EMAIL);
            if (!TextUtils.isEmpty(prefillEmail)) {
                edtLoginEmail.setText(prefillEmail);
            }
        }
    }

    private void refreshBackendUrlDisplay() {
        tvCurrentBackendUrl.setText("Backend: " + sessionManager.getBackendUrl());
    }

    private void setupListeners() {
        btnLogin.setOnClickListener(v -> handleRemoteLogin());

        btnOfflineMode.setOnClickListener(v -> {
            String typedEmail = edtLoginEmail.getText().toString().trim();
            if (!TextUtils.isEmpty(typedEmail) && !Patterns.EMAIL_ADDRESS.matcher(typedEmail).matches()) {
                showErrorMessage("Email nhập vào chưa đúng định dạng.");
                return;
            }
            enterLocalOfflineMode(typedEmail);
        });

        tvGoToRegister.setOnClickListener(v -> {
            Intent intent = new Intent(LoginActivity.this, RegisterActivity.class);
            String currentEmail = edtLoginEmail.getText().toString().trim();
            if (!TextUtils.isEmpty(currentEmail)) {
                intent.putExtra(EXTRA_PREFILL_EMAIL, currentEmail);
            }
            startActivity(intent);
        });

        tvConfigBackendUrl.setOnClickListener(v -> showBackendUrlConfigDialog());
    }

    private void handleRemoteLogin() {
        tvLoginMessage.setVisibility(View.GONE);

        String email = edtLoginEmail.getText().toString().trim();
        String password = edtLoginPassword.getText().toString();

        if (TextUtils.isEmpty(email)) {
            edtLoginEmail.setError("Vui lòng nhập email");
            edtLoginEmail.requestFocus();
            return;
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            edtLoginEmail.setError("Định dạng email không hợp lệ");
            edtLoginEmail.requestFocus();
            return;
        }
        if (TextUtils.isEmpty(password) || password.length() < 6) {
            edtLoginPassword.setError("Mật khẩu phải từ 6 ký tự trở lên");
            edtLoginPassword.requestFocus();
            return;
        }

        setLoadingState(true);
        boolean remember = chkRememberSession.isChecked();

        authRepository.login(email, password, remember, new ApiCallback<AuthDtos.UserDto>() {
            @Override
            public void onSuccess(AuthDtos.UserDto user) {
                if (isFinishing() || isDestroyed()) return;
                setLoadingState(false);
                Toast.makeText(LoginActivity.this,
                        "Đăng nhập thành công: " + user.fullName, Toast.LENGTH_SHORT).show();
                openMainDashboard();
            }

            @Override
            public void onError(int statusCode, String message) {
                if (isFinishing() || isDestroyed()) return;
                setLoadingState(false);
                showErrorMessage(message);
                if (statusCode == -1) {
                    promptOfflineFallbackDialog(email);
                }
            }
        });
    }

    private void promptOfflineFallbackDialog(String email) {
        new AlertDialog.Builder(this)
                .setTitle("Không kết nối được Backend")
                .setMessage("Máy chủ tại " + sessionManager.getBackendUrl()
                        + " hiện không phản hồi.\n\n"
                        + "Bạn có muốn mở Chế độ Ngoại tuyến (Cục bộ) hoặc kiểm tra lại địa chỉ IP Backend không?")
                .setPositiveButton("Vào chế độ Cục bộ", (dialog, which) -> enterLocalOfflineMode(email))
                .setNeutralButton("Cấu hình URL", (dialog, which) -> showBackendUrlConfigDialog())
                .setNegativeButton("Đóng", null)
                .show();
    }

    private void enterLocalOfflineMode(String email) {
        sessionManager.saveLocalOfflineSession("", email, chkRememberSession.isChecked());
        Toast.makeText(this, "Đã mở phiên làm việc cục bộ (Offline)", Toast.LENGTH_SHORT).show();
        openMainDashboard();
    }

    private void showBackendUrlConfigDialog() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setText(sessionManager.getBackendUrl());
        input.setSelection(input.getText().length());
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(this)
                .setTitle("Cấu hình Backend API URL")
                .setMessage("• Emulator: http://10.0.2.2:8000\n• Thiết bị thật (LAN): http://<IP-máy-tính>:8000")
                .setView(input)
                .setPositiveButton("Lưu", (dialog, which) -> {
                    String candidate = input.getText().toString().trim();
                    if (sessionManager.setBackendUrl(candidate)) {
                        refreshBackendUrlDisplay();
                        Toast.makeText(this, "Đã lưu Backend URL", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this,
                                "URL không hợp lệ (cần bắt đầu bằng http:// hoặc https://)",
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNeutralButton("Mặc định Emulator", (dialog, which) -> {
                    sessionManager.setBackendUrl(SessionManager.DEFAULT_EMULATOR_BACKEND_URL);
                    refreshBackendUrlDisplay();
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    private void openMainDashboard() {
        Intent intent = new Intent(LoginActivity.this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void setLoadingState(boolean isLoading) {
        progressLogin.setVisibility(isLoading ? View.VISIBLE : View.GONE);
        btnLogin.setEnabled(!isLoading);
        btnOfflineMode.setEnabled(!isLoading);
        edtLoginEmail.setEnabled(!isLoading);
        edtLoginPassword.setEnabled(!isLoading);
    }

    private void showErrorMessage(String message) {
        tvLoginMessage.setText(message);
        tvLoginMessage.setVisibility(View.VISIBLE);
    }
}
