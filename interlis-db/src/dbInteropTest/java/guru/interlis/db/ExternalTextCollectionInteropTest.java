package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Set;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.catalogKeys;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.DbTestSupport.indexColumns;
import static guru.interlis.db.ExternalTextCollectionFixture.MODEL;
import static guru.interlis.db.ExternalTextCollectionFixture.ORIGINAL;
import static guru.interlis.db.ExternalTextCollectionFixture.SHORTENED;
import static guru.interlis.db.ExternalTextCollectionFixture.assertDelivery;
import static guru.interlis.db.ExternalTextCollectionFixture.assertStored;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ExternalTextCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() { POSTGIS.close(); }

    @Test void geoPackage24() throws Exception { exchange(null); }
    @Test void postgis24() throws Exception { exchange(POSTGIS.container()); }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        var fixture = ExternalTextCollectionFixture.load(work);
        var baseline = new TestDatabase(work, postgres, "external_text_collection_reference");
        var own = baseline.peer("external_text_collection_native");
        var reference = new ReferenceTool(work, baseline.postgis());
        ExternalTextCollectionFixture.prepareUuidExtension(baseline);
        schema(reference, baseline, work, MODEL, "newClass", "--sqlExtRefCols", "--createFk", "--createFkIdx");
        assertSchemaWithIdentityColumns(own, MODEL, fixture.source(), "--sql-ext-ref-cols", "--create-fk", "--create-fk-idx");
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
            assertEquals(indexColumns(baseline, expected), indexColumns(own, actual));
            assertEquals(foreignKeyColumns(baseline, expected), foreignKeyColumns(own, actual));
            assertReferenceCatalog(own, actual);
        }

        importDataset(reference, baseline, "source", fixture.delivery());
        assertStored(baseline, ORIGINAL);
        var nativeExport = work.resolve("native-export.xtf");
        assertCliSuccess(baseline, "export", MODEL, "source", nativeExport);
        assertDelivery(nativeExport, ORIGINAL);

        assertCliSuccess(own, "import", MODEL, "source", fixture.delivery());
        assertStored(own, ORIGINAL);
        var referenceExport = work.resolve("reference-export.xtf");
        exportDataset(reference, own, "source", referenceExport);
        assertDelivery(referenceExport, ORIGINAL);

        assertCliSuccess(own, "update", MODEL, "source", fixture.update());
        assertStored(own, SHORTENED);
        var updatedExport = work.resolve("updated-export.xtf");
        exportDataset(reference, own, "source", updatedExport);
        assertDelivery(updatedExport, SHORTENED);
    }

    private static void assertReferenceCatalog(TestDatabase db, Connection sql) throws SQLException {
        var indexed = indexColumns(db, sql);
        assertTrue(indexed.containsAll(Set.of("asset:singlelink", "asset:singlerelated",
                "asset_links:links", "asset_related:related")), indexed::toString);
        var keys = foreignKeyColumns(db, sql);
        assertTrue(keys.containsAll(Set.of("asset_links:asset_links:asset", "asset_related:asset_related:asset",
                "asset_links:t_basket:t_ili2db_basket", "asset_related:t_basket:t_ili2db_basket")), keys::toString);
        assertFalse(keys.stream().anyMatch(key -> key.endsWith(":target")), keys::toString);
        assertEquals(Set.of("asset:singlelink", "asset:singlerelated", "asset_links:links", "asset_related:related"),
                catalogKeys(sql, "SELECT colowner || ':' || sqlname FROM " + db.table("t_ili2db_attrname") + " WHERE target='target'"));
        assertEquals(Set.of("asset_links:asset_links:asset", "asset_related:asset_related:asset"),
                catalogKeys(sql, "SELECT tablename || ':' || columnname || ':' || setting FROM " + db.table("t_ili2db_column_prop")
                        + " WHERE tag='ch.ehi.ili2db.foreignKey' AND tablename IN ('asset', 'asset_links', 'asset_related')"));
    }
}
