package com.example.studyassistant;

import static org.junit.Assert.assertEquals;

import com.example.studyassistant.utils.DateTimeUtils;

import org.junit.Test;

import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Kiểm thử định dạng thời gian hiển thị cho dữ liệu SQLite cục bộ và Backend (UTC).
 */
public class DateTimeUtilsUnitTest {

    @Test
    public void toDisplay_handlesEmptyValues() {
        assertEquals("--", DateTimeUtils.toDisplay(null));
        assertEquals("--", DateTimeUtils.toDisplay("  "));
    }

    @Test
    public void toDisplay_localSqliteFormatKeepsLocalTime() {
        assertEquals("04/12/2026 20:29", DateTimeUtils.toDisplay("2026-12-04 20:29:03"));
    }

    @Test
    public void toDisplay_backendIsoIsConvertedFromUtc() throws Exception {
        SimpleDateFormat utc = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        utc.setTimeZone(TimeZone.getTimeZone("UTC"));
        String expected = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US)
                .format(utc.parse("2026-12-04 13:29:03"));
        assertEquals(expected, DateTimeUtils.toDisplay("2026-12-04T13:29:03.611229"));
        assertEquals(expected, DateTimeUtils.toDisplay("2026-12-04T13:29:03Z"));
    }

    @Test
    public void toDisplay_returnsRawWhenUnparseable() {
        assertEquals("khong-phai-ngay", DateTimeUtils.toDisplay("khong-phai-ngay"));
    }
}
