package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;
import java.util.Set;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.execute;
import static guru.interlis.db.DbTestSupport.foreignKeyColumns;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.DependentReferenceCollectionFixtures.CATALOGUE_MODEL;
import static guru.interlis.db.DependentReferenceCollectionFixtures.MODEL;
import static guru.interlis.db.DependentReferenceCollectionFixtures.SOURCE_BASKET;
import static guru.interlis.db.DependentReferenceCollectionFixtures.assertDelivery;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class DependentReferenceCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void protectsTargetsOutsideTheSelectedModel(Backend backend) throws Exception {
        var db = POSTGIS.target(work.resolve("dependent-collections.gpkg"), backend);
        var fixture = new DependentReferenceCollectionFixtures(work);
        fixture.schema(db);
        assertCliSuccess(db, "import", CATALOGUE_MODEL, "catalogue", fixture.catalogue);
        assertCliSuccess(db, "import", MODEL, "owners", fixture.owners);
        var output = work.resolve("owners-out.xtf");
        assertCliSuccess(db, "export", MODEL, null, output, "--basket", SOURCE_BASKET);
        assertDelivery(output, false);

        try (var sql = db.connect()) {
            assertEquals(Set.of(), foreignKeyColumns(db, sql));
            assertCliFailure(db, "delete", CATALOGUE_MODEL, "catalogue", null, "Cannot delete referenced object T_Id");
            assertEquals("2", scalar(sql, "SELECT count(*) FROM " + db.table("entry")));
            execute(sql, "UPDATE " + db.table("asset") + " SET singlelink=NULL, singlerelated=NULL");
            assertCliFailure(db, "delete", CATALOGUE_MODEL, "catalogue", null, "at asset_");
            assertEquals("2", scalar(sql, "SELECT count(*) FROM " + db.table("entry")));
        }

        assertCliSuccess(db, "delete", MODEL, "owners", null);
        assertCliSuccess(db, "delete", CATALOGUE_MODEL, "catalogue", null);
        try (var sql = db.connect()) {
            assertEquals("0", scalar(sql, "SELECT count(*) FROM " + db.table("entry")));
        }
    }
}
