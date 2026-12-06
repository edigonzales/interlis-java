package guru.interlis.xtf.internal;

import guru.interlis.model.TemporalKind;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ValueLexemesTest {
    @Test
    void preservesTheDecimalGrammarOfEachWireVersion() {
        for (String value : List.of("0", "+0", "-0.01e-9", "1.20E+15", "10")) {
            assertTrue(ValueLexemes.decimal(value, false), value);
            assertTrue(ValueLexemes.decimal(value, true), value);
        }
        for (String value : List.of("", "-", ".2", "1.", "3e-", "1E", "1:2", "１", " 1")) {
            assertFalse(ValueLexemes.decimal(value, false), value);
            assertFalse(ValueLexemes.decimal(value, true), value);
        }
        assertFalse(ValueLexemes.decimal("-010", false));
        assertTrue(ValueLexemes.decimal("-010", true));
    }

    @Test
    void decodesCanonicalBinaryWithOptionalXmlWhitespace() {
        assertArrayEquals("abc".getBytes(StandardCharsets.US_ASCII), ValueLexemes.binary("YWJj"));
        assertArrayEquals(new byte[]{'a'}, ValueLexemes.binary(" Y\tQ=\r=\n"));
        assertArrayEquals(new byte[0], ValueLexemes.binary(" "));
        for (String value : List.of("YQ", "YR==", "YWJ=", "Y=Q=", "Y\u00a0Q==", "====")) {
            assertNull(ValueLexemes.binary(value), value);
        }
    }

    @Test
    void distinguishesFormattedSyntaxFromCalendarValidity() {
        assertTrue(ValueLexemes.formatted(TemporalKind.DATETIME, "2024-2-29T01:2:3.000", true));
        assertFalse(ValueLexemes.formatted(TemporalKind.DATETIME, "2024-2-29T01:2:3.000", false));
        assertTrue(ValueLexemes.formatted(TemporalKind.DATE, "2024-02-31", false));
        assertFalse(ValueLexemes.formatted(TemporalKind.DATE, "2024/02/29", true));
    }
}
