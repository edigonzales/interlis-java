package guru.interlis.validation;

import guru.interlis.execution.CancellationReason;
import guru.interlis.execution.CancellationToken;
import guru.interlis.execution.OperationCancelledException;
import guru.interlis.model.CollectionKind;
import guru.interlis.model.FunctionSymbol;
import guru.interlis.model.QualifiedName;
import guru.interlis.model.SymbolRef;
import guru.interlis.transfer.TransferIdentity;
import guru.interlis.transfer.TransferValue;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static guru.interlis.validation.DatasetRuleTestSupport.*;
import static guru.interlis.validation.ValidationPlannerTest.compile;
import static guru.interlis.validation.ValidationPlannerTest.transfer;
import static org.junit.jupiter.api.Assertions.*;

class FunctionBindingTest {
    private static final String MODEL = """
            INTERLIS 2.4;
            MODEL Checks (en) AT "https://example.org/checks" VERSION "1" =
              FUNCTION len(text: TEXT): MANDATORY NUMERIC;
              TOPIC Data =
                CLASS Item =
                  label: TEXT;
                  MANDATORY CONSTRAINT INTERLIS.len(label) == 1 AND Checks.len(label) == 2;
                END Item;
              END Data;
            END Checks.
            """;

    @Test
    void distinguishesShadowFromStandardAndKeepsMissingProviderVisible() {
        var unsupported = report(plan(null));
        assertEquals(1, unsupported.coverage().notChecked().size());
        assertEquals(0, unsupported.detectedViolations());
        var bound = report(plan((arguments, context, cancellation) -> {
            context.checkpoint();
            assertEquals(List.of(new TransferValue.Text("x")), arguments);
            return new TransferValue.NumberValue("2", BigDecimal.valueOf(2));
        }));
        assertTrue(bound.coverage().notChecked().isEmpty());
        assertEquals(0, bound.detectedViolations());
        assertEquals(ValidationCoverage.ConstraintStatus.CHECKED, bound.coverage().constraints().getFirst().status());
    }

    @Test
    void invokesHostPredicatesInUniqueRuleOrder() {
        var calls = new ArrayList<String>();
        var plan = plan("""
                INTERLIS 2.4;
                MODEL Checks (en) AT "https://example.org/checks" VERSION "1" =
                  FUNCTION includeValue(value: TEXT): MANDATORY BOOLEAN;
                  TOPIC Data =
                    CLASS Item =
                      label: TEXT*20;
                      serial: TEXT*20;
                      UNIQUE ByLabel: WHERE includeValue(label): label;
                      UNIQUE BySerial: WHERE includeValue(serial): serial;
                    END Item;
                  END Data;
                END Checks.
                """, "includeValue", (arguments, context, cancellation) -> {
            calls.add(assertInstanceOf(TransferValue.Text.class, arguments.getFirst()).value());
            return new TransferValue.BooleanValue(true);
        });
        var report = validate(plan, DatasetScope.SUPPLIED_DATASET, primary("delivery", basket("data", """
                <Item i:tid='first'><label>label-a</label><serial>serial-a</serial></Item>
                <Item i:tid='second'><label>label-b</label><serial>serial-b</serial></Item>
                """)));

        assertEquals(List.of("label-a", "label-b", "serial-a", "serial-b"), calls);
        assertEquals(0, report.detectedViolations());
        assertEquals(List.of(2L, 2L), report.coverage().datasetRules().stream()
                .map(DatasetRuleCoverage::evaluations).toList());
    }

    @Test
    void rejectsWrongTypeAndMandatoryUndefinedAndPropagatesTechnicalFailures() {
        assertThrows(FunctionEvaluationException.class,
                () -> report(plan((args, context, cancellation) -> new TransferValue.Text("2"))));
        assertThrows(FunctionEvaluationException.class,
                () -> report(plan((args, context, cancellation) -> TransferValue.Undefined.INSTANCE)));
        var broken = new IllegalStateException("provider broke");
        assertSame(broken, assertThrows(FunctionEvaluationException.class, () -> report(
                plan((args, context, cancellation) -> { throw broken; }))).getCause());
        assertThrows(OperationCancelledException.class, () -> report(plan((args, context, cancellation) -> {
            throw new OperationCancelledException(CancellationReason.USER_REQUESTED);
        })));
    }

    @Test
    void doesNotInvokeHostFunctionWithAnUnusableNestedField() {
        var plan = plan("""
                INTERLIS 2.4;
                MODEL Checks (en) AT "https://example.org/checks" VERSION "1" =
                  STRUCTURE Part = amount: 0..10; END Part;
                  FUNCTION estimate(parts: BAG OF Part): MANDATORY NUMERIC;
                  TOPIC Data =
                    CLASS Item =
                      parts: BAG OF Part;
                      MANDATORY CONSTRAINT INTERLIS.elementCount(parts) == 1;
                      MANDATORY CONSTRAINT estimate(parts) > 0;
                    END Item;
                  END Data;
                END Checks.
                """, "estimate", (args, context, cancellation) -> fail("Host received an unusable field"));
        var part = singleField(plan, "Part", new TransferValue.Invalid("abc", "Invalid number", -1, -1));
        var item = singleField(plan, "Item", new TransferValue.Repeated(CollectionKind.BAG, List.of(part)));
        var token = CancellationToken.none();
        try (var storage = new InMemoryValidationStorage();
             var run = DatasetValidator.session(plan, DatasetOptions.defaults(), storage);
             var reader = neutralReader(plan, "data", item)) {
            run.readInput(new InputDescriptor(new InputId("primary"), InputRole.PRIMARY), reader, token);
            var report = run.finish(token);
            assertEquals(1, report.detectedViolations());
            assertEquals(ValidationCode.MALFORMED_TRANSFER_VALUE, report.examples().getFirst().code());
            assertEquals(List.of(ValidationCoverage.ConstraintStatus.CHECKED, ValidationCoverage.ConstraintStatus.INCOMPLETE_CONTEXT),
                    report.coverage().constraints().stream().map(ValidationCoverage.ConstraintCount::status).toList());
        }
    }

    @Test
    void roundsAndStoresDeepNeutralTreesForADeferredHostFunction() {
        int levels = 420;
        var calls = new AtomicInteger();
        var plan = plan("""
                INTERLIS 2.4;
                MODEL Checks (en) AT "https://example.org/checks" VERSION "1" =
                  STRUCTURE Node =
                    amount: 0.00..10.00;
                    children: LIST {0..1} OF Node;
                  END Node;
                  FUNCTION equalTrees(left: Node; right: Node): MANDATORY BOOLEAN;
                  TOPIC Data =
                    CLASS Target = tree: Node; END Target;
                    CLASS Item =
                      tree: Node;
                      target: REFERENCE TO Target;
                      MANDATORY CONSTRAINT equalTrees(tree, target->tree);
                    END Item;
                  END Data;
                END Checks.
                """, "equalTrees", (values, context, cancellation) -> {
            calls.incrementAndGet();
            var left = deepAmount(values.get(0), levels, cancellation);
            var right = deepAmount(values.get(1), levels, cancellation);
            return new TransferValue.BooleanValue(left.exactValue().compareTo(right.exactValue()) == 0);
        });
        var node = type(plan, "Node");
        var amount = plan.object(node).fields().get(0).slot().symbol();
        var children = plan.object(node).fields().get(1).slot().symbol();
        var first = deepTree(node, amount, children, levels, "1.235");
        var second = deepTree(node, amount, children, levels, "1.24");
        var distinct = deepTree(node, amount, children, levels, "1.23");
        var item = type(plan, "Item");
        var treeSlot = plan.object(item).fields().get(0).slot().symbol();
        var targetSlot = plan.object(item).fields().get(1).slot().symbol();
        var reference = new TransferValue.Reference(
                new TransferIdentity.TransferId("row3", TransferIdentity.IdOrigin.SOURCE),
                Optional.empty(), false, Optional.empty());
        var token = CancellationToken.none();
        try (var storage = new InMemoryValidationStorage();
             var run = DatasetValidator.session(plan, DatasetOptions.defaults(), storage);
             var reader = neutralReader(plan, "deep", new TransferValue.Structured(item, Map.of(
                             treeSlot, first, targetSlot, reference)),
                     new TransferValue.Structured(item, Map.of(treeSlot, distinct, targetSlot, reference)),
                     singleField(plan, "Target", second))) {
            run.readInput(new InputDescriptor(new InputId("deep"), InputRole.PRIMARY), reader, token);
            var objects = objectStore(plan, storage);
            try (var cursor = objects.scan()) {
                var row = cursor.next().orElseThrow();
                var retained = objects.decodeRetained(row, objects.decodeHeader(row)).event().object().data();
                var current = assertInstanceOf(TransferValue.Structured.class, retained.value(treeSlot).orElseThrow());
                for (int i = 0; i < levels; i++) {
                    var list = assertInstanceOf(TransferValue.Repeated.class, current.value(children).orElseThrow());
                    current = assertInstanceOf(TransferValue.Structured.class, list.values().getFirst());
                }
                assertEquals(new TransferValue.NumberValue("1.24", new BigDecimal("1.24")),
                        current.value(amount).orElseThrow());
            }
            assertEquals(0, calls.get());
            var report = run.finish(token);
            assertEquals(2, calls.get());
            assertEquals(3, report.inspectedObjects());
            assertEquals(1, report.detectedViolations());
            assertEquals(ValidationCode.MANDATORY_CONSTRAINT_FALSE, report.examples().getFirst().code());
            assertEquals("row2", report.examples().getFirst().data().tid().orElseThrow().value());
            assertEquals(3, report.coverage().checked().stream().filter(rule -> rule.slot().equals(amount)
                    && rule.family() == ValidationCoverage.RuleFamily.VALUE_RANGE)
                    .mapToLong(ValidationCoverage.RuleCount::occurrences).sum());
        }

        var treeType = plan.effectiveType(plan.object(item).fields().getFirst().slot().effectiveType().type())
                .orElseThrow();
        var keys = ValueSemantics.local(plan, false, token::throwIfCancellationRequested);
        assertNotEquals(keys.key(new EvaluationResult.Known(first), treeType),
                keys.key(new EvaluationResult.Known(second), treeType));
        assertEquals(keys.key(new EvaluationResult.Known(second), treeType),
                keys.key(new EvaluationResult.Known(deepTree(node, amount, children, levels, "1.240")), treeType));

        var codec = new StoredValueCodec(plan);
        var unrounded = codec.encode(first);
        var visited = new AtomicInteger();
        codec.cancellation(() -> visited.incrementAndGet() > levels);
        assertThrows(OperationCancelledException.class, () -> codec.encode(first));
        visited.set(0);
        assertThrows(OperationCancelledException.class, () -> codec.decode(unrounded));
        codec.cancellation(token);
        assertArrayEquals(unrounded, codec.encode(codec.decode(unrounded)));
    }

    private static TransferValue.Structured deepTree(SymbolRef node, SymbolRef amount, SymbolRef children,
                                                      int levels, String lexical) {
        var value = new TransferValue.Structured(node,
                Map.of(amount, new TransferValue.NumberValue(lexical, new BigDecimal(lexical))));
        for (int i = 0; i < levels; i++) {
            value = new TransferValue.Structured(node,
                    Map.of(children, new TransferValue.Repeated(CollectionKind.LIST, List.of(value))));
        }
        return value;
    }

    private static TransferValue.NumberValue deepAmount(TransferValue value, int levels,
                                                         CancellationToken cancellation) {
        for (int i = 0; i < levels; i++) {
            cancellation.throwIfCancellationRequested();
            var node = assertInstanceOf(TransferValue.Structured.class, value);
            var list = assertInstanceOf(TransferValue.Repeated.class, node.values().values().iterator().next());
            value = list.values().getFirst();
        }
        var leaf = assertInstanceOf(TransferValue.Structured.class, value);
        return assertInstanceOf(TransferValue.NumberValue.class, leaf.values().values().iterator().next());
    }

    private static ValidationPlan plan(ValidationFunction implementation) {
        return plan(MODEL, "len", implementation);
    }

    private static ValidationPlan plan(String model, String name, ValidationFunction implementation) {
        var schema = compile(model);
        var ref = schema.queries().findQualifiedName(QualifiedName.of("Checks", name)).getFirst();
        var signature = (FunctionSymbol) schema.queries().symbol(ref).known().orElseThrow();
        var bindings = implementation == null ? RuntimeBindings.empty()
                : new RuntimeBindings(Map.of(), Map.of(ref, new FunctionBinding(signature, "host." + name, "1", implementation)));
        return assertInstanceOf(ValidationPlanningResult.Ready.class,
                ValidationPlanner.plan(transfer(schema), ValidationProfile.DATASET, bindings)).plan();
    }

    private static ValidationReport report(ValidationPlan plan) {
        return validate(plan, DatasetScope.SUPPLIED_DATASET, primary("p", basket("basket",
                "<Item i:tid='item'><label>x</label></Item>")));
    }
}
