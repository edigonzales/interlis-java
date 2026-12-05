package guru.interlis.validation;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.SymbolRef;
import guru.interlis.transfer.TransferEvent;
import guru.interlis.transfer.TransferPlan;
import guru.interlis.transfer.TransferReader;
import guru.interlis.xtf23.Xtf23Reader;
import guru.interlis.xtf24.Xtf24Reader;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static guru.interlis.validation.ValidationCode.DATASET_UNIQUE_DUPLICATE;
import static guru.interlis.validation.ValidationCode.INVALID_TEMPORAL_VALUE;
import static guru.interlis.validation.ValidationCode.MALFORMED_TRANSFER_VALUE;
import static guru.interlis.validation.ValidationCode.MANDATORY_CONSTRAINT_FALSE;
import static guru.interlis.validation.ValidationCode.REFERENCE_TARGET_MISSING;
import static guru.interlis.validation.ValidationCode.REQUIRED_VALUE_MISSING;
import static guru.interlis.validation.ValidationCode.SET_CONSTRAINT_FALSE;
import static guru.interlis.validation.ValidationCode.VALUE_OUT_OF_RANGE;
import static guru.interlis.validation.ValidationPlannerTest.compile;
import static guru.interlis.validation.ValidationPlannerTest.transfer;
import static org.junit.jupiter.api.Assertions.*;

class XtfDatasetIntegrationTest {
    @ParameterizedTest
    @CsvSource({
            "2.3, 1, 1.1, 1.2", "2.4, 1, 1.1, 1.2",
            "2.3, 2, 1.5, 1.6", "2.4, 2, 1.5, 1.6",
            "2.3, -1, -1.5, -1.4", "2.4, -1, -1.5, -1.4"
    })
    void usesTheEffectiveRasterForStoredUniqueKeys(String version, String exactValue, String first, String second) {
        var plan = DatasetRuleTestSupport.plan(version, """
                CLASS Item =
                  value : -0.9e1..0.9e2;
                  exact : 0.1e-1..0.9e0;
                  UNIQUE value;
                END Item;
                """);
        var token = CancellationToken.none();
        byte[] exactKey = null;
        for (var input : List.of(List.of(exactValue, exactValue), List.of(first, second))) {
            var basket = version.equals("2.3") ? "Checks.Data" : "Data";
            var type = version.equals("2.3") ? "Checks.Data.Item" : "Item";
            var bid = version.equals("2.3") ? "BID" : "i:bid";
            var tid = version.equals("2.3") ? "TID" : "i:tid";
            var data = """
                    <%1$s %2$s="b">
                      <%3$s %4$s="first"><value>%5$s</value><exact>0.2e-1</exact></%3$s>
                      <%3$s %4$s="second"><value>%6$s</value><exact>0.2e-1</exact></%3$s>
                    </%1$s>
                    """.formatted(basket, bid, type, tid, input.getFirst(), input.getLast());
            for (boolean rounding : List.of(false, true)) {
                boolean duplicate = rounding || input.getFirst().equals(input.getLast());
                var options = new DatasetOptions(ValidationOptions.defaults().withNumericRounding(rounding), DatasetScope.SUPPLIED_DATASET);
                try (var storage = new InMemoryValidationStorage();
                     var session = DatasetValidator.session(plan, options, storage);
                     var reader = DatasetRuleTestSupport.reader(plan, data)) {
                    session.readInput(new InputDescriptor(new InputId("primary"), InputRole.PRIMARY), reader, token);
                    assertTrue(reader.readNext(token).isEmpty());
                    var report = session.finish(token);
                    assertEquals(2, report.inspectedObjects());
                    assertEquals(duplicate ? List.of(DATASET_UNIQUE_DUPLICATE) : List.of(),
                            report.examples().stream().map(ValidationDiagnostic::code).toList());
                    var coverage = report.coverage().datasetRules().getFirst();
                    assertEquals(2, coverage.candidates());
                    assertEquals(2, coverage.evaluations());
                    try (var keys = storage.table(StorageArea.RULE_KEYS).scan(new byte[0], Optional.empty())) {
                        var key = keys.next().orElseThrow().key();
                        if (exactKey == null) {
                            exactKey = key;
                        }
                        if (duplicate) {
                            assertArrayEquals(exactKey, key);
                            assertTrue(keys.next().isEmpty());
                            var diagnostic = report.examples().getFirst();
                            assertEquals("first", diagnostic.data().tid().orElseThrow().value());
                            assertEquals(List.of("primary", "b", "second", "2"), diagnostic.arguments());
                        } else {
                            assertFalse(java.util.Arrays.equals(exactKey, key));
                            assertTrue(keys.next().isPresent());
                            assertTrue(keys.next().isEmpty());
                        }
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"Coarse, true", "Fine, false"})
    void usesEachBasketsScaledGenericCoordinateInTheStoredUniqueKey(String binding, boolean duplicate) {
        var schema = compile("""
                INTERLIS 2.4;
                MODEL Checks (en) AT "https://example.org/checks" VERSION "1" =
                  DOMAIN G (GENERIC) = COORD NUMERIC, NUMERIC;
                         Coarse = COORD 0.00e1..0.10e2, 0.00e1..0.10e2;
                         Fine = COORD 0.000e1..0.100e2, 0.000e1..0.100e2;
                  CONTEXT Choice = G = Coarse OR Fine;
                  TOPIC Data =
                    DEFERRED GENERICS G;
                    CLASS Item = point : G; UNIQUE point; END Item;
                  END Data;
                END Checks.
                """);
        var plan = assertInstanceOf(ValidationPlanningResult.Ready.class,
                ValidationPlanner.plan(transfer(schema), ValidationProfile.DATASET)).plan();
        var token = CancellationToken.none();
        var data = """
                <Data i:bid="one" i:domains="Checks.G=Checks.%s">
                  <Item i:tid="first"><point><g:coord><g:c1>1.24</g:c1><g:c2>4</g:c2></g:coord></point></Item>
                </Data>
                <Data i:bid="two" i:domains="Checks.G=Checks.Fine">
                  <Item i:tid="second"><point><g:coord><g:c1>1.20</g:c1><g:c2>4</g:c2></g:coord></point></Item>
                </Data>
                """.formatted(binding);
        try (var storage = new InMemoryValidationStorage();
             var session = DatasetValidator.session(plan, DatasetOptions.defaults(), storage);
             var reader = DatasetRuleTestSupport.reader(plan, data)) {
            session.readInput(new InputDescriptor(new InputId("primary"), InputRole.PRIMARY), reader, token);
            var report = session.finish(token);
            assertEquals(2, report.inspectedObjects());
            assertEquals(duplicate ? List.of(DATASET_UNIQUE_DUPLICATE) : List.of(),
                    report.examples().stream().map(ValidationDiagnostic::code).toList());
            assertEquals(2, report.coverage().datasetRules().getFirst().evaluations());
            try (var keys = storage.table(StorageArea.RULE_KEYS).scan(new byte[0], Optional.empty())) {
                assertTrue(keys.next().isPresent());
                assertEquals(!duplicate, keys.next().isPresent());
                if (!duplicate) {
                    assertTrue(keys.next().isEmpty());
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"23", "24"})
    void distinguishesForwardReferenceDuplicateAndMissingTarget(String version) throws IOException {
        var fixture = fixture(version);
        var valid = fixture.validate("valid");
        assertEquals(0, valid.detectedViolations(), valid.examples().toString());
        assertEquals(2, valid.inspectedObjects());
        assertTrue(valid.coverage().checked().stream()
                .anyMatch(rule -> rule.family() == ValidationCoverage.RuleFamily.REFERENTIAL_INTEGRITY));

        var duplicate = fixture.validate("duplicate");
        assertEquals(1, duplicate.detectedViolations());
        var group = duplicate.examples().getFirst();
        assertEquals(DATASET_UNIQUE_DUPLICATE, group.code());
        assertEquals(List.of("duplicate", "second-basket", "second", "2"), group.arguments());
        assertEquals("first-basket", group.data().basket().orElseThrow().value());
        assertTrue(group.rule().range().isPresent());

        var missing = fixture.validate("missing-target");
        assertEquals(1, missing.detectedViolations());
        var target = missing.examples().getFirst();
        assertEquals(REFERENCE_TARGET_MISSING, target.code());
        assertEquals("dangling", target.data().tid().orElseThrow().value());
        assertInstanceOf(DataLocation.Slot.class, target.data().path().getFirst());
        assertTrue(target.rule().range().isPresent());
    }

    @ParameterizedTest
    @ValueSource(strings = {"23", "24"})
    void varyingInputOrderPreservesRuleCountsAndSemantics(String version) throws IOException {
        var fixture = fixture(version);
        var first = fixture.validate("duplicate", "missing-target");
        var second = fixture.validate("missing-target", "duplicate");
        assertEquals(first.detectedViolations(), second.detectedViolations());
        assertEquals(first.examples(), second.examples());
        assertEquals(first.coverage().datasetRules(), second.coverage().datasetRules());
        assertEquals(2, first.detectedViolations());
    }

    @ParameterizedTest
    @ValueSource(strings = {"23", "24"})
    void checksLaterValuesObjectsAndBasketsAfterMalformedScalars(String version) throws IOException {
        var plan = DatasetRuleTestSupport.plan("2." + version.charAt(1), """
                STRUCTURE Child =
                  level : MANDATORY 0..10;
                  sibling : 0..10;
                END Child;
                CLASS Item =
                  amount : MANDATORY 0..10;
                  active : BOOLEAN;
                  colour : (red, blue);
                  later : 0..10;
                  children : LIST {0..3} OF Child;
                  day : INTERLIS.XMLDate;
                  time : INTERLIS.XMLTime;
                  stamp : INTERLIS.XMLDateTime;
                  MANDATORY CONSTRAINT amount >= 0;
                  MANDATORY CONSTRAINT NOT (DEFINED(children)) OR
                      (INTERLIS.elementCount(children) == 3 AND children[3]->level == 3);
                  MANDATORY CONSTRAINT NOT (DEFINED(children)) OR children[2]->level >= 0;
                  UNIQUE amount;
                END Item;
                """);
        var fixture = new Fixture(version, plan.transferPlan(), plan);
        var report = fixture.validate("malformed-scalars");
        assertEquals(ValidationReport.Result.FAILED_CHECKED_SCOPE, report.result());
        assertEquals(2, report.inspectedBaskets());
        assertEquals(4, report.inspectedObjects());
        assertEquals(11, report.detectedViolations(), report.examples().toString());

        var malformed = report.examples().stream().filter(d -> d.code() == MALFORMED_TRANSFER_VALUE).toList();
        assertEquals(List.of("abc", "maybe", "red..blue", "bad-child", "soon", "?"),
                malformed.stream().map(d -> d.arguments().getLast()).toList());
        assertEquals(List.of("early", "early", "early", "early", "middle", "late"),
                malformed.stream().map(d -> d.data().tid().orElseThrow().value()).toList());
        assertEquals(List.of("first", "first", "first", "first", "first", "second"),
                malformed.stream().map(d -> d.data().basket().orElseThrow().value()).toList());
        var child = malformed.get(3).data();
        assertEquals(List.of(slot(plan, "Item", "children"), new DataLocation.Index(2), slot(plan, "Child", "level")),
                child.path());
        var wire = child.wire().orElseThrow();
        assertEquals(Optional.of(new InputId("malformed-scalars")), wire.input());
        var lines = new String(bytes(version, "malformed-scalars.xtf"), StandardCharsets.UTF_8).lines().toList();
        var fieldLine = lines.get(wire.line() - 1);
        assertTrue(fieldLine.contains("<level>bad-child</level>"), fieldLine);
        assertTrue(wire.column() > fieldLine.indexOf("<level>"), wire.toString());

        assertEquals(List.of(List.of(slot(plan, "Item", "later")),
                        List.of(slot(plan, "Item", "children"), new DataLocation.Index(2), slot(plan, "Child", "sibling"))),
                report.examples().stream().filter(d -> d.code() == VALUE_OUT_OF_RANGE).map(d -> d.data().path()).toList());
        assertEquals(List.of(List.of(slot(plan, "Item", "time")), List.of(slot(plan, "Item", "stamp"))),
                report.examples().stream().filter(d -> d.code() == INVALID_TEMPORAL_VALUE).map(d -> d.data().path()).toList());
        var duplicate = report.examples().stream().filter(d -> d.code() == DATASET_UNIQUE_DUPLICATE).toList();
        assertEquals(1, duplicate.size());
        assertEquals("middle", duplicate.getFirst().data().tid().orElseThrow().value());
        assertEquals("late", duplicate.getFirst().relatedData().orElseThrow().tid().orElseThrow().value());

        var unique = report.coverage().datasetRules().getFirst();
        assertEquals(DatasetRuleCoverage.Outcome.VIOLATED, unique.outcome());
        assertEquals(4, unique.candidates());
        assertEquals(3, unique.evaluations());
        assertEquals(1, unique.violations());
        assertEquals(1, unique.undecidedCandidates());
        assertEquals(4, constraintOccurrences(plan, report, "Item", 1, ValidationCoverage.ConstraintStatus.CHECKED));
        assertEquals(1, constraintOccurrences(plan, report, "Item", 2, ValidationCoverage.ConstraintStatus.INCOMPLETE_CONTEXT));
        assertEquals(1, constraintOccurrences(plan, report, "Item", 0, ValidationCoverage.ConstraintStatus.INCOMPLETE_CONTEXT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"23", "24"})
    void recoversMalformedReferenceFieldsWithoutLosingReadableTargets(String version) {
        var plan = DatasetRuleTestSupport.plan("2." + version.charAt(1), """
                CLASS Owner = END Owner;
                CLASS Item = amount : 0..10; END Item;
                ASSOCIATION Link =
                  owner -- {0..*} Owner;
                  items (ORDERED) -- {0..*} Item;
                  MANDATORY CONSTRAINT items->amount == 5;
                END Link;
                """);
        var contents = version.equals("23") ? """
                <Checks.Data BID="references">
                  <Checks.Data.Link><owner REF="o1"/><items REF="i1" ORDER_POS="abc"/></Checks.Data.Link>
                  <Checks.Data.Link><owner REF="o1"/><items REF="" ORDER_POS="3"/></Checks.Data.Link>
                  <Checks.Data.Owner TID="o1"/>
                  <Checks.Data.Item TID="i1"><amount>6</amount></Checks.Data.Item>
                </Checks.Data>
                """ : """
                <Data i:bid="references">
                  <Link><owner i:ref="o1"/><items i:ref="i1" i:order_pos="abc"/></Link>
                  <Link><owner i:ref="o1"/><items i:ref="" i:order_pos="3"/></Link>
                  <Owner i:tid="o1"/>
                  <Item i:tid="i1"><amount>6</amount></Item>
                </Data>
                """;
        var report = DatasetRuleTestSupport.validate(plan, DatasetScope.SUPPLIED_DATASET,
                DatasetRuleTestSupport.primary("references", contents));
        assertEquals(4, report.inspectedObjects());
        assertEquals(3, report.detectedViolations(), report.examples().toString());
        assertEquals(List.of(MALFORMED_TRANSFER_VALUE, MALFORMED_TRANSFER_VALUE, MANDATORY_CONSTRAINT_FALSE),
                report.examples().stream().map(ValidationDiagnostic::code).toList());
        var malformedOrder = report.examples().getFirst().data();
        var malformedRef = report.examples().get(1).data();
        assertEquals(List.of(slot(plan, "Link", "items")), malformedOrder.path());
        assertEquals(malformedOrder.path(), malformedRef.path());
        var orderWire = malformedOrder.wire().orElseThrow();
        var refWire = malformedRef.wire().orElseThrow();
        assertEquals("orderPosition", orderWire.component().orElseThrow());
        assertEquals(version.equals("23") ? "REF" : "ref", refWire.component().orElseThrow());
        assertEquals(orderWire.line() + 1, refWire.line());
        assertEquals(1, constraintOccurrences(plan, report, "Link", 0, ValidationCoverage.ConstraintStatus.CHECKED));
        assertEquals(1, constraintOccurrences(plan, report, "Link", 0, ValidationCoverage.ConstraintStatus.INCOMPLETE_CONTEXT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"23", "24"})
    void checksTheSameLocalLinkRulesWithOrWithoutAnAttributeEnvelope(String version) {
        var declarations = """
                CLASS Parent = END Parent;
                CLASS Item = END Item;
                ASSOCIATION Link =
                  parent -- {0..1} Parent;
                  items -- {0..*} Item;
                  note: %s TEXT*20;
                  %s
                END Link;
                """;
        var plan = DatasetRuleTestSupport.plan("2." + version.charAt(1),
                declarations.formatted("MANDATORY", "MANDATORY CONSTRAINT DEFINED(note);"));
        var optional = DatasetRuleTestSupport.plan("2." + version.charAt(1), declarations.formatted("", ""));
        boolean legacy = version.equals("23");
        var bare = linkWithEnvelope(legacy, "");
        var empty = linkWithEnvelope(legacy, legacy ? "<Checks.Data.Link/>" : "<Link/>");
        var valid = linkWithEnvelope(legacy,
                legacy ? "<Checks.Data.Link><note>ok</note></Checks.Data.Link>" : "<Link><note>ok</note></Link>");
        var report = validateLinks(plan, DatasetScope.SUPPLIED_DATASET, bare);
        assertEquals(2, report.inspectedObjects());
        assertEquals(List.of(MANDATORY_CONSTRAINT_FALSE, REQUIRED_VALUE_MISSING),
                report.examples().stream().map(ValidationDiagnostic::code).toList());
        var parent = slot(plan, "Link", "parent");
        var note = slot(plan, "Link", "note");
        assertEquals(List.of(parent), report.examples().getFirst().data().path());
        assertEquals(List.of(parent, note), report.examples().getLast().data().path());
        assertTrue(report.examples().stream().allMatch(example -> example.rule().range().isPresent()
                && example.data().tid().orElseThrow().value().equals("i")));
        assertEquals(note.symbol(), report.examples().getLast().rule().declaration());
        assertEquals(1, constraintOccurrences(plan, report, "Link", 0, ValidationCoverage.ConstraintStatus.CHECKED));
        assertEquals(1, definedChecks(report, note));
        assertEquals(report, validateLinks(plan, DatasetScope.SUPPLIED_DATASET, empty));
        assertEquals(0, validateLinks(plan, DatasetScope.SUPPLIED_DATASET, valid).detectedViolations());
        assertEquals(0, validateLinks(optional, DatasetScope.SUPPLIED_DATASET, bare).detectedViolations());
    }

    @ParameterizedTest
    @ValueSource(strings = {"23", "24"})
    void requiresBothEndsOfACompleteStandaloneLinkEvenInPartialScope(String version) {
        var plan = DatasetRuleTestSupport.plan("2." + version.charAt(1), """
                CLASS A = END A;
                CLASS B = END B;
                ASSOCIATION Link = aa -- {0..*} A; bb -- {0..*} B; END Link;
                """);
        boolean legacy = version.equals("23");
        String complete = legacy ? """
                <Checks.Data BID="b">
                  <Checks.Data.A TID="a"/><Checks.Data.B TID="target-b"/>
                  <Checks.Data.Link><aa REF="a"/><bb REF="target-b"/></Checks.Data.Link>
                </Checks.Data>
                """ : """
                <Data i:bid="b"><A i:tid="a"/><B i:tid="target-b"/>
                  <Link><aa i:ref="a"/><bb i:ref="target-b"/></Link>
                </Data>
                """;
        var missing = complete.replace(legacy ? "<bb REF=\"target-b\"/>" : "<bb i:ref=\"target-b\"/>", "");
        var end = slot(plan, "Link", "bb");
        var withoutLink = complete.replaceFirst(legacy ? "<Checks[.]Data[.]Link>.*?</Checks[.]Data[.]Link>"
                : "<Link>.*?</Link>", "");
        for (var scope : DatasetScope.values()) {
            var unlinked = validateLinks(plan, scope, withoutLink);
            assertEquals(2, unlinked.inspectedObjects());
            assertEquals(0, unlinked.detectedViolations());
            var report = validateLinks(plan, scope, missing);
            assertEquals(3, report.inspectedObjects());
            assertEquals(1, report.detectedViolations(), report.examples().toString());
            var failure = report.examples().getFirst();
            assertEquals(REQUIRED_VALUE_MISSING, failure.code());
            assertEquals(List.of(end), failure.data().path());
            assertEquals("b", failure.data().basket().orElseThrow().value());
            assertEquals(end.symbol(), failure.rule().declaration());
            assertTrue(failure.rule().range().isPresent());
            assertEquals(1, definedChecks(report, end));
            assertEquals(0, validateLinks(plan, scope, complete).detectedViolations());
        }
        var token = CancellationToken.none();
        try (var reader = DatasetRuleTestSupport.reader(plan, missing)) {
            assertInstanceOf(TransferEvent.StartTransfer.class, reader.readNext(token).orElseThrow());
            var basket = assertInstanceOf(TransferEvent.StartBasket.class, reader.readNext(token).orElseThrow());
            assertInstanceOf(TransferEvent.ObjectEvent.class, reader.readNext(token).orElseThrow());
            assertInstanceOf(TransferEvent.ObjectEvent.class, reader.readNext(token).orElseThrow());
            var link = assertInstanceOf(TransferEvent.ObjectEvent.class, reader.readNext(token).orElseThrow());
            var incomplete = new TransferEvent.ObjectEvent(link.object(), link.operation(),
                    TransferEvent.Consistency.INCOMPLETE);
            var local = assertInstanceOf(ValidationPlanningResult.Ready.class,
                    ValidationPlanner.plan(plan.transferPlan(), ValidationProfile.LOCAL_ONLY)).plan();
            var report = LocalValidator.validateObject(local, basket, incomplete, ValidationOptions.defaults(), token);
            assertEquals(1, report.inspectedObjects());
            assertEquals(0, report.detectedViolations());
            assertEquals(0, definedChecks(report, end));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"23", "24"})
    void checksTheFullPopulationOfEmbeddedLinks(String version) throws IOException {
        var source = new String(bytes(version, "EmbeddedLinkRules.ili"), StandardCharsets.UTF_8);
        var transfer = transfer(compile(source));
        var plan = assertInstanceOf(ValidationPlanningResult.Ready.class,
                ValidationPlanner.plan(transfer, ValidationProfile.DATASET)).plan();
        var report = new Fixture(version, transfer, plan).validate("embedded-link-rules");
        assertEquals(3, report.inspectedObjects());
        assertEquals(4, report.detectedViolations());
        assertEquals(List.of(DATASET_UNIQUE_DUPLICATE, ValidationCode.EXISTENCE_TARGET_MISSING, ValidationCode.EXISTENCE_TARGET_MISSING,
                SET_CONSTRAINT_FALSE), report.examples().stream().map(ValidationDiagnostic::code).toList());
        assertEquals("second", report.examples().getFirst().relatedData().orElseThrow().tid().orElseThrow().value());
        var expectedPath = List.of(slot(plan, "Link", "parent"), slot(plan, "Link", "note"));
        for (int i = 1; i < 3; i++) {
            var finding = report.examples().get(i);
            assertEquals(i == 1 ? "first" : "second", finding.data().tid().orElseThrow().value());
            assertEquals(expectedPath, finding.data().path());
            assertTrue(finding.rule().range().isPresent());
        }
        var rules = report.coverage().datasetRules();
        assertEquals(3, rules.size());
        assertTrue(rules.stream().allMatch(rule -> rule.candidates() == 2
                && rule.outcome() == DatasetRuleCoverage.Outcome.VIOLATED && rule.undecidedCandidates() == 0));

        var explicit = transfer(compile(source.replace("objectCount(ALL) == 0", "objectCount(ALL(Link)) == 2")));
        var explicitPlan = assertInstanceOf(ValidationPlanningResult.Ready.class,
                ValidationPlanner.plan(explicit, ValidationProfile.DATASET)).plan();
        var counted = new Fixture(version, explicit, explicitPlan).validate("embedded-link-rules");
        assertEquals(3, counted.detectedViolations());
        var explicitSet = counted.coverage().datasetRules().getLast();
        assertEquals(2, explicitSet.candidates());
        assertEquals(DatasetRuleCoverage.Outcome.SATISFIED, explicitSet.outcome());
    }

    private static long definedChecks(ValidationReport report, DataLocation.Slot slot) {
        return report.coverage().checked().stream().filter(check -> check.slot().equals(slot.symbol())
                && check.family() == ValidationCoverage.RuleFamily.DEFINED_VALUE)
                .mapToLong(ValidationCoverage.RuleCount::occurrences).sum();
    }

    private static String linkWithEnvelope(boolean legacy, String envelope) {
        return (legacy ? """
                <Checks.Data BID="b"><Checks.Data.Parent TID="p"/>
                  <Checks.Data.Item TID="i"><parent REF="p">%s</parent></Checks.Data.Item>
                </Checks.Data>
                """ : """
                <Data i:bid="b"><Parent i:tid="p"/>
                  <Item i:tid="i"><parent i:ref="p">%s</parent></Item>
                </Data>
                """).formatted(envelope);
    }

    private static ValidationReport validateLinks(ValidationPlan plan, DatasetScope scope, String contents) {
        return DatasetRuleTestSupport.validate(plan, scope, DatasetRuleTestSupport.primary("links", contents));
    }

    private static DataLocation.Slot slot(ValidationPlan plan, String owner, String name) {
        SymbolRef type = DatasetRuleTestSupport.type(plan, owner);
        return plan.transferPlan().object(type).orElseThrow().slots().stream()
                .map(member -> member.symbol()).filter(symbol -> plan.symbol(symbol.symbol()).orElseThrow()
                        .name().value().equals(name)).map(DataLocation.Slot::new).findFirst().orElseThrow();
    }

    private static long constraintOccurrences(ValidationPlan plan, ValidationReport report, String owner,
                                              int position, ValidationCoverage.ConstraintStatus status) {
        var rule = plan.object(DatasetRuleTestSupport.type(plan, owner)).constraints().get(position);
        return report.coverage().constraints().stream()
                .filter(count -> count.status() == status && count.constraint().symbol().equals(rule.id()))
                .mapToLong(ValidationCoverage.ConstraintCount::occurrences).sum();
    }

    private static Fixture fixture(String version) throws IOException {
        var schema = compile(new String(bytes(version, "Checks.ili"), StandardCharsets.UTF_8));
        var transfer = transfer(schema);
        var plan = assertInstanceOf(ValidationPlanningResult.Ready.class,
                ValidationPlanner.plan(transfer, ValidationProfile.DATASET)).plan();
        return new Fixture(version, transfer, plan);
    }

    private static byte[] bytes(String version, String name) throws IOException {
        try (var input = XtfDatasetIntegrationTest.class.getResourceAsStream("/dataset/" + version + "/" + name)) {
            assertNotNull(input, name);
            return input.readAllBytes();
        }
    }

    private record Fixture(String version, TransferPlan transfer, ValidationPlan plan) {
        ValidationReport validate(String... samples) throws IOException {
            var token = CancellationToken.none();
            try (var storage = new InMemoryValidationStorage();
                 var session = DatasetValidator.session(plan, DatasetOptions.defaults(), storage)) {
                for (var sample : samples) {
                    var source = new ByteArrayInputStream(bytes(version, sample + ".xtf"));
                    try (TransferReader reader = version.equals("23")
                            ? new Xtf23Reader(transfer, source) : new Xtf24Reader(transfer, source)) {
                        session.readInput(new InputDescriptor(new InputId(sample), InputRole.PRIMARY), reader, token);
                        assertTrue(reader.readNext(token).isEmpty());
                    }
                }
                return session.finish(token);
            }
        }
    }
}
