package com.example.studyassistant.network;

import android.content.Context;

import com.example.studyassistant.network.dto.AuthDtos;
import com.example.studyassistant.utils.SessionManager;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.Authenticator;
import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okhttp3.Route;

/**
 * Lớp API Client trung tâm bằng Java (OkHttp3 + Gson).
 * - Đọc động địa chỉ Backend từ SessionManager (phân biệt 10.0.2.2 trên Emulator và LAN IP trên máy thật).
 * - Tự động đính kèm JWT Access Token.
 * - Tự động gọi /api/auth/refresh khi Access Token hết hạn (HTTP 401); nếu Refresh thất bại sẽ thu hồi phiên.
 */
public final class ApiClient {

    public static final MediaType JSON_MEDIA_TYPE =
            MediaType.get("application/json; charset=utf-8");

    private static volatile ApiClient instance;

    private final SessionManager sessionManager;
    private final Gson gson;
    private final OkHttpClient httpClient;
    private final OkHttpClient refreshOnlyClient;
    private final Object refreshLock = new Object();

    private ApiClient(Context context) {
        this.sessionManager = new SessionManager(context.getApplicationContext());
        this.gson = new GsonBuilder().create();

        this.refreshOnlyClient = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .build();

        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(90, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .addInterceptor(new BearerAuthInterceptor())
                .authenticator(new TokenRefreshAuthenticator())
                .build();
    }

    public static synchronized ApiClient getInstance(Context context) {
        if (instance == null) {
            instance = new ApiClient(context);
        }
        return instance;
    }

    public OkHttpClient getHttpClient() {
        return httpClient;
    }

    public Gson getGson() {
        return gson;
    }

    public String getBaseUrl() {
        return sessionManager.getBackendUrl();
    }

    public String buildUrl(String path) {
        String base = getBaseUrl();
        if (path == null || path.isEmpty()) {
            return base;
        }
        return path.startsWith("/") ? (base + path) : (base + "/" + path);
    }

    public RequestBody toJsonBody(Object payload) {
        return RequestBody.create(gson.toJson(payload), JSON_MEDIA_TYPE);
    }

    private class BearerAuthInterceptor implements Interceptor {
        @Override
        public Response intercept(Chain chain) throws IOException {
            Request original = chain.request();
            String urlStr = original.url().toString();

            // Không đính kèm token cũ vào các endpoint đăng nhập/đăng ký/refresh
            if (urlStr.endsWith("/api/auth/login")
                    || urlStr.endsWith("/api/auth/register")
                    || urlStr.endsWith("/api/auth/refresh")) {
                return chain.proceed(original);
            }

            if (original.header("Authorization") == null && sessionManager.isRemoteSession()) {
                String token = sessionManager.getAccessToken();
                if (token != null && !token.isEmpty()) {
                    Request authenticated = original.newBuilder()
                            .header("Authorization", "Bearer " + token)
                            .header("Accept", "application/json")
                            .build();
                    return chain.proceed(authenticated);
                }
            }
            return chain.proceed(original);
        }
    }

    private class TokenRefreshAuthenticator implements Authenticator {
        @Override
        public Request authenticate(Route route, Response response) throws IOException {
            // Tránh vòng lặp vô hạn nếu đã thử refresh quá 1 lần
            if (responseCount(response) >= 2) {
                return null;
            }
            String reqPath = response.request().url().encodedPath();
            if (reqPath.endsWith("/api/auth/login")
                    || reqPath.endsWith("/api/auth/register")
                    || reqPath.endsWith("/api/auth/refresh")) {
                return null;
            }

            synchronized (refreshLock) {
                String currentRefresh = sessionManager.getRefreshToken();
                if (currentRefresh == null || currentRefresh.isEmpty()) {
                    sessionManager.clearSession();
                    return null;
                }

                // Kiểm tra xem luồng khác vừa mới refresh thành công chưa
                String latestAccess = sessionManager.getAccessToken();
                String usedHeader = response.request().header("Authorization");
                if (usedHeader != null
                        && latestAccess != null
                        && !latestAccess.isEmpty()
                        && !usedHeader.equals("Bearer " + latestAccess)) {
                    return response.request().newBuilder()
                            .header("Authorization", "Bearer " + latestAccess)
                            .build();
                }

                AuthDtos.RefreshRequest refreshPayload =
                        new AuthDtos.RefreshRequest(currentRefresh);
                Request refreshReq = new Request.Builder()
                        .url(buildUrl("/api/auth/refresh"))
                        .post(toJsonBody(refreshPayload))
                        .header("Accept", "application/json")
                        .build();

                try (Response refreshResp = refreshOnlyClient.newCall(refreshReq).execute()) {
                    if (refreshResp.isSuccessful()) {
                        ResponseBody rb = refreshResp.body();
                        String raw = rb != null ? rb.string() : "";
                        AuthDtos.AuthTokenResponse refreshed =
                                gson.fromJson(raw, AuthDtos.AuthTokenResponse.class);
                        if (refreshed != null
                                && refreshed.accessToken != null
                                && !refreshed.accessToken.isEmpty()) {
                            String uid = refreshed.user != null
                                    ? String.valueOf(refreshed.user.id)
                                    : sessionManager.getUserId();
                            String name = refreshed.user != null
                                    ? refreshed.user.fullName
                                    : sessionManager.getUserFullName();
                            String email = refreshed.user != null
                                    ? refreshed.user.email
                                    : sessionManager.getUserEmail();
                            sessionManager.saveRemoteSession(
                                    uid,
                                    name,
                                    email,
                                    refreshed.accessToken,
                                    refreshed.refreshToken,
                                    true
                            );
                            return response.request().newBuilder()
                                    .header("Authorization", "Bearer " + refreshed.accessToken)
                                    .build();
                        }
                    }
                } catch (Exception ignored) {
                }

                // Refresh thất bại -> Xóa phiên hết hạn để người dùng đăng nhập lại
                sessionManager.clearSession();
                return null;
            }
        }

        private int responseCount(Response response) {
            int count = 1;
            while ((response = response.priorResponse()) != null) {
                count++;
            }
            return count;
        }
    }
}
