package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.scalar;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class ReferenceOwnerCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll static void stopPostgis() { POSTGIS.close(); }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void referenceHelpersUseDeclaredClassFragments(Backend backend) throws Exception {
        var fixture = ReferenceOwnerCollectionFixture.hierarchy(work);
        var db = POSTGIS.target(work.resolve("hierarchy-references.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, fixture.model(), fixture.source(), "--create-fk");
        assertCliSuccess(db, "import", fixture.model(), "owner", fixture.delivery());
        var invalid = Files.writeString(work.resolve("invalid.xtf"), Files.readString(fixture.delivery())
                .replace("<OwnTargets i:ref=\"t2\"/>", "<OwnTargets i:ref=\"missing\"/>"));
        assertCliFailure(db, "update", fixture.model(), "owner", invalid, "missing");
        try (var sql = db.connect()) {
            var parentId = scalar(sql, "SELECT t_id FROM " + db.table("parent"));
            assertEquals(parentId, scalar(sql, "SELECT t_id FROM " + db.table("leaf")));
            assertEquals(parentId, scalar(sql, "SELECT DISTINCT parent_localtargets FROM "
                    + db.table("parent_localtargets")));
            assertEquals(parentId, scalar(sql, "SELECT DISTINCT leaf_owntargets FROM "
                    + db.table("leaf_owntargets")));
            assertEquals("2", scalar(sql, "SELECT count(*) FROM " + db.table("leaf_owntargets")));
        }
    }
}
