package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import guru.interlis.transfer.TransferGeometry.Arc;
import guru.interlis.transfer.TransferGeometry.Coordinate;
import guru.interlis.transfer.TransferGeometry.MultiPolyline;
import guru.interlis.transfer.TransferGeometry.Polyline;
import org.w3c.dom.Element;

import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.StructureCollectionFixtures.rows;
import static guru.interlis.db.StructureCollectionFixtures.survey;
import static guru.interlis.db.StructureMappingFixtures.members;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

final class StructureMultiLineFixtures {
    private record Line(List<List<Double>> positions, List<Double> support) { }

    private static final List<Line> ELEVATED = List.of(
            new Line(List.of(List.of(2601100.0, 1201100.0, -9.375), List.of(2601140.0, 1201100.0, 0.0),
                    List.of(2601150.0, 1201120.0, 3.25)), List.of(2601120.0, 1201110.0)),
            new Line(List.of(List.of(2601300.0, 1201300.0, 20.0), List.of(2601360.0, 1201370.0, 25.0)), List.of()));

    private StructureMultiLineFixtures() { }

    static void assertRows(Target db) throws Exception {
        assertRows(db, 0);
    }

    static void assertRows(Target db, int shift) throws Exception {
        var tracks = rows(db, "curvetrace", "survey_tracks", "shape", DbMapping.Kind.MULTICURVE, 2);
        assertEquals(List.of(0, 1), tracks.stream().map(StructureCollectionFixtures.StoredRow::sequence).toList());
        assertEquals(labels(shift), tracks.stream().map(StructureCollectionFixtures.StoredRow::label).toList());
        for (var track : tracks) {
            if (track.label().equals("absent")) {
                assertNull(track.geometry());
            } else {
                assertEquals(shifted(shift), assertInstanceOf(MultiPolyline.class, track.geometry()).lines().stream()
                        .map(StructureMultiLineFixtures::storedLine).toList());
            }
        }
        var elevated = rows(db, "elevatedtrace", "survey_elevatedtrack", "shape", DbMapping.Kind.MULTICURVE, 3);
        assertEquals(1, elevated.size());
        assertEquals(0, elevated.getFirst().sequence());
        assertEquals("elevated", elevated.getFirst().label());
        assertEquals(ELEVATED, assertInstanceOf(MultiPolyline.class, elevated.getFirst().geometry()).lines().stream()
                .map(StructureMultiLineFixtures::storedLine).toList());
    }

    static void assertDelivery(Path output) throws Exception {
        assertDelivery(output, 0);
    }

    static void assertDelivery(Path output, int shift) throws Exception {
        var object = survey(output);
        var tracks = members(object, "Tracks");
        assertEquals(labels(shift), tracks.stream().map(track -> child(track, "Label").getTextContent()).toList());
        for (var track : tracks) {
            assertEquals("CurveTrace", track.getLocalName());
            var shape = child(track, "Shape");
            if (child(track, "Label").getTextContent().equals("absent")) {
                assertNull(shape);
            } else {
                assertEquals(shifted(shift), xtfLines(shape), "XY line collection");
            }
        }
        var elevated = members(object, "ElevatedTrack");
        assertEquals(1, elevated.size());
        assertEquals("ElevatedTrace", elevated.getFirst().getLocalName());
        assertEquals("elevated", child(elevated.getFirst(), "Label").getTextContent());
        assertEquals(ELEVATED, xtfLines(child(elevated.getFirst(), "Shape")), "XYZ line collection");
    }

    static Path shiftedDelivery(Path input, Path output, int shift) throws Exception {
        var object = survey(input);
        var tracks = child(object, "Tracks");
        var entries = children(tracks);
        tracks.insertBefore(entries.getLast(), entries.getFirst());
        var shape = child(entries.getFirst(), "Shape");
        for (String axis : List.of("a1", "c1")) {
            var ordinates = shape.getElementsByTagNameNS("*", axis);
            for (int index = 0; index < ordinates.getLength(); index++) {
                var ordinate = ordinates.item(index);
                ordinate.setTextContent(Integer.toString(Integer.parseInt(ordinate.getTextContent()) + shift));
            }
        }
        TransformerFactory.newDefaultInstance().newTransformer()
                .transform(new DOMSource(object.getOwnerDocument()), new StreamResult(output.toFile()));
        return output;
    }

    private static List<String> labels(int shift) {
        return shift == 0 ? List.of("mixed", "absent") : List.of("absent", "mixed");
    }

    private static List<Line> shifted(int shift) {
        return List.of(new Line(List.of(List.of(2600700.0 + shift, 1200700.0), List.of(2600740.0 + shift, 1200700.0),
                        List.of(2600750.0 + shift, 1200720.0)), List.of(2600720.0 + shift, 1200710.0)),
                new Line(List.of(List.of(2600900.0 + shift, 1200900.0), List.of(2600960.0 + shift, 1200970.0)), List.of()));
    }

    private static List<Line> xtfLines(Element shape) {
        var collection = children(shape).getFirst();
        assertEquals("multipolyline", collection.getLocalName());
        return children(collection).stream().map(line -> {
            assertEquals("polyline", line.getLocalName());
            var segments = children(line);
            var arcs = segments.stream().filter(segment -> segment.getLocalName().equals("arc")).toList();
            if (!arcs.isEmpty()) assertEquals(List.of(segments.get(1)), arcs, "only the first segment is a circular arc");
            return new Line(segments.stream().map(segment -> ordinates(segment, "c")).toList(),
                    arcs.isEmpty() ? List.of() : ordinates(arcs.getFirst(), "a"));
        }).toList();
    }

    private static List<Double> ordinates(Element point, String prefix) {
        return children(point).stream().filter(value -> value.getLocalName().startsWith(prefix))
                .map(value -> Double.valueOf(value.getTextContent())).toList();
    }

    private static Line storedLine(Polyline line) {
        assertEquals(1, line.parts().size());
        var part = line.parts().getFirst();
        var positions = new ArrayList<List<Double>>();
        positions.add(ordinates(part.start()));
        part.segments().forEach(segment -> positions.add(ordinates(segment.end())));
        var arcs = part.segments().stream().filter(Arc.class::isInstance).map(Arc.class::cast).toList();
        if (!arcs.isEmpty()) assertEquals(List.of(part.segments().getFirst()), arcs, "only the first segment is a circular arc");
        return new Line(positions, arcs.isEmpty() ? List.of() : ordinates(arcs.getFirst().support()));
    }

    private static List<Double> ordinates(Coordinate coordinate) {
        return coordinate.ordinates().stream().map(value -> value.exactValue().doubleValue()).toList();
    }
}
