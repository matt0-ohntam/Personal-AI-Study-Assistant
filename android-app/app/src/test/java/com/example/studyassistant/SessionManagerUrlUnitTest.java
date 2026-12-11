package com.example.studyassistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.studyassistant.utils.SessionManager;

import org.junit.Test;

/**
 * Kiểm thử đơn vị cho logic chuẩn hóa và kiểm tra hợp lệ URL Backend trong SessionManager.
 */
public class SessionManagerUrlUnitTest {

    @Test
    public void normalizeUrl_removesTrailingSlashes() {
        assertEquals("http://10.0.2.2:8000",
                SessionManager.normalizeUrl("http://10.0.2.2:8000///"));
    }

    @Test
    public void isValidHttpUrl_acceptsEmulatorAndLanUrls() {
        assertTrue(SessionManager.isValidHttpUrl("http://10.0.2.2:8000"));
        assertTrue(SessionManager.isValidHttpUrl("http://192.168.1.15:8000"));
        assertTrue(SessionManager.isValidHttpUrl("https://api.studyassistant.example.com"));
    }

    @Test
    public void isValidHttpUrl_rejectsMalformedUrls() {
        assertFalse(SessionManager.isValidHttpUrl(""));
        assertFalse(SessionManager.isValidHttpUrl("ftp://10.0.2.2:8000"));
        assertFalse(SessionManager.isValidHttpUrl("http://bad url:8000"));
    }
}
