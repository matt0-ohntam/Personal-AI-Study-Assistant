package com.example.studyassistant.activities;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Patterns;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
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
 * Màn hình Đăng ký tài khoản (RegisterActivity) kết nối API /api/auth/register qua AuthRepository.
 */
public class RegisterActivity extends AppCompatActivity {

    private ImageButton btnBackFromRegister;
    private EditText edtRegisterFullName;
    private EditText edtRegisterEmail;
    private EditText edtRegisterPassword;
    private EditText edtRegisterConfirmPassword;
    private TextView tvRegisterMessage;
    private ProgressBar progressRegister;
    private Button btnRegisterSubmit;
    private TextView tvBackToLogin;

    private SessionManager sessionManager;
    private AuthRepository authRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);

        sessionManager = new SessionManager(this);
        authRepository = new AuthRepository(this);
        bindViews();

        Intent incoming = getIntent();
        if (incoming != null) {
            String prefillEmail = incoming.getStringExtra(LoginActivity.EXTRA_PREFILL_EMAIL);
            if (!TextUtils.isEmpty(prefillEmail)) {
                edtRegisterEmail.setText(prefillEmail);
            }
        }

        setupListeners();
    }

    private void bindViews() {
        btnBackFromRegister = findViewById(R.id.btnBackFromRegister);
        edtRegisterFullName = findViewById(R.id.edtRegisterFullName);
        edtRegisterEmail = findViewById(R.id.edtRegisterEmail);
        edtRegisterPassword = findViewById(R.id.edtRegisterPassword);
        edtRegisterConfirmPassword = findViewById(R.id.edtRegisterConfirmPassword);
        tvRegisterMessage = findViewById(R.id.tvRegisterMessage);
        progressRegister = findViewById(R.id.progressRegister);
        btnRegisterSubmit = findViewById(R.id.btnRegisterSubmit);
        tvBackToLogin = findViewById(R.id.tvBackToLogin);
    }

    private void setupListeners() {
        btnBackFromRegister.setOnClickListener(v -> finish());
        tvBackToLogin.setOnClickListener(v -> finish());
        btnRegisterSubmit.setOnClickListener(v -> handleRegister());
    }

    private void handleRegister() {
        tvRegisterMessage.setVisibility(View.GONE);

        String fullName = edtRegisterFullName.getText().toString().trim();
        String email = edtRegisterEmail.getText().toString().trim();
        String password = edtRegisterPassword.getText().toString();
        String confirmPassword = edtRegisterConfirmPassword.getText().toString();

        if (TextUtils.isEmpty(fullName) || fullName.length() < 2) {
            edtRegisterFullName.setError("Vui lòng nhập họ và tên hợp lệ");
            edtRegisterFullName.requestFocus();
            return;
        }
        if (TextUtils.isEmpty(email) || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            edtRegisterEmail.setError("Vui lòng nhập địa chỉ email hợp lệ");
            edtRegisterEmail.requestFocus();
            return;
        }
        if (TextUtils.isEmpty(password) || password.length() < 6) {
            edtRegisterPassword.setError("Mật khẩu cần tối thiểu 6 ký tự");
            edtRegisterPassword.requestFocus();
            return;
        }
        if (!password.equals(confirmPassword)) {
            edtRegisterConfirmPassword.setError("Mật khẩu xác nhận không khớp");
            edtRegisterConfirmPassword.requestFocus();
            return;
        }

        setLoadingState(true);
        authRepository.register(fullName, email, password, new ApiCallback<AuthDtos.UserDto>() {
            @Override
            public void onSuccess(AuthDtos.UserDto user) {
                if (isFinishing() || isDestroyed()) return;
                setLoadingState(false);
                Toast.makeText(RegisterActivity.this,
                        "Đăng ký tài khoản thành công!", Toast.LENGTH_SHORT).show();
                openMainDashboard();
            }

            @Override
            public void onError(int statusCode, String message) {
                if (isFinishing() || isDestroyed()) return;
                setLoadingState(false);
                showError(message);
                if (statusCode == -1) {
                    showOfflineProfileOption(fullName, email);
                }
            }
        });
    }

    private void showOfflineProfileOption(String fullName, String email) {
        new AlertDialog.Builder(this)
                .setTitle("Máy chủ chưa phản hồi")
                .setMessage("Không kết nối được tới Backend ("
                        + sessionManager.getBackendUrl() + ").\n\n"
                        + "Bạn có muốn khởi tạo hồ sơ cục bộ (" + fullName + ") để dùng ngoại tuyến không?")
                .setPositiveButton("Dùng chế độ Cục bộ", (dialog, which) -> {
                    sessionManager.saveLocalOfflineSession(fullName, email, true);
                    Toast.makeText(this,
                            "Đã tạo hồ sơ cục bộ cho " + fullName, Toast.LENGTH_SHORT).show();
                    openMainDashboard();
                })
                .setNegativeButton("Quay lại", null)
                .show();
    }

    private void openMainDashboard() {
        Intent intent = new Intent(RegisterActivity.this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void setLoadingState(boolean isLoading) {
        progressRegister.setVisibility(isLoading ? View.VISIBLE : View.GONE);
        btnRegisterSubmit.setEnabled(!isLoading);
        edtRegisterFullName.setEnabled(!isLoading);
        edtRegisterEmail.setEnabled(!isLoading);
        edtRegisterPassword.setEnabled(!isLoading);
        edtRegisterConfirmPassword.setEnabled(!isLoading);
    }

    private void showError(String msg) {
        tvRegisterMessage.setText(msg);
        tvRegisterMessage.setVisibility(View.VISIBLE);
    }
}
