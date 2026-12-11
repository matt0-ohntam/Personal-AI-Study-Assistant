package com.example.studyassistant.utils;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Quản lý phiên đăng nhập và cài đặt ứng dụng thông qua SharedPreferences (Tuân thủ Chương 5).
 * Tuyệt đối không lưu mật khẩu dạng plaintext và không lưu dữ liệu tài liệu lớn tại đây.
 */
public class SessionManager {

    private static final String PREF_NAME = "study_assistant_prefs";

    public static final String DEFAULT_EMULATOR_BACKEND_URL = "http://10.0.2.2:8000";
    public static final String AUTH_MODE_REMOTE = "REMOTE";
    public static final String AUTH_MODE_LOCAL = "LOCAL";

    private static final String KEY_IS_LOGGED_IN = "is_logged_in";
    private static final String KEY_REMEMBER_SESSION = "remember_session";
    private static final String KEY_AUTH_MODE = "auth_mode";
    private static final String KEY_USER_ID = "user_id";
    private static final String KEY_USER_FULL_NAME = "user_full_name";
    private static final String KEY_USER_EMAIL = "user_email";
    private static final String KEY_ACCESS_TOKEN = "access_token";
    private static final String KEY_REFRESH_TOKEN = "refresh_token";
    private static final String KEY_BACKEND_URL = "backend_url";
    private static final String KEY_NOTIFICATIONS_ENABLED = "notifications_enabled";

    private final SharedPreferences sharedPreferences;

    public SessionManager(Context context) {
        this.sharedPreferences = context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public void saveRemoteSession(String userId, String fullName, String email,
                                  String accessToken, String refreshToken, boolean rememberSession) {
        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.putBoolean(KEY_IS_LOGGED_IN, true);
        editor.putBoolean(KEY_REMEMBER_SESSION, rememberSession);
        editor.putString(KEY_AUTH_MODE, AUTH_MODE_REMOTE);
        editor.putString(KEY_USER_ID, userId);
        editor.putString(KEY_USER_FULL_NAME, fullName);
        editor.putString(KEY_USER_EMAIL, email);
        editor.putString(KEY_ACCESS_TOKEN, accessToken);
        editor.putString(KEY_REFRESH_TOKEN, refreshToken);
        editor.apply();
    }

    public void saveLocalOfflineSession(String fullName, String email, boolean rememberSession) {
        String safeEmail = isBlank(email) ? "local@studyassistant.app" : email.trim();
        String safeName = isBlank(fullName) ? extractDisplayNameFromEmail(safeEmail) : fullName.trim();
        String localUserId = "local_" + Math.abs(safeEmail.toLowerCase().hashCode());

        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.putBoolean(KEY_IS_LOGGED_IN, true);
        editor.putBoolean(KEY_REMEMBER_SESSION, rememberSession);
        editor.putString(KEY_AUTH_MODE, AUTH_MODE_LOCAL);
        editor.putString(KEY_USER_ID, localUserId);
        editor.putString(KEY_USER_FULL_NAME, safeName);
        editor.putString(KEY_USER_EMAIL, safeEmail);
        editor.remove(KEY_ACCESS_TOKEN);
        editor.remove(KEY_REFRESH_TOKEN);
        editor.apply();
    }

    public boolean isLoggedIn() {
        return sharedPreferences.getBoolean(KEY_IS_LOGGED_IN, false);
    }

    public boolean shouldAutoLoginOnLaunch() {
        return isLoggedIn() && sharedPreferences.getBoolean(KEY_REMEMBER_SESSION, true);
    }

    public boolean isRemoteSession() {
        return AUTH_MODE_REMOTE.equals(getAuthMode())
                && !isBlank(getAccessToken());
    }

    public String getAuthMode() {
        return sharedPreferences.getString(KEY_AUTH_MODE, AUTH_MODE_LOCAL);
    }

    public String getUserId() {
        return sharedPreferences.getString(KEY_USER_ID, "local_default");
    }

    public String getUserFullName() {
        return sharedPreferences.getString(KEY_USER_FULL_NAME, "Học viên");
    }

    public String getUserEmail() {
        return sharedPreferences.getString(KEY_USER_EMAIL, "local@studyassistant.app");
    }

    public String getAccessToken() {
        return sharedPreferences.getString(KEY_ACCESS_TOKEN, "");
    }

    public String getRefreshToken() {
        return sharedPreferences.getString(KEY_REFRESH_TOKEN, "");
    }

    public String getBackendUrl() {
        String saved = sharedPreferences.getString(KEY_BACKEND_URL, DEFAULT_EMULATOR_BACKEND_URL);
        return normalizeUrl(saved);
    }

    public boolean setBackendUrl(String rawUrl) {
        String normalized = normalizeUrl(rawUrl);
        if (!isValidHttpUrl(normalized)) {
            return false;
        }
        sharedPreferences.edit().putString(KEY_BACKEND_URL, normalized).apply();
        return true;
    }

    public void setNotificationsEnabled(boolean enabled) {
        sharedPreferences.edit().putBoolean(KEY_NOTIFICATIONS_ENABLED, enabled).apply();
    }

    public boolean isNotificationsEnabled() {
        return sharedPreferences.getBoolean(KEY_NOTIFICATIONS_ENABLED, true);
    }

    /**
     * Xóa thông tin phiên đăng nhập nhưng giữ lại cấu hình Backend URL và tùy chọn thông báo.
     */
    public void clearSession() {
        String currentBackendUrl = getBackendUrl();
        boolean notifyEnabled = isNotificationsEnabled();

        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.clear();
        editor.putString(KEY_BACKEND_URL, currentBackendUrl);
        editor.putBoolean(KEY_NOTIFICATIONS_ENABLED, notifyEnabled);
        editor.apply();
    }

    public static boolean isValidHttpUrl(String url) {
        if (isBlank(url)) {
            return false;
        }
        String lower = url.trim().toLowerCase();
        return (lower.startsWith("http://") || lower.startsWith("https://"))
                && lower.length() > 10
                && !lower.contains(" ");
    }

    public static String normalizeUrl(String rawUrl) {
        if (isBlank(rawUrl)) {
            return DEFAULT_EMULATOR_BACKEND_URL;
        }
        String trimmed = rawUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String extractDisplayNameFromEmail(String email) {
        int atIndex = email.indexOf('@');
        if (atIndex > 0) {
            String prefix = email.substring(0, atIndex).trim();
            if (!prefix.isEmpty()) {
                return Character.toUpperCase(prefix.charAt(0)) + prefix.substring(1);
            }
        }
        return "Học viên";
    }
}
