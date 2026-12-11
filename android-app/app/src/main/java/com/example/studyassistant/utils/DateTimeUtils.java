package com.example.studyassistant.utils;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Tiện ích định dạng ngày giờ chuẩn ISO cho SQLite TEXT ("YYYY-MM-DD HH:MM:SS" theo Chương 6)
 * và hiển thị thời gian thân thiện (giờ địa phương) cho cả dữ liệu cục bộ lẫn dữ liệu Backend (UTC).
 */
public final class DateTimeUtils {

    private static final String SQLITE_PATTERN = "yyyy-MM-dd HH:mm:ss";
    private static final String DISPLAY_PATTERN = "dd/MM/yyyy HH:mm";

    private DateTimeUtils() {
    }

    public static String nowIsoString() {
        SimpleDateFormat sdf = new SimpleDateFormat(SQLITE_PATTERN, Locale.US);
        return sdf.format(new Date());
    }

    /**
     * Chuyển chuỗi thời gian sang dạng "dd/MM/yyyy HH:mm" theo giờ máy.
     * - Dạng ISO có ký tự 'T' (từ Backend FastAPI) được hiểu là giờ UTC.
     * - Dạng "yyyy-MM-dd HH:mm:ss" (SQLite cục bộ) được hiểu là giờ địa phương.
     * Trả về chuỗi gốc nếu không phân tích được, "--" nếu rỗng.
     */
    public static String toDisplay(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "--";
        }
        String value = raw.trim();
        boolean fromBackend = value.indexOf('T') > 0;
        String normalized = value.replace('T', ' ');
        int dot = normalized.indexOf('.');
        if (dot > 0) {
            normalized = normalized.substring(0, dot);
        }
        if (normalized.endsWith("Z")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        int plus = normalized.indexOf('+', 10);
        if (plus > 0) {
            normalized = normalized.substring(0, plus);
        }
        try {
            SimpleDateFormat parser = new SimpleDateFormat(SQLITE_PATTERN, Locale.US);
            if (fromBackend) {
                parser.setTimeZone(TimeZone.getTimeZone("UTC"));
            }
            Date date = parser.parse(normalized);
            SimpleDateFormat out = new SimpleDateFormat(DISPLAY_PATTERN, Locale.US);
            return out.format(date);
        } catch (ParseException e) {
            return value;
        }
    }
}
