package com.example.studyassistant.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

/**
 * Phân tích lỗi HTTP/JSON từ FastAPI và lỗi kết nối mạng sang thông báo tiếng Việt rõ ràng.
 */
public final class ApiErrorParser {

    private ApiErrorParser() {
    }

    public static String parseHttpError(int code, String rawBody) {
        if (rawBody != null && !rawBody.trim().isEmpty()) {
            try {
                JsonElement elem = JsonParser.parseString(rawBody);
                if (elem.isJsonObject()) {
                    JsonObject obj = elem.getAsJsonObject();
                    if (obj.has("detail")) {
                        JsonElement detail = obj.get("detail");
                        if (detail.isJsonPrimitive()) {
                            return detail.getAsString();
                        }
                        return detail.toString();
                    }
                }
            } catch (Exception ignored) {
            }
        }
        if (code == 401) {
            return "Phiên đăng nhập hết hạn hoặc thông tin xác thực không hợp lệ (HTTP 401).";
        }
        if (code == 403) {
            return "Bạn không có quyền truy cập tài nguyên này (HTTP 403).";
        }
        if (code == 404) {
            return "Không tìm thấy dữ liệu yêu cầu trên máy chủ (HTTP 404).";
        }
        if (code == 409) {
            return "Dữ liệu bị trùng lặp trên máy chủ (HTTP 409).";
        }
        if (code == 413) {
            return "Tệp tải lên vượt quá dung lượng cho phép của máy chủ (HTTP 413).";
        }
        if (code == 503) {
            return "Dịch vụ AI trên Backend hiện chưa sẵn sàng (HTTP 503).";
        }
        return "Lỗi phản hồi từ máy chủ (HTTP " + code + ").";
    }

    public static String parseNetworkException(Throwable t, String baseUrl) {
        if (t instanceof ConnectException || t instanceof UnknownHostException) {
            return "Không thể kết nối tới Backend (" + baseUrl
                    + "). Hãy kiểm tra máy chủ FastAPI đã chạy hoặc cấu hình lại địa chỉ IP.";
        }
        if (t instanceof SocketTimeoutException) {
            return "Quá thời gian chờ phản hồi từ máy chủ (Timeout). Vui lòng thử lại.";
        }
        if (t instanceof InterruptedIOException || "Canceled".equalsIgnoreCase(t.getMessage())) {
            return "Yêu cầu kết nối đã bị hủy.";
        }
        return "Lỗi kết nối mạng: " + (t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName());
    }
}
