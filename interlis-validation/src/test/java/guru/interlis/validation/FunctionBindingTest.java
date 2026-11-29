package guru.interlis.validation;

import guru.interlis.execution.CancellationReason;
import guru.interlis.execution.CancellationToken;
import guru.interlis.execution.OperationCancelledException;
import guru.interlis.model.CollectionKind;
import guru.interlis.model.FunctionSymbol;
import guru.interlis.model.QualifiedName;
import guru.interlis.transfer.TransferValue;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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
            context.consumeWork();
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
        try (var storage = new InMemoryValidationStorage(100, 100_000);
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
