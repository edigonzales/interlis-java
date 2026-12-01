package guru.interlis.xtf24;

/**
 * Immutable resource limits for an XTF 2.4 stream. All limits are positive.
 * Each element additionally permits at most 64 attributes and 64 namespace
 * declarations. The header permits at most 4096 model declarations. These
 * fixed protocol bounds also apply when the configurable limits are larger.
 *
 * @param maxDepth maximum nested XML element depth, including the root
 * @param maxScalarCodeUnits maximum UTF-16 code units in a scalar, encoded binary, or XML fragment including namespace context
 * @param maxIdentifierCodeUnits maximum UTF-16 code units in an identifier or technical name
 * @param maxParserAdvanceBytes maximum input bytes read by one parser operation
 */
public record Xtf24Limits(int maxDepth, int maxScalarCodeUnits, int maxIdentifierCodeUnits,
                          long maxParserAdvanceBytes) {
    /** Creates limits for a stream. @throws IllegalArgumentException if a limit is nonpositive */
    public Xtf24Limits {
        if (maxDepth <= 0 || maxScalarCodeUnits <= 0 || maxIdentifierCodeUnits <= 0
                || maxParserAdvanceBytes <= 0) {
            throw new IllegalArgumentException("XTF 2.4 resource limits must be positive");
        }
    }

    /** Returns the adapter's default limits. */
    public static Xtf24Limits defaults() {
        return new Xtf24Limits(128, 1_048_576, 4_096, 8_388_608);
    }
}
