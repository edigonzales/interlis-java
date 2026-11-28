package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import org.w3c.dom.Element;

import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.DbTestSupport.transferredStructures;
import static guru.interlis.db.ModelFixtures.assertName;
import static guru.interlis.db.ModelFixtures.basket;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

final class StructureGeometryLayoutFixtures {
    private final Path work;
    private final int version;
    final String model;
    final Path source;
    final Path delivery;

    StructureGeometryLayoutFixtures(Path work, int version) throws Exception {
        this.work = work;
        this.version = version;
        model = "StructureGeometryLayout" + version;
        source = ModelFixtures.fixture(work, "structure-geometries/" + model + ".ili");
        delivery = ModelFixtures.fixture(work, "structure-geometries/layout" + version + ".xtf");
    }

    void schema(Target db, boolean split, String... flags) {
        var options = new ArrayList<>(List.of("--create-geom-index"));
        if (db.postgis() && split) options.add("--one-geom-per-table");
        if (!db.postgis() && !split) options.add("--gpkg-multi-geom-per-table");
        options.addAll(List.of(flags));
        assertSchemaWithIdentityColumns(db, model, source, options.toArray(String[]::new));
    }

    Path update(boolean shortenList) throws Exception {
        var report = report(delivery);
        var items = transferredStructures(report, "Items");
        var detail = items.getFirst();
        if (shortenList) items.getLast().getParentNode().removeChild(items.getLast());
        var position = children(child(detail, "NearPoint")).getFirst();
        child(position, version == 23 ? "C1" : "c1").setTextContent("2600008");
        detail.removeChild(child(detail, "FarPoint"));
        var output = work.resolve("updated-layout.xtf");
        TransformerFactory.newDefaultInstance().newTransformer()
                .transform(new DOMSource(report.getOwnerDocument()), new StreamResult(output.toFile()));
        return output;
    }

    void assertDelivery(Path path, boolean updated, boolean shortened) throws Exception {
        var report = report(path);
        var main = transferredStructures(report, "Main");
        assertEquals(List.of("single"), labels(main));
        assertNull(child(main.getFirst(), "NearPoint"));
        assertPosition(main.getFirst(), "FarPoint", 2600201.0, 1200202.0, -8.25);
        assertNull(child(main.getFirst(), "Trace"));

        var items = transferredStructures(report, "Items");
        var expectedLabels = shortened ? List.of("all", "secondary only", "primary only")
                : List.of("all", "secondary only", "primary only", "absent");
        assertEquals(expectedLabels, labels(items));
        var all = items.getFirst();
        assertPosition(all, "NearPoint", updated ? 2600008.0 : 2600001.0, 1200002.0);
        if (updated) assertNull(child(all, "FarPoint"));
        else assertPosition(all, "FarPoint", 2600101.0, 1200102.0, -8.25);

        var segments = children(children(child(all, "Trace")).getFirst());
        assertEquals(3, segments.size());
        assertEquals(version == 23 ? "ARC" : "arc", segments.get(1).getLocalName());
        assertEquals(List.of(2600300.0, 1200300.0), ordinates(segments.getFirst(), "c", 2));
        assertEquals(List.of(2600340.0, 1200300.0), ordinates(segments.get(1), "c", 2));
        assertEquals(List.of(2600320.0, 1200310.0), ordinates(segments.get(1), "a", 2));
        assertEquals(List.of(2600350.0, 1200320.0), ordinates(segments.getLast(), "c", 2));

        var secondary = items.get(1);
        assertPosition(secondary, "FarPoint", 2600201.0, 1200202.0, -8.25);
        assertNull(child(secondary, "NearPoint"));
        assertNull(child(secondary, "Trace"));
        var primary = items.get(2);
        assertPosition(primary, "NearPoint", 2600011.0, 1200012.0);
        assertNull(child(primary, "FarPoint"));
        assertNull(child(primary, "Trace"));
        if (!shortened) {
            var absent = items.getLast();
            assertNull(child(absent, "NearPoint"));
            assertNull(child(absent, "FarPoint"));
            assertNull(child(absent, "Trace"));
        }
    }

    private Element report(Path path) throws Exception {
        var data = readDataSection(path, version);
        assertEquals(1, children(data).size());
        var basket = basket(data, version, model + ".Data", "report-basket");
        assertEquals(1, children(basket).size());
        var report = children(basket).getFirst();
        assertName(report, version, model + ".Data.Report");
        assertEquals("report", id(report, version, "tid"));
        return report;
    }

    private List<String> labels(List<Element> rows) {
        return rows.stream().map(row -> {
            assertName(row, version, model + ".Data.Detail");
            return child(row, "Label").getTextContent();
        }).toList();
    }

    private void assertPosition(Element row, String field, Double... expected) {
        var value = child(row, field);
        assertNotNull(value, field);
        assertEquals(1, children(value).size(), field);
        var position = children(value).getFirst();
        assertEquals(expected.length, children(position).size(), field);
        assertEquals(List.of(expected), ordinates(position, "c", expected.length), field);
    }

    private List<Double> ordinates(Element element, String axis, int dimensions) {
        String name = version == 23 ? axis.toUpperCase(Locale.ROOT) : axis;
        var values = new ArrayList<Double>(dimensions);
        for (int dimension = 1; dimension <= dimensions; dimension++) {
            values.add(Double.valueOf(child(element, name + dimension).getTextContent()));
        }
        return List.copyOf(values);
    }
}
