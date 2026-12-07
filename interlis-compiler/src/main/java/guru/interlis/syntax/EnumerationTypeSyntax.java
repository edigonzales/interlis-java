package guru.interlis.syntax;

import guru.interlis.source.SourceRange;

import java.util.List;
import java.util.Objects;

/**
 * Enumeration tree syntax with ordered/circular flags.
 *
 * @param id stable identifier
 * @param range source range
 * @param values the {@code values} component
 * @param ordered the {@code ordered} component
 * @param circular the {@code circular} component
 * @param finalSubtrees closed sibling lists by parent path, with the root represented by an empty string
 */
public record EnumerationTypeSyntax(SyntaxNodeId id, SourceRange range,
                                    List<EnumerationValueSyntax> values,
                                    boolean ordered, boolean circular, java.util.Set<String> finalSubtrees) implements TypeSyntax {
    /** Creates a validated instance. */
    public EnumerationTypeSyntax {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(range, "range");
        values = List.copyOf(Objects.requireNonNull(values, "values"));
        finalSubtrees = java.util.Set.copyOf(Objects.requireNonNull(finalSubtrees, "finalSubtrees"));
    }

    @Override
    public SyntaxKind kind() {
        return SyntaxKind.TYPE_ENUMERATION;
    }

    @Override
    public List<SyntaxNode> children() {
        return List.of();
    }

    /**
     * Immutable value.
     *
     * @param path name path
     * @param range source range
     * @param hasChildren whether the value declares nested enumeration values
     * @param qualified whether the declared name itself contains dots, excluding enclosing nodes
     * @param qualifiers written qualifier segments before the terminal name, in source order
     */
    public record EnumerationValueSyntax(String path, SourceRange range, boolean hasChildren, boolean qualified,
                                         List<NameSyntax.NameSegmentSyntax> qualifiers) {
        /** Creates a value without individually supplied qualifier ranges. */
        public EnumerationValueSyntax(String path, SourceRange range, boolean hasChildren, boolean qualified) {
            this(path, range, hasChildren, qualified, List.of());
        }

        /** Creates a validated instance. */
        public EnumerationValueSyntax {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(range, "range");
            qualifiers = List.copyOf(qualifiers);
        }
    }
}
