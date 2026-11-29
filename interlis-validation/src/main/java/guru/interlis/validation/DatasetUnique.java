package guru.interlis.validation;

import guru.interlis.model.SymbolRef;
import guru.interlis.model.SymbolKind;
import guru.interlis.model.UniquenessConstraint;
import guru.interlis.validation.DatasetScopeStore.Scope;
import guru.interlis.transfer.TransferEvent;
import guru.interlis.transfer.TransferValue;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.Set;

import static guru.interlis.validation.DatasetScopeStore.Completeness.*;
import static guru.interlis.validation.DatasetRuleCoverage.ScopeKind.*;

final class DatasetUnique {
    private static final byte TAG = 4;
    private final DatasetRuleContext context;
    private final ValidationSession report;
    private final DatasetRulePlan rule;
    private final Map<SymbolRef, List<Binding>> byType;
    private final boolean basket;
    private final List<Binding> bindings;
    private final int ordinal;
    private final DatasetScopeStore scopes;
    private final RelationProjector relations;

    DatasetUnique(DatasetRuleContext context, ValidationSession report, List<DatasetRulePlan> equivalents,
                  int ordinal) {
        this.context = context;
        this.relations = new RelationProjector(context.plan);
        this.report = report;
        this.rule = equivalents.getFirst();
        this.basket = ((UniquenessConstraint) rule.declaration().definition()).basket();
        this.ordinal = ordinal;
        this.scopes = new DatasetScopeStore(context.temporary, ordinal);
        var byType = new LinkedHashMap<SymbolRef, List<Binding>>();
        var bindings = new ArrayList<Binding>();
        for (var equivalent : equivalents) {
            var definition = (UniquenessConstraint) equivalent.declaration().definition();
            var where = definition.where().flatMap(context::program);
            var fields = definition.keys().stream().flatMap(id -> context.program(id).stream()).toList();
            boolean supported = definition.where().isEmpty() == where.isEmpty() && !fields.isEmpty()
                    && fields.size() == definition.keys().size();
            var binding = new Binding(equivalent, where, fields, supported);
            bindings.add(binding);
            for (var type : equivalent.candidateTypes()) {
                byType.computeIfAbsent(type, ignored -> new ArrayList<>()).add(binding);
            }
        }
        this.byType = byType;
        this.bindings = List.copyOf(bindings);
    }

    private Optional<Binding> binding(DatasetRuleContext.Occurrence occurrence, SymbolRef type) {
        return byType.getOrDefault(type, List.of()).stream()
                .filter(binding -> context.candidate(binding.rule(), occurrence, type)).findFirst();
    }

    private Optional<RelationProjector.Link> embedded(DatasetRuleContext.Occurrence occurrence,
                                                       SymbolRef slot, TransferValue value) {
        return relations.embedded(occurrence.handle(),
                context.plan.object(occurrence.object().type()).descriptor(), slot, value, occurrence.basket());
    }

    List<DatasetRuleCoverage> check(Set<SymbolRef> deliveredTypes, boolean hasReferencesOrLinks) {
        boolean globalComplete = !basket && context.declaredComplete(rule.key().applicationRoot());
        for (var binding : bindings) {
            context.initializeScopes(binding.rule(), basket, (ordinal, completeness) -> {
                if (scopes.get(ordinal) == null) {
                    var counts = new DatasetScopeCounts();
                    counts.selected = true;
                    counts.unsupported = binding.supported() ? 0 : 1;
                    scopes.put(ordinal, new Scope(basket ? completeness : globalComplete ? CLOSED_DELIVERY : OPEN,
                            counts));
                }
            });
        }
        boolean hasAssociation = byType.keySet().stream().anyMatch(type ->
                context.plan.object(type).descriptor().kind() == SymbolKind.ASSOCIATION);
        if (!Collections.disjoint(byType.keySet(), deliveredTypes) || hasAssociation && hasReferencesOrLinks) {
            checkObjects(hasAssociation, globalComplete);
            reportDuplicates();
        }
        var coverage = new DatasetScopeCounts.Coverage();
        scopes.forScopes((ordinal, scope) -> {
            context.visit();
            coverage.add(scope.counts().coverage(rule.key(), basket ? BASKET : DATASET, scope.completeness()));
        });
        var reports = coverage.reports();
        return reports.isEmpty() ? List.of(new DatasetRuleCoverage(rule.key(), basket ? BASKET : DATASET,
                DatasetRuleCoverage.Outcome.NOT_APPLICABLE, 0, 0, 0, 0, 0)) : reports;
    }

    private void checkObjects(boolean hasAssociation, boolean globalComplete) {
        context.forUniqueObjects(occurrence -> {
            var root = occurrence.object().data();
            var frame = new EvaluationFrame(context.plan, root, occurrence.partial(), context::visit,
                    java.util.OptionalLong.empty(), context.cancellation())
                    .withDataset(new DatasetPathContext(context, occurrence));
            binding(occurrence, root.type()).ifPresent(binding -> {
                if (occurrence.stored().projected() && !context.plan.retention().supportsUnique(
                        binding.rule().key(), root.type())) {
                    throw new ValidationStreamException("Dataset UNIQUE requires a full payload");
                }
                inspect(occurrence, frame, -1, globalComplete, binding);
            });
            if (!hasAssociation || occurrence.stored().projected()) {
                return;
            }
            int field = 0;
            for (var entry : root.values().entrySet()) {
                context.visit();
                int index = field++;
                embedded(occurrence, entry.getKey(), entry.getValue()).ifPresent(link ->
                        binding(occurrence, link.association()).ifPresent(binding -> {
                            var payload = switch (entry.getValue()) {
                                case TransferValue.Structured structure -> structure;
                                default -> {
                                    var values = new LinkedHashMap<SymbolRef, TransferValue>();
                                    for (var endpoint : link.endpoints()) {
                                        endpoint.supplied().ifPresent(value -> values.put(endpoint.role(), value));
                                    }
                                    yield new TransferValue.Structured(link.association(), values);
                                }
                            };
                            var path = new DatasetPathContext(context, occurrence, payload, link);
                            inspect(occurrence, frame.withDataset(path).descend(root, payload),
                                    index, globalComplete, binding);
                        }));
            }
        });
    }

    private void inspect(DatasetRuleContext.Occurrence occurrence, EvaluationFrame frame, int field,
                         boolean globalComplete, Binding binding) {
        long scopeId = basket ? occurrence.stored().basket() : 0;
        var scope = scopes.get(scopeId);
        if (scope == null) {
            scope = new Scope(basket ? occurrence.basket().consistency() == TransferEvent.Consistency.COMPLETE
                    ? CLOSED_BY_TRANSFER : OPEN : globalComplete ? CLOSED_DELIVERY : OPEN, new DatasetScopeCounts());
            scopes.put(scopeId, scope);
        }
        var counts = scope.counts();
        counts.candidates++;
        counts.selected |= occurrence.selected();
        if (!binding.supported()) {
            counts.unsupported++;
            counts.undecided++;
        } else {
            observe(occurrence, frame, field, scopeId, counts, binding.where(), binding.fields());
        }
    }

    private void observe(DatasetRuleContext.Occurrence occurrence, EvaluationFrame frame, int slotIndex, long scope, DatasetScopeCounts counts,
                         Optional<ExpressionProgram> where, List<ExpressionProgram> fields) {
        if (where.isPresent()) {
            var filter = where.orElseThrow().evaluate(frame);
            switch (filter) {
                case EvaluationResult.UndefinedByData ignored -> { counts.evaluations++; return; }
                case EvaluationResult.Known known when known.value() instanceof TransferValue.BooleanValue bool -> {
                    if (!bool.value()) {
                        counts.evaluations++;
                        return;
                    }
                }
                default -> {
                    counts.undecided++;
                    if (filter == EvaluationResult.Unsupported.INSTANCE) {
                        counts.unsupported++;
                    }
                    return;
                }
            }
        }
        var semantics = context.semantics(occurrence);
        var parts = new ArrayList<CanonicalKey>();
        ValueSemantics.Gap issue = null;
        for (var field : fields) {
            var type = context.valueType(field, frame.current());
            var result = new ExpressionEvaluator(field).evaluateKey(frame);
            var keySemantics = result instanceof EvaluationResult.Known known && known.referenceOrigin().isPresent()
                    ? context.semantics(known.referenceOrigin().orElseThrow().occurrence()) : semantics;
            switch (keySemantics.key(result, type)) {
                case ValueSemantics.Gap.UNDEFINED -> { counts.evaluations++; return; }
                case ValueSemantics.Gap gap -> issue = gap;
                case ValueSemantics.Known known -> parts.add(known.key());
            }
        }
        if (issue != null) {
            counts.undecided++;
            if (issue == ValueSemantics.Gap.UNSUPPORTED) {
                counts.unsupportedValues++;
            }
            return;
        }
        counts.evaluations++;
        var key = context.indexKey(TAG, ordinal, scope, semantics.tuple(parts));
        long handle = occurrence.handle().ordinal();
        var value = context.keys.get(key).map(ByteBuffer::wrap);
        var group = value.map(Group::read).orElse(new Group(0, handle, 0, 0, -1));
        boolean select = group.selected() == 0 && occurrence.selected();
        var updated = new Group(group.size() + 1, group.first(), group.size() == 1 ? handle : group.second(),
                select ? handle : group.selected(), select ? slotIndex : group.selectedSlot());
        context.keys.put(key, updated.bytes());
    }

    private void reportDuplicates() {
        scopes.flush();
        byte[] lower = ByteBuffer.allocate(1 + Integer.BYTES).put(TAG).putInt(ordinal).array();
        byte[] upper = ByteBuffer.allocate(1 + Integer.BYTES).put(TAG).putInt(Math.incrementExact(ordinal)).array();
        try (var cursor = context.keys.scan(lower, Optional.of(upper))) {
            for (var next = cursor.next(); next.isPresent(); next = cursor.next()) {
                context.visit();
                var entry = next.orElseThrow();
                var group = Group.read(ByteBuffer.wrap(entry.value()));
                if (group.selected() == 0 || group.size() < 2) {
                    continue;
                }
                long scope = ByteBuffer.wrap(entry.key()).getLong(1 + Integer.BYTES);
                var selected = context.retainedOccurrence(new ObjectHandle(group.selected()));
                var witness = context.retainedOccurrence(new ObjectHandle(group.selected() == group.first()
                        ? group.second() : group.first()));
                var arguments = new ArrayList<>(witness.witness());
                arguments.add(Long.toString(group.size()));
                var scopeData = scopes.get(scope);
                if (scopeData == null) {
                    throw new ValidationStreamException("Unknown dataset uniqueness scope");
                }
                scopeData.counts().violations++;
                var type = selected.object().type();
                List<DataLocation.Step> path = List.of();
                if (group.selectedSlot() >= 0) {
                    var field = selected.object().data().values().entrySet().stream()
                            .skip(group.selectedSlot()).findFirst().orElseThrow();
                    type = embedded(selected, field.getKey(), field.getValue()).orElseThrow().association();
                    path = List.of(new DataLocation.Slot(field.getKey()));
                }
                report.datasetViolation(binding(selected, type).orElseThrow().rule().declaration(),
                        ValidationCode.DATASET_UNIQUE_DUPLICATE, selected.location(path), arguments,
                        witness.location(List.of()));
            }
        }
    }

    private record Binding(DatasetRulePlan rule, Optional<ExpressionProgram> where,
                           List<ExpressionProgram> fields, boolean supported) { }


    private record Group(long size, long first, long second, long selected, int selectedSlot) {
        static Group read(ByteBuffer value) {
            return new Group(value.getLong(), value.getLong(), value.getLong(), value.getLong(), value.getInt());
        }

        byte[] bytes() {
            return ByteBuffer.allocate(4 * Long.BYTES + Integer.BYTES).putLong(size).putLong(first).putLong(second).putLong(selected).putInt(selectedSlot).array();
        }
    }
}
