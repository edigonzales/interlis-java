package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import org.w3c.dom.Element;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static guru.interlis.db.DbTestSupport.assertLocalReference;
import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.ModelFixtures.assertName;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.ModelFixtures.headerModels;
import static guru.interlis.db.ModelFixtures.mergeDeliveries;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class TopicInheritanceFixtures {
    final String town;
    final String shared;
    final String flat;
    final String child;
    final String abstractTown;
    final String refined;
    final String linksBase;
    final String links;
    final List<String> models;
    private final Path work;
    final int version;

    TopicInheritanceFixtures(Path work, int version) {
        this.work = work;
        this.version = version;
        town = "TownParent" + version;
        shared = "TownShared" + version;
        flat = "TownFlat" + version;
        child = "TownChild" + version;
        abstractTown = "AbstractTown" + version;
        refined = "RefinedTown" + version;
        linksBase = "LinksBase" + version;
        links = "LinksTown" + version;
        models = List.of(child, flat, refined, links);
    }

    Path source(String model) throws Exception {
        return ModelFixtures.fixture(work, "topics/" + model + ".ili");
    }

    Path input(String name) throws Exception {
        return ModelFixtures.fixture(work, "topics/" + name + version + ".xtf");
    }

    List<Path> copySources() throws Exception {
        return List.of(source(child), source(town), source(shared), source(flat), source(refined), source(abstractTown),
                source(links), source(linksBase));
    }

    String[] modelsAfterChild() {
        return new String[]{"--model", flat, "--model", refined, "--model", links};
    }

    void mixedSchema(Target db, List<Path> sources) {
        var options = new ArrayList<>(List.of(modelsAfterChild()));
        for (var path : sources.subList(1, sources.size())) options.addAll(List.of("--model-file", path.toString()));
        assertSchemaWithIdentityColumns(db, child, sources.getFirst(), options.toArray(String[]::new));
    }

    Path mixedInput() throws Exception {
        return mergeDeliveries(work.resolve("topic-legacy.xtf"), version, input("flat"),
                input("region"), input("refine"), input("links"));
    }

    Path nativeInput(Path legacy) throws Exception {
        return Files.writeString(work.resolve("topic-native.xtf"), Files.readString(legacy)
                .replace("flat-", "native-flat-").replace("region-", "native-region-")
                .replace("refine-", "native-refine-").replace("links-", "native-links-").replace(">text<", ">updated<"));
    }

    Path updateRegion(Path input) throws Exception {
        return Files.writeString(work.resolve("region-updated.xtf"), Files.readString(input)
                .replace(">inherited<", ">new marker<").replace(">base<", ">new base<").replace(">child<", ">new child<"));
    }

    void assertMixedDelivery(Path file, String prefix, String refinedText, boolean regionUpdated) throws Exception {
        var data = readDataSection(file, version);
        var header = headerModels(data, version);
        assertEquals(models.size(), header.size());
        assertEquals(Set.copyOf(models), Set.copyOf(header));
        assertEquals(5, children(data).size());
        assertFlat(basket(data, version, flat + ".Region", prefix + "flat-b"), prefix + "flat");
        assertFragments(basket(data, version, child + ".Region", prefix + "region-b"), prefix + "region",
                regionUpdated ? "new marker" : "inherited",
                regionUpdated ? "new base" : "base",
                regionUpdated ? "new child" : "child");
        assertRefinement(basket(data, version, refined + ".Region", prefix + "refine-b"), prefix + "refine", refinedText);
        assertReferences(data, prefix + "links");
    }

    void assertFragmentDelivery(Path file, String prefix, String markerMemo, String baseMemo, String localMemo) throws Exception {
        var data = readDataSection(file, version);
        assertEquals(List.of(child), headerModels(data, version));
        assertEquals(1, children(data).size());
        assertFragments(basket(data, version, child + ".Region", prefix + "-b"), prefix, markerMemo, baseMemo, localMemo);
    }

    void assertBaseDelivery(Path file, String prefix, boolean includeFlat) throws Exception {
        assertBaseDelivery(file, prefix, includeFlat, "planned");
    }

    void assertBaseDelivery(Path file, String prefix, boolean includeFlat, String visitNote) throws Exception {
        var data = readDataSection(file, version);
        assertEquals(List.of(town), headerModels(data, version));
        assertEquals(includeFlat ? 2 : 1, children(data).size());
        var region = basket(data, version, town + ".Core", prefix + "region-b");
        assertEquals(4, children(region).size());
        var station = object(region, town + ".Core.Station", prefix + "region-s");
        assertEquals(Set.of("Memo", "Center", "Detail", "History", "Inspection", "LocatedAt"),
                children(station).stream().map(Element::getLocalName).collect(java.util.stream.Collectors.toSet()));
        assertField(station, town, "Memo", "base");
        assertCenter(station);
        assertEntries(station);
        assertInspection(station);
        var marker = object(region, town + ".Core.Marker", prefix + "region-m");
        assertField(marker, town, "Memo", "inherited");
        assertNull(child(marker, "Detail"));
        assertObservations(marker);
        object(region, town + ".Core.PublicLandmark", prefix + "region-landmark");
        assertLinkNotes(marker, prefix + "region");
        if (version == 24) assertLocalReference(marker, "FavoriteLandmark", version, prefix + "region-landmark");
        assertLocation(station, marker);
        assertVisit(region, prefix + "region", visitNote);
        if (includeFlat) {
            var flatBasket = basket(data, version, town + ".Core", prefix + "flat-b");
            assertEquals(1, children(flatBasket).size());
            var flatMarker = object(flatBasket, town + ".Core.Marker", prefix + "flat-m");
            assertField(flatMarker, town, "Memo", "inherited");
            assertNull(child(flatMarker, "Observations"));
            assertNull(child(flatMarker, "FavoriteLandmark"));
        }
    }

    void assertRefinementDelivery(Path file, String prefix, String text) throws Exception {
        var data = readDataSection(file, version);
        assertEquals(List.of(refined), headerModels(data, version));
        assertEquals(1, children(data).size());
        assertRefinement(basket(data, version, refined + ".Region", prefix + "-b"), prefix, text);
    }

    private void assertFlat(Element basket, String prefix) {
        assertEquals(2, children(basket).size());
        var marker = object(basket, town + ".Core.Marker", prefix + "-m");
        var desk = object(basket, flat + ".Region.Desk", prefix + "-d");
        assertField(marker, town, "Memo", "inherited");
        assertField(desk, flat, "LocalMemo", "local");
    }

    private void assertFragments(Element basket, String prefix, String markerMemo, String baseMemo, String localMemo) {
        assertEquals(4, children(basket).size());
        var station = object(basket, child + ".Region.LocalStation", prefix + "-s");
        var marker = object(basket, town + ".Core.Marker", prefix + "-m");
        assertField(station, town, "Memo", baseMemo);
        assertField(station, child, "LocalMemo", localMemo);
        assertCenter(station);
        assertEntries(station);
        assertLocation(station, marker);
        assertField(marker, town, "Memo", markerMemo);
        object(basket, child + ".Region.LocalLandmark", prefix + "-landmark");
        assertVisit(basket, prefix, "planned");
    }

    private void assertVisit(Element basket, String prefix, String note) {
        var visit = children(basket).stream().filter(element -> element.getLocalName().endsWith("Visit"))
                .findFirst().orElseThrow();
        assertName(visit, version, town + ".Core.Visit");
        assertEquals("", id(visit, version, "tid"));
        assertEquals(prefix + "-m", id(child(visit, "VisitedMarker"), version, "ref"));
        assertEquals(prefix + "-s", id(child(visit, "VisitingStation"), version, "ref"));
        if (note == null) assertNull(child(visit, "VisitNote"));
        else assertField(visit, town, "VisitNote", note);
    }

    private void assertLocation(Element station, Element marker) {
        var location = child(station, "LocatedAt");
        if (version == 24) assertName(location, version, town + ".LocatedAt");
        assertEquals(id(marker, version, "tid"), id(location, version, "ref"));
    }

    private void assertCenter(Element station) {
        if (version == 24) assertName(child(station, "Center"), version, town + ".Center");
        CrsFixtures.assertPoint(station, "Center", "2600123.125", "1200321.625");
    }

    private void assertEntries(Element station) {
        var detail = children(child(station, "Detail")).getFirst();
        assertName(detail, version, town + ".Core.Entry");
        assertEquals(List.of(), children(detail));
        var history = children(station).stream().filter(element -> "History".equals(element.getLocalName()))
                .flatMap(element -> children(element).stream()).toList();
        assertEquals(2, history.size());
        history.forEach(entry -> assertName(entry, version, town + ".Core.Entry"));
        assertField(history.get(0), town, "Note", "alpha");
        assertField(history.get(1), town, "Note", "bravo");
    }

    private void assertInspection(Element station) {
        var field = child(station, "Inspection");
        if (version == 24) assertName(field, version, town + ".Inspection");
        var inspection = children(field).getFirst();
        assertName(inspection, version, shared + ".Inspection");
        var findings = children(inspection).stream().filter(element -> "Findings".equals(element.getLocalName()))
                .flatMap(element -> children(element).stream()).toList();
        assertEquals(2, findings.size());
        findings.forEach(finding -> assertName(finding, version, shared + ".Finding"));
        assertField(findings.get(0), shared, "Result", "water");
        assertField(findings.get(1), shared, "Result", "power");
    }

    private void assertObservations(Element marker) {
        var observations = children(marker).stream().filter(element -> "Observations".equals(element.getLocalName()))
                .flatMap(element -> children(element).stream()).toList();
        assertEquals(3, observations.size());
        observations.forEach(entry -> assertName(entry, version, town + ".Core.Entry"));
        assertEquals(1L, observations.stream().filter(entry -> children(entry).isEmpty()).count());
        var samples = observations.stream().filter(entry -> !children(entry).isEmpty()).toList();
        samples.forEach(entry -> assertField(entry, town, "Note", "sample"));
    }

    private void assertLinkNotes(Element marker, String prefix) {
        var links = children(marker).stream().filter(element -> "LinkNotes".equals(element.getLocalName()))
                .flatMap(element -> children(element).stream()).toList();
        assertEquals(2, links.size());
        links.forEach(link -> assertName(link, version, town + ".Core.StationLink"));
        assertField(links.getFirst(), town, "Caption", "nearby");
        var target = child(links.getFirst(), "RelatedStation");
        if (version == 24) assertName(target, version, town + ".RelatedStation");
        assertEquals(prefix + "-s", id(target, version, "ref"));
        assertLocalReference(links.getFirst(), "LandmarkHint", version, prefix + "-landmark");
        assertField(links.getLast(), town, "Caption", "unknown");
        assertNull(child(links.getLast(), "RelatedStation"));
        assertNull(child(links.getLast(), "LandmarkHint"));
    }

    private void assertRefinement(Element basket, String prefix, String text) {
        assertEquals(2, children(basket).size());
        var item = object(basket, refined + ".Region.Item", prefix + "-i");
        assertField(item, abstractTown, "Label", text);
        assertField(item, abstractTown, "Size", "4");
        assertField(item, refined, "Extra", "added");
        object(basket, abstractTown + ".Core.SurveyMark", prefix + "-m");
    }

    private void assertReferences(Element data, String prefix) {
        var region = basket(data, version, links + ".Region", prefix + "-b");
        var registry = basket(data, version, links + ".Registry", prefix + "-registry");
        assertEquals(3, children(region).size());
        assertEquals(1, children(registry).size());
        var delivery = object(region, links + ".Region.Delivery", prefix + "-delivery");
        var crate = object(region, linksBase + ".Core.Crate", prefix + "-crate");
        var depot = object(region, linksBase + ".Core.Depot", prefix + "-depot");
        var note = children(child(delivery, "Details")).getFirst();
        assertName(note, version, links + ".Region.Note");
        String targetTid = id(depot, version, "tid");
        assertEquals(targetTid, id(child(note, "ReceivingDepot"), version, "ref"));
        assertEquals(targetTid, id(child(delivery, "DeliveredAt"), version, "ref"));
        assertEquals(targetTid, id(child(crate, "StockedAt"), version, "ref"));
        var entry = object(registry, links + ".Registry.RegisterEntry", prefix + "-entry");
        assertEquals(id(entry, version, "tid"), id(child(note, "Entry"), version, "ref"));
    }

    private void assertField(Element object, String model, String field, String expected) {
        var value = child(object, field);
        if (version == 24) assertName(value, version, model + "." + field);
        assertEquals(expected, value.getTextContent());
    }

    private Element object(Element basket, String name, String tid) {
        var object = children(basket).stream().filter(element -> tid.equals(id(element, version, "tid")))
                .findFirst().orElseThrow();
        assertName(object, version, name);
        return object;
    }
}
