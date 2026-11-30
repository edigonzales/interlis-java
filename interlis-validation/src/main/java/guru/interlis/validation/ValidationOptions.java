package guru.interlis.validation;

/**
 * Local validation configuration.
 *
 * @param maxDiagnosticExamples number of retained example diagnostics per session
 * @param numericRounding rounds supplied numbers to model precision before validation
 */
public record ValidationOptions(int maxDiagnosticExamples, boolean numericRounding) {
    public ValidationOptions {
        if (maxDiagnosticExamples < 1) {
            throw new IllegalArgumentException("Diagnostic example limit must be positive");
        }
    }

    /** Copies these options with the requested numeric rounding policy. */
    public ValidationOptions withNumericRounding(boolean enabled) {
        return new ValidationOptions(maxDiagnosticExamples, enabled);
    }

    /** Returns the standard diagnostic example limit and numeric rounding policy. */
    public static ValidationOptions defaults() {
        return new ValidationOptions(200, true);
    }
}
