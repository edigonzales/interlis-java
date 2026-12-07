package guru.interlis.model.internal;

import guru.interlis.model.LanguageVersion;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Set;
import java.util.regex.Pattern;

/** Lexical value rules shared by model literals and transfer data validation. */
public final class TextValueRules {
    private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,254}");
    // Reserved words from the 2.3 §2.2.7 and 2.4 §3.2.7 tables, not lexer tokens.
    private static final Set<String> RESERVED_23 = Set.of("""
            ABSTRACT ACCORDING AGGREGATES AGGREGATION ALL AND ANY ANYCLASS ANYSTRUCTURE ARCS
            AREA AS ASSOCIATION AT ATTRIBUTE ATTRIBUTES BAG BASE BASED BASKET
            BINARY BLACKBOX BLANK BOOLEAN BY CARDINALITY CIRCULAR CLASS CLOCKWISE CODE
            CONSTRAINT CONSTRAINTS CONTINUE CONTINUOUS CONTOUR CONTRACTED COORD COORD2 COORD3 COUNTERCLOCKWISE
            DATE DEFAULT DEFINED DEGREES DEPENDS DERIVATIVES DERIVED DIM1 DIM2 DIRECTED
            DOMAIN END ENUMTREEVAL ENUMVAL EQUAL EXISTENCE EXTENDED EXTENDS EXTERNAL FINAL
            FIRST FIX FONT FORM FORMAT FREE FROM FUNCTION GRADS GRAPHIC
            HALIGNMENT HIDING I16 I32 IDENT IMPORTS IN INHERITANCE INSPECTION INTERLIS
            JOIN LAST LINE LINEATTR LINESIZE LIST LNBASE LOCAL MANDATORY METAOBJECT
            MODEL MTEXT NAME NO NOT NULL NUMERIC OBJECT OBJECTS OF
            OID ON OPTIONAL OR ORDERED OTHERS OVERLAPS PARAMETER PARENT PERIPHERY
            PI POLYLINE PROJECTION RADIANS REFERENCE REFSYSTEM REQUIRED RESTRICTION ROTATION SET
            SIGN STRAIGHTS STRUCTURE SUBDIVISION SURFACE SYMBOLOGY TABLE TEXT THATAREA THIS
            THISAREA TID TIDSIZE TO TOPIC TRANSFER TRANSIENT TRANSLATION TYPE UNDEFINED
            UNION UNIQUE UNIT UNQUALIFIED URI VALIGNMENT VERSION VERTEX VERTEXINFO VIEW
            WHEN WHERE WITH WITHOUT
            """.strip().split("\\s+"));
    private static final Set<String> RESERVED_24_ADDITIONS = Set.of("CHARSET", "CONTEXT", "DATETIME", "DEFERRED", "GENERIC", "GENERICS", "MULTIAREA", "MULTICOORD", "MULTIPOLYLINE", "MULTISURFACE", "NOINCREMENTALTRANSFER", "REFSYS", "TIMEOFDAY", "XMLNS");

    private TextValueRules() { }

    /** Checks a NAME value against the word table of its language version. */
    public static boolean validName(String value, LanguageVersion language) {
        return NAME.matcher(value).matches() && !RESERVED_23.contains(value)
                && (language != LanguageVersion.ILI24 || !RESERVED_24_ADDITIONS.contains(value));
    }

    /** Checks an absolute URI value without resolving it. */
    public static boolean validUri(String value) {
        if (value.length() > 1023 || value.chars().anyMatch(c -> c <= 32 || c >= 127 || c == '[' || c == ']')) {
            return false;
        }
        try {
            return new URI(value).isAbsolute();
        } catch (URISyntaxException invalid) {
            return false;
        }
    }
}
