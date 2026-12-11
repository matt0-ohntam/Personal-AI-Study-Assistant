package com.example.studyassistant.network.dto;

import com.google.gson.annotations.SerializedName;

/**
 * Các lớp DTO JSON phục vụ xác thực và quản lý tài khoản (Module 1).
 */
public final class AuthDtos {

    private AuthDtos() {
    }

    public static class RegisterRequest {
        @SerializedName("full_name")
        public final String fullName;
        @SerializedName("email")
        public final String email;
        @SerializedName("password")
        public final String password;

        public RegisterRequest(String fullName, String email, String password) {
            this.fullName = fullName;
            this.email = email;
            this.password = password;
        }
    }

    public static class LoginRequest {
        @SerializedName("email")
        public final String email;
        @SerializedName("password")
        public final String password;

        public LoginRequest(String email, String password) {
            this.email = email;
            this.password = password;
        }
    }

    public static class RefreshRequest {
        @SerializedName("refresh_token")
        public final String refreshToken;

        public RefreshRequest(String refreshToken) {
            this.refreshToken = refreshToken;
        }
    }

    public static class LogoutRequest {
        @SerializedName("refresh_token")
        public final String refreshToken;

        public LogoutRequest(String refreshToken) {
            this.refreshToken = refreshToken;
        }
    }

    public static class UpdateProfileRequest {
        @SerializedName("full_name")
        public final String fullName;

        public UpdateProfileRequest(String fullName) {
            this.fullName = fullName;
        }
    }

    public static class ChangePasswordRequest {
        @SerializedName("current_password")
        public final String currentPassword;
        @SerializedName("new_password")
        public final String newPassword;

        public ChangePasswordRequest(String currentPassword, String newPassword) {
            this.currentPassword = currentPassword;
            this.newPassword = newPassword;
        }
    }

    public static class UserDto {
        @SerializedName("id")
        public long id;
        @SerializedName("full_name")
        public String fullName;
        @SerializedName("email")
        public String email;
        @SerializedName("created_at")
        public String createdAt;
    }

    public static class AuthTokenResponse {
        @SerializedName("access_token")
        public String accessToken;
        @SerializedName("refresh_token")
        public String refreshToken;
        @SerializedName("token_type")
        public String tokenType;
        @SerializedName("user")
        public UserDto user;
    }
}
