package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.scalar;
import static guru.interlis.db.SpatialIndexFixtures.assertIndex;
import static guru.interlis.db.SpatialIndexFixtures.assertSearch;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class Smart2StructureGeometryStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest(name = "{0} XTF {1}")
    @CsvSource({"GEOPACKAGE,23", "GEOPACKAGE,24", "POSTGIS,23", "POSTGIS,24"})
    void movesStructureBetweenConcreteTablesAndRollsBackLateFailure(Backend backend, int version) throws Exception {
        var db = POSTGIS.target(work.resolve("smart2-structure.gpkg"), backend);
        var fixture = new Smart2StructureGeometryFixtures(work, version);
        fixture.schema(db, true);
        assertCliSuccess(db, "import", fixture.model, "marks", fixture.input);
        var update = fixture.retyped();
        String parent;
        String tagged;
        try (var sql = db.connect()) {
            parent = scalar(sql, "SELECT t_id FROM " + db.table("survey"));
            tagged = scalar(sql, "SELECT t_id FROM " + db.table("tagged") + " WHERE t_seq = 0");
            assertNotNull(parent);
            assertNotNull(tagged);
            assertStructureRows(db, sql, parent, false);
            assertHelpers(db, sql, false);
            assertIndex(db, sql, "tagged_route", "route");
            assertIndex(db, sql, "tagged_anchor", "anchor");
            assertSearch(db, sql, "tagged_route", "route", "2600500", "1200500", true);
            assertSearch(db, sql, "tagged_anchor", "anchor", "2600200", "1200200", true);
        }

        var broken = Files.writeString(work.resolve("broken.xtf"), Files.readString(update) + "<broken/>");
        assertCliFailure(db, "update", fixture.model, "marks", broken, "XML");
        try (var sql = db.connect()) {
            assertEquals(tagged, scalar(sql, "SELECT t_id FROM " + db.table("tagged") + " WHERE t_seq = 0"));
            assertStructureRows(db, sql, parent, false);
            assertHelpers(db, sql, false);
            assertSearch(db, sql, "tagged_route", "route", "2600500", "1200500", true);
            assertSearch(db, sql, "measured", "anchor", "2600900", "1200100", false);
        }

        assertCliSuccess(db, "update", fixture.model, "marks", update);
        try (var sql = db.connect()) {
            assertEquals(parent, scalar(sql, "SELECT t_id FROM " + db.table("survey")));
            assertStructureRows(db, sql, parent, true);
            assertHelpers(db, sql, true);
            assertEquals("0", scalar(sql, "SELECT COUNT(*) FROM " + db.table("tagged") + " WHERE t_id = " + tagged));
            assertSearch(db, sql, "tagged_route", "route", "2600500", "1200500", false);
            assertSearch(db, sql, "tagged_anchor", "anchor", "2600200", "1200200", false);
            assertSearch(db, sql, "measured", "anchor", "2600900", "1200100", true);
        }

        var exported = work.resolve("updated.xtf");
        assertCliSuccess(db, "export", fixture.model, "marks", exported);
        fixture.assertDelivery(exported, true);
    }

    private static void assertStructureRows(Target db, Connection sql, String parent, boolean retyped) throws Exception {
        String branches = """
                SELECT 'tagged' AS kind, t_seq, t_basket, survey_marks FROM %s
                UNION ALL SELECT 'mark', t_seq, t_basket, survey_marks FROM %s
                UNION ALL SELECT 'measured', t_seq, t_basket, survey_marks FROM %s
                ORDER BY t_seq
                """.formatted(db.table("tagged"), db.table("mark"), db.table("measured"));
        var types = List.of(retyped ? "measured" : "tagged", "mark", "measured", "tagged");
        String basket = scalar(sql, "SELECT t_basket FROM " + db.table("survey"));
        try (var statement = sql.createStatement(); var rows = statement.executeQuery(branches)) {
            for (int sequence = 0; sequence < types.size(); sequence++) {
                assertTrue(rows.next());
                assertEquals(types.get(sequence), rows.getString("kind"));
                assertEquals(sequence, rows.getInt("t_seq"));
                assertEquals(basket, rows.getString("t_basket"));
                assertEquals(parent, rows.getString("survey_marks"));
            }
            assertFalse(rows.next());
        }
    }

    private static void assertHelpers(Target db, Connection sql, boolean retyped) throws Exception {
        for (String geometry : List.of("anchor", "route")) {
            String helper = db.table("tagged_" + geometry);
            String tagged = db.table("tagged");
            assertEquals(retyped ? "1" : "2", scalar(sql, "SELECT COUNT(*) FROM " + helper));
            assertEquals(retyped ? "1" : "2", scalar(sql, "SELECT COUNT(*) FROM " + helper
                    + " h JOIN " + tagged + " t ON h.t_id = t.t_id AND h.t_basket = t.t_basket"));
            assertEquals("1", scalar(sql, "SELECT COUNT(*) FROM " + helper + " WHERE " + geometry + " IS NULL"));
        }
    }
}
