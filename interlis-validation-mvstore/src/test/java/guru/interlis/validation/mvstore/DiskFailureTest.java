package guru.interlis.validation.mvstore;

import guru.interlis.execution.CancellationToken;
import guru.interlis.validation.DatasetOptions;
import guru.interlis.validation.DatasetValidator;
import guru.interlis.validation.InputDescriptor;
import guru.interlis.validation.InputId;
import guru.interlis.validation.InputRole;
import guru.interlis.validation.StorageArea;
import guru.interlis.validation.ValidationObjectTable;
import guru.interlis.validation.ValidationStorage;
import guru.interlis.validation.ValidationStreamException;
import org.h2.mvstore.MVStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static guru.interlis.validation.mvstore.StorageParityTest.fixture;
import static guru.interlis.validation.mvstore.StorageParityTest.reader;
import static org.junit.jupiter.api.Assertions.*;

class DiskFailureTest {
    @TempDir Path root;

    @Test
    void deliversAnUnobservedBackgroundWriteFailureAtClose() throws ReflectiveOperationException, IOException {
        var disk = MvStoreValidationStorage.open(root, MvStoreOptions.defaults());
        try (disk) {
            var store = underlyingStore(disk);
            var writeFailure = new IOException("background write probe");
            store.backgroundExceptionHandler.uncaughtException(Thread.currentThread(), writeFailure);
            var reported = assertThrows(UncheckedIOException.class, disk::close);
            assertSame(writeFailure, reported.getCause().getCause());
        }
        try (var children = Files.list(root)) {
            assertEquals(0, children.count());
        }
    }

    @Test
    void aHeaderWriteFailureMakesTheInstalledPayloadInaccessible() throws ReflectiveOperationException, IOException {
        var fixture = fixture();
        var token = CancellationToken.none();
        try (var disk = MvStoreValidationStorage.open(root, MvStoreOptions.defaults());
             var run = DatasetValidator.session(fixture.plan(), DatasetOptions.defaults(), disk);
             var input = reader(fixture, """
                     <Data i:bid='b'>
                       <Item i:tid='i'><code>value</code><owner i:ref='o'/></Item>
                       <Owner i:tid='o'/>
                     </Data>
                     """)) {
            var objects = disk.objects();
            var store = underlyingStore(disk);
            assertTrue(objects.getPayload(new byte[]{1}).isEmpty());
            assertFalse(store.getMapNames().contains("OBJECT_PAYLOADS"));
            var headers = store.<byte[], byte[]>openMap("OBJECT_HEADERS");
            // Reads on the closed H2 map still work. Its next write must fail.
            store.removeMap(headers);
            var failure = assertThrows(UncheckedIOException.class, () ->
                    run.readInput(new InputDescriptor(new InputId("p"), InputRole.PRIMARY), input, token));

            var payloads = store.<byte[], byte[]>openMap("OBJECT_PAYLOADS");
            assertEquals(1, payloads.sizeAsLong());
            assertTrue(headers.isEmpty());
            var key = payloads.firstKey();
            assertSame(failure, assertThrows(UncheckedIOException.class, () -> objects.getHeader(key)));
            assertSame(failure, assertThrows(UncheckedIOException.class, () -> objects.getPayload(key)));
            assertSame(failure, assertThrows(UncheckedIOException.class, disk::checkpoint));
            assertThrows(ValidationStreamException.class, () -> run.finish(token));
        }
        try (var children = Files.list(root)) {
            assertEquals(0, children.count());
        }
    }

    @Test
    void aFinalCheckpointFailureMakesTheDatasetTerminalBeforeAReport() {
        var fixture = fixture();
        var plan = fixture.plan();
        var token = CancellationToken.none();
        try (var disk = MvStoreValidationStorage.open(root, MvStoreOptions.defaults());
             var input = reader(fixture, "<Data i:bid='b'><Owner i:tid='o'/></Data>")) {
            var fault = new ValidationStorage() {
                private int checkpoints;

                @Override
                public guru.interlis.validation.ValidationTable table(StorageArea area) {
                    return disk.table(area);
                }

                @Override
                public ValidationObjectTable objects() {
                    return disk.objects();
                }

                @Override
                public void checkpoint() {
                    if (++checkpoints == 3) {
                        throw new UncheckedIOException("Final write failed", new IOException("probe"));
                    }
                    disk.checkpoint();
                }

                @Override
                public guru.interlis.validation.StorageUsage usage() {
                    return disk.usage();
                }

                @Override
                public void close() { }
            };
            try (var run = DatasetValidator.session(plan, DatasetOptions.defaults(), fault)) {
                run.readInput(new InputDescriptor(new InputId("p"), InputRole.PRIMARY), input, token);
                var failure = assertThrows(UncheckedIOException.class, () -> run.finish(token));
                assertEquals("Final write failed", failure.getMessage());
                assertThrows(ValidationStreamException.class, () -> run.finish(token));
            }
        }
    }

    private static MVStore underlyingStore(MvStoreValidationStorage disk) throws ReflectiveOperationException {
        var storeField = MvStoreValidationStorage.class.getDeclaredField("store");
        assertTrue(storeField.trySetAccessible());
        return (MVStore) storeField.get(disk);
    }
}
