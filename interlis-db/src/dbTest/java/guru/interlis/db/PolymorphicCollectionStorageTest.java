package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertExportRejected;
import static guru.interlis.db.DbTestSupport.assertMissingTarget;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.execute;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.PolymorphicCollectionFixture.MODEL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PolymorphicCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void storesReferencesInTheDeclaredBaseAndRollsBackMissingTargets(Backend backend) throws Exception {
        var fixture = PolymorphicCollectionFixture.create(work);
        var db = POSTGIS.target(work.resolve("targets.gpkg"), backend);
        fixture.schema(db, "newClass");
        assertCliSuccess(db, "import", MODEL, "assets", fixture.source());
        try (var sql = db.connect()) {
            var keys = foreignKeyColumns(db, sql);
            assertTrue(keys.contains("asset_links:links:instrument"), keys::toString);
            assertTrue(keys.contains("asset_limited:limited:instrument"), keys::toString);
            assertTrue(keys.contains("asset:link:instrument"), keys::toString);
            var root = db.table("instrument");
            var items = db.table("asset_links");
            var selected = " WHERE t_seq = 1";
            var gaugeId = scalar(sql, "SELECT t_id FROM " + root + " WHERE t_ili_tid = 'gauge'");
            var meterId = scalar(sql, "SELECT t_id FROM " + root + " WHERE t_ili_tid = 'meter'");
            var itemId = scalar(sql, "SELECT t_id FROM " + items + selected);
            assertEquals(meterId, scalar(sql, "SELECT links FROM " + items + selected));
            assertEquals(gaugeId, scalar(sql, "SELECT links FROM " + items + " WHERE t_seq = 0"));
            assertNotNull(itemId);

            var bad = PolymorphicCollectionFixture.delivery(work, "broken", "missing");
            assertCliFailure(db, "update", MODEL, "assets", bad,
                    "Cannot encode reference from owner at " + MODEL + ".Data.Asset.Links to missing");
            assertEquals(itemId, scalar(sql, "SELECT t_id FROM " + items + selected));
            assertEquals(meterId, scalar(sql, "SELECT links FROM " + items + selected));
        }
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void rejectsReferenceCollectionsWhoseTargetAndOwnerShareATable(Backend backend) throws Exception {
        String model = "SharedRef24";
        var source = work.resolve(model + ".ili");
        String definition = """
                INTERLIS 2.4;
                MODEL SharedRef24 (en) AT "https://example.org/interlis/db" VERSION "1" =
                  TOPIC Data =
                    CLASS Site = Name : TEXT*40; END Site;
                    CLASS Station EXTENDS Site = END Station;
                    CLASS Shelter EXTENDS Site =
                      Stops : LIST OF REFERENCE TO Station;
                    END Shelter;
                  END Data;
                END SharedRef24.
                """;
        Files.writeString(source, definition);
        var db = POSTGIS.target(work.resolve("shared-target.gpkg"), backend);
        assertCliFailure(db, "schemaimport", model, null, source,
                "target their own physical owner table at SharedRef24.Data.Shelter.Stops",
                "--create-basket-col", "--create-tid-col", "--inheritance", "smart1");
        assertMissingTarget(db);

        Files.writeString(source, definition.replace("LIST OF", "LIST {0..1} OF"));
        assertSchemaWithIdentityColumns(db, model, source, "--inheritance", "smart1");
    }

    @ParameterizedTest
    @CsvSource({"GEOPACKAGE,smart1", "GEOPACKAGE,smart2", "POSTGIS,smart1", "POSTGIS,smart2"})
    void storesOneTargetPerElementInSmartSchemas(Backend backend, String profile) throws Exception {
        var fixture = PolymorphicCollectionFixture.create(work);
        var db = POSTGIS.target(work.resolve("smart-targets.gpkg"), backend);
        fixture.schema(db, profile);
        assertCliSuccess(db, "import", MODEL, "assets", fixture.source());
        var output = work.resolve("published.xtf");
        assertCliSuccess(db, "export", MODEL, "assets", output);
        PolymorphicCollectionFixture.assertTransfer(output);

        try (var sql = db.connect()) {
            var keys = foreignKeyColumns(db, sql);
            assertTrue(keys.contains("asset_links:links_gauge:gauge"), keys::toString);
            assertTrue(keys.contains("asset_links:links_meter:meter"), keys::toString);
            var items = db.table("asset_links");
            var first = " WHERE t_seq = 0";
            var meterId = scalar(sql, "SELECT t_id FROM " + db.table("meter") + " WHERE t_ili_tid = 'meter'");
            assertNull(scalar(sql, "SELECT links_meter FROM " + items + first));
            assertNotNull(scalar(sql, "SELECT links_gauge FROM " + items + first));
            var patch = "UPDATE " + items + " SET links_meter = ";
            execute(sql, patch + meterId + first);
            assertExportRejected(db, MODEL, "assets", output, "Multiple stored values for " + MODEL + ".Data.Asset.Links");
            execute(sql, patch + "NULL" + first);

            var update = PolymorphicCollectionFixture.delivery(work, "changed", "meter");
            assertCliSuccess(db, "update", MODEL, "assets", update);
            assertEquals(meterId, scalar(sql, "SELECT links_meter FROM " + items + first));
            assertNull(scalar(sql, "SELECT links_gauge FROM " + items + first));

            var duplicate = Files.writeString(work.resolve("other.xtf"), Files.readString(fixture.source())
                    .replace("fixture-basket", "other-basket").replace("i:tid=\"owner\"", "i:tid=\"other-owner\"")
                    .replace("\"gauge\"", "\"other-gauge\"").replace("\"meter\"", "\"other-meter\""));
            assertCliSuccess(db, "import", MODEL, "other", duplicate);
            var otherOwner = scalar(sql, "SELECT t_id FROM " + db.table("asset") + " WHERE t_ili_tid = 'other-owner'");
            execute(sql, patch + meterId + " WHERE asset_links = " + otherOwner + " AND t_seq = 1");
            assertCliFailure(db, "delete", MODEL, "assets", null, "Cannot delete referenced object T_Id " + meterId);
            assertEquals("6", scalar(sql, "SELECT count(*) FROM " + items));
        }
    }
}
