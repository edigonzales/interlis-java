package guru.interlis.validation;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.CollectionKind;
import guru.interlis.source.SourceId;
import guru.interlis.transfer.TransferEvent;
import guru.interlis.transfer.TransferIdentity;
import guru.interlis.transfer.TransferObject;
import guru.interlis.transfer.TransferReader;
import guru.interlis.transfer.TransferValue;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static guru.interlis.transfer.TransferEvent.BasketKind.FULL;
import static guru.interlis.transfer.TransferEvent.Consistency.COMPLETE;
import static guru.interlis.transfer.TransferIdentity.IdOrigin.SOURCE;
import static guru.interlis.validation.ValidationCode.MALFORMED_TRANSFER_VALUE;
import static guru.interlis.validation.ValidationCode.VALUE_OUT_OF_RANGE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class DatasetMalformedValueTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void reportsMalformedDescendantsOfIncompatibleLocalContainers(boolean rounding) {
        var dataset = DatasetRuleTestSupport.plan("""
                CLASS Item =
                  unreadable: MANDATORY 0..10;
                  amount: MANDATORY 0..10;
                END Item;
                """);
        var local = assertInstanceOf(ValidationPlanningResult.Ready.class,
                ValidationPlanner.plan(dataset.transferPlan())).plan();
        var malformed = new TransferValue.Invalid("abc", "Invalid decimal lexeme", 21, 14);
        var values = new TransferValue.Repeated(CollectionKind.LIST, List.of(malformed, malformed));
        var amount = new TransferValue.NumberValue("99", BigDecimal.valueOf(99));
        try (var input = reader(local, new InputId("delivery"), List.of(List.of(values, amount)))) {
            var report = LocalValidator.validate(local, input, new ValidationOptions(10, rounding),
                    CancellationToken.none());
            assertEquals(1, report.inspectedObjects());
            var findings = report.examples().stream()
                    .filter(example -> example.code() == MALFORMED_TRANSFER_VALUE).toList();
            assertEquals(List.of(new DataLocation.Index(1), new DataLocation.Index(2)),
                    findings.stream().map(example -> example.data().path().getLast()).toList());
            assertEquals(report.examples().subList(0, 2), findings);
            assertEquals(1, report.examples().stream().filter(example -> example.code() == VALUE_OUT_OF_RANGE).count());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 10})
    void countsEachDeliveredOccurrenceBeforeRetentionWithBoundedExamples(int maxExamples) {
        var plan = DatasetRuleTestSupport.plan("""
                CLASS Item =
                  unreadable: MANDATORY 0..10;
                  amount: MANDATORY 0..10;
                END Item;
                """);
        var malformed = new TransferValue.Invalid("abc", "Invalid decimal lexeme", 21, 14);
        var large = new TransferValue.NumberValue("99", BigDecimal.valueOf(99));
        var one = new TransferValue.NumberValue("1", BigDecimal.ONE);
        var token = CancellationToken.none();
        var options = new DatasetOptions(new ValidationOptions(maxExamples, true), DatasetScope.SUPPLIED_DATASET);
        var referenceInput = new InputId("catalogue");
        var primaryInput = new InputId("delivery");
        try (var storage = new InMemoryValidationStorage();
             var session = DatasetValidator.session(plan, options, storage);
             var reference = reader(plan, referenceInput, List.of(List.of(malformed, large)));
             var primary = reader(plan, primaryInput, List.of(List.of(malformed, large), List.of(one, one)))) {
            session.readInput(new InputDescriptor(referenceInput, InputRole.REFERENCE), reference, token);
            assertEquals(1, session.findings().detectedViolations());
            session.readInput(new InputDescriptor(primaryInput, InputRole.PRIMARY), primary, token);
            var report = session.finish(token);
            assertEquals(2, report.inspectedObjects());
            assertEquals(3, report.detectedViolations());
            assertEquals(maxExamples == 1 ? List.of(MALFORMED_TRANSFER_VALUE)
                            : List.of(MALFORMED_TRANSFER_VALUE, MALFORMED_TRANSFER_VALUE, VALUE_OUT_OF_RANGE),
                    report.examples().stream().map(ValidationDiagnostic::code).toList());
            var slot = new DataLocation.Slot(plan.transferPlan().object(DatasetRuleTestSupport.type(plan, "Item"))
                    .orElseThrow().slots().getFirst().symbol());
            assertLocation(report.examples().getFirst(), referenceInput, slot);
            if (maxExamples > 1) {
                assertLocation(report.examples().get(1), primaryInput, slot);
            }
        }
    }

    private static void assertLocation(ValidationDiagnostic diagnostic, InputId input, DataLocation.Slot slot) {
        var location = diagnostic.data();
        assertEquals(Optional.of(new SourceId("test://" + input.value())), location.source());
        assertEquals(input.value() + "-basket", location.basket().orElseThrow().value());
        assertEquals("item-1", location.tid().orElseThrow().value());
        assertEquals(List.of(slot), location.path());
        assertEquals(Optional.of(new DataLocation.WireLocation(Optional.of(input), 21, 14, Optional.empty())),
                location.wire());
        assertEquals(List.of("Invalid decimal lexeme", "abc"), diagnostic.arguments());
    }

    private static TransferReader reader(ValidationPlan plan, InputId input, List<List<TransferValue>> rows) {
        var model = plan.transferPlan().model(plan.rootModels().getFirst()).orElseThrow();
        var type = plan.transferPlan().object(DatasetRuleTestSupport.type(plan, "Item")).orElseThrow();
        var basket = new TransferIdentity.BasketId(input.value() + "-basket", SOURCE);
        var events = new ArrayList<TransferEvent>();
        events.add(new TransferEvent.StartTransfer(Optional.of(new SourceId("test://" + input.value())),
                Optional.empty(), Optional.empty(), List.of(new TransferEvent.ModelDeclaration(
                        model.symbol(), model.languageVersion(), Optional.empty(), Optional.empty()))));
        events.add(new TransferEvent.StartBasket(basket, model.topics().getFirst(), List.of(), FULL, COMPLETE,
                Optional.empty(), Optional.empty(), Optional.empty(), List.of()));
        for (int i = 0; i < rows.size(); i++) {
            var identity = new TransferIdentity(basket, Optional.empty(),
                    Optional.of(new TransferIdentity.TransferId("item-" + (i + 1), SOURCE)),
                    Optional.empty(), Optional.empty());
            var fields = new TransferValue.Structured(type.symbol(), Map.of(
                    type.slots().getFirst().symbol(), rows.get(i).getFirst(),
                    type.slots().getLast().symbol(), rows.get(i).getLast()));
            events.add(new TransferEvent.ObjectEvent(new TransferObject(identity, fields), Optional.empty(), COMPLETE));
        }
        events.add(new TransferEvent.EndBasket(basket));
        events.add(new TransferEvent.EndTransfer());
        var cursor = events.iterator();
        return new TransferReader(plan.transferPlan()) {
            @Override protected Optional<TransferEvent> readEvent(CancellationToken cancellation) {
                return cursor.hasNext() ? Optional.of(cursor.next()) : Optional.empty();
            }

            @Override protected void release() { }
        };
    }
}
