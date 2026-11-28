package guru.interlis.xtf23;

import guru.interlis.model.OidType;
import guru.interlis.transfer.TransferValue.NumberValue;
import guru.interlis.xtf.internal.ValueLexemes;

import java.math.BigDecimal;
import java.util.List;
import java.util.regex.Pattern;

/** Lexical rules for XTF values, independent of model constraints. */
final class Xtf23Lexemes {
    private static final Pattern STRUCTURED_NUMBER = Pattern.compile("[+-]?[0-9]++(?::[0-9]++)++(?:\\.[0-9]++)?");
    static final int MAX_NUMERIC_LENGTH = 4096;
    static final int MAX_MODEL_PATH_LENGTH = 4096;
    static final Pattern POSITION = Pattern.compile("[0-9]+");

    private Xtf23Lexemes() { }

    static boolean singleLine(String value) {
        return value.indexOf('\r') < 0 && value.indexOf('\n') < 0 && value.indexOf('\t') < 0;
    }

    static boolean enumeration(List<String> path) {
        for (var part : path) {
            if (part.equals("OTHERS") || !name(part)) return false;
        }
        return true;
    }

    static boolean decimal(String value) {
        return ValueLexemes.decimal(value, false);
    }

    static boolean oidValue(OidType type, String identifier) {
        int separator = identifier.indexOf(':');
        String local = identifier.substring(separator + 1);
        return switch (type.oidKind()) {
            case ANY -> separator >= 0;
            case NUMERIC -> decimal(local);
            case TEXT -> local.charAt(0) < '0' || local.charAt(0) > '9';
            case UUID -> true;
        };
    }

    static boolean modelPath(List<String> segments, boolean attribute) {
        int minimum = attribute ? 3 : 2;
        if (segments.size() < minimum || segments.size() > minimum + 1) return false;
        for (var segment : segments) {
            if (!name(segment)) return false;
        }
        return true;
    }

    private static boolean name(String value) {
        if (value.isEmpty() || !letter(value.charAt(0))) return false;
        for (int i = 1; i < value.length(); i++) {
            char c = value.charAt(i);
            if (!letter(c) && !(c >= '0' && c <= '9') && c != '_') return false;
        }
        return true;
    }

    private static boolean letter(char c) {
        return c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z';
    }

    static NumberValue number(String value) {
        return new NumberValue(value, new BigDecimal(value));
    }

    static boolean nonDecimalNumber(String value) {
        return value.equals("PI") || value.equals("LNBASE")
                || (value.indexOf(':') >= 0 && STRUCTURED_NUMBER.matcher(value).matches());
    }
}
