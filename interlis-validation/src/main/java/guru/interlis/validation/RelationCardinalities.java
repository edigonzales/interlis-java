package guru.interlis.validation;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.Cardinality;
import guru.interlis.model.AssociationSymbol;
import guru.interlis.model.RoleAggregation;
import guru.interlis.model.RoleSymbol;
import guru.interlis.model.SymbolId;
import guru.interlis.model.SymbolKind;
import guru.interlis.model.SymbolRef;
import guru.interlis.transfer.ObjectDescriptor;
import guru.interlis.transfer.RoleSlot;
import guru.interlis.transfer.TransferEvent;
import guru.interlis.transfer.TransferValue;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;

/** Evaluates counterpart cardinalities over stored, resolved association occurrences. */
final class RelationCardinalities {
    private final ValidationPlan plan;
    private final ValidationTable metadata;
    private final ValidationTable links;
    private final ValidationTable temporary;
    private final StoredValueCodec codec;
    private final DatasetObjectStore objects;
    private final ReferenceResolver resolver;
    private final boolean closedDelivery;
    private final ValidationSession report;
    private final RelationGroups groups;
    private final RelationOrdering ordering;
    private final RelationPaths paths;
    private final CompositionGraph composition;
    private long remainingWork;
    private boolean hasMalformedLinks;
    private long lastInputOrdinal;
    private StoredValueCodec.StoredInput lastInput;

    RelationCardinalities(ValidationPlan plan, ValidationStorage storage, StoredValueCodec codec,
                          DatasetObjectStore objects, IdentityIndex identities, DatasetOptions options,
                          boolean completeDelivery, ValidationSession report) {
        this.plan = plan;
        this.metadata = storage.table(StorageArea.METADATA);
        this.links = storage.table(StorageArea.LINKS);
        this.temporary = storage.table(StorageArea.TEMPORARY);
        this.codec = codec;
        this.objects = objects;
        this.resolver = new ReferenceResolver(plan, identities, objects);
        this.closedDelivery = completeDelivery && options.scope() == DatasetScope.SUPPLIED_DATASET;
        this.report = report;
        this.groups = new RelationGroups(storage);
        this.ordering = new RelationOrdering(storage);
        this.paths = new RelationPaths(temporary);
        this.composition = new CompositionGraph(storage);
        this.remainingWork = options.limits().maxRelationWork();
    }

    void check(boolean hasRequiredAssociations, CancellationToken cancellation) {
        try (var cursor = links.scan(new byte[0], Optional.empty())) {
            for (var next = cursor.next(); next.isPresent(); next = cursor.next()) {
                cancellation.throwIfCancellationRequested();
                var entry = next.orElseThrow();
                observe(codec.decodeLink(entry.value()), new ObjectHandle(ByteBuffer.wrap(entry.key()).getLong()),
                        cancellation);
            }
        }
        if (hasRequiredAssociations) {
            seedGroups(cancellation);
        }
        groups.groups(cancellation, this::checkGroup);
        ordering.check(cancellation, this::completeOrderedRelation, this::reportFinding);
        composition.check(cancellation, this::reportFinding);
    }

    private void observe(RelationProjector.Link link, ObjectHandle occurrence, CancellationToken cancellation) {
        var source = objects.getHeader(link.source());
        var basket = basket(source.basket());
        var input = input(source.input());
        var endpoints = new ArrayList<ObjectHandle>();
        boolean malformed = false;
        for (var endpoint : link.endpoints()) {
            spendWork(cancellation);
            var target = endpoint.implicitTarget();
            if (target.isEmpty() && endpoint.supplied().orElse(null) instanceof TransferValue.Reference reference) {
                var role = (RoleSymbol) plan.symbol(endpoint.role().symbol()).orElseThrow();
                var result = resolver.resolve(new BasketHandle(source.input(), source.basket()), basket,
                        input.namespaces(), reference, role.targetRoots(), role.external(), false);
                if (result instanceof ReferenceResolver.Found found) {
                    target = Optional.of(found.target());
                }
            }
            if (endpoint.malformed()) {
                malformed = true;
            } else if (target.isEmpty()) {
                temporary.put(DatasetValidationSession.metadataKey((byte) 4, source.basket()), new byte[0]);
            }
            endpoints.add(target.orElse(null));
        }

        var association = plan.transferPlan().object(link.association()).orElseThrow();
        for (var current = Optional.of(association); current.isPresent();
             current = current.orElseThrow().baseType().flatMap(plan.transferPlan()::object)) {
            var descriptor = current.orElseThrow();
            var roles = roles(descriptor);
            if (roles.size() != endpoints.size()) {
                throw new ValidationStreamException("Association arity changed along its inheritance chain");
            }
            if (malformed) {
                observeMalformed(link, occurrence, source, descriptor, roles, endpoints, cancellation);
                continue;
            }
            if (endpoints.contains(null)) {
                if (plan.hasRelationPaths()) {
                    for (int sourceRole = 0; sourceRole < roles.size(); sourceRole++) {
                        var from = endpoints.get(sourceRole);
                        if (from == null) {
                            continue;
                        }
                        for (var targetRole : roles) {
                            spendWork(cancellation);
                            paths.markUnresolved(from, roles.get(sourceRole).role().id(), targetRole.role().id());
                        }
                    }
                }
                continue;
            }
            for (int i = 0; i < roles.size(); i++) {
                var counterparts = new ArrayList<>(endpoints);
                var target = counterparts.remove(i);
                var role = roles.get(i).role();
                groups.observe(role.id(), counterparts, target);
                if (role.ordered()) {
                    ordering.observe(role, counterparts, source.basket(), link.source(), occurrence,
                            link.endpoints().get(i).orderPosition());
                }
                if (role.aggregation() == RoleAggregation.COMPOSITION) {
                    composition.observe(counterparts.getFirst(), target, role.id());
                }
            }
            if (plan.hasRelationPaths()) {
                for (int sourceRole = 0; sourceRole < roles.size(); sourceRole++) {
                    for (int targetRole = 0; targetRole < roles.size(); targetRole++) {
                        spendWork(cancellation);
                        paths.observe(endpoints.get(sourceRole), roles.get(sourceRole).role().id(),
                                roles.get(targetRole).role().id(), sourceRole == targetRole ? link.source()
                                        : endpoints.get(targetRole), occurrence,
                                roles.get(targetRole).role().ordered() ? link.endpoints().get(targetRole).orderPosition() : Optional.empty());
                    }
                }
            }
            if (descriptor.associationCardinality().isPresent()) {
                groups.observe(descriptor.symbol().symbol(), endpoints, occurrence);
            }
        }
    }

    private void observeMalformed(RelationProjector.Link link, ObjectHandle occurrence,
                                  StoredValueCodec.StoredObjectHeader source, ObjectDescriptor association,
                                  List<RoleSlot> roles, List<ObjectHandle> endpoints, CancellationToken cancellation) {
        hasMalformedLinks = true;
        var knownEndpoints = endpoints.stream().filter(java.util.Objects::nonNull).toList();
        for (int i = 0; i < roles.size(); i++) {
            spendWork(cancellation);
            var role = roles.get(i).role();
            var from = endpoints.get(i);
            if (link.endpoints().get(i).malformed()) {
                paths.markMalformedOrigin(role.external() ? 0 : source.basket(), role.id());
            }
            var counterparts = new ArrayList<>(endpoints);
            counterparts.remove(i);
            if (counterparts.contains(null)) {
                reportBlocked(link.source(), knownEndpoints, role.id());
                if (role.ordered()) {
                    reportBlocked(link.source(), knownEndpoints, role.id());
                }
            } else {
                groups.markIncomplete(role.id(), counterparts);
                if (role.ordered()) {
                    ordering.observe(role, counterparts, source.basket(), link.source(), occurrence, Optional.empty());
                }
            }
            if (from == null || !plan.hasRelationPaths()) {
                continue;
            }
            for (int j = 0; j < roles.size(); j++) {
                spendWork(cancellation);
                var targetRole = roles.get(j).role();
                var target = i == j ? link.source() : endpoints.get(j);
                if (target != null) {
                    paths.observe(from, role.id(), targetRole.id(), target, occurrence,
                            targetRole.ordered() ? link.endpoints().get(j).orderPosition() : Optional.empty());
                } else if (link.endpoints().get(j).malformed()) {
                    paths.markMalformedTarget(from, role.id(), targetRole.id());
                } else {
                    paths.markUnresolved(from, role.id(), targetRole.id());
                }
            }
        }
        if (association.associationCardinality().isPresent()) {
            reportBlocked(link.source(), knownEndpoints, association.symbol().symbol());
        }
    }

    private void reportBlocked(ObjectHandle source, List<ObjectHandle> knownEndpoints, SymbolId declaration) {
        reportFinding(source, knownEndpoints, declaration, Optional.empty(), false, List.of());
    }

    private void seedGroups(CancellationToken cancellation) {
        long currentBasket = 0;
        long first = 0;
        long last = 0;
        try (var cursor = objects.scan()) {
            for (var next = cursor.next(); next.isPresent(); next = cursor.next()) {
                cancellation.throwIfCancellationRequested();
                var entry = next.orElseThrow();
                var header = objects.decodeHeader(entry);
                last = DatasetObjectStore.handle(entry).ordinal();
                if (header.basket() != currentBasket) {
                    seedBasket(currentBasket, first, last, cancellation);
                    currentBasket = header.basket();
                    first = last;
                }
            }
        }
        seedBasket(currentBasket, first, Math.incrementExact(last), cancellation);
    }

    static boolean hasRequiredAssociations(ValidationPlan plan, TransferEvent.StartBasket basket) {
        return !requiredAssociations(plan, basket).isEmpty();
    }

    private static List<ObjectDescriptor> requiredAssociations(ValidationPlan plan, TransferEvent.StartBasket basket) {
        var candidates = new LinkedHashSet<SymbolRef>();
        var topics = new ArrayList<>(basket.additionalTopics());
        topics.addFirst(basket.topic());
        for (var ref : topics) {
            candidates.addAll(plan.transferPlan().topic(ref).orElseThrow().objectTypes());
        }
        return candidates.stream().map(ref -> plan.transferPlan().object(ref).orElseThrow())
                .filter(descriptor -> descriptor.kind() == SymbolKind.ASSOCIATION)
                .filter(descriptor -> ((AssociationSymbol) plan.symbol(descriptor.symbol().symbol()).orElseThrow())
                        .derivedFrom().isEmpty())
                .filter(descriptor -> descriptor.associationCardinality().filter(c -> c.lower().signum() > 0).isPresent()
                        || roles(descriptor).stream().anyMatch(role -> role.role().cardinality().lower().signum() > 0))
                .toList();
    }

    private void seedBasket(long ordinal, long first, long end, CancellationToken cancellation) {
        if (ordinal == 0) {
            return;
        }
        var header = basket(ordinal);
        var inputOrdinal = objects.getHeader(new ObjectHandle(first)).input();
        if (input(inputOrdinal).descriptor().role() != InputRole.PRIMARY) {
            return;
        }
        int nextMembership = 0;
        for (var association : requiredAssociations(plan, header)) {
            var roles = roles(association);
            var participants = new ArrayList<Integer>();
            for (var role : roles) {
                int membership = nextMembership++;
                participants.add(membership);
                try (var cursor = objects.scan(new ObjectHandle(first), end)) {
                    for (var next = cursor.next(); next.isPresent(); next = cursor.next()) {
                        spendWork(cancellation);
                        var entry = next.orElseThrow();
                        var member = objects.decodeHeader(entry);
                        var type = plan.transferPlan().object(member.type()).orElseThrow();
                        if (ModelValueRules.specializes(plan, type, role.role().targetRoots())) {
                            temporary.put(memberKey(ordinal, membership, DatasetObjectStore.handle(entry).ordinal()),
                                    new byte[0]);
                        }
                    }
                }
            }
            for (int i = 0; i < roles.size(); i++) {
                if (roles.get(i).role().cardinality().lower().signum() > 0) {
                    var counterparts = new ArrayList<>(participants);
                    counterparts.remove(i);
                    seedTuples(ordinal, roles.get(i).role().id(), counterparts, cancellation);
                }
            }
            if (association.associationCardinality().filter(c -> c.lower().signum() > 0).isPresent()) {
                seedTuples(ordinal, association.symbol().symbol(), participants, cancellation);
            }
        }
    }

    private void seedTuples(long basket, SymbolId declaration, List<Integer> memberships,
                            CancellationToken cancellation) {
        var positions = new long[memberships.size()];
        int depth = 0;
        while (depth >= 0) {
            spendWork(cancellation);
            int membership = memberships.get(depth);
            var start = memberKey(basket, membership, Math.incrementExact(positions[depth]));
            var end = memberKey(basket, Math.incrementExact(membership), 0);
            Optional<EntryCursor.Entry> next;
            try (var cursor = temporary.scan(start, Optional.of(end))) {
                next = cursor.next();
            }
            if (next.isEmpty()) {
                positions[depth--] = 0;
                continue;
            }
            positions[depth] = ByteBuffer.wrap(next.orElseThrow().key()).getLong(1 + Long.BYTES + Integer.BYTES);
            if (depth + 1 == positions.length) {
                var tuple = new ArrayList<ObjectHandle>(positions.length);
                for (long position : positions) {
                    tuple.add(new ObjectHandle(position));
                }
                groups.expect(declaration, tuple);
            } else {
                depth++;
            }
        }
    }

    private static byte[] memberKey(long basket, int membership, long handle) {
        return ByteBuffer.allocate(1 + 2 * Long.BYTES + Integer.BYTES).put((byte) 5)
                .putLong(basket).putInt(membership).putLong(handle).array();
    }

    private void spendWork(CancellationToken cancellation) {
        cancellation.throwIfCancellationRequested();
        if (remainingWork-- == 0) {
            throw new ValidationLimitException("Dataset relationship work limit exceeded");
        }
    }

    private void checkGroup(RelationGroups.Group group) {
        if (group.counterparts().isEmpty()) {
            return;
        }
        var declaration = plan.symbol(group.role()).orElseThrow();
        var association = declaration instanceof RoleSymbol role
                ? role.header().owner().map(plan::ref).flatMap(plan.transferPlan()::object).orElseThrow()
                : plan.transferPlan().object(plan.ref(group.role())).orElseThrow();
        Cardinality bounds = declaration instanceof RoleSymbol role
                ? role.cardinality() : association.associationCardinality().orElseThrow();
        StoredValueCodec.StoredObjectHeader representative = null;
        boolean complete = group.complete()
                && (closedDelivery || roles(association).stream().noneMatch(slot -> slot.role().external()));
        var counterpartRoles = hasMalformedLinks ? roles(association).stream().map(slot -> slot.role().id())
                .filter(role -> !role.equals(group.role())).iterator() : null;
        for (var counterpart : group.counterparts()) {
            var stored = objects.getHeader(counterpart);
            var input = input(stored.input());
            var basket = basket(stored.basket());
            if (selected(input, basket, stored.type())
                    && representative == null) {
                representative = stored;
            }
            complete &= completeRelation(stored.basket(), basket);
            if (counterpartRoles != null && paths.hasMalformedOrigin(stored.basket(), counterpartRoles.next())) {
                complete = false;
            }
        }
        if (representative == null) {
            return;
        }
        var id = representative.identity();
        var source = input(representative.input()).header().source();
        var path = declaration instanceof RoleSymbol ? List.<DataLocation.Step>of(new DataLocation.Slot(plan.ref(group.role())))
                : List.<DataLocation.Step>of();
        var data = new DataLocation(id.source().or(() -> source), id.currentBasket(), id.tid(), id.oid(),
                Optional.of(representative.type()), path);
        report.relationCardinality(representative.type(), declaration, data, group.targets(), bounds, complete);
    }

    private boolean completeOrderedRelation(long ordinal, SymbolId declaration) {
        var stored = codec.decodeBasket(metadata.get(DatasetValidationSession.metadataKey((byte) 3, ordinal))
                .orElseThrow());
        if (hasMalformedLinks) {
            var role = (RoleSymbol) plan.symbol(declaration).orElseThrow();
            var association = role.header().owner().map(plan::ref).flatMap(plan.transferPlan()::object).orElseThrow();
            for (var counterpart : roles(association)) {
                if (!counterpart.role().id().equals(declaration)
                        && paths.hasMalformedOrigin(ordinal, counterpart.role().id())) {
                    return false;
                }
            }
        }
        return completeRelation(ordinal, stored.event());
    }

    private boolean completeRelation(long ordinal, TransferEvent.StartBasket basket) {
        if (temporary.get(DatasetValidationSession.metadataKey((byte) 4, ordinal)).isPresent()) {
            return false;
        }
        return basket.consistency() == TransferEvent.Consistency.COMPLETE
                && temporary.get(DatasetValidationSession.metadataKey((byte) 9, ordinal)).isEmpty();
    }

    private void reportFinding(ObjectHandle source, List<ObjectHandle> counterparts, SymbolId role,
                               Optional<ValidationCode> violation, boolean complete, List<String> arguments) {
        var stored = objects.getHeader(source);
        var input = input(stored.input());
        var basket = basket(stored.basket());
        if (selected(input, basket, stored.type()) || counterparts.stream().anyMatch(this::selected)) {
            var id = stored.identity();
            var declaration = plan.symbol(role).orElseThrow();
            var path = declaration instanceof RoleSymbol ? List.<DataLocation.Step>of(new DataLocation.Slot(plan.ref(role)))
                    : List.<DataLocation.Step>of();
            var data = new DataLocation(id.source().or(() -> input.header().source()), id.currentBasket(),
                    id.tid(), id.oid(), Optional.of(stored.type()), path);
            report.relationFinding(stored.type(), declaration, data, violation, complete, arguments);
        }
    }

    private boolean selected(ObjectHandle handle) {
        var stored = objects.getHeader(handle);
        return selected(input(stored.input()), basket(stored.basket()), stored.type());
    }

    private boolean selected(StoredValueCodec.StoredInput input, TransferEvent.StartBasket basket,
                             SymbolRef type) {
        return plan.subjects().selects(input.descriptor().role(), basket);
    }

    private StoredValueCodec.StoredInput input(long ordinal) {
        if (lastInput == null || lastInputOrdinal != ordinal) {
            lastInput = codec.decodeInput(metadata.get(DatasetValidationSession.metadataKey((byte) 2, ordinal))
                    .orElseThrow());
            lastInputOrdinal = ordinal;
        }
        return lastInput;
    }

    private TransferEvent.StartBasket basket(long ordinal) {
        return codec.decodeBasket(metadata.get(DatasetValidationSession.metadataKey((byte) 3, ordinal)).orElseThrow()).event();
    }

    private static List<RoleSlot> roles(ObjectDescriptor association) {
        return association.slots().stream().filter(RoleSlot.class::isInstance).map(RoleSlot.class::cast).toList();
    }
}
