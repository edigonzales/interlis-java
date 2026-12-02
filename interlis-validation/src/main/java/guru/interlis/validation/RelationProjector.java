package guru.interlis.validation;

import guru.interlis.model.RoleSymbol;
import guru.interlis.model.SymbolKind;
import guru.interlis.model.SymbolRef;
import guru.interlis.transfer.ObjectDescriptor;
import guru.interlis.transfer.RoleSlot;
import guru.interlis.transfer.TopicDescriptor;
import guru.interlis.transfer.TransferEvent;
import guru.interlis.transfer.TransferValue;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;

/** Projects neutral standalone and embedded links into ordered association endpoints. */
final class RelationProjector {
    private final ValidationPlan plan;

    RelationProjector(ValidationPlan plan) {
        this.plan = plan;
    }

    Link standalone(ObjectHandle occurrence, TransferValue.Structured value) {
        var association = association(value.type()).orElseThrow();
        var endpoints = roles(association).stream().map(role ->
                new Endpoint(role.symbol(), value.value(role.symbol()).filter(RelationProjector::isReference),
                        Optional.empty())).toList();
        return new Link(occurrence, association.symbol(), Optional.empty(), endpoints);
    }

    Optional<Link> embedded(ObjectHandle owner, ObjectDescriptor ownerType, SymbolRef slot,
                            TransferValue value, TransferEvent.StartBasket basket) {
        var declaration = plan.symbol(slot.symbol()).filter(RoleSymbol.class::isInstance)
                .map(RoleSymbol.class::cast);
        var declaredAssociation = declaration.flatMap(role -> role.header().owner()).map(plan::ref)
                .flatMap(this::association);
        if (declaredAssociation.isEmpty()) {
            return Optional.empty();
        }
        var root = declaredAssociation.orElseThrow();
        var wireRole = roles(root).stream().filter(role -> role.symbol().equals(slot)).findFirst().orElseThrow();
        Iterable<SymbolRef> candidates;
        if (value instanceof TransferValue.Structured payload) {
            candidates = List.of(payload.type());
        } else if (isReference(value)) {
            candidates = basketTypes(basket);
        } else {
            return Optional.empty();
        }
        Link match = null;
        for (var candidateType : candidates) {
            // Additional topics may expose the same association.
            if (match != null && match.association().equals(candidateType)) {
                continue;
            }
            var candidate = association(candidateType).orElse(null);
            if (candidate == null || !ModelValueRules.specializes(plan, candidate, List.of(root.symbol().symbol()))) {
                continue;
            }
            var roles = roles(candidate);
            if (roles.size() != 2) {
                continue;
            }
            var first = roles.getFirst();
            var last = roles.getLast();
            int position = wireRole.member().position();
            var opposite = first.member().position() == position ? first : last;
            if (opposite.member().position() != position) {
                continue;
            }
            var owning = first.equals(opposite) ? last : first;
            if (!ModelValueRules.specializes(plan, ownerType, owning.role().targetRoots())) {
                continue;
            }
            if (match != null) {
                return Optional.empty();
            }
            var reference = value instanceof TransferValue.Structured payload
                    ? payload.value(opposite.symbol()).filter(RelationProjector::isReference)
                    : Optional.of(value);
            var implicit = new Endpoint(owning.symbol(), Optional.empty(), Optional.of(owner));
            var supplied = new Endpoint(opposite.symbol(), reference, Optional.empty());
            var endpoints = first.equals(owning) ? List.of(implicit, supplied) : List.of(supplied, implicit);
            match = new Link(owner, candidate.symbol(), Optional.of(slot), endpoints);
        }
        return Optional.ofNullable(match);
    }

    private Iterable<SymbolRef> basketTypes(TransferEvent.StartBasket basket) {
        var primary = plan.transferPlan().topic(basket.topic()).map(TopicDescriptor::objectTypes).orElse(List.of());
        if (basket.additionalTopics().isEmpty()) {
            return primary;
        }
        var types = new LinkedHashSet<>(primary);
        for (var topic : basket.additionalTopics()) {
            plan.transferPlan().topic(topic).ifPresent(descriptor -> types.addAll(descriptor.objectTypes()));
        }
        return types;
    }

    private static boolean isReference(TransferValue value) {
        return value instanceof TransferValue.Reference || value instanceof TransferValue.Malformed;
    }

    private Optional<ObjectDescriptor> association(SymbolRef type) {
        return plan.transferPlan().object(type).filter(descriptor -> descriptor.kind() == SymbolKind.ASSOCIATION);
    }

    boolean mayOwnEmbeddedLink(ObjectDescriptor owner, ObjectDescriptor association) {
        var roles = roles(association);
        return roles.size() == 2 && roles.stream()
                .anyMatch(role -> ModelValueRules.specializes(plan, owner, role.role().targetRoots()));
    }

    private static List<RoleSlot> roles(ObjectDescriptor type) {
        var roles = new ArrayList<RoleSlot>(2);
        for (var slot : type.slots()) {
            if (slot instanceof RoleSlot role) roles.add(role);
        }
        return roles;
    }

    record Link(ObjectHandle source, SymbolRef association, Optional<SymbolRef> embeddedField,
                List<Endpoint> endpoints) {
        Link {
            endpoints = List.copyOf(endpoints);
        }
    }

    record Endpoint(SymbolRef role, Optional<TransferValue> supplied, Optional<ObjectHandle> implicitTarget) {
        Optional<java.math.BigInteger> orderPosition() {
            return supplied.orElse(null) instanceof TransferValue.Reference reference
                    ? reference.orderPosition() : Optional.empty();
        }

        boolean malformed() {
            return supplied.orElse(null) instanceof TransferValue.Malformed;
        }
    }
}
