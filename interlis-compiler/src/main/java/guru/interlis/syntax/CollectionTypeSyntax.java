package guru.interlis.syntax;

import guru.interlis.model.Cardinality;
import guru.interlis.model.CollectionKind;
import guru.interlis.source.SourceRange;

import java.util.List;
import java.util.Objects;

/**
 * BAG/LIST OF element type.
 *
 * @param id stable identifier
 * @param range source range
 * @param collectionKind the {@code collectionKind} component
 * @param cardinality written cardinality, or {@code 0..*} when omitted
 * @param elementType the {@code elementType} component
 * @param explicitCardinality whether the source supplies bounds, including {@code {*}}
 */
public record CollectionTypeSyntax(SyntaxNodeId id, SourceRange range,
                                   CollectionKind collectionKind, Cardinality cardinality,
                                   TypeSyntax elementType, boolean explicitCardinality) implements TypeSyntax {
    /** Creates a validated instance. */
    public CollectionTypeSyntax {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(range, "range");
        Objects.requireNonNull(collectionKind, "collectionKind");
        Objects.requireNonNull(cardinality, "cardinality");
        Objects.requireNonNull(elementType, "elementType");
    }

    /** Creates a collection syntax node with explicitly supplied bounds. */
    public CollectionTypeSyntax(SyntaxNodeId id, SourceRange range, CollectionKind collectionKind,
                                Cardinality cardinality, TypeSyntax elementType) {
        this(id, range, collectionKind, cardinality, elementType, true);
    }

    @Override
    public SyntaxKind kind() {
        return SyntaxKind.TYPE_COLLECTION;
    }

    @Override
    public List<SyntaxNode> children() {
        return List.of(elementType);
    }
}
