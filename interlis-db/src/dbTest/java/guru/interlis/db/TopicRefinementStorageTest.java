package guru.interlis.db;

import guru.interlis.db.PostgisTestServer.Backend;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Collections;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliFailure;
import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.catalogKeys;
import static guru.interlis.db.DbTestSupport.execute;
import static guru.interlis.db.DbTestSupport.scalar;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TopicRefinementStorageTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();
    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @ParameterizedTest(name = "{displayName} [XTF {0}, {1}]")
    @CsvSource({"23, GEOPACKAGE", "24, GEOPACKAGE", "23, POSTGIS", "24, POSTGIS"})
    void updatesRefinedScalarsInBaseColumns(int version, Backend backend) throws Exception {
        var fixture = new TopicRefinementFixtures(work, version);
        var db = POSTGIS.target(work.resolve("topic-refinement.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, fixture.derived, fixture.derivedSource, "--model-file", fixture.baseSource.toString());
        assertCliSuccess(db, "import", fixture.derived, "input", fixture.delivery("source", "open.weekend", 0));
        var row = "SELECT t_id || ':' || t_basket FROM " + db.table("station") + " WHERE t_ili_tid='one'";
        try (var sql = db.connect()) {
            fixture.assertMapping(db, sql);
            fixture.assertStored(db, sql, "open.weekend", 0);
            var before = scalar(sql, row);
            assertNotNull(before);
            assertCliSuccess(db, "update", fixture.derived, "input", fixture.delivery("changed", "open.daily", 7));
            assertEquals(before, scalar(sql, row));
            fixture.assertStored(db, sql, "open.daily", 7);
        }
        var output = work.resolve("stored.xtf");
        assertCliSuccess(db, "export", fixture.derived, "input", output);
        fixture.assertValues(output, "open.daily", 7);
    }

    @ParameterizedTest(name = "{displayName} [XTF {0}, PostGIS]")
    @CsvSource({"23", "24"})
    void updatesRefinedBigintWithNumericChecks(int version) throws Exception {
        var fixture = new TopicRefinementFixtures(work, version);
        Files.writeString(fixture.baseSource, Files.readString(fixture.baseSource).replace("9007199254741099", "9999999999"));
        Files.writeString(fixture.derivedSource, Files.readString(fixture.derivedSource).replace("9007199254740999", "3999999999"));
        var db = POSTGIS.target(work.resolve("checked-bigint.gpkg"), Backend.POSTGIS);
        assertSchemaWithIdentityColumns(db, fixture.derived, fixture.derivedSource,
                "--model-file", fixture.baseSource.toString(), "--create-num-checks");
        String xtf = Files.readString(fixture.delivery("source", "open.weekend", 0));
        var input = Files.writeString(work.resolve("ten-digits.xtf"), xtf.replace("9007199254740993", "2147483648"));
        assertCliSuccess(db, "import", fixture.derived, "input", input);
        String row = " FROM " + db.table("station") + " WHERE t_ili_tid='one'";
        try (var sql = db.connect()) {
            fixture.assertMapping(db, sql);
            String id = scalar(sql, "SELECT t_id" + row);
            assertNotNull(id);
            assertEquals("2147483648", scalar(sql, "SELECT widesize" + row));
            var updated = Files.writeString(work.resolve("updated.xtf"), xtf.replace("9007199254740993", "3000000000"));
            assertCliSuccess(db, "update", fixture.derived, "input", updated);
            assertEquals(id, scalar(sql, "SELECT t_id" + row));
            assertEquals("3000000000", scalar(sql, "SELECT widesize" + row));
        }
    }

    @ParameterizedTest(name = "{displayName} [XTF {0}, {1}]")
    @CsvSource({"23, GEOPACKAGE", "24, GEOPACKAGE", "23, POSTGIS", "24, POSTGIS"})
    void checksRefinedDecimalAgainstBaseRange(int version, Backend backend) throws Exception {
        var fixture = new TopicRefinementFixtures(work, version);
        var db = POSTGIS.target(work.resolve("checked-decimal.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, fixture.derived, fixture.derivedSource,
                "--model-file", fixture.baseSource.toString(), "--create-num-checks");
        assertCliSuccess(db, "import", fixture.derived, "input", fixture.delivery("source", "open.weekend", 0));
        String table = db.table("station");
        String row = " WHERE t_ili_tid='one'";
        try (var sql = db.connect()) {
            execute(sql, "UPDATE " + table + " SET measure=50.25" + row);
            assertEquals("50.25", scalar(sql, "SELECT measure FROM " + table + row));
            var rejection = assertThrows(SQLException.class, () -> execute(sql, "UPDATE " + table + " SET measure=123.46" + row));
            if (db.postgis()) {
                assertEquals("23514", rejection.getSQLState());
            } else {
                assertTrue(rejection.getMessage().contains("SQLITE_CONSTRAINT_CHECK"), rejection::getMessage);
            }
            assertEquals("50.25", scalar(sql, "SELECT measure FROM " + table + row));
        }
    }

    @ParameterizedTest(name = "{displayName} [XTF {0}, {1}]")
    @CsvSource({"23, GEOPACKAGE", "24, GEOPACKAGE", "23, POSTGIS", "24, POSTGIS"})
    void projectsBaseLeavesAndPreservesExportForUnmappableCode(int version, Backend backend) throws Exception {
        var fixture = new TopicRefinementFixtures(work, version);
        var db = POSTGIS.target(work.resolve("compatible-enum.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, fixture.derived, fixture.derivedSource, "--model-file", fixture.baseSource.toString());
        assertCliSuccess(db, "import", fixture.derived, "input", fixture.delivery("source", "open.weekend", 0));
        var output = work.resolve("reduced.xtf");
        assertCliSuccess(db, "export", fixture.derived, "input", output, "--export-model", fixture.base);
        fixture.assertProjected(output);
        var published = Files.readAllBytes(output);

        Files.writeString(fixture.derivedSource, Files.readString(fixture.derivedSource)
                .replace("(open (daily, weekend))", "(open (daily, weekend), parked)"));
        var withSibling = POSTGIS.target(work.resolve("sibling-enum.gpkg"), backend);
        assertSchemaWithIdentityColumns(withSibling, fixture.derived, fixture.derivedSource,
                "--model-file", fixture.baseSource.toString());
        assertCliSuccess(withSibling, "import", fixture.derived, "input", fixture.delivery("source-sibling", "parked", 0));
        assertCliFailure(withSibling, "export", fixture.derived, "input", output,
                "Cannot project enumeration value parked at " + fixture.derived + ".Region.LocalStation.State",
                "--export-model", fixture.base);
        assertArrayEquals(published, Files.readAllBytes(output));
    }

    @ParameterizedTest(name = "{displayName} [XTF {0}, {1}]")
    @CsvSource({"23, GEOPACKAGE", "24, GEOPACKAGE", "23, POSTGIS", "24, POSTGIS"})
    void rejectsBaseStructureInRefinedAttributeWithoutReplacingExport(int version, Backend backend) throws Exception {
        var fixture = new TopicRefinementFixtures(work, version);
        var db = POSTGIS.target(work.resolve("refined-structure.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, fixture.derived, fixture.derivedSource, "--model-file", fixture.baseSource.toString());
        assertCliSuccess(db, "import", fixture.derived, "input", fixture.delivery("source", "open.weekend", 0));
        var output = work.resolve("reduced.xtf");
        assertCliSuccess(db, "export", fixture.derived, "input", output, "--export-model", fixture.base);
        fixture.assertProjected(output);
        var published = Files.readAllBytes(output);

        try (var sql = db.connect()) {
            fixture.structures.makeStoredTypeInvalid(db, sql);
        }
        assertCliFailure(db, "export", fixture.derived, "input", output, "Unexpected structure type entry",
                "--export-model", fixture.base);
        assertArrayEquals(published, Files.readAllBytes(output));
    }

    @ParameterizedTest(name = "{displayName} [XTF {0}, {1}]")
    @CsvSource({"23, GEOPACKAGE", "24, GEOPACKAGE", "23, POSTGIS", "24, POSTGIS"})
    void updatesRefinedCollectionsAndRollsBackLateTypeErrors(int version, Backend backend) throws Exception {
        var fixture = new TopicRefinementFixtures(work, version);
        var db = POSTGIS.target(work.resolve("refined-list.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, fixture.derived, fixture.derivedSource, "--model-file", fixture.baseSource.toString());
        assertCliSuccess(db, "import", fixture.derived, "input", fixture.delivery("source", "open.weekend", 0));

        String owner = "SELECT t_id || ':' || t_basket FROM " + db.table("station") + " WHERE t_ili_tid='one'";
        String ids = "SELECT CAST(t_id AS TEXT) FROM " + db.table("entry");
        try (var sql = db.connect()) {
            String ownerId = scalar(sql, owner);
            assertNotNull(ownerId);
            var original = catalogKeys(sql, ids);
            fixture.assertStored(db, sql, "open.weekend", 0);

            var reordered = fixture.delivery("reordered", "open.daily", 7, fixture.structures.updatedFields(), "");
            assertCliSuccess(db, "update", fixture.derived, "input", reordered);
            var updated = catalogKeys(sql, ids);
            assertTrue(Collections.disjoint(original, updated));
            assertEquals(ownerId, scalar(sql, owner));
            fixture.assertStored(db, sql, "open.daily", 7, true);

            for (String field : List.of("History", "Observations")) {
                var invalid = fixture.delivery("invalid-" + field, "open.weekend", 9, fixture.structures.fields(),
                        fixture.structures.invalidCollection(field));
                String diagnostic = version == 23
                        ? "Unexpected concrete XTF structure " + fixture.base + ".Core.Entry"
                        : "Cannot encode structure type entry at " + fixture.derived + ".Region.LocalStation." + field;
                assertCliFailure(db, "update", fixture.derived, "input", invalid, diagnostic);
                assertEquals(ownerId, scalar(sql, owner));
                assertEquals(updated, catalogKeys(sql, ids));
                fixture.assertStored(db, sql, "open.daily", 7, true);
            }
        }

        var output = work.resolve("updated.xtf");
        assertCliSuccess(db, "export", fixture.derived, "input", output);
        fixture.assertValues(output, "open.daily", 7, true);
    }

    @ParameterizedTest(name = "{displayName} [XTF {0}, {1}]")
    @CsvSource({"23, GEOPACKAGE", "24, GEOPACKAGE", "23, POSTGIS", "24, POSTGIS"})
    void projectsToIntermediateModelWithInheritedStructureRefinement(int version, Backend backend) throws Exception {
        var fixture = new TopicRefinementFixtures(work, version);
        String leaf = "RefinementLeaf" + version;
        var leafSource = Files.writeString(work.resolve(leaf + ".ili"), """
                INTERLIS 2.%d;
                MODEL %s AT "https://example.org/enum" VERSION "1" =
                  IMPORTS %s;
                  TOPIC Valley EXTENDS %s.Region =
                    CLASS LeafStation EXTENDS %s.Region.LocalStation = END LeafStation;
                  END Valley;
                END %s.
                """.formatted(version % 10, leaf, fixture.derived, fixture.derived, fixture.derived, leaf));
        var db = POSTGIS.target(work.resolve("intermediate.gpkg"), backend);
        assertSchemaWithIdentityColumns(db, leaf, leafSource, "--model-file", fixture.derivedSource.toString(),
                "--model-file", fixture.baseSource.toString());

        String xtf = Files.readString(fixture.delivery("source", "open.weekend", 0));
        if (version == 23) {
            xtf = xtf.replace("NAME=\"" + fixture.derived + "\"", "NAME=\"" + leaf + "\"")
                    .replace(fixture.derived + ".Region.LocalStation", leaf + ".Valley.LeafStation")
                    .replace(fixture.derived + ".Region BID", leaf + ".Valley BID")
                    .replace("</" + fixture.derived + ".Region>", "</" + leaf + ".Valley>");
        } else {
            xtf = xtf.replace("xmlns:d=", "xmlns:l=\"http://www.interlis.ch/xtf/2.4/" + leaf + "\" xmlns:d=")
                    .replace("<i:model>" + fixture.derived + "</i:model>", "<i:model>" + leaf + "</i:model>")
                    .replace("d:LocalStation", "l:LeafStation")
                    .replace("<d:Region ", "<l:Valley ")
                    .replace("</d:Region>", "</l:Valley>");
        }
        var input = Files.writeString(work.resolve("leaf.xtf"), xtf);
        assertCliSuccess(db, "import", leaf, "input", input);
        var output = work.resolve("intermediate.xtf");
        assertCliSuccess(db, "export", leaf, "input", output, "--export-model", fixture.derived);
        fixture.assertValues(output, "open.weekend", 0);
    }
}
