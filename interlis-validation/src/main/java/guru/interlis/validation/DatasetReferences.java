package guru.interlis.validation;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.CollectionType;
import guru.interlis.model.GeometryType;
import guru.interlis.model.ReferenceType;
import guru.interlis.model.RoleSymbol;
import guru.interlis.model.Symbol;
import guru.interlis.model.SymbolId;
import guru.interlis.model.SymbolRef;
import guru.interlis.model.TypeDescriptor;
import guru.interlis.transfer.AttributeSlot;
import guru.interlis.transfer.ObjectDescriptor;
import guru.interlis.transfer.TransferIdentity;
import guru.interlis.transfer.TransferObject;
import guru.interlis.transfer.TransferSlot;
import guru.interlis.transfer.TransferValue;
import guru.interlis.transfer.TransferGeometry;
import guru.interlis.validation.ValidationSession.ValuePath;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Visits the retained values once all input identities are known. */
final class DatasetReferences {
    private final ValidationPlan plan;
    private final DatasetMetadata metadata;
    private final StoredValueCodec codec;
    private final DatasetObjectStore objects;
    private final boolean closedDelivery;
    private final ValidationSession report;
    private final ReferenceResolver resolver;
    private final IdentityIndex identities;
    private final RelationProjector relations;
    private final ValidationTable links;
    private final ValidationTable temporary;
    private long linkOrdinal;

    DatasetReferences(ValidationPlan plan, ValidationStorage storage, StoredValueCodec codec, DatasetMetadata metadata,
                      DatasetObjectStore objects, IdentityIndex identities, DatasetOptions options,
                      boolean completeDelivery, ValidationSession report) {
        this.plan = plan;
        this.metadata = metadata;
        this.codec = codec;
        this.objects = objects;
        this.closedDelivery = completeDelivery && options.scope() == DatasetScope.SUPPLIED_DATASET;
        this.report = report;
        this.resolver = new ReferenceResolver(plan, identities, objects, metadata);
        this.identities = identities;
        this.relations = new RelationProjector(plan);
        this.links = storage.table(StorageArea.LINKS);
        this.temporary = storage.table(StorageArea.TEMPORARY);
    }

    void check(boolean hasReferencesOrLinks, CancellationToken cancellation) {
        identities.checkStableCollisions(cancellation, this::identityConflict);
        if (!hasReferencesOrLinks) {
            return;
        }
        var path = new ArrayList<DataLocation.Step>();
        try (var cursor = objects.scan()) {
            for (var next = cursor.next(); next.isPresent(); next = cursor.next()) {
                cancellation.throwIfCancellationRequested();
                var entry = next.orElseThrow();
                var header = objects.decodeHeader(entry);
                if (header.projected()) {
                    continue;
                }
                var stored = objects.decodeRetained(entry, header);
                var basket = stored.context();
                var object = stored.event().object();
                var context = new Context(basket, object, cancellation);
                projectLinks(header.handle(), context);
                if (basket.selected()) {
                    fields(context, object.data(), path);
                }
            }
        }
    }

    private void identityConflict(ObjectHandle first, ObjectHandle duplicate) {
        var original = objects.getHeader(first);
        var stored = objects.getHeader(duplicate);
        var input = metadata.basket(stored.basket()).input();
        var identity = objects.identity(stored);
        var other = metadata.basket(original.basket()).input();
        var originalIdentity = objects.identity(original);
        report.identityConflict(stored.type(), identityLocation(stored.type(), identity, input),
                List.of(other.descriptor().id().value(), originalIdentity.currentBasket().value(),
                        input.descriptor().id().value(), identity.currentBasket().value()),
                identityLocation(original.type(), originalIdentity, other));
    }

    private static DataLocation identityLocation(SymbolRef type, TransferIdentity id,
                                                 StoredValueCodec.StoredInput input) {
        return new DataLocation(id.source().or(() -> input.header().source()), id.currentBasket(),
                id.tid(), id.oid(), Optional.of(type), List.of());
    }

    private void projectLinks(ObjectHandle handle, Context context) {
        var object = context.object();
        var basket = context.basket();
        var type = plan.transferPlan().object(object.type()).orElseThrow();
        if (type.kind() == guru.interlis.model.SymbolKind.ASSOCIATION) {
            storeLink(relations.standalone(handle, object.data()));
        }
        for (var field : object.data().values().entrySet()) {
            context.cancellation().throwIfCancellationRequested();
            var value = field.getValue();
            if (!(value instanceof TransferValue.Reference || value instanceof TransferValue.Structured
                    || value instanceof TransferValue.Malformed) || suppliedSlot(type, field.getKey()) != null) {
                continue;
            }
            var link = relations.embedded(handle, type, field.getKey(), value, basket.event());
            link.ifPresent(this::storeLink);
            if (link.isEmpty()) {
                // An unprojected link leaves relationship counts incomplete, independent of object identities.
                temporary.put(DatasetValidationSession.metadataKey((byte) 4, basket.handle().ordinal()), new byte[0]);
            }
            if (basket.selected() && value instanceof TransferValue.Reference reference) {
                var path = List.<DataLocation.Step>of(new DataLocation.Slot(field.getKey()));
                if (link.isEmpty()) {
                    var role = plan.symbol(field.getKey().symbol()).orElseThrow();
                    report.referenceResult(object, role, () -> location(context, path), ReferenceResolver.Missing.OPEN);
                } else {
                    for (var endpoint : link.orElseThrow().endpoints()) {
                        if (endpoint.supplied().orElse(null) instanceof TransferValue.Reference) {
                            var role = (RoleSymbol) plan.symbol(endpoint.role().symbol()).orElseThrow();
                            resolve(context, reference, role, role.targetRoots(), role.external(), path);
                        }
                    }
                }
            } else if (basket.selected() && value instanceof TransferValue.Malformed) {
                var role = plan.symbol(field.getKey().symbol()).orElseThrow();
                report.referenceResult(object, role, () -> location(context, List.of(new DataLocation.Slot(field.getKey()))),
                        ReferenceResolver.Missing.OPEN);
            }
        }
    }

    private static TransferSlot suppliedSlot(ObjectDescriptor descriptor, SymbolRef field) {
        for (var slot : descriptor.slots()) {
            if (slot.symbol().equals(field)) return slot;
        }
        return null;
    }

    private void storeLink(RelationProjector.Link link) {
        byte[] key = java.nio.ByteBuffer.allocate(Long.BYTES).putLong(++linkOrdinal).array();
        links.put(key, codec.encodeLink(link));
    }

    private void fields(Context context, TransferValue.Structured structured, ArrayList<DataLocation.Step> path) {
        var descriptor = plan.transferPlan().object(structured.type()).orElseThrow();
        for (var entry : structured.values().entrySet()) {
            context.cancellation().throwIfCancellationRequested();
            var value = entry.getValue();
            switch (value) {
                case TransferValue.Reference _, TransferValue.Malformed _, TransferValue.Structured _,
                        TransferValue.Repeated _, TransferGeometry _ -> { }
                default -> {
                    continue;
                }
            }
            var field = entry.getKey();
            var slot = suppliedSlot(descriptor, field);
            if (slot == null && (value instanceof TransferValue.Reference || value instanceof TransferValue.Malformed)) {
                continue;
            }
            var symbol = plan.symbol(field.symbol()).orElseThrow();
            var type = slot instanceof AttributeSlot attribute ? plan.effectiveType(attribute.declaredType().type())
                    : Optional.<TypeDescriptor>empty();
            path.add(new DataLocation.Slot(field));
            value(context, value, symbol, type, path);
            path.removeLast();
        }
    }

    private void value(Context context, TransferValue value, Symbol slot, Optional<TypeDescriptor> type,
                       ArrayList<DataLocation.Step> path) {
        context.cancellation().throwIfCancellationRequested();
        switch (value) {
            case TransferValue.Reference reference -> {
                if (slot instanceof RoleSymbol role) {
                    resolve(context, reference, slot, role.targetRoots(), role.external(), path);
                } else if (type.orElse(null) instanceof ReferenceType target) {
                    resolve(context, reference, slot, target.targetRoots(), target.external(), path);
                }
            }
            case TransferGeometry _, TransferValue.InvalidGeometry _ -> {
                if (type.orElse(null) instanceof GeometryType curve && curve.lineAttributes().isPresent()) {
                    var roots = curve.lineAttributes().stream().toList();
                    ValuePath parent = null;
                    for (var step : path) {
                        parent = new ValuePath(parent, step);
                    }
                    GeometryRules.lineAttributes(value, parent, context.cancellation()::throwIfCancellationRequested)
                            .forEach(line -> {
                                var child = plan.object(line.value().type());
                                if (child != null && plan.assignable(roots, child)) {
                                    fields(context, line.value(), new ArrayList<>(ValuePath.steps(line.path())));
                                }
                            });
                }
            }
            case TransferValue.Malformed ignored -> {
                if (slot instanceof RoleSymbol || type.orElse(null) instanceof ReferenceType) {
                    report.referenceResult(context.object(), slot, () -> location(context, path), ReferenceResolver.Missing.OPEN);
                }
            }
            case TransferValue.Structured structured -> fields(context, structured, path);
            case TransferValue.Repeated repeated -> {
                var element = type.filter(CollectionType.class::isInstance).map(CollectionType.class::cast)
                        .flatMap(collection -> plan.effectiveType(collection.elementType()));
                for (int i = 0; i < repeated.values().size(); i++) {
                    path.add(new DataLocation.Index(i + 1));
                    value(context, repeated.values().get(i), slot, element, path);
                    path.removeLast();
                }
            }
            default -> { }
        }
    }

    private void resolve(Context context, TransferValue.Reference reference, Symbol slot, List<SymbolId> roots,
                         boolean external, List<DataLocation.Step> path) {
        var basket = context.basket();
        var result = resolver.resolve(basket, reference, roots, external);
        if (result == ReferenceResolver.Missing.OPEN && (!external || closedDelivery)
                && metadata.basketClosed(basket.handle().ordinal())) {
            result = ReferenceResolver.Missing.CLOSED;
        }
        report.referenceResult(context.object(), slot, () -> location(context, path), result);
    }

    private static DataLocation location(Context context, List<DataLocation.Step> path) {
        var id = context.object().identity();
        return new DataLocation(id.source().or(() -> context.basket().input().header().source()),
                id.currentBasket(), id.tid(), id.oid(), Optional.of(context.object().type()), path);
    }

    private record Context(DatasetMetadata.Basket basket, TransferObject object, CancellationToken cancellation) { }
}
