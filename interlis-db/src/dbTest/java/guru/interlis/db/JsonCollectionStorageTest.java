package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertExportRejected;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.execute;
import static guru.interlis.db.DbTestSupport.scalar;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class JsonCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll static void stopPostgis() { POSTGIS.close(); }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void scalarJsonStoresExactNumbersAndRejectsWrongTokenTypes(Backend backend) throws Exception {
        var fixture = JsonCollectionFixture.scalars(work);
        var db = POSTGIS.target(work.resolve("json-collections.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, fixture.model(), fixture.source(), "--coalesce-json");
        assertCliSuccess(db, "import", fixture.model(), "json", fixture.input());
        var output = work.resolve("values.xtf");
        assertCliSuccess(db, "export", fixture.model(), "json", output);
        try (var sql = db.connect()) {
            var table = db.table("asset");
            String populated = " FROM " + table + " WHERE t_ili_tid = 'values'";
            assertEquals("[9007199254740993.125]", scalar(sql, "SELECT amount" + populated));
            assertEquals("[9007199254740993]", scalar(sql, "SELECT wide" + populated));
            assertNull(scalar(sql, "SELECT amount FROM " + table + " WHERE t_ili_tid = 'empty'"));
            execute(sql, "UPDATE " + table + " SET amount = '[true]' WHERE t_ili_tid = 'values'");
        }
        assertExportRejected(db, fixture.model(), "json", output, fixture.model() + ".Data.Asset.Amount");
    }
    @ParameterizedTest
    @EnumSource(Backend.class)
    void jsonReferencesKeepWireKeysAndRejectDamagedObjects(Backend backend) throws Exception {
        var fixture = JsonCollectionFixture.references(work);
        var db = POSTGIS.target(work.resolve("json-references.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, fixture.model(), fixture.source(), "--coalesce-json", "--sql-ext-ref-cols");
        assertCliSuccess(db, "import", fixture.model(), "json", fixture.input());
        var output = work.resolve("references.xtf");
        assertCliSuccess(db, "export", fixture.model(), "json", output);
        try (var sql = db.connect()) {
            String target = db.postgis() ? "related #>> '{0,@ref}'" : "json_extract(related, '$[0].@ref')";
            assertEquals(ExternalArrayFixture.FIRST, scalar(sql, "SELECT " + target + " FROM " + db.table("asset")
                    + " WHERE t_ili_tid = 'values'"));
            execute(sql, "UPDATE " + db.table("asset")
                    + " SET links = '[{\"@type\":\"REF\"}]' WHERE t_ili_tid = 'values'");
        }
        assertExportRejected(db, fixture.model(), "json", output, "Invalid JSON reference");
    }
    @ParameterizedTest
    @EnumSource(Backend.class)
    void nestedCollectionsUseArraysEvenForOneChild(Backend backend) throws Exception {
        var fixture = JsonCollectionFixture.nested(work, 24);
        var db = POSTGIS.target(work.resolve("json-nested.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, fixture.model(), fixture.source(), "--coalesce-json");
        assertCliSuccess(db, "import", fixture.model(), "json", fixture.input());
        try (var sql = db.connect()) {
            String row = " FROM " + db.table("asset") + " WHERE t_ili_tid = 'single'";
            String length = db.postgis() ? "jsonb_array_length(entries->0->'Children')"
                    : "json_array_length(entries, '$[0].Children')";
            assertEquals("1", scalar(sql, "SELECT " + length + row));
            String child = db.postgis() ? "entries #>> '{0,Children,0,Label}'"
                    : "json_extract(entries, '$[0].Children[0].Label')";
            assertEquals("only", scalar(sql, "SELECT " + child + row));
        }
    }
}
