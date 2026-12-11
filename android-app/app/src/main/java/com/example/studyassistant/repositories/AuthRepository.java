package com.example.studyassistant.repositories;

import android.content.Context;

import com.example.studyassistant.network.ApiCallback;
import com.example.studyassistant.network.ApiClient;
import com.example.studyassistant.network.ApiErrorParser;
import com.example.studyassistant.network.dto.AuthDtos;
import com.example.studyassistant.utils.AppExecutors;
import com.example.studyassistant.utils.SessionManager;

import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Repository quản lý Xác thực và Tài khoản người dùng kết nối Backend FastAPI (Module 1).
 * Mọi thao tác mạng chạy trên Background Thread của AppExecutors.
 */
public class AuthRepository {

    private final ApiClient apiClient;
    private final SessionManager sessionManager;
    private final AppExecutors executors;

    public AuthRepository(Context context) {
        Context appCtx = context.getApplicationContext();
        this.apiClient = ApiClient.getInstance(appCtx);
        this.sessionManager = new SessionManager(appCtx);
        this.executors = AppExecutors.getInstance();
    }

    public void login(String email, String password, boolean rememberSession,
                      ApiCallback<AuthDtos.UserDto> callback) {
        executors.executeNetwork(() -> {
            AuthDtos.LoginRequest payload = new AuthDtos.LoginRequest(email, password);
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/auth/login"))
                    .post(apiClient.toJsonBody(payload))
                    .header("Accept", "application/json")
                    .build();

            executeTokenRequest(req, rememberSession, callback);
        });
    }

    public void register(String fullName, String email, String password,
                         ApiCallback<AuthDtos.UserDto> callback) {
        executors.executeNetwork(() -> {
            AuthDtos.RegisterRequest payload =
                    new AuthDtos.RegisterRequest(fullName, email, password);
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/auth/register"))
                    .post(apiClient.toJsonBody(payload))
                    .header("Accept", "application/json")
                    .build();

            executeTokenRequest(req, true, callback);
        });
    }

    public void updateProfile(String newFullName, ApiCallback<AuthDtos.UserDto> callback) {
        executors.executeNetwork(() -> {
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/auth/me"))
                    .put(apiClient.toJsonBody(new AuthDtos.UpdateProfileRequest(newFullName)))
                    .build();

            try (Response resp = apiClient.getHttpClient().newCall(req).execute()) {
                ResponseBody body = resp.body();
                String raw = body != null ? body.string() : "";
                if (resp.isSuccessful()) {
                    AuthDtos.UserDto dto = apiClient.getGson().fromJson(raw, AuthDtos.UserDto.class);
                    if (dto != null) {
                        sessionManager.saveRemoteSession(
                                String.valueOf(dto.id),
                                dto.fullName,
                                dto.email,
                                sessionManager.getAccessToken(),
                                sessionManager.getRefreshToken(),
                                sessionManager.shouldAutoLoginOnLaunch()
                        );
                    }
                    executors.postMain(() -> callback.onSuccess(dto));
                } else {
                    int code = resp.code();
                    String msg = ApiErrorParser.parseHttpError(code, raw);
                    executors.postMain(() -> callback.onError(code, msg));
                }
            } catch (Exception e) {
                String msg = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                executors.postMain(() -> callback.onError(-1, msg));
            }
        });
    }

    public void changePassword(String currentPassword, String newPassword,
                               ApiCallback<Boolean> callback) {
        executors.executeNetwork(() -> {
            AuthDtos.ChangePasswordRequest payload =
                    new AuthDtos.ChangePasswordRequest(currentPassword, newPassword);
            Request req = new Request.Builder()
                    .url(apiClient.buildUrl("/api/auth/change-password"))
                    .post(apiClient.toJsonBody(payload))
                    .build();

            try (Response resp = apiClient.getHttpClient().newCall(req).execute()) {
                ResponseBody body = resp.body();
                String raw = body != null ? body.string() : "";
                if (resp.isSuccessful()) {
                    executors.postMain(() -> callback.onSuccess(true));
                } else {
                    int code = resp.code();
                    String msg = ApiErrorParser.parseHttpError(code, raw);
                    executors.postMain(() -> callback.onError(code, msg));
                }
            } catch (Exception e) {
                String msg = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
                executors.postMain(() -> callback.onError(-1, msg));
            }
        });
    }

    public void logout(Runnable onCompleted) {
        executors.executeNetwork(() -> {
            if (sessionManager.isRemoteSession()) {
                try {
                    AuthDtos.LogoutRequest payload =
                            new AuthDtos.LogoutRequest(sessionManager.getRefreshToken());
                    Request req = new Request.Builder()
                            .url(apiClient.buildUrl("/api/auth/logout"))
                            .post(apiClient.toJsonBody(payload))
                            .build();
                    try (Response ignored = apiClient.getHttpClient().newCall(req).execute()) {
                        // Đã gửi yêu cầu thu hồi refresh token lên máy chủ
                    }
                } catch (Exception ignored) {
                }
            }
            sessionManager.clearSession();
            executors.postMain(onCompleted);
        });
    }

    private void executeTokenRequest(Request req, boolean rememberSession,
                                     ApiCallback<AuthDtos.UserDto> callback) {
        try (Response resp = apiClient.getHttpClient().newCall(req).execute()) {
            ResponseBody body = resp.body();
            String raw = body != null ? body.string() : "";
            if (resp.isSuccessful()) {
                AuthDtos.AuthTokenResponse authResp =
                        apiClient.getGson().fromJson(raw, AuthDtos.AuthTokenResponse.class);
                if (authResp == null
                        || authResp.accessToken == null
                        || authResp.accessToken.isEmpty()
                        || authResp.user == null) {
                    executors.postMain(() -> callback.onError(
                            resp.code(), "Dữ liệu xác thực trả về từ Backend không hợp lệ."));
                    return;
                }
                sessionManager.saveRemoteSession(
                        String.valueOf(authResp.user.id),
                        authResp.user.fullName,
                        authResp.user.email,
                        authResp.accessToken,
                        authResp.refreshToken,
                        rememberSession
                );
                executors.postMain(() -> callback.onSuccess(authResp.user));
            } else {
                int code = resp.code();
                String err = ApiErrorParser.parseHttpError(code, raw);
                executors.postMain(() -> callback.onError(code, err));
            }
        } catch (Exception e) {
            String err = ApiErrorParser.parseNetworkException(e, apiClient.getBaseUrl());
            executors.postMain(() -> callback.onError(-1, err));
        }
    }
}
