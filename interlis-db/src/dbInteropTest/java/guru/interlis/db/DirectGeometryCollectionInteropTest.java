package guru.interlis.db;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static guru.interlis.db.DbTestSupport.assertCliSuccess;
import static guru.interlis.db.InteropCommands.exportDataset;
import static guru.interlis.db.InteropCommands.importDataset;

final class DirectGeometryCollectionInteropTest {
    private static final PostgisTestServer POSTGIS = new PostgisTestServer();

    @TempDir Path work;

    @AfterAll
    static void stopPostgis() {
        POSTGIS.close();
    }

    @Test void geoPackage24() throws Exception { exchange(null); }
    @Test void postgis24() throws Exception { exchange(POSTGIS.container()); }

    @Test void geoPackageHierarchy() throws Exception { hierarchy(null); }
    @Test void postgisHierarchy() throws Exception { hierarchy(POSTGIS.container()); }

    private void hierarchy(PostgreSQLContainer postgres) throws Exception {
        var fixture = DirectGeometryCollectionFixtures.hierarchy(work);
        var reference = new ReferenceTool(work, postgres != null);
        for (String profile : List.of("newClass", "smart1", "smart2")) {
            String suffix = profile.toLowerCase(Locale.ROOT);
            var baseline = new TestDatabase(work, postgres, "geom_hierarchy_ref_" + suffix);
            var own = baseline.peer("geom_hierarchy_native_" + suffix);
            InteropCommands.schema(reference, baseline, work, fixture.model(), profile,
                    baseline.postgis() ? new String[] {"--createFk", "--oneGeomPerTable"} : new String[] {"--createFk"});
            var options = new ArrayList<>(List.of("--create-fk"));
            if (baseline.postgis()) options.add("--one-geom-per-table");
            if (!profile.equals("newClass")) options.addAll(List.of("--inheritance", profile));
            fixture.createSchema(own, options.toArray(String[]::new));
            try (var expected = baseline.connect(); var actual = own.connect()) {
                DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                        .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
            }
            importDataset(reference, baseline, "hierarchy", fixture.input());
            var nativeOutput = work.resolve(profile + "-native-hierarchy.xtf");
            assertCliSuccess(baseline, "export", fixture.model(), "hierarchy", nativeOutput);
            DirectGeometryCollectionFixtures.assertHierarchyTransfer(nativeOutput);
            assertCliSuccess(own, "import", fixture.model(), "hierarchy", fixture.input());
            var referenceOutput = work.resolve(profile + "-reference-hierarchy.xtf");
            exportDataset(reference, own, "hierarchy", referenceOutput);
            DirectGeometryCollectionFixtures.assertHierarchyTransfer(referenceOutput);
        }
    }

    @Test void geoPackageGenericPoints() throws Exception { genericPoints(null); }
    @Test void postgisGenericPoints() throws Exception { genericPoints(POSTGIS.container()); }

    private void genericPoints(PostgreSQLContainer postgres) throws Exception {
        var fixture = DirectGeometryCollectionFixtures.genericPoints(work);
        var baseline = new TestDatabase(work, postgres, "geom_basket_ref");
        var own = baseline.peer("geom_basket_native");
        var reference = new ReferenceTool(work, baseline.postgis());
        InteropCommands.schema(reference, baseline, work, fixture.model(), "newClass", "--multiSrs");
        fixture.createSchema(own, "--multi-srs");
        try (var expected = baseline.connect(); var actual = own.connect()) {
            DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema())
                    .assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }
        reference.run(baseline, "%ILI_FROM_DB", "--import", "--dataset", "points", "--importBid", "--importTid",
                "--disableValidation", fixture.input().toString());
        var nativeOutput = work.resolve("native-generic.xtf");
        assertCliSuccess(baseline, "export", fixture.model(), "points", nativeOutput);
        DirectGeometryCollectionFixtures.assertGenericPoints(nativeOutput);
        assertCliSuccess(own, "import", fixture.model(), "points", fixture.input());
        var referenceOutput = work.resolve("reference-generic.xtf");
        exportDataset(reference, own, "points", referenceOutput, "--disableValidation");
        DirectGeometryCollectionFixtures.assertGenericPoints(referenceOutput);
    }

    private void exchange(PostgreSQLContainer postgres) throws Exception {
        var fixture = DirectGeometryCollectionFixtures.geometry(work);
        var baseline = new TestDatabase(work, postgres, "direct_geometry_reference");
        var own = baseline.peer("direct_geometry_native");
        var reference = new ReferenceTool(work, baseline.postgis());
        reference.run(baseline, work.toString(), "--schemaimport", "--createBasketCol", "--createTidCol", "--sqlEnableNull",
                "--defaultSrsAuth", "EPSG", "--defaultSrsCode", "21781", "--models", fixture.model(),
                "--noSmartMapping", "--createGeomIdx", "--createFk");
        fixture.createSchema(own, "--default-epsg", "21781", "--create-geom-index", "--create-fk");
        try (var expected = baseline.connect(); var actual = own.connect()) {
            var catalog = DbSchemaCatalog.read(expected, baseline.postgis(), baseline.schema());
            if (!baseline.postgis()) {
                catalog = catalog.expectGeoPackageGeometryExtension("site_trace", "trace", "COMPOUNDCURVE")
                        .expectGeoPackageGeometryExtension("site_routes", "routes", "MULTICURVE")
                        .expectGeoPackageGeometryExtension("site_footprint", "footprint", "CURVEPOLYGON")
                        .expectGeoPackageGeometryExtension("site_perimeter", "perimeter", "CURVEPOLYGON")
                        .expectGeoPackageGeometryExtension("site_coverage", "coverage", "MULTISURFACE")
                        .expectGeoPackageGeometryExtension("site_districts", "districts", "MULTISURFACE");
            }
            catalog.assertSameAs(DbSchemaCatalog.read(actual, own.postgis(), own.schema()));
        }

        importDataset(reference, baseline, "geometry", fixture.input());
        var nativeOutput = work.resolve("native-geometries.xtf");
        assertCliSuccess(baseline, "export", fixture.model(), "geometry", nativeOutput);
        DirectGeometryCollectionFixtures.assertTransfer(nativeOutput);

        assertCliSuccess(own, "import", fixture.model(), "geometry", fixture.input());
        var referenceOutput = work.resolve("reference-geometries.xtf");
        exportDataset(reference, own, "geometry", referenceOutput);
        DirectGeometryCollectionFixtures.assertTransfer(referenceOutput);
    }
}
