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
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.SpatialIndexFixtures.assertIndex;
import static guru.interlis.db.SpatialIndexFixtures.assertSearch;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class DirectGeometryCollectionStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void storesOptionalPointValuesInGeometryFragments(Backend backend) throws Exception {
        var fixture = DirectGeometryCollectionFixtures.points(work);
        var db = POSTGIS.target(work.resolve("point-fragments.gpkg"), backend);
        if (db.postgis()) {
            fixture.createSchema(db, "--default-epsg", "21781", "--create-geom-index", "--one-geom-per-table", "--create-fk");
        } else {
            fixture.createSchema(db, "--default-epsg", "21781", "--create-geom-index", "--create-fk");
        }
        assertCliSuccess(db, "import", fixture.model(), "points", fixture.input());
        var output = work.resolve("native-points.xtf");
        assertCliSuccess(db, "export", fixture.model(), "points", output);
        DirectGeometryCollectionFixtures.assertPoints(output);

        try (var sql = db.connect()) {
            assertIndex(db, sql, "site", "anchor");
            assertIndex(db, sql, "site_surveyed", "surveyed");
            assertIndex(db, sql, "site_marks", "marks");
            assertSearch(db, sql, "site_surveyed", "surveyed", "2600300.250", "1200400.500", true);
            assertSearch(db, sql, "site_marks", "marks", "600010.375", "200040.750", true);
            assertEquals("2", scalar(sql, "SELECT count(*) FROM " + db.table("site_surveyed") + " part JOIN "
                    + db.table("site") + " owner USING (t_id, t_basket)"));
            assertEquals("1", scalar(sql, "SELECT count(*) FROM " + db.table("site_surveyed") + " WHERE surveyed IS NULL"));

            String input = Files.readString(fixture.input());
            var overflow = Files.writeString(work.resolve("overflow.xtf"), input
                    .replace("<Site i:tid=\"absent\"/>", """
                            <Site i:tid="absent">
                              <Surveyed><g:coord><g:c1>2600301</g:c1><g:c2>1200401</g:c2><g:c3>1</g:c3></g:coord></Surveyed>
                              <Surveyed><g:coord><g:c1>2600302</g:c1><g:c2>1200402</g:c2><g:c3>2</g:c3></g:coord></Surveyed>
                            </Site>
                            """).replace("42.875", "43.125"));
            assertCliFailure(db, "update", fixture.model(), "points", overflow,
                    "Expected at most one BAG element in absent at DirectPointValues24.Data.Site.Surveyed");
            assertCliSuccess(db, "export", fixture.model(), "points", output);
            DirectGeometryCollectionFixtures.assertPoints(output);
        }
    }
}
