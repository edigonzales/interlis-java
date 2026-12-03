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
import static guru.interlis.db.ExternalHierarchyCollectionFixture.MODEL;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class ExternalHierarchyCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll static void stopPostgis() { POSTGIS.close(); }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void externalReferenceAlternativesProtectTargetsAndRequireUniqueIds(Backend backend) throws Exception {
        var fixture = ExternalHierarchyCollectionFixture.create(work);
        var db = POSTGIS.target(work.resolve("external-hierarchy.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, MODEL, fixture.source(), "--inheritance", "smart2", "--create-fk");
        assertCliSuccess(db, "import", MODEL, "catalog", fixture.catalog());
        var owner = Files.writeString(work.resolve("collections-only.xtf"), Files.readString(fixture.owner())
                .replace("<FirstTarget i:ref=\"t1\"/>", ""));
        assertCliSuccess(db, "import", MODEL, "owner", owner);
        try (var sql = db.connect()) {
            assertEquals("3", scalar(sql, "SELECT count(*) FROM " + db.table("detail_remotetargets")));
        }
        assertCliFailure(db, "delete", MODEL, "catalog", null, "Detail.");
        assertCliSuccess(db, "delete", MODEL, "owner", null);

        var duplicate = Files.writeString(work.resolve("duplicate.xtf"), Files.readString(fixture.catalog())
                .replace("catalog-b", "duplicate-b"));
        assertCliSuccess(db, "import", MODEL, "duplicate", duplicate);
        assertCliFailure(db, "import", MODEL, "owner", owner, "Ambiguous");
        try (var sql = db.connect()) {
            assertEquals("0", scalar(sql, "SELECT count(*) FROM " + db.table("detail_remotetargets")));
            assertEquals("2", scalar(sql, "SELECT count(*) FROM " + db.table("t_ili2db_dataset")));
        }
    }
    @ParameterizedTest
    @EnumSource(Backend.class)
    void externalReferenceTextDoesNotRequirePhysicalTargetTable(Backend backend) throws Exception {
        var fixture = ExternalHierarchyCollectionFixture.create(work);
        var db = POSTGIS.target(work.resolve("external-hierarchy-text.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, MODEL, fixture.source(), "--inheritance", "smart2", "--create-fk", "--sql-ext-ref-cols");
        assertCliSuccess(db, "import", MODEL, "owner", fixture.owner());
        try (var sql = db.connect()) {
            assertEquals("t2", scalar(sql, "SELECT remotetargets FROM " + db.table("detail_remotetargets")
                    + " WHERE t_seq = 0"));
            assertEquals("target", scalar(sql, "SELECT target FROM " + db.table("t_ili2db_attrname")
                    + " WHERE colowner = 'detail_remotetargets' AND sqlname = 'remotetargets'"));
            assertEquals("0", scalar(sql, "SELECT count(*) FROM " + db.table("catone")));
        }
    }
}
