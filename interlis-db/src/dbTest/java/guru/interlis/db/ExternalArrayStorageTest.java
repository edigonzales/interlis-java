package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.ExternalArrayFixture.FIRST;
import static guru.interlis.db.ExternalArrayFixture.MODEL;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class ExternalArrayStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll static void stopPostgis() { POSTGIS.close(); }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void numericArrayResolvesAcrossDatasetsAndProtectsItsTarget(Backend backend) throws Exception {
        var fixture = ExternalArrayFixture.create(work);
        var db = POSTGIS.target(work.resolve("external-arrays.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, MODEL, fixture.source(), "--coalesce-array");
        assertCliFailure(db, "import", MODEL, "array", fixture.owner(), "in the schema");
        try (var sql = db.connect()) {
            assertEquals("0", scalar(sql, "SELECT count(*) FROM " + db.table("asset")));
        }
        assertCliSuccess(db, "import", MODEL, "catalogue", fixture.catalogue());
        assertCliSuccess(db, "import", MODEL, "array", fixture.owner());
        try (var sql = db.connect()) {
            String arrayEntry = db.postgis() ? "related[1]" : "json_extract(related, '$[0]')";
            assertEquals(scalar(sql, "SELECT t_id FROM " + db.table("target") + " WHERE t_ili_tid = '" + FIRST + "'"),
                    scalar(sql, "SELECT " + arrayEntry + " FROM " + db.table("asset") + " WHERE t_ili_tid = 'source'"));
        }
        assertCliSuccess(db, "export", MODEL, "array", work.resolve("owner-only.xtf"));
        assertCliFailure(db, "delete", MODEL, "catalogue", null, "Cannot delete referenced");
        assertCliSuccess(db, "delete", MODEL, "array", null);
        assertCliSuccess(db, "delete", MODEL, "catalogue", null);
    }
    @ParameterizedTest
    @EnumSource(Backend.class)
    void textArrayKeepsOidWithoutCatalogueRows(Backend backend) throws Exception {
        var fixture = ExternalArrayFixture.create(work);
        var db = POSTGIS.target(work.resolve("external-text-arrays.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, MODEL, fixture.source(), "--coalesce-array", "--sql-ext-ref-cols");
        assertCliSuccess(db, "import", MODEL, "array", fixture.owner());
        try (var sql = db.connect()) {
            String first = db.postgis() ? "related[1]" : "json_extract(related, '$[0]')";
            assertEquals(FIRST, scalar(sql, "SELECT " + first + " FROM " + db.table("asset") + " WHERE t_ili_tid = 'source'"));
            assertEquals("0", scalar(sql, "SELECT count(*) FROM " + db.table("target")));
        }
    }
}
