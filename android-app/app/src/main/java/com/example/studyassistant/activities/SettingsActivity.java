package com.example.studyassistant.activities;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studyassistant.R;
import com.example.studyassistant.repositories.AuthRepository;
import com.example.studyassistant.repositories.ConversationRepository;
import com.example.studyassistant.repositories.DocumentRepository;
import com.example.studyassistant.repositories.SubjectRepository;
import com.example.studyassistant.utils.SessionManager;

import java.io.File;
import java.util.Locale;

/**
 * Màn hình Cài đặt hệ thống (SettingsActivity).
 * Quản lý Backend URL, thông báo học tập, dọn cache Internal Storage (Chương 5) và Đăng xuất.
 */
public class SettingsActivity extends AppCompatActivity {

    private ImageButton btnBackFromSettings;
    private EditText edtSettingsBackendUrl;
    private Switch swtStudyNotification;
    private Button btnSaveSettings;
    private Button btnResetEmulatorUrl;
    private TextView tvLocalCacheSummary;
    private Button btnClearChatHistory;
    private Button btnClearCacheOnly;
    private Button btnLogoutFromSettings;

    private SessionManager sessionManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        sessionManager = new SessionManager(this);
        bindViews();
        populateCurrentSettings();
        refreshCacheSummary();
        setupListeners();
    }

    private void bindViews() {
        btnBackFromSettings = findViewById(R.id.btnBackFromSettings);
        edtSettingsBackendUrl = findViewById(R.id.edtSettingsBackendUrl);
        swtStudyNotification = findViewById(R.id.swtStudyNotification);
        btnSaveSettings = findViewById(R.id.btnSaveSettings);
        btnResetEmulatorUrl = findViewById(R.id.btnResetEmulatorUrl);
        tvLocalCacheSummary = findViewById(R.id.tvLocalCacheSummary);
        btnClearChatHistory = findViewById(R.id.btnClearChatHistory);
        btnClearCacheOnly = findViewById(R.id.btnClearCacheOnly);
        btnLogoutFromSettings = findViewById(R.id.btnLogoutFromSettings);
    }

    private void populateCurrentSettings() {
        edtSettingsBackendUrl.setText(sessionManager.getBackendUrl());
        swtStudyNotification.setChecked(sessionManager.isNotificationsEnabled());
    }

    private void setupListeners() {
        btnBackFromSettings.setOnClickListener(v -> finish());

        swtStudyNotification.setOnCheckedChangeListener((buttonView, isChecked) ->
                sessionManager.setNotificationsEnabled(isChecked));

        btnSaveSettings.setOnClickListener(v -> {
            String rawUrl = edtSettingsBackendUrl.getText().toString().trim();
            if (!sessionManager.setBackendUrl(rawUrl)) {
                edtSettingsBackendUrl.setError("URL cần bắt đầu bằng http:// hoặc https://");
                edtSettingsBackendUrl.requestFocus();
                return;
            }
            sessionManager.setNotificationsEnabled(swtStudyNotification.isChecked());
            edtSettingsBackendUrl.setText(sessionManager.getBackendUrl());
            Toast.makeText(this, "Đã lưu cấu hình thành công", Toast.LENGTH_SHORT).show();
        });

        btnResetEmulatorUrl.setOnClickListener(v -> {
            sessionManager.setBackendUrl(SessionManager.DEFAULT_EMULATOR_BACKEND_URL);
            edtSettingsBackendUrl.setText(sessionManager.getBackendUrl());
            Toast.makeText(this,
                    "Đã đặt lại: " + SessionManager.DEFAULT_EMULATOR_BACKEND_URL,
                    Toast.LENGTH_SHORT).show();
        });

        btnClearChatHistory.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Xóa lịch sử Chat")
                .setMessage("Bạn có chắc chắn muốn xóa toàn bộ lịch sử hội thoại AI trên thiết bị?")
                .setPositiveButton("Xóa", (dialog, which) -> {
                    ConversationRepository convRepo = new ConversationRepository(this);
                    int removed = convRepo.clearAllChatHistoryForUser(sessionManager.getUserId());
                    refreshCacheSummary();
                    Toast.makeText(this,
                            "Đã xóa " + removed + " cuộc hội thoại",
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Hủy", null)
                .show());

        btnClearCacheOnly.setOnClickListener(v -> clearApplicationCache());

        btnLogoutFromSettings.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Đăng xuất")
                .setMessage("Bạn muốn kết thúc phiên đăng nhập hiện tại?")
                .setPositiveButton("Đăng xuất", (dialog, which) ->
                        new AuthRepository(this).logout(() -> {
                            Intent intent = new Intent(SettingsActivity.this, LoginActivity.class);
                            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            startActivity(intent);
                            finish();
                        }))
                .setNegativeButton("Hủy", null)
                .show());
    }

    private void refreshCacheSummary() {
        long bytes = calculateDirectorySize(getCacheDir());
        double kb = bytes / 1024.0;
        String userId = sessionManager.getUserId();
        int subjectsCount = new SubjectRepository(this).countSubjectsForUser(userId);
        int docsCount = new DocumentRepository(this).countDocumentsForUser(userId);
        tvLocalCacheSummary.setText(String.format(Locale.US,
                "SQLite: %d môn học, %d tài liệu • Bộ nhớ đệm Cache: %.1f KB",
                subjectsCount, docsCount, kb));
    }

    private void clearApplicationCache() {
        File cacheDir = getCacheDir();
        deleteChildren(cacheDir);
        refreshCacheSummary();
        Toast.makeText(this, "Đã dọn sạch bộ nhớ đệm ứng dụng", Toast.LENGTH_SHORT).show();
    }

    private long calculateDirectorySize(File dir) {
        if (dir == null || !dir.exists()) {
            return 0L;
        }
        if (dir.isFile()) {
            return dir.length();
        }
        long total = 0L;
        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) {
                total += calculateDirectorySize(child);
            }
        }
        return total;
    }

    private void deleteChildren(File dir) {
        if (dir == null || !dir.isDirectory()) {
            return;
        }
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (file.isDirectory()) {
                deleteChildren(file);
            }
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }
}
