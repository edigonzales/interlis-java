package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.SmartDirectCollectionFixtures.assertRows;
import static guru.interlis.db.SmartDirectCollectionFixtures.objectId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class Smart2DirectCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void mutatesTheCollectionsOfEachConcreteTable(Backend backend) throws Exception {
        var branches = SmartDirectCollectionFixtures.branches(work);
        var db = POSTGIS.target(work.resolve("smart2-collections.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, branches.model(), branches.source(), "--inheritance", "smart2", "--create-fk");
        assertCliSuccess(db, "import", branches.model(), "branches", branches.delivery());
        var independent = branches.copyDelivery(work.resolve("independent.xtf"), "independent");
        assertCliSuccess(db, "import", branches.model(), "independent", independent);

        try (var sql = db.connect()) {
            var ids = ownerIds(db, sql);
            String buildingLabel = "SELECT singlelabel FROM " + db.table("building") + " WHERE t_id = " + ids.get(0);
            String bridgeLabel = "SELECT singlelabel FROM " + db.table("bridge") + " WHERE t_id = " + ids.get(1);
            assertNull(scalar(sql, buildingLabel));
            assertEquals("bridge tag", scalar(sql, bridgeLabel));
            String dataset = scalar(sql, "SELECT t_id FROM " + db.table("t_ili2db_dataset") + " WHERE datasetname = 'branches'");
            String independentOwner = objectId(db, sql, "building", "independent-building");
            assertRows(db, sql, "building", "fixture-building", "Labels", List.of("b", "a", "b"));
            assertRows(db, sql, "bridge", "fixture-bridge", "Labels", List.of("north", "south"));

            assertCliSuccess(db, "update", branches.model(), "branches", branches.update());
            assertEquals(ids, ownerIds(db, sql));
            assertEquals("building tag", scalar(sql, buildingLabel));
            assertNull(scalar(sql, bridgeLabel));
            assertUpdatedRows(db, sql);

            assertCliSuccess(db, "replace", branches.model(), "branches", branches.update());
            assertNotEquals(ids.get(0), objectId(db, sql, "building", "fixture-building"));
            assertNotEquals(ids.get(1), objectId(db, sql, "bridge", "fixture-bridge"));
            assertEquals(dataset, scalar(sql, "SELECT t_id FROM " + db.table("t_ili2db_dataset") + " WHERE datasetname = 'branches'"));
            assertEquals("0", scalar(sql, "SELECT count(*) FROM " + db.table("building_labels") + " WHERE building_labels = " + ids.get(0)));
            assertUpdatedRows(db, sql);

            assertCliSuccess(db, "delete", branches.model(), "branches", null);
            assertNull(objectId(db, sql, "building", "fixture-building"));
            assertNull(objectId(db, sql, "bridge", "fixture-bridge"));
            assertEquals(independentOwner, objectId(db, sql, "building", "independent-building"));
            assertEquals("3", scalar(sql, "SELECT count(*) FROM " + db.table("building_labels")));
            assertEquals("2", scalar(sql, "SELECT count(*) FROM " + db.table("bridge_labels")));
            assertEquals("1", scalar(sql, "SELECT count(*) FROM " + db.table("building_notes")));
            assertRows(db, sql, "building", "independent-building", "Labels", List.of("b", "a", "b"));
            assertRows(db, sql, "bridge", "independent-bridge", "Aliases", List.of("crossing", "crossing"));
        }
    }

    private static void assertUpdatedRows(Target db, Connection sql) throws Exception {
        assertRows(db, sql, "building", "fixture-building", "Labels", List.of("a", "b"));
        assertRows(db, sql, "building", "fixture-building", "Aliases", List.of());
        assertRows(db, sql, "building", "fixture-building", "Notes", List.of("construction"));
        assertRows(db, sql, "bridge", "fixture-bridge", "Labels", List.of());
        assertRows(db, sql, "bridge", "fixture-bridge", "Aliases", List.of());
    }

    private static List<String> ownerIds(Target db, Connection sql) throws Exception {
        return List.of(objectId(db, sql, "building", "fixture-building"), objectId(db, sql, "bridge", "fixture-bridge"),
                objectId(db, sql, "bridge", "fixture-empty"));
    }
}
