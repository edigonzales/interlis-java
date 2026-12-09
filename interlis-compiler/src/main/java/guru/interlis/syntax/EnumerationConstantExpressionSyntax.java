package guru.interlis.syntax;

import guru.interlis.source.SourceRange;

import java.util.List;
import java.util.Objects;

/**
 * Enumeration-style constant such as {@code #true}.
 *
 * @param id stable identifier
 * @param range source range
 * @param text normalized constant text including the leading hash
 * @param segments immutable ranges of the written names, in path order
 */
public record EnumerationConstantExpressionSyntax(SyntaxNodeId id, SourceRange range, String text,
                                                  List<SourceRange> segments)
        implements ExpressionSyntax {
    /** Creates a constant without separately recorded segment ranges. */
    public EnumerationConstantExpressionSyntax(SyntaxNodeId id, SourceRange range, String text) {
        this(id, range, text, List.of());
    }

    /** Creates a validated instance. */
    public EnumerationConstantExpressionSyntax {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(range, "range");
        Objects.requireNonNull(text, "text");
        segments = List.copyOf(segments);
    }

    @Override
    public SyntaxKind kind() {
        return SyntaxKind.EXPRESSION_ENUM_CONSTANT;
    }

    @Override
    public List<SyntaxNode> children() {
        return List.of();
    }
}
