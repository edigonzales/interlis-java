package guru.interlis.validation;

import guru.interlis.execution.CancellationToken;
import guru.interlis.transfer.TransferEvent;
import guru.interlis.transfer.TransferReader;
import guru.interlis.xtf24.Xtf24Reader;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static guru.interlis.validation.DatasetRuleTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class DatasetScopeIntegrationTest {
    private static final String OID = "71c7dbf0-3dbc-4b5c-aa11-888cbfb13676";

    @Test
    void viewsUseSelectedBasketsAndKeepTheSelectedRowDataLocation() {
        var plan = rootsPlan();
        assertTrue(rootReport(plan, "1", "").examples().isEmpty());
        assertTrue(rootReport(plan, "1", outsideBasket("0")).examples().isEmpty());
        var invalidView = rootReport(plan, "0", outsideBasket("0")).examples().stream()
                .filter(example -> example.code() == ValidationCode.MANDATORY_CONSTRAINT_FALSE).toList();
        assertEquals(1, invalidView.size());
        assertEquals("selected", invalidView.getFirst().data().basket().orElseThrow().value());
        assertEquals("subject", invalidView.getFirst().data().tid().orElseThrow().value());
    }

    @Test
    void setAndPercentageCoverageCountOnlySelectedBaskets() {
        var plan = rootsPlan();
        for (var report : List.of(rootReport(plan, "1", ""), rootReport(plan, "1", outsideBasket("0")),
                rootReport(plan, "1", outsideBasket("1")))) {
            assertEquals(1, report.inspectedObjects());
            var aggregates = report.coverage().datasetRules().stream().filter(rule ->
                    !plan.symbol(rule.rule().declaration().symbol()).orElseThrow().name().value().equals("Key")).toList();
            assertEquals(3, aggregates.size());
            assertTrue(aggregates.stream().allMatch(rule -> rule.candidates() == 1
                    && rule.outcome() == DatasetRuleCoverage.Outcome.SATISFIED));
        }
        var witness = rootReport(plan, "1", outsideBasket("1"));
        assertEquals(List.of(ValidationCode.DATASET_UNIQUE_DUPLICATE), codes(witness));
        assertEquals("outside-item", witness.examples().getFirst().relatedData().orElseThrow().tid().orElseThrow().value());
    }

    private static ValidationPlan rootsPlan() {
        var schema = ValidationPlannerTest.compileWithOriginImport("""
                INTERLIS 2.4;
                MODEL Origin AT "https://example.org" VERSION "1" =
                  TOPIC T =
                    CLASS Item =
                      amount: 0..10;
                      SET CONSTRAINT Implicit: INTERLIS.objectCount(ALL) == 1;
                      SET CONSTRAINT Explicit: INTERLIS.objectCount(ALL(Item)) == 1;
                      CONSTRAINT Fraction: >= 100% amount > 0;
                      UNIQUE Key: amount;
                    END Item;
                  END T;
                END Origin.
                MODEL Checks AT "https://example.org" VERSION "1" =
                  IMPORTS Origin;
                  TOPIC U EXTENDS Origin.T =
                    VIEW Result PROJECTION OF item~Item; =
                      amount := item->amount;
                      MANDATORY CONSTRAINT Pos: amount > 0;
                    END Result;
                  END U;
                END Checks.
                """);
        var transfer = ValidationPlannerTest.transfer(schema);
        return assertInstanceOf(ValidationPlanningResult.Ready.class,
                ValidationPlanner.plan(transfer, ValidationProfile.DATASET)).plan();
    }

    private static String outsideBasket(String amount) {
        return """
                <b:T i:bid="outside"><b:Item i:tid="outside-item"><b:amount>%s</b:amount></b:Item></b:T>
                """.formatted(amount);
    }

    private static ValidationReport rootReport(ValidationPlan plan, String amount, String outside) {
        var xml = """
                <i:transfer xmlns:i="http://www.interlis.ch/xtf/2.4/INTERLIS"
                  xmlns:m="http://www.interlis.ch/xtf/2.4/Checks" xmlns:b="http://www.interlis.ch/xtf/2.4/Origin">
                  <i:headersection><i:models><i:model>Checks</i:model><i:model>Origin</i:model></i:models></i:headersection>
                  <i:datasection>
                    <m:U i:bid="selected"><b:Item i:tid="subject"><b:amount>%s</b:amount></b:Item></m:U>
                    %s
                  </i:datasection>
                </i:transfer>
                """.formatted(amount, outside);
        var token = CancellationToken.none();
        try (var storage = new InMemoryValidationStorage();
             var run = DatasetValidator.session(plan, DatasetOptions.defaults(), storage);
             var reader = new Xtf24Reader(plan.transferPlan(), new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)))) {
            run.readInput(new InputDescriptor(new InputId("primary"), InputRole.PRIMARY), reader, token);
            return run.finish(token);
        }
    }

    @Test
    void combinesReferenceWitnessesGlobalUniquenessAndDifferentDeliveryScopes() {
        var plan = plan("""
                CLASS Target = OID AS INTERLIS.UUIDOID; END Target;
                CLASS Catalogue = code: TEXT*10; END Catalogue;
                STRUCTURE Pointer = target: REFERENCE TO (EXTERNAL) Target; END Pointer;
                CLASS Item =
                  code: TEXT*10;
                  pointer: Pointer;
                  UNIQUE code;
                  EXISTENCE CONSTRAINT code REQUIRED IN Catalogue:code;
                  SET CONSTRAINT INTERLIS.objectCount(ALL) == 1;
                END Item;
                """);
        var source = primary("subject", basket("source-basket", """
                <Item i:tid='source'><code>alpha</code><pointer><Pointer>
                  <target i:ref='%s'/>
                </Pointer></pointer></Item>
                """.formatted(OID)));
        var duplicate = "<Item i:tid='duplicate'><code>alpha</code></Item>";
        var support = reference("support", basket("support-basket", duplicate
                + "<Target i:tid='" + OID + "'/>"
                + "<Catalogue i:tid='witness'><code>alpha</code></Catalogue>"));
        var proved = validate(plan, DatasetScope.SUPPLIED_DATASET, source, support);
        assertEquals(List.of(ValidationCode.DATASET_UNIQUE_DUPLICATE), codes(proved));
        assertEquals(List.of("support", "support-basket", "duplicate", "2"), proved.examples().getFirst().arguments());
        assertEquals("source", proved.examples().getFirst().data().tid().orElseThrow().value());
        assertTrue(proved.coverage().checked().stream()
                .anyMatch(rule -> rule.family() == ValidationCoverage.RuleFamily.REFERENTIAL_INTEGRITY));
        assertEquals(0, proved.coverage().datasetRules().get(1).undecidedCandidates());
        assertEquals(1, proved.coverage().datasetRules().getLast().candidates());
        assertEquals(DatasetRuleCoverage.Outcome.SATISFIED, proved.coverage().datasetRules().getLast().outcome());

        var incompleteSupport = reference("support", basket("support-basket", duplicate));
        var open = validate(plan, DatasetScope.PARTIAL_DATASET, source, incompleteSupport);
        assertEquals(java.util.Optional.of(DatasetScope.PARTIAL_DATASET), open.datasetScope());
        assertEquals(List.of(ValidationCode.DATASET_UNIQUE_DUPLICATE), codes(open));
        assertTrue(open.coverage().missingRuntimeContext().stream()
                .anyMatch(rule -> rule.family() == ValidationCoverage.RuleFamily.REFERENTIAL_INTEGRITY));
        assertEquals(DatasetRuleCoverage.Outcome.UNDETERMINED, open.coverage().datasetRules().get(1).outcome());

        var closed = validate(plan, DatasetScope.SUPPLIED_DATASET, source, incompleteSupport);
        assertEquals(java.util.Optional.of(DatasetScope.SUPPLIED_DATASET), closed.datasetScope());
        assertEquals(List.of(ValidationCode.REFERENCE_TARGET_MISSING, ValidationCode.DATASET_UNIQUE_DUPLICATE,
                ValidationCode.EXISTENCE_TARGET_MISSING), codes(closed));
        assertEquals(DatasetRuleCoverage.Outcome.SATISFIED, closed.coverage().datasetRules().getLast().outcome());
    }

    @Test
    void keepsNestedReferenceChecksAndSuppliedScopeDistinctFromPartialDelivery() {
        var plan = plan("""
                CLASS Target = OID AS INTERLIS.UUIDOID; amount: 0..10; END Target;
                STRUCTURE Link =
                  peer: REFERENCE TO (EXTERNAL) Target;
                  MANDATORY CONSTRAINT TargetAmount: DEFINED(peer->amount) AND peer->amount >= 5;
                END Link;
                CLASS Item = link: Link; END Item;
                """);
        var source = primary("primary", basket("data", """
                <Item i:tid="item"><link><Link><peer i:ref="%s"/></Link></link></Item>
                """.formatted(OID)));
        var valid = reference("support", basket("reference", "<Target i:tid='" + OID + "'><amount>7</amount></Target>"));
        var invalid = reference("support", basket("reference", "<Target i:tid='" + OID + "'/>"));
        for (var scope : DatasetScope.values()) {
            var checked = validate(plan, scope, source, valid);
            assertTrue(checked.examples().isEmpty(), checked.examples().toString());
            assertEquals(ValidationCoverage.ConstraintStatus.CHECKED,
                    checked.coverage().constraints().getFirst().status());
            var falseConstraint = validate(plan, scope, source, invalid);
            assertEquals(List.of(ValidationCode.MANDATORY_CONSTRAINT_FALSE), codes(falseConstraint));
            var data = falseConstraint.examples().getFirst().data();
            assertEquals("item", data.tid().orElseThrow().value());
            assertEquals(1, data.path().size());
            var slot = assertInstanceOf(DataLocation.Slot.class, data.path().getFirst());
            assertEquals("link", plan.transferPlan().symbol(slot.symbol()).known().orElseThrow().name().value());
        }
        var partial = validate(plan, DatasetScope.PARTIAL_DATASET, source);
        assertTrue(partial.examples().isEmpty(), partial.examples().toString());
        assertEquals(ValidationCoverage.ConstraintStatus.MISSING_RUNTIME_CONTEXT,
                partial.coverage().constraints().getFirst().status());
        var supplied = validate(plan, DatasetScope.SUPPLIED_DATASET, source);
        assertEquals(List.of(ValidationCode.REFERENCE_TARGET_MISSING), codes(supplied));
    }

    @Test
    void diagnosesMalformedReferenceDataAndStillReadsOtherFieldsOfTheTarget() {
        var plan = plan("""
                CLASS Target =
                  OID AS INTERLIS.UUIDOID;
                  unreadable: 0..10;
                  usable: 0..10;
                  localOnly: 0..10;
                END Target;
                STRUCTURE Link =
                  peer: REFERENCE TO (EXTERNAL) Target;
                  MANDATORY CONSTRAINT Unreadable: peer->unreadable >= 5;
                  MANDATORY CONSTRAINT Usable: peer->usable == 7;
                END Link;
                CLASS Item = link: Link; END Item;
                """);
        var source = primary("primary", basket("data", """
                <Item i:tid="item"><link><Link><peer i:ref="%s"/></Link></link></Item>
                """.formatted(OID)));
        var reference = reference("support", basket("reference", """
                <Target i:tid="%s">
                  <unreadable>abc</unreadable><usable>7</usable><localOnly>99</localOnly>
                </Target>
                """.formatted(OID)));
        var checked = validate(plan, DatasetScope.SUPPLIED_DATASET, source, reference);
        assertEquals(1, checked.inspectedObjects());
        assertEquals(1, checked.detectedViolations());
        assertEquals(List.of(ValidationCode.MALFORMED_TRANSFER_VALUE), codes(checked));
        var location = checked.examples().getFirst().data();
        assertEquals(Optional.of(new InputId("support")), location.wire().orElseThrow().input());
        assertEquals("reference", location.basket().orElseThrow().value());
        assertEquals(OID, location.oid().orElseThrow().value());
        var slot = assertInstanceOf(DataLocation.Slot.class, location.path().getFirst());
        assertEquals("unreadable", plan.symbol(slot.symbol().symbol()).orElseThrow().name().value());
        assertTrue(checked.coverage().checked().stream().anyMatch(rule ->
                rule.family() == ValidationCoverage.RuleFamily.REFERENTIAL_INTEGRITY && rule.occurrences() == 1));
        assertEquals(List.of("Unreadable:INCOMPLETE_CONTEXT", "Usable:CHECKED"),
                checked.coverage().constraints().stream().map(rule ->
                        plan.symbol(rule.constraint().symbol()).orElseThrow().name().value() + ":" + rule.status()).toList());
    }

    @Test
    void keepsMissingTargetsOpenInAnIncompleteReferenceBasket() {
        var plan = plan("""
                CLASS Target = OID AS INTERLIS.UUIDOID; amount: 0..10; END Target;
                STRUCTURE Link =
                  peer: REFERENCE TO (EXTERNAL) Target;
                  MANDATORY CONSTRAINT TargetAmount: peer->amount >= 5;
                END Link;
                CLASS Item = link: Link; END Item;
                """);
        var source = primary("primary", basket("data", """
                <Item i:tid="item"><link><Link><peer i:ref="%s"/></Link></link></Item>
                """.formatted(OID)));
        var incomplete = """
                <Data i:bid="reference" i:consistency="INCOMPLETE">%s</Data>
                """;
        var missing = validate(plan, DatasetScope.SUPPLIED_DATASET, source,
                reference("support", incomplete.formatted("")));
        assertEquals(0, missing.detectedViolations(), missing.examples().toString());
        assertTrue(missing.coverage().missingRuntimeContext().stream()
                .anyMatch(rule -> rule.family() == ValidationCoverage.RuleFamily.REFERENTIAL_INTEGRITY));
        var pending = missing.coverage().constraints().getFirst();
        assertEquals(ValidationCoverage.ConstraintStatus.MISSING_RUNTIME_CONTEXT, pending.status());
        assertEquals(1, pending.occurrences());

        var known = validate(plan, DatasetScope.SUPPLIED_DATASET, source,
                reference("support", incomplete.formatted("""
                        <Target i:tid="%s"><amount>3</amount></Target>
                        """.formatted(OID))));
        assertEquals(List.of(ValidationCode.MANDATORY_CONSTRAINT_FALSE), codes(known));
        var checked = known.coverage().constraints().getFirst();
        assertEquals(pending.constraint(), checked.constraint());
        assertEquals(ValidationCoverage.ConstraintStatus.CHECKED, checked.status());
        assertEquals(1, checked.occurrences());

        var complete = validate(plan, DatasetScope.SUPPLIED_DATASET, source,
                reference("support", basket("reference", "")));
        assertEquals(List.of(ValidationCode.REFERENCE_TARGET_MISSING), codes(complete));
    }

    @Test
    void keepsMissingTargetsOpenWhenAReferenceObjectIsInconsistent() {
        var plan = plan("""
                CLASS Target = OID AS INTERLIS.UUIDOID; amount: 0..10; END Target;
                STRUCTURE Link =
                  peer: REFERENCE TO (EXTERNAL) Target;
                  MANDATORY CONSTRAINT TargetAmount: peer->amount >= 5;
                END Link;
                CLASS Item = link: Link; END Item;
                """);
        var source = basket("data", """
                <Item i:tid="item"><link><Link><peer i:ref="%s"/></Link></link></Item>
                """.formatted(OID));
        var unrelated = "4ec9c3b6-8ef7-4c96-a809-091cebd492b0";
        var closed = validateWithReferenceObject(plan, source, unrelated, TransferEvent.Consistency.COMPLETE);
        assertEquals(List.of(ValidationCode.REFERENCE_TARGET_MISSING), codes(closed));

        var open = validateWithReferenceObject(plan, source, unrelated, TransferEvent.Consistency.INCONSISTENT);
        assertEquals(0, open.detectedViolations(), open.examples().toString());
        assertTrue(open.coverage().missingRuntimeContext().stream()
                .anyMatch(rule -> rule.family() == ValidationCoverage.RuleFamily.REFERENTIAL_INTEGRITY));
        var pending = open.coverage().constraints().getFirst();
        assertEquals(ValidationCoverage.ConstraintStatus.MISSING_RUNTIME_CONTEXT, pending.status());
        assertEquals(1, pending.occurrences());

        var known = validateWithReferenceObject(plan, source, OID, TransferEvent.Consistency.INCONSISTENT);
        assertEquals(List.of(ValidationCode.MANDATORY_CONSTRAINT_FALSE), codes(known));
        var checked = known.coverage().constraints().getFirst();
        assertEquals(pending.constraint(), checked.constraint());
        assertEquals(ValidationCoverage.ConstraintStatus.CHECKED, checked.status());
        assertEquals(1, checked.occurrences());
    }

    private static ValidationReport validateWithReferenceObject(ValidationPlan plan, String source, String tid,
                                                               TransferEvent.Consistency consistency) {
        var token = CancellationToken.none();
        var support = basket("reference", "<Target i:tid='" + tid + "'><amount>3</amount></Target>");
        try (var storage = new InMemoryValidationStorage();
             var run = DatasetValidator.session(plan, DatasetOptions.defaults(), storage);
             var primary = reader(plan, source);
             var decoded = reader(plan, support);
             var reference = new TransferReader(plan.transferPlan()) {
                 @Override
                 protected Optional<TransferEvent> readEvent(CancellationToken cancellation) {
                     // XTF 2.4 carries consistency on baskets. Set the object status at the neutral boundary.
                     return decoded.readNext(cancellation).map(event -> event instanceof TransferEvent.ObjectEvent object
                             ? new TransferEvent.ObjectEvent(object.object(), object.operation(), consistency) : event);
                 }

                 @Override
                 protected void release() { }
             }) {
            run.readInput(new InputDescriptor(new InputId("primary"), InputRole.PRIMARY), primary, token);
            run.readInput(new InputDescriptor(new InputId("support"), InputRole.REFERENCE), reference, token);
            return run.finish(token);
        }
    }

    private static List<ValidationCode> codes(ValidationReport report) {
        return report.examples().stream().map(ValidationDiagnostic::code).toList();
    }
}
