package guru.interlis.syntax;

import guru.interlis.source.SourceRange;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** ATTRIBUTE with an optional OF path or function-argument name and ordered type restrictions.
 * The immutable set of zero-based restriction indexes records written inner MANDATORY markers.
 */
public record AttributePathTypeSyntax(SyntaxNodeId id, SourceRange range, Optional<ExpressionSyntax> ownerClass,
        Optional<NameSyntax> argument, List<TypeSyntax> restrictions, Set<Integer> mandatoryRestrictions) implements TypeSyntax {
    public AttributePathTypeSyntax {
        Objects.requireNonNull(id); Objects.requireNonNull(range); Objects.requireNonNull(ownerClass); Objects.requireNonNull(argument);
        restrictions = List.copyOf(restrictions);
        mandatoryRestrictions = Set.copyOf(mandatoryRestrictions);
        for (int index : mandatoryRestrictions) Objects.checkIndex(index, restrictions.size());
        if (ownerClass.isPresent() && argument.isPresent()) throw new IllegalArgumentException("two OF sources");
    }
    /** Creates a type with no written inner MANDATORY markers. */
    public AttributePathTypeSyntax(SyntaxNodeId id, SourceRange range, Optional<ExpressionSyntax> ownerClass,
            Optional<NameSyntax> argument, List<TypeSyntax> restrictions) {
        this(id, range, ownerClass, argument, restrictions, Set.of());
    }
    @Override public SyntaxKind kind() { return SyntaxKind.TYPE_ATTRIBUTE_PATH; }
    @Override public List<SyntaxNode> children() {
        List<SyntaxNode> nodes = new ArrayList<>(); ownerClass.ifPresent(nodes::add); argument.ifPresent(nodes::add);
        nodes.addAll(restrictions); return List.copyOf(nodes);
    }
}
