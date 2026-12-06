package guru.interlis.xtf24;

import guru.interlis.model.FormattedType;
import guru.interlis.model.OidType;
import guru.interlis.model.QualifiedName;
import guru.interlis.model.TextKind;
import guru.interlis.model.TextType;
import guru.interlis.model.TypeDescriptor;
import guru.interlis.transfer.TransferValue;
import guru.interlis.transfer.TransferValue.*;
import guru.interlis.xtf.internal.ValueLexemes;

import java.math.BigDecimal;
import java.util.List;
import java.util.regex.Pattern;

import static guru.interlis.xtf24.Xtf24Exception.Reason.*;

final class Xtf24Scalars {
    private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]*");
    private static final int MAX_NUMERIC_UNITS = 4_096;
    private static final int MAX_EXPONENT = 10_000;

    private Xtf24Scalars() {}

    static TransferValue read(TypeDescriptor type, String value, Xtf24Limits limits, Xtf24Input input) {
        return switch (type) {
            case TextType text -> text(value, text.textKind() == TextKind.MTEXT, input);
            case FormattedType formatted -> formatted(formatted, value, input);
            case OidType oid -> oid(oid, value, limits, input);
            default -> switch (type.kind()) {
                case BOOLEAN -> switch (value) {
                    case "true" -> new BooleanValue(true);
                    case "false" -> new BooleanValue(false);
                    default -> invalid(input, value, "Expected XTF BOOLEAN true or false");
                };
                case ENUMERATION, ALIGNMENT -> enumeration(value, limits, input);
                case NUMERIC -> number(value, input);
                case CLASS_VALUE, ATTRIBUTE_PATH -> declarationPath(type, value, limits, input);
                default -> throw Xtf24Wire.failure(UNSUPPORTED, "XTF scalar type " + type.kind());
            };
        };
    }

    static String write(TypeDescriptor type, TransferValue value, Xtf24Limits limits) {
        if (value == Undefined.INSTANCE) {
            throw Xtf24Wire.failure(UNSUPPORTED, "XTF 2.4 cannot express an explicit undefined value");
        }
        String encoded = switch (type.kind()) {
            case TEXT, FORMATTED -> require(value, Text.class).value();
            case OID -> require(value, Oid.class).lexeme();
            case BOOLEAN -> Boolean.toString(require(value, BooleanValue.class).value());
            case ENUMERATION, ALIGNMENT -> String.join(".", require(value, Enumeration.class).path());
            case NUMERIC -> require(value, NumberValue.class).lexeme();
            case CLASS_VALUE -> require(value, ClassName.class).name().toString();
            case ATTRIBUTE_PATH -> require(value, AttributePath.class).name().toString();
            default -> throw Xtf24Wire.failure(UNSUPPORTED, "XTF scalar type " + type.kind());
        };
        if (!value.equals(read(type, encoded, limits, null))) {
            throw invalid("XTF value does not agree with its lexical representation");
        }
        return encoded;
    }

    static <T extends TransferValue> T require(TransferValue value, Class<T> expected) {
        if (!expected.isInstance(value)) {
            throw invalid(value instanceof Malformed ? "Cannot write a malformed XTF value"
                    : "Expected XTF value of kind " + expected.getSimpleName());
        }
        return expected.cast(value);
    }

    static NumberValue number(String value) {
        return (NumberValue) number(value, null);
    }

    static TransferValue number(String value, Xtf24Input input) {
        checkNumberLength(value);
        return ValueLexemes.decimal(value, true) ? new NumberValue(value, decimalValue(value))
                : invalid(input, value, "Invalid XTF numeric lexeme");
    }

    private static void checkNumberLength(String value) {
        if (value.length() > MAX_NUMERIC_UNITS) {
            throw Xtf24Wire.failure(LIMIT_EXCEEDED, "XTF numeric lexeme exceeds its length limit");
        }
    }

    private static BigDecimal decimalValue(String value) {
        try {
            BigDecimal exact = new BigDecimal(value);
            if (Math.abs((long) exact.scale()) > MAX_EXPONENT + MAX_NUMERIC_UNITS
                    || Math.abs((long) exact.precision() - exact.scale() - 1) > MAX_EXPONENT + MAX_NUMERIC_UNITS) {
                throw Xtf24Wire.failure(LIMIT_EXCEEDED, "XTF numeric exponent is too large");
            }
            return exact;
        } catch (NumberFormatException e) {
            throw Xtf24Wire.failure(LIMIT_EXCEEDED, "XTF numeric exponent is too large");
        }
    }

    private static TransferValue enumeration(String value, Xtf24Limits limits, Xtf24Input input) {
        var parts = path(value, 1, Integer.MAX_VALUE, limits);
        if (parts == null) {
            return invalid(input, value, "Invalid XTF enumeration path");
        }
        if (parts.size() > 1 && parts.contains("OTHERS")) {
            return invalid(input, value, "OTHERS must be a complete XTF enumeration value");
        }
        return new Enumeration(parts);
    }

    private static TransferValue oid(OidType type, String value, Xtf24Limits limits, Xtf24Input input) {
        if (!Xtf24IdentityScope.isIdentifier(value, limits.maxIdentifierCodeUnits())) {
            return invalid(input, value, "Expected an INTERLIS XML-ID");
        }
        if (type.oidKind() == guru.interlis.model.OidKind.NUMERIC) {
            String digits = value.substring(value.indexOf(':') + 1);
            checkNumberLength(digits);
            if (!ValueLexemes.decimal(digits, true)) {
                return invalid(input, value, "Invalid XTF numeric OID lexeme");
            }
            decimalValue(digits);
        }
        return new Oid(value);
    }

    private static TransferValue formatted(FormattedType type, String value, Xtf24Input input) {
        var kind = type.predefined().orElse(null);
        if (kind != null && !ValueLexemes.formatted(kind, value, false)) {
            return invalid(input, value, "Invalid XTF date or time syntax");
        }
        return text(value, false, input);
    }

    private static TransferValue text(String value, boolean multiline, Xtf24Input input) {
        if (!multiline && (value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0 || value.indexOf('\t') >= 0)) {
            return invalid(input, value, "Expected single-line XTF text");
        }
        return new Text(value);
    }

    private static TransferValue declarationPath(TypeDescriptor type, String value, Xtf24Limits limits, Xtf24Input input) {
        boolean className = type.kind() == guru.interlis.model.TypeKind.CLASS_VALUE;
        var parts = path(value, className ? 2 : 3, className ? 3 : 4, limits);
        if (parts == null) {
            return invalid(input, value, "Invalid XTF model path");
        }
        return className ? new ClassName(new QualifiedName(parts)) : new AttributePath(new QualifiedName(parts));
    }

    private static List<String> path(String value, int min, int max, Xtf24Limits limits) {
        if (value.length() > limits.maxIdentifierCodeUnits()) {
            throw Xtf24Wire.failure(LIMIT_EXCEEDED, "XTF model or enumeration path is too long");
        }
        var parts = List.of(value.split("\\.", -1));
        if (parts.size() < min || parts.size() > max) {
            return null;
        }
        for (var part : parts) {
            if (!NAME.matcher(part).matches()) {
                return null;
            }
        }
        return parts;
    }

    private static Invalid invalid(Xtf24Input input, String value, String reason) {
        if (input == null) {
            throw invalid(reason);
        }
        return ValueLexemes.invalid(input.cursor().getLocation(), value, reason);
    }

    private static Xtf24Exception invalid(String message) {
        return Xtf24Wire.failure(INVALID_WIRE, message);
    }
}
