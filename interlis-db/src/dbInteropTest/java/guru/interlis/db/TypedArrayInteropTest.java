package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.orderedOwners;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;
import static guru.interlis.db.InteropCommands.schema;
import static guru.interlis.db.ScalarCollectionFixtures.items;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class TypedArrayInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll static void stopPostgis() { POSTGIS.close(); }

    @Test void geoPackageTemporal() throws Exception { exchange(null); }
    @Test void postgisTemporal() throws Exception { exchange(POSTGIS.container()); }

    @Test void geoPackageAdditionalValues() throws Exception { exchange(null, TypedArrayFixture.geoPackageValues(work)); }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        exchange(postgres, TypedArrayFixture.temporal(work));
    }

    private void exchange(PostgreSQLContainer postgres, TypedArrayFixture fixture) throws Exception {
        var baseline = new TestDatabase(work, postgres, "typed_arrays_ref");
        var own = baseline.peer("typed_arrays_own");
        var reference = new ReferenceTool(work, baseline.postgis());
        schema(reference, baseline, work, fixture.model(), "newClass", "--coalesceArray");
        assertSchemaWithIdentityColumns(own, fixture.model(), fixture.source(), "--coalesce-array");
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }
        importDataset(reference, baseline, "arrays", fixture.input());
        var nativeOutput = work.resolve("native.xtf");
        assertCliSuccess(baseline, "export", fixture.model(), "arrays", nativeOutput);
        assertValues(fixture, nativeOutput);
        assertCliSuccess(own, "import", fixture.model(), "arrays", fixture.input());
        var referenceOutput = work.resolve("reference.xtf");
        exportDataset(reference, own, "arrays", referenceOutput);
        assertValues(fixture, referenceOutput);
    }

    private static void assertValues(TypedArrayFixture fixture, Path output) throws Exception {
        var owners = orderedOwners(child(readDataSection(output, 24), "Data"), "Asset", 24);
        var values = owners.get("values");
        if (fixture.model().equals("GeoPackageArrays24")) {
            assertEquals(List.of("9007199254740993", "-2"), items(values, "WideValues"));
            assertEquals(List.of("0012", "0012"), items(values, "Tickets"));
            assertEquals(List.of("GeoPackageArrays24.Data.Asset"), items(values, "Models"));
            assertEquals(List.of("GeoPackageArrays24.Data.Digits"), items(values, "StructureNames"));
            assertEquals(List.of("GeoPackageArrays24.Data.Digits.Numeral"), items(values, "Properties"));
            assertEquals(List.of("0012"), items(values, "TextKeys"));
            assertEquals(List.of("0012"), items(values, "NumberKeys"));
            assertEquals(List.of("parent", "parent.child"), items(values, "Tree"));
            assertEquals(List.of("YQ==", "Yg=="), items(values, "Binaries"));
            assertEquals(List.of(), items(owners.get("empty"), "WideValues"));
            return;
        }
        assertEquals(List.of("2024-02-29", "2025-03-01"), items(values, "Dates"));
        assertEquals(List.of("12:12:12.000", "01:02:03.000", "01:02:03.000"), items(values, "Times"));
        assertEquals(List.of("2024-02-29T12:12:12.125", "2025-03-01T01:02:03.005"), items(values, "Stamps"));
        assertEquals(List.of("d167b292-89c8-4f97-9d9d-ef1111111111", "d167b292-89c8-4f97-9d9d-ef2222222222"),
                items(values, "Identifiers"));
        assertEquals(List.of("Center", "Left", "Center"), items(values, "Alignment"));
        assertEquals(List.of(), items(owners.get("empty"), "Dates"));
    }
}
