package guru.interlis.xtf.internal;

import guru.interlis.model.TemporalKind;
import guru.interlis.transfer.TransferValue.Invalid;

import javax.xml.stream.Location;
import java.util.Base64;
import java.util.regex.Pattern;

/** Lexical conversions shared by the two XTF wire adapters. */
public final class ValueLexemes {
    private static final String DATE = "[0-9]{4}-[0-9]{2}-[0-9]{2}";
    private static final String COMPACT_DATE = "[0-9]{4}-[0-9]{1,2}-[0-9]{1,2}";
    private static final String TIME = "[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\\.[0-9]+)?";
    private static final String COMPACT_TIME = "[0-9]{2}:[0-9]{1,2}:[0-9]{1,2}(?:\\.[0-9]+)?";
    private static final Pattern DATE_PATTERN = Pattern.compile(DATE);
    private static final Pattern TIME_PATTERN = Pattern.compile(TIME);
    private static final Pattern DATE_TIME_PATTERN = Pattern.compile(DATE + "T" + TIME);
    private static final Pattern COMPACT_DATE_PATTERN = Pattern.compile(COMPACT_DATE);
    private static final Pattern COMPACT_TIME_PATTERN = Pattern.compile(COMPACT_TIME);
    private static final Pattern COMPACT_DATE_TIME_PATTERN = Pattern.compile(COMPACT_DATE + "T" + COMPACT_TIME);

    private ValueLexemes() {}

    public static Invalid invalid(Location location, String lexeme, String reason) {
        int line = location == null ? -1 : location.getLineNumber();
        int column = location == null ? -1 : location.getColumnNumber();
        return new Invalid(lexeme, reason, line > 0 ? line : -1, column > 0 ? column : -1);
    }

    public static boolean decimal(String value, boolean allowLeadingZeros) {
        int length = value.length();
        if (length == 0) {
            return false;
        }
        int integer = afterSign(value, 0);
        int end = afterDigits(value, integer);
        if (end == integer || !allowLeadingZeros && end - integer > 1 && value.charAt(integer) == '0') {
            return false;
        }
        if (end < length && value.charAt(end) == '.') {
            int fraction = end + 1;
            end = afterDigits(value, fraction);
            if (end == fraction) {
                return false;
            }
        }
        if (end < length && (value.charAt(end) == 'e' || value.charAt(end) == 'E')) {
            int exponent = afterSign(value, end + 1);
            end = afterDigits(value, exponent);
            if (end == exponent) {
                return false;
            }
        }
        return end == length;
    }

    private static int afterSign(String value, int start) {
        return start < value.length() && (value.charAt(start) == '+' || value.charAt(start) == '-') ? start + 1 : start;
    }

    private static int afterDigits(String value, int start) {
        int end = start;
        while (end < value.length() && value.charAt(end) >= '0' && value.charAt(end) <= '9') {
            end++;
        }
        return end;
    }

    public static boolean formatted(TemporalKind kind, String value, boolean compactDateTimeFields) {
        var pattern = switch (kind) {
            case DATE -> compactDateTimeFields ? COMPACT_DATE_PATTERN : DATE_PATTERN;
            case TIMEOFDAY -> compactDateTimeFields ? COMPACT_TIME_PATTERN : TIME_PATTERN;
            case DATETIME -> compactDateTimeFields ? COMPACT_DATE_TIME_PATTERN : DATE_TIME_PATTERN;
        };
        return pattern.matcher(value).matches();
    }

    /** Returns null for invalid Base64, including noncanonical padding bits. */
    public static byte[] binary(String value) {
        StringBuilder compact = null;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                if (compact == null) {
                    compact = new StringBuilder(value.length()).append(value, 0, i);
                }
            } else if (compact != null) {
                compact.append(c);
            }
        }
        String encoded = compact == null ? value : compact.toString();
        int length = encoded.length();
        if (length % 4 != 0) {
            return null;
        }
        if (length == 0) {
            return new byte[0];
        }
        int end = length;
        if (encoded.charAt(end - 1) == '=') {
            end--;
            if (encoded.charAt(end - 1) == '=') {
                end--;
            }
        }
        int digit = 0;
        for (int i = 0; i < end; i++) {
            digit = base64Digit(encoded.charAt(i));
            if (digit < 0) {
                return null;
            }
        }
        int padding = length - end;
        if ((padding == 1 && (digit & 3) != 0) || (padding == 2 && (digit & 15) != 0)) {
            return null;
        }
        return Base64.getDecoder().decode(encoded);
    }

    private static int base64Digit(char c) {
        if (c >= 'A' && c <= 'Z') return c - 'A';
        if (c >= 'a' && c <= 'z') return c - 'a' + 26;
        if (c >= '0' && c <= '9') return c - '0' + 52;
        if (c == '+') return 62;
        if (c == '/') return 63;
        return -1;
    }
}
