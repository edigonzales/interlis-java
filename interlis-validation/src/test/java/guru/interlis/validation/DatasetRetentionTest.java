package guru.interlis.validation;

import guru.interlis.execution.CancellationToken;
import guru.interlis.transfer.TransferValue;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static guru.interlis.validation.DatasetRuleTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class DatasetRetentionTest {
    private static final CancellationToken TOKEN = CancellationToken.none();

    @Test
    void projectsOnlyTheNumericKeyAndKeepsItsCrossInputWitness() {
        var plan = plan("""
                CLASS Item = precision: 0.0..20.0; label: MANDATORY TEXT*50; UNIQUE precision; END Item;
                CLASS Plain = label: MANDATORY TEXT*50; END Plain;
                """);
        var reference = reference("reference", basket("refBasket",
                "<Item i:tid='ref'><precision>01.00</precision><label>reference payload</label></Item>"));
        var primary = primary("primary", basket("dataBasket", """
                <Item i:tid='item'><precision>1.04</precision><label>primary payload</label></Item>
                <Plain i:tid='plain'><label>head only</label></Plain>
                """));
        var key = plan.object(type(plan, "Item")).fields().getFirst().slot().symbol();

        try (var storage = new InMemoryValidationStorage(10_000, 10_000_000);
             var run = DatasetValidator.session(plan, DatasetOptions.defaults(), storage)) {
            ingest(plan, run, reference, primary);
            var objects = objectStore(plan, storage);
            try (var cursor = objects.scan()) {
                for (var tid : List.of("ref", "item")) {
                    var entry = cursor.next().orElseThrow();
                    var header = objects.decodeHeader(entry);
                    assertTrue(header.projected());
                    assertTrue(header.hasPayload());
                    var object = objects.decodeRetained(entry, header).event().object();
                    assertEquals(tid, object.identity().tid().orElseThrow().value());
                    assertThrows(ValidationStreamException.class, () -> objects.get(header.handle()));
                    var values = object.data().values();
                    assertEquals(Set.of(key), values.keySet());
                    var number = assertInstanceOf(TransferValue.NumberValue.class, values.get(key));
                    assertEquals(0, new BigDecimal("1").compareTo(number.exactValue()));
                }
                var plain = cursor.next().orElseThrow();
                var header = objects.decodeHeader(plain);
                assertTrue(header.projected());
                assertFalse(header.hasPayload());
                assertTrue(storage.objects().getPayload(plain.key()).isEmpty());
                assertTrue(objects.decodeRetained(plain, header).event().object().data().values().isEmpty());
                assertThrows(ValidationStreamException.class, () -> objects.get(header.handle()));
                assertTrue(cursor.next().isEmpty());
            }
            var report = run.finish(TOKEN);
            assertEquals(2, report.inspectedObjects());
            assertEquals(1, report.detectedViolations());
            var duplicate = report.examples().getFirst();
            assertEquals(ValidationCode.DATASET_UNIQUE_DUPLICATE, duplicate.code());
            assertEquals("item", duplicate.data().tid().orElseThrow().value());
            assertEquals(List.of("reference", "refBasket", "ref", "2"), duplicate.arguments());
            var unique = report.coverage().datasetRules().getFirst();
            assertEquals(DatasetRuleCoverage.Outcome.VIOLATED, unique.outcome());
            assertEquals(2, unique.evaluations());
        }
    }

    @Test
    void retainsOnlyTheUnionOfUniqueKeyAndWhereFields() {
        var plan = plan("""
                STRUCTURE Detail = note: TEXT*50; END Detail;
                CLASS Item =
                  code: TEXT*20;
                  amount: 0.00..20.00;
                  kind: (road, forest);
                  enabled: BOOLEAN;
                  district: TEXT*20;
                  memo: TEXT*50;
                  detail: Detail;
                  UNIQUE TextKey: code;
                  UNIQUE CompositeKey: amount, kind;
                  UNIQUE (BASKET) ActiveDistrict: WHERE enabled AND amount > 0: district;
                END Item;
                """);
        var input = primary("primary", basket("data", """
                <Item i:tid='first'>
                  <code>one</code><amount>1.00</amount><kind>road</kind><enabled>true</enabled><district>south</district>
                  <memo>Field inspection details</memo><detail><Detail><note>Boundary marker visible</note></Detail></detail>
                </Item>
                <Item i:tid='second'>
                  <code>one</code><amount>1.00</amount><kind>forest</kind><enabled>false</enabled><district>south</district>
                </Item>
                <Item i:tid='third'>
                  <code>three</code><amount>1.00</amount><kind>road</kind><enabled>true</enabled><district>north</district>
                </Item>
                <Item i:tid='fourth'>
                  <code>four</code><amount>0.00</amount><kind>road</kind><enabled>true</enabled><district>south</district>
                </Item>
                """));
        try (var storage = new InMemoryValidationStorage(10_000, 10_000_000);
             var run = DatasetValidator.session(plan, DatasetOptions.defaults(), storage)) {
            ingest(plan, run, input);
            var objects = objectStore(plan, storage);
            try (var cursor = objects.scan()) {
                for (var tid : List.of("first", "second", "third", "fourth")) {
                    var entry = cursor.next().orElseThrow();
                    var stored = objects.decodeRetained(entry, objects.decodeHeader(entry));
                    var object = stored.event().object();
                    assertTrue(stored.projected());
                    assertEquals(tid, object.identity().tid().orElseThrow().value());
                    assertEquals(List.of("code", "amount", "kind", "enabled", "district"),
                            object.data().values().keySet().stream()
                                    .map(slot -> plan.symbol(slot.symbol()).orElseThrow().name().value()).toList());
                }
                assertTrue(cursor.next().isEmpty());
            }
            var report = run.finish(TOKEN);
            assertEquals(4, report.inspectedObjects());
            assertEquals(2, report.detectedViolations());
            assertEquals(List.of("second", "third"), report.examples().stream()
                    .map(diagnostic -> diagnostic.relatedData().orElseThrow().tid().orElseThrow().value()).toList());
            var coverage = report.coverage().datasetRules();
            assertEquals(List.of(DatasetRuleCoverage.Outcome.VIOLATED, DatasetRuleCoverage.Outcome.VIOLATED,
                            DatasetRuleCoverage.Outcome.SATISFIED),
                    coverage.stream().map(DatasetRuleCoverage::outcome).toList());
            assertEquals(List.of(4L, 4L, 4L), coverage.stream().map(DatasetRuleCoverage::evaluations).toList());
        }
    }

    @Test
    void retainsTheWholeFieldForALocalStructurePath() {
        var plan = plan("""
                STRUCTURE Detail = code: TEXT*20; note: TEXT*50; END Detail;
                CLASS Item = detail: Detail; memo: TEXT*50; UNIQUE detail->code; END Item;
                """);
        var input = primary("primary", basket("data", """
                <Item i:tid='first'>
                  <detail><Detail><code>same</code><note>Field visit</note></Detail></detail><memo>Local memo</memo>
                </Item>
                <Item i:tid='second'><detail><Detail><code>same</code></Detail></detail></Item>
                """));
        var detail = plan.object(type(plan, "Item")).fields().getFirst().slot().symbol();
        try (var storage = new InMemoryValidationStorage(10_000, 10_000_000);
             var run = DatasetValidator.session(plan, DatasetOptions.defaults(), storage)) {
            ingest(plan, run, input);
            var objects = objectStore(plan, storage);
            try (var cursor = objects.scan()) {
                var entry = cursor.next().orElseThrow();
                var stored = objects.decodeRetained(entry, objects.decodeHeader(entry));
                assertTrue(stored.projected());
                var values = stored.event().object().data().values();
                assertEquals(Set.of(detail), values.keySet());
                var structure = assertInstanceOf(TransferValue.Structured.class, values.get(detail));
                assertEquals(List.of(new TransferValue.Text("same"), new TransferValue.Text("Field visit")),
                        List.copyOf(structure.values().values()));
            }
            var report = run.finish(TOKEN);
            assertEquals(1, report.detectedViolations());
            assertEquals(ValidationCode.DATASET_UNIQUE_DUPLICATE, report.examples().getFirst().code());
        }
    }

    @Test
    void preservesAnUnusableProjectedKeyAndStillFindsTheKnownDuplicate() {
        var plan = plan("CLASS Item = key: 0..100; UNIQUE key; END Item;");
        var invalid = new TransferValue.Invalid("abc", "Invalid number", 3, 12);
        var valid = singleField(plan, "Item", new TransferValue.NumberValue("7", BigDecimal.valueOf(7)));
        var bad = singleField(plan, "Item", invalid);
        try (var storage = new InMemoryValidationStorage(10_000, 10_000_000);
             var run = DatasetValidator.session(plan, DatasetOptions.defaults(), storage);
             var reader = neutralReader(plan, "data", valid, bad, valid)) {
            run.readInput(new InputDescriptor(new InputId("primary"), InputRole.PRIMARY), reader, TOKEN);
            var objects = objectStore(plan, storage);
            try (var cursor = objects.scan()) {
                cursor.next().orElseThrow();
                var entry = cursor.next().orElseThrow();
                var stored = objects.decodeRetained(entry, objects.decodeHeader(entry));
                assertTrue(stored.projected());
                assertEquals("row2", stored.event().object().identity().tid().orElseThrow().value());
                assertEquals(bad, stored.event().object().data());
            }
            var report = run.finish(TOKEN);
            assertEquals(3, report.inspectedObjects());
            assertEquals(2, report.detectedViolations());
            assertEquals(List.of(ValidationCode.MALFORMED_TRANSFER_VALUE, ValidationCode.DATASET_UNIQUE_DUPLICATE),
                    report.examples().stream().map(ValidationDiagnostic::code).toList());
            var unique = report.coverage().datasetRules().getFirst();
            assertEquals(DatasetRuleCoverage.Outcome.VIOLATED, unique.outcome());
            assertEquals(2, unique.evaluations());
            assertEquals(1, unique.undecidedCandidates());
        }
    }

    @Test
    void keepsNestedReferencesAndAreaPayloadsForDatasetChecks() {
        var plan = plan("""
                DOMAIN Point = COORD 0.000 .. 100.000, 0.000 .. 100.000;
                CLASS Peer = END Peer;
                STRUCTURE Link = peer: REFERENCE TO Peer; END Link;
                CLASS Container = link: Link; END Container;
                CLASS Parcel = shape: AREA WITH (STRAIGHTS) VERTEX Point WITHOUT OVERLAPS > 0.002; END Parcel;
                """);
        assertNull(plan.retention().slots(type(plan, "Parcel")));
        var primary = primary("primary", basket("dataBasket", """
                <Container i:tid='source'><link><Link><peer i:ref='missing'/></Link></link></Container>
                """));
        try (var storage = new InMemoryValidationStorage(10_000, 10_000_000);
             var run = DatasetValidator.session(plan, DatasetOptions.defaults(), storage)) {
            ingest(plan, run, primary);
            var objects = objectStore(plan, storage);
            try (var cursor = objects.scan()) {
                assertFalse(objects.decodeHeader(cursor.next().orElseThrow()).projected());
            }
            var report = run.finish(TOKEN);
            assertTrue(report.examples().stream().anyMatch(diagnostic ->
                    diagnostic.code() == ValidationCode.REFERENCE_TARGET_MISSING
                    && diagnostic.data().tid().orElseThrow().value().equals("source")));
        }
    }

    @Test
    void groupsInheritedKeysAndKeepsFieldsNeededByLaterReferencePaths() {
        var plan = plan("""
                CLASS Target = label: TEXT*20; END Target;
                STRUCTURE Pointer = target: REFERENCE TO Target; END Pointer;
                CLASS Base (ABSTRACT) = number: 0..100; UNIQUE number; END Base;
                CLASS Small EXTENDS Base = END Small;
                CLASS Full EXTENDS Base =
                  pointer: Pointer;
                  UNIQUE pointer->target->label;
                END Full;
                """);
        assertNotNull(plan.retention().slots(type(plan, "Small")));
        assertNull(plan.retention().slots(type(plan, "Full")));
        assertNull(plan.retention().slots(type(plan, "Target")));
        String small = "<Small i:tid='small'><number>8</number></Small>";
        String full = """
                <Full i:tid='full'><number>8</number><pointer><Pointer><target i:ref='a'/></Pointer></pointer></Full>
                """;
        String later = """
                <Full i:tid='later'><number>9</number><pointer><Pointer><target i:ref='b'/></Pointer></pointer></Full>
                <Target i:tid='a'><label>same</label></Target>
                <Target i:tid='b'><label>same</label></Target>
                """;
        for (boolean fullFirst : List.of(false, true)) {
            String initial = fullFirst ? full + small : small + full;
            var report = validate(plan, DatasetScope.SUPPLIED_DATASET,
                    primary("p", basket("data", initial + later)));
            assertEquals(2, report.detectedViolations());
            assertEquals(List.of(ValidationCode.DATASET_UNIQUE_DUPLICATE, ValidationCode.DATASET_UNIQUE_DUPLICATE),
                    report.examples().stream().map(ValidationDiagnostic::code).toList());
            var duplicate = report.examples().getFirst();
            assertEquals(fullFirst ? "full" : "small", duplicate.data().tid().orElseThrow().value());
            assertEquals(List.of("p", "data", fullFirst ? "small" : "full", "2"), duplicate.arguments());
            var lateDuplicate = report.examples().getLast();
            assertEquals("full", lateDuplicate.data().tid().orElseThrow().value());
            assertEquals(List.of("p", "data", "later", "2"), lateDuplicate.arguments());
        }
    }

    @Test
    void retainsExistenceSourcesAndTargetsAlongsideUnrelatedHeaders() {
        var plan = plan("""
                CLASS Target = code: TEXT*10; END Target;
                CLASS Source = code: TEXT*10; EXISTENCE CONSTRAINT code REQUIRED IN Target:code; END Source;
                CLASS Unrelated = payload: TEXT*10; END Unrelated;
                """);
        assertNull(plan.retention().slots(type(plan, "Source")));
        assertNull(plan.retention().slots(type(plan, "Target")));
        assertEquals(Set.of(), plan.retention().slots(type(plan, "Unrelated")));
        var report = validate(plan, DatasetScope.SUPPLIED_DATASET, primary("p", basket("data", """
                <Source i:tid='source'><code>match</code></Source>
                <Unrelated i:tid='unrelated'><payload>unused</payload></Unrelated>
                <Target i:tid='target'><code>match</code></Target>
                """)));
        assertEquals(3, report.inspectedObjects());
        assertEquals(0, report.detectedViolations());
        assertEquals(DatasetRuleCoverage.Outcome.SATISFIED, report.coverage().datasetRules().getFirst().outcome());
    }

    private static void ingest(ValidationPlan plan, DatasetValidationSession run, Input... inputs) {
        for (var input : inputs) {
            try (var reader = reader(plan, input.baskets())) {
                run.readInput(input.descriptor(), reader, TOKEN);
            }
        }
    }
}
