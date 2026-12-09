package guru.interlis.syntax;

import guru.interlis.diagnostics.DiagnosticId;
import guru.interlis.source.SourceRange;

import java.util.List;
import java.util.Objects;

/**
 * Missing or invalid type or expression syntax, linked to a diagnostic from the same revision.
 *
 * @param id stable identifier
 * @param range original source range, zero-width for missing syntax
 * @param expected the {@code expected} component
 * @param diagnosticId the {@code diagnosticId} component
 */
public record ErrorSyntax(SyntaxNodeId id, SourceRange range, String expected,
                          DiagnosticId diagnosticId) implements TypeSyntax, ExpressionSyntax {
    /** Creates a validated instance. */
    public ErrorSyntax {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(range, "range");
        Objects.requireNonNull(expected, "expected");
        Objects.requireNonNull(diagnosticId, "diagnosticId");
    }

    @Override
    public SyntaxKind kind() {
        return SyntaxKind.ERROR;
    }

    @Override
    public List<SyntaxNode> children() {
        return List.of();
    }

    @Override
    public boolean synthetic() {
        return true;
    }
}
