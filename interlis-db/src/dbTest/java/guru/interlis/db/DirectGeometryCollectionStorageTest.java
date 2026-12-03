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
    void storesOptionalValuesInGeometryFragments(Backend backend) throws Exception {
        var fixture = DirectGeometryCollectionFixtures.geometry(work);
        var db = POSTGIS.target(work.resolve("geometry-fragments.gpkg"), backend);
        if (db.postgis()) {
            fixture.createSchema(db, "--default-epsg", "21781", "--create-geom-index", "--one-geom-per-table", "--create-fk");
        } else {
            fixture.createSchema(db, "--default-epsg", "21781", "--create-geom-index", "--create-fk");
        }
        assertCliSuccess(db, "import", fixture.model(), "geometry", fixture.input());
        var output = work.resolve("native-geometries.xtf");
        assertCliSuccess(db, "export", fixture.model(), "geometry", output);
        DirectGeometryCollectionFixtures.assertTransfer(output);

        try (var sql = db.connect()) {
            assertIndex(db, sql, "site", "anchor");
            assertIndex(db, sql, "site_surveyed", "surveyed");
            assertIndex(db, sql, "site_marks", "marks");
            assertIndex(db, sql, "site_trace", "trace");
            assertIndex(db, sql, "site_routes", "routes");
            assertIndex(db, sql, "site_footprint", "footprint");
            assertIndex(db, sql, "site_perimeter", "perimeter");
            assertIndex(db, sql, "site_coverage", "coverage");
            assertIndex(db, sql, "site_districts", "districts");
            assertSearch(db, sql, "site_surveyed", "surveyed", "2600300.250", "1200400.500", true);
            assertSearch(db, sql, "site_marks", "marks", "600010.375", "200040.750", true);
            assertSearch(db, sql, "site_trace", "trace", "2602380", "1202360", true);
            assertSearch(db, sql, "site_footprint", "footprint", "2600780", "1200780", true);
            assertSearch(db, sql, "site_districts", "districts", "2601420", "1201420", true);
            assertEquals("2", scalar(sql, "SELECT count(*) FROM " + db.table("site_surveyed") + " part JOIN "
                    + db.table("site") + " owner USING (t_id, t_basket)"));
            assertEquals("1", scalar(sql, "SELECT count(*) FROM " + db.table("site_surveyed") + " WHERE surveyed IS NULL"));
            assertEquals("1", scalar(sql, "SELECT count(*) FROM " + db.table("site_coverage") + " WHERE coverage IS NULL"));

            String input = Files.readString(fixture.input());
            var overflow = Files.writeString(work.resolve("point-overflow.xtf"), input
                    .replace("<Site i:tid=\"absent\"/>", """
                            <Site i:tid="absent">
                              <Surveyed><g:coord><g:c1>2600301</g:c1><g:c2>1200401</g:c2><g:c3>1</g:c3></g:coord></Surveyed>
                              <Surveyed><g:coord><g:c1>2600302</g:c1><g:c2>1200402</g:c2><g:c3>2</g:c3></g:coord></Surveyed>
                            </Site>
                            """).replace("42.875", "43.125"));
            assertCliFailure(db, "update", fixture.model(), "geometry", overflow,
                    "Expected at most one BAG element in absent at DirectGeometryValues24.Data.Site.Surveyed");
            var line = """
                    <Trace><g:polyline>
                      <g:coord><g:c1>2600650</g:c1><g:c2>1200600</g:c2></g:coord>
                      <g:coord><g:c1>2600660</g:c1><g:c2>1200620</g:c2></g:coord>
                    </g:polyline></Trace>
                    """;
            var lineOverflow = Files.writeString(work.resolve("line-overflow.xtf"), input
                    .replace("<Site i:tid=\"absent\"/>", "<Site i:tid=\"absent\">" + line + line + "</Site>")
                    .replace("2600100.125", "2600100.250"));
            assertCliFailure(db, "update", fixture.model(), "geometry", lineOverflow,
                    "Expected at most one LIST element in absent at DirectGeometryValues24.Data.Site.Trace");
            assertCliSuccess(db, "export", fixture.model(), "geometry", output);
            DirectGeometryCollectionFixtures.assertTransfer(output);
        }
    }

    @ParameterizedTest
    @EnumSource(Backend.class)
    void rejectsDirectGeometryWithMultipleElements(Backend backend) throws Exception {
        var fixture = DirectGeometryCollectionFixtures.geometry(work);
        var db = POSTGIS.target(work.resolve("unsupported-geometry.gpkg"), backend);
        var model = Files.writeString(work.resolve("unbounded.ili"), Files.readString(fixture.source())
                .replace("Footprint : LIST {0..1}", "Footprint : LIST {0..*}"));
        assertCliFailure(db, "schemaimport", fixture.model(), null, model,
                "direct geometry collection requires an upper bound of one at DirectGeometryValues24.Data.Site.Footprint",
                "--create-basket-col", "--create-tid-col");
    }
}
