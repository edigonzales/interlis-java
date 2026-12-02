package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.ExternalTextCollectionFixture.MODEL;
import static guru.interlis.db.ExternalTextCollectionFixture.ORIGINAL;
import static guru.interlis.db.ExternalTextCollectionFixture.SHORTENED;
import static guru.interlis.db.ExternalTextCollectionFixture.assertDelivery;
import static guru.interlis.db.ExternalTextCollectionFixture.assertStored;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

final class ExternalTextCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() { POSTGIS.close(); }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void updatesTextCollectionsAndRetainsIdentifiersAfterDeletingTheTargets(Backend backend) throws Exception {
        var fixture = ExternalTextCollectionFixture.load(work);
        var db = POSTGIS.target(work.resolve("external-text-collections.gpkg"), backend);
        ExternalTextCollectionFixture.prepareUuidExtension(db);
        assertSchemaWithIdentityColumns(db, MODEL, fixture.source(), "--sql-ext-ref-cols", "--create-fk", "--create-fk-idx");
        assertCliSuccess(db, "import", MODEL, "source", fixture.delivery());
        String owner = assertStored(db, ORIGINAL);
        assertNotNull(owner);

        assertCliSuccess(db, "update", MODEL, "source", fixture.update());
        assertEquals(owner, assertStored(db, SHORTENED));

        assertCliSuccess(db, "import", MODEL, "catalog", fixture.catalog());
        try (var sql = db.connect()) {
            assertEquals("2", scalar(sql, "SELECT count(*) FROM " + db.table("target")));
        }
        assertCliSuccess(db, "delete", MODEL, "catalog", null);
        assertEquals(owner, assertStored(db, SHORTENED));
        var output = work.resolve("updated-source.xtf");
        assertCliSuccess(db, "export", MODEL, "source", output);
        assertDelivery(output, SHORTENED);
    }
}
