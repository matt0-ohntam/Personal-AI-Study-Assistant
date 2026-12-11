package com.example.studyassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.studyassistant.network.ApiErrorParser;

import org.junit.Test;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

/**
 * Kiểm thử JVM cho bộ phân tích lỗi HTTP/JSON từ FastAPI và lỗi kết nối mạng (Phase 4).
 */
public class ApiErrorParserUnitTest {

    @Test
    public void parseHttpError_readsStringDetailFromFastApi() {
        String raw = "{\"detail\":\"Email đã được sử dụng.\"}";
        assertEquals("Email đã được sử dụng.", ApiErrorParser.parseHttpError(409, raw));
    }

    @Test
    public void parseHttpError_serializesValidationDetailArray() {
        String raw = "{\"detail\":[{\"loc\":[\"body\",\"email\"],\"msg\":\"field required\"}]}";
        String msg = ApiErrorParser.parseHttpError(422, raw);
        assertTrue(msg.contains("field required"));
        assertTrue(msg.contains("email"));
    }

    @Test
    public void parseHttpError_fallsBackToStatusCodeMessage() {
        assertTrue(ApiErrorParser.parseHttpError(401, "").contains("401"));
        assertTrue(ApiErrorParser.parseHttpError(404, null).contains("404"));
        assertTrue(ApiErrorParser.parseHttpError(503, "<html>bad gateway</html>").contains("503"));
        assertTrue(ApiErrorParser.parseHttpError(500, "{\"other\":1}").contains("500"));
    }

    @Test
    public void parseNetworkException_mentionsBackendUrlWhenUnreachable() {
        String url = "http://10.0.2.2:8000";
        assertTrue(ApiErrorParser.parseNetworkException(new ConnectException("refused"), url).contains(url));
        assertTrue(ApiErrorParser.parseNetworkException(new UnknownHostException("x"), url).contains(url));
    }

    @Test
    public void parseNetworkException_distinguishesTimeoutAndCancel() {
        String url = "http://10.0.2.2:8000";
        assertTrue(ApiErrorParser.parseNetworkException(new SocketTimeoutException("t"), url)
                .contains("Timeout"));
        assertTrue(ApiErrorParser.parseNetworkException(new java.io.IOException("Canceled"), url)
                .contains("hủy"));
    }
}
