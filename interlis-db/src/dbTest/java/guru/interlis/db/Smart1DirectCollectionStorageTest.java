package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertExportRejected;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.execute;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.SmartDirectCollectionFixtures.assertRows;
import static guru.interlis.db.SmartDirectCollectionFixtures.objectId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class Smart1DirectCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void updatesSharedAndSeparateOwnersAndRejectsACollectionOfTheWrongSubtype(Backend backend) throws Exception {
        var shared = SmartDirectCollectionFixtures.shared(work);
        var branches = SmartDirectCollectionFixtures.branches(work);
        var db = POSTGIS.target(work.resolve("smart1-collections.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, shared.model(), shared.source(), "--model", branches.model(),
                "--model-file", branches.source().toString(), "--inheritance", "smart1", "--create-fk");
        assertCliSuccess(db, "import", shared.model(), "shared", shared.delivery());
        assertCliSuccess(db, "import", branches.model(), "branches", branches.delivery());

        var output = work.resolve("shared-output.xtf");
        try (var sql = db.connect()) {
            var ids = ownerIds(db, sql);
            String stationAlias = "SELECT singlealias FROM " + db.table("site") + " WHERE t_id = " + ids.get(1);
            assertEquals("station tag", scalar(sql, stationAlias));
            assertRows(db, sql, "site", "fixture-station", "Labels", List.of("b", "a", "b"));
            assertRows(db, sql, "site", "fixture-station", "Aliases", List.of("central", "west", "west"));
            assertRows(db, sql, "site", "fixture-station", "Notes", List.of("new", "old"));
            assertRows(db, sql, "building", "fixture-building", "Labels", List.of("b", "a", "b"));
            assertRows(db, sql, "bridge", "fixture-bridge", "Labels", List.of("north", "south"));

            assertCliSuccess(db, "update", shared.model(), "shared", shared.update());
            assertCliSuccess(db, "update", branches.model(), "branches", branches.update());
            assertEquals(ids, ownerIds(db, sql));
            assertNull(scalar(sql, stationAlias));
            assertRows(db, sql, "site", "fixture-station", "Labels", List.of("a", "b"));
            assertRows(db, sql, "site", "fixture-station", "Aliases", List.of());
            assertRows(db, sql, "site", "fixture-station", "Notes", List.of("old"));
            assertRows(db, sql, "site", "fixture-shelter", "Labels", List.of());
            assertRows(db, sql, "building", "fixture-building", "Labels", List.of("a", "b"));
            assertRows(db, sql, "bridge", "fixture-bridge", "Labels", List.of());

            assertCliSuccess(db, "export", shared.model(), "shared", output);
            shared.assertSharedDelivery(readDataSection(output, 24), true);
            String shelter = objectId(db, sql, "site", "fixture-shelter");
            execute(sql, "UPDATE " + db.table("site_notes") + " SET site_notes = " + shelter);
            assertExportRejected(db, shared.model(), "shared", output, shared.model() + ".Data.Station.Notes");
        }
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void rejectsAddingACollectionToAnExistingSharedOwner(Backend backend) throws Exception {
        var shared = SmartDirectCollectionFixtures.shared(work);
        var db = POSTGIS.target(work.resolve("existing-collection-owner.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, shared.model(), shared.source(), "--inheritance", "smart1");
        assertCliSuccess(db, "import", shared.model(), "shared", shared.delivery());
        var extension = Files.writeString(work.resolve("AdditionalCollections24.ili"), """
                INTERLIS 2.4;
                MODEL AdditionalCollections24 (en) AT "https://example.org/interlis/db" VERSION "1" =
                  IMPORTS SharedCollections24;
                  TOPIC Data EXTENDS SharedCollections24.Data =
                    CLASS Terminal EXTENDS SharedCollections24.Data.Site =
                      Platforms : LIST OF TEXT*40;
                    END Terminal;
                  END Data;
                END AdditionalCollections24.
                """);
        try (var sql = db.connect()) {
            var catalog = DbSchemaCatalog.read(sql, db.postgis(), db.schema());
            assertCliFailure(db, "schemaimport", "AdditionalCollections24", null, extension,
                    "would change existing table site for AdditionalCollections24.Data.Terminal.Platforms"
                            + " (requires a new collection table site_platforms)",
                    "--add-models", "--model-file", shared.source().toString());
            catalog.assertSameAs(DbSchemaCatalog.read(sql, db.postgis(), db.schema()));
        }
        var output = work.resolve("existing-owner.xtf");
        assertCliSuccess(db, "export", shared.model(), "shared", output);
        shared.assertSharedDelivery(readDataSection(output, 24), false);
    }

    private static List<String> ownerIds(Target db, Connection sql) throws Exception {
        return List.of(objectId(db, sql, "site", "fixture-site"), objectId(db, sql, "site", "fixture-station"),
                objectId(db, sql, "site", "fixture-shelter"), objectId(db, sql, "building", "fixture-building"),
                objectId(db, sql, "bridge", "fixture-bridge"));
    }
}
