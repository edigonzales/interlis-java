package guru.interlis.validation;

import guru.interlis.execution.CancellationToken;
import guru.interlis.execution.OperationCancelledException;
import guru.interlis.model.LanguageVersion;
import guru.interlis.model.QualifiedName;
import guru.interlis.source.SourceId;
import guru.interlis.transfer.TransferEvent;
import guru.interlis.transfer.TransferIdentity;
import guru.interlis.transfer.TransferIdentity.BasketId;
import guru.interlis.transfer.TransferIdentity.IdOrigin;
import guru.interlis.transfer.TransferIdentity.TransferId;
import guru.interlis.transfer.TransferObject;
import guru.interlis.transfer.TransferPlan;
import guru.interlis.transfer.TransferReader;
import guru.interlis.transfer.TransferValue;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static guru.interlis.validation.DatasetRuleTestSupport.objectStore;
import static guru.interlis.validation.ValidationPlannerTest.*;
import static org.junit.jupiter.api.Assertions.*;

class DatasetLifecycleTest {
    private static final CancellationToken RUN = CancellationToken.none();
    private static final String MODEL = """
            INTERLIS 2.4;
            MODEL Checks (en) AT "https://example.org/checks" VERSION "1" =
              TOPIC Data =
                CLASS Item = code : MANDATORY TEXT*3; UNIQUE code; END Item;
              END Data;
            END Checks.
            """;

    @Test
    void acceptsEachStoreOnlyOnceEvenForAnEmptyDelivery() {
        var fixture = new Fixture();
        try (var store = new InMemoryValidationStorage()) {
            try (var run = DatasetValidator.session(fixture.plan, DatasetOptions.defaults(), store);
                 var reader = fixture.reader(false, false, null)) {
                assertThrows(IllegalArgumentException.class,
                        () -> DatasetValidator.session(fixture.plan, DatasetOptions.defaults(), store));
                run.readInput(input("empty", InputRole.PRIMARY), reader, RUN);
                assertEquals(0, run.finish(RUN).detectedViolations());
            }
            assertThrows(IllegalArgumentException.class,
                    () -> DatasetValidator.session(fixture.plan, DatasetOptions.defaults(), store));
        }
    }

    @Test
    void preservesSeparateInputsAndValidatesOnlyPrimarySubjects() {
        var f = new Fixture();
        for (boolean referenceFirst : List.of(true, false)) {
            try (var store = new InMemoryValidationStorage();
                 var run = DatasetValidator.session(f.plan, DatasetOptions.defaults(), store);
                 var a = f.reader(true, false, null);
                 var b = f.reader(true, true, null)) {
                if (referenceFirst) {
                    run.readInput(input("reference", InputRole.REFERENCE), b, RUN);
                }
                run.readInput(input("primary", InputRole.PRIMARY), a, RUN);
                if (!referenceFirst) {
                    run.readInput(input("reference", InputRole.REFERENCE), b, RUN);
                }
                var report = run.finish(RUN);
                assertEquals(1, report.inspectedObjects());
                assertEquals(0, report.detectedViolations());
                assertEquals(DatasetRuleCoverage.Outcome.SATISFIED,
                        report.coverage().datasetRules().getFirst().outcome());
                assertFalse(a.closed);
                assertFalse(b.closed);
                var objects = objectStore(f.plan, store);
                try (var cursor = objects.scan()) {
                    var firstEntry = cursor.next().orElseThrow();
                    var secondEntry = cursor.next().orElseThrow();
                    var first = objects.decodeRetained(firstEntry, objects.decodeHeader(firstEntry));
                    var second = objects.decodeRetained(secondEntry, objects.decodeHeader(secondEntry));
                    assertTrue(first.projected());
                    assertTrue(second.projected());
                    assertNotEquals(first.input(), second.input());
                    assertEquals(first.event().object().identity().tid(), second.event().object().identity().tid());
                    assertTrue(cursor.next().isEmpty());
                }
                assertThrows(ValidationStreamException.class, () -> run.finish(RUN));
            }
        }
    }

    @Test
    void preservesNeutralObjectSourcesAndRepeatedIdentifiersAcrossInputs() {
        var fixture = new Fixture();
        var transferSource = new SourceId("file:///delivered.xtf");
        var lastSource = new SourceId("urn:archive:survey");
        var firstBasket = new BasketId("shared", IdOrigin.SOURCE);
        var secondBasket = new BasketId("shared", IdOrigin.SYNTHETIC);
        var repeatedTid = new TransferId("same", IdOrigin.SYNTHETIC);
        var absent = new TransferIdentity(firstBasket, Optional.empty(), Optional.of(repeatedTid), Optional.empty(),
                Optional.empty());
        var inherited = new TransferIdentity(firstBasket, Optional.of(firstBasket),
                Optional.of(new TransferId("same-source", IdOrigin.SOURCE)), Optional.empty(),
                Optional.of(new SourceId(transferSource.value())));
        var overridden = new TransferIdentity(firstBasket, Optional.of(new BasketId("shared", IdOrigin.SYNTHETIC)),
                Optional.of(new TransferId("other-source", IdOrigin.SOURCE)), Optional.empty(), Optional.of(lastSource));
        var second = new TransferIdentity(secondBasket, Optional.of(new BasketId("original", IdOrigin.SOURCE)),
                Optional.of(repeatedTid), Optional.empty(), Optional.empty());
        try (var storage = new InMemoryValidationStorage();
             var session = DatasetValidator.session(fixture.plan, DatasetOptions.defaults(), storage);
             var firstInput = fixture.reader(Optional.of(transferSource), firstBasket, "a", absent, inherited, overridden);
             var secondInput = fixture.reader(Optional.empty(), secondBasket, "b", second)) {
            session.readInput(input(lastSource.value(), InputRole.PRIMARY), firstInput, RUN);
            session.readInput(input("file:///host-only.xtf", InputRole.PRIMARY), secondInput, RUN);
            var report = session.finish(RUN);
            assertEquals(4, report.inspectedObjects());
            assertEquals(0, report.detectedViolations());

            var identities = new ArrayList<TransferIdentity>();
            var ordinals = new ArrayList<BasketHandle>();
            var objects = objectStore(fixture.plan, storage);
            try (var cursor = objects.scan()) {
                for (var entry = cursor.next(); entry.isPresent(); entry = cursor.next()) {
                    var row = entry.orElseThrow();
                    var stored = objects.decodeRetained(row, objects.decodeHeader(row));
                    identities.add(stored.event().object().identity());
                    ordinals.add(new BasketHandle(stored.input(), stored.basket()));
                }
            }
            assertEquals(List.of(absent, inherited, overridden, second), identities);
            assertEquals(4, ordinals.size());
            assertEquals(1, ordinals.subList(0, 3).stream().distinct().count());
            assertNotEquals(ordinals.getFirst().input(), ordinals.getLast().input());
            assertNotEquals(ordinals.getFirst().ordinal(), ordinals.getLast().ordinal());
        }
    }

    @Test
    void failsTheSessionIfTheIdentityIndexWriteFailsAfterTheObjectWrite() {
        var fixture = new Fixture();
        var failure = new UncheckedIOException(new IOException("Identity index write failed"));
        try (var store = new InMemoryValidationStorage();
             var session = DatasetValidator.session(fixture.plan, DatasetOptions.defaults(),
                     failIdentityWrites(store, failure));
             var reader = fixture.reader(true, false, null)) {
            assertSame(failure, assertThrows(UncheckedIOException.class,
                    () -> session.readInput(input("primary", InputRole.PRIMARY), reader, RUN)));
            assertEquals(4, store.usage().entries());
            try (var headers = store.objects().scanHeaders(new byte[0], Optional.empty());
                 var identities = store.table(StorageArea.IDENTITIES).scan(new byte[0], Optional.empty())) {
                var header = headers.next().orElseThrow();
                assertTrue(store.objects().getPayload(header.key()).isPresent());
                assertTrue(headers.next().isEmpty());
                assertTrue(identities.next().isEmpty());
            }
            assertEquals(0, session.findings().detectedViolations());
            assertThrows(ValidationStreamException.class, () -> session.finish(RUN));
        }
    }

    private static ValidationStorage failIdentityWrites(ValidationStorage storage, UncheckedIOException failure) {
        var identities = storage.table(StorageArea.IDENTITIES);
        var failing = new ValidationTable() {
            @Override public Optional<byte[]> get(byte[] key) {
                return identities.get(key);
            }
            @Override public Optional<byte[]> putIfAbsent(byte[] key, byte[] value) {
                throw failure;
            }
            @Override public void put(byte[] key, byte[] value) {
                throw failure;
            }
            @Override public EntryCursor scan(byte[] lower, Optional<byte[]> upper) {
                return identities.scan(lower, upper);
            }
        };
        return new ValidationStorage() {
            @Override public ValidationTable table(StorageArea area) {
                return area == StorageArea.IDENTITIES ? failing : storage.table(area);
            }
            @Override public ValidationObjectTable objects() {
                return storage.objects();
            }
            @Override public void checkpoint() {
                storage.checkpoint();
            }
            @Override public StorageUsage usage() {
                return storage.usage();
            }
            @Override public void close() {
                storage.close();
            }
        };
    }

    @Test
    void acceptsEmptyPrimaryButRejectsFailureBeforeSecondInputEof() {
        var f = new Fixture();
        try (var store = new InMemoryValidationStorage();
             var run = DatasetValidator.session(f.plan, DatasetOptions.defaults(), store);
             var empty = f.reader(false, false, null)) {
            run.readInput(input("empty", InputRole.PRIMARY), empty, RUN);
            assertEquals(0, run.finish(RUN).inspectedObjects());
        }
        var failure = new IllegalStateException("source failed after EndTransfer");
        try (var store = new InMemoryValidationStorage();
             var run = DatasetValidator.session(f.plan, DatasetOptions.defaults(), store);
             var first = f.reader(true, false, null);
             var second = f.reader(false, false, failure)) {
            run.readInput(input("first", InputRole.PRIMARY), first, RUN);
            assertSame(failure, assertThrows(IllegalStateException.class,
                    () -> run.readInput(input("second", InputRole.REFERENCE), second, RUN)));
            assertThrows(ValidationStreamException.class, () -> run.finish(RUN));
            assertFalse(second.closed);
            assertThrows(IllegalArgumentException.class,
                    () -> DatasetValidator.session(f.plan, DatasetOptions.defaults(), store));
        }
    }

    @Test
    void rejectsNeutralIncrementalObjectOperationsBeforeStorage() {
        var fixture = new Fixture();
        for (var operation : TransferEvent.Operation.values()) {
            try (var store = new InMemoryValidationStorage();
                 var session = DatasetValidator.session(fixture.plan, DatasetOptions.defaults(), store);
                 var reader = fixture.reader(true, false, null, Optional.of(operation))) {
                var failure = assertThrows(ValidationStreamException.class,
                        () -> session.readInput(input("incremental", InputRole.PRIMARY), reader, RUN));
                assertTrue(failure.getMessage().contains(operation.name()));
                try (var objects = store.objects().scanHeaders(new byte[0], Optional.empty());
                     var identities = store.table(StorageArea.IDENTITIES).scan(new byte[0], Optional.empty())) {
                    assertTrue(objects.next().isEmpty());
                    assertTrue(identities.next().isEmpty());
                }
                assertFalse(reader.closed);
                assertThrows(ValidationStreamException.class, () -> session.finish(RUN));
            }
        }
    }

    @Test
    void rejectsForeignEmptyHeadersAndCancellationAtSeal() {
        var f = new Fixture();
        var foreign = new Fixture(MODEL);
        try (var store = new InMemoryValidationStorage();
             var run = DatasetValidator.session(f.plan, DatasetOptions.defaults(), store);
             var empty = foreign.reader(false, false, null)) {
            assertThrows(ValidationStreamException.class,
                    () -> run.readInput(input("foreign", InputRole.PRIMARY), empty, RUN));
            assertThrows(ValidationStreamException.class, () -> run.finish(RUN));
        }
        try (var store = new InMemoryValidationStorage();
             var run = DatasetValidator.session(f.plan, DatasetOptions.defaults(), store);
             var empty = f.reader(false, false, null)) {
            run.readInput(input("empty", InputRole.PRIMARY), empty, RUN);
            assertThrows(OperationCancelledException.class, () -> run.finish(() -> true));
            assertThrows(ValidationStreamException.class, () -> run.finish(RUN));
        }
    }


    private static InputDescriptor input(String id, InputRole role) {
        return new InputDescriptor(new InputId(id), role);
    }

    private static final class Fixture {
        private final guru.interlis.model.CompiledSchema schema;
        private final TransferPlan transfer;
        private final ValidationPlan plan;

        Fixture() {
            this(MODEL);
        }

        Fixture(String model) {
            schema = compile(model);
            transfer = transfer(schema);
            plan = assertInstanceOf(ValidationPlanningResult.Ready.class,
                    ValidationPlanner.plan(transfer, ValidationProfile.DATASET)).plan();
        }

        Reader reader(boolean object, boolean invalid, RuntimeException failure) {
            return reader(object, invalid, failure, Optional.empty());
        }

        Reader reader(boolean object, boolean invalid, RuntimeException failure,
                      Optional<TransferEvent.Operation> operation) {
            var events = new ArrayList<TransferEvent>();
            events.add(start(Optional.empty()));
            if (object) {
                var bid = new BasketId("b", IdOrigin.SOURCE);
                var tid = new TransferId("same", IdOrigin.SOURCE);
                events.add(basket(bid));
                var id = new TransferIdentity(bid, Optional.empty(), Optional.of(tid), Optional.empty(), Optional.empty());
                events.add(object(id, invalid ? "long" : "ok", operation));
                events.add(new TransferEvent.EndBasket(bid));
            }
            events.add(new TransferEvent.EndTransfer());
            return new Reader(transfer, events, failure);
        }

        Reader reader(Optional<SourceId> source, BasketId bid, String valuePrefix, TransferIdentity... identities) {
            var events = new ArrayList<TransferEvent>();
            events.add(start(source));
            events.add(basket(bid));
            for (int i = 0; i < identities.length; i++) {
                events.add(object(identities[i], valuePrefix + i, Optional.empty()));
            }
            events.add(new TransferEvent.EndBasket(bid));
            events.add(new TransferEvent.EndTransfer());
            return new Reader(transfer, events, null);
        }

        private TransferEvent.StartTransfer start(Optional<SourceId> source) {
            return new TransferEvent.StartTransfer(source, Optional.empty(), Optional.empty(), List.of(
                    new TransferEvent.ModelDeclaration(schema.rootModels().getFirst(), LanguageVersion.ILI24,
                            Optional.empty(), Optional.empty())));
        }

        private TransferEvent.StartBasket basket(BasketId bid) {
            var topic = schema.queries().findQualifiedName(QualifiedName.of("Checks", "Data")).getFirst();
            return new TransferEvent.StartBasket(bid, topic, List.of(), TransferEvent.BasketKind.FULL,
                    TransferEvent.Consistency.COMPLETE, Optional.empty(), Optional.empty(), Optional.empty(), List.of());
        }

        private TransferEvent.ObjectEvent object(TransferIdentity id, String value, Optional<TransferEvent.Operation> operation) {
            var q = schema.queries();
            var item = q.findQualifiedName(QualifiedName.of("Checks", "Data", "Item")).getFirst();
            var code = q.findQualifiedName(QualifiedName.of("Checks", "Data", "Item", "code")).getFirst();
            var data = new TransferValue.Structured(item, Map.of(code, new TransferValue.Text(value)));
            return new TransferEvent.ObjectEvent(new TransferObject(id, data), operation, TransferEvent.Consistency.COMPLETE);
        }
    }

    private static final class Reader extends TransferReader {
        private final java.util.Iterator<TransferEvent> events;
        private final RuntimeException failure;
        private boolean closed;

        Reader(TransferPlan plan, List<TransferEvent> events, RuntimeException failure) {
            super(plan);
            this.events = events.iterator();
            this.failure = failure;
        }

        @Override
        protected Optional<TransferEvent> readEvent(CancellationToken cancellation) {
            if (events.hasNext()) {
                return Optional.of(events.next());
            }
            if (failure != null) {
                throw failure;
            }
            return Optional.empty();
        }

        @Override
        protected void release() {
            closed = true;
        }
    }
}
