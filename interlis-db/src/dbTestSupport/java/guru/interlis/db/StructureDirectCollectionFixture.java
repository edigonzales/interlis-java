package guru.interlis.db;

import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.child;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.ModelFixtures.fixture;
import static guru.interlis.db.ScalarCollectionFixtures.items;
import static org.junit.jupiter.api.Assertions.assertEquals;

record StructureDirectCollectionFixture(Path model, Path delivery) {
    static final String MODEL = "StructureScalarCollections24";

    static StructureDirectCollectionFixture create(Path work) throws Exception {
        return new StructureDirectCollectionFixture(fixture(work, "structure-collections/" + MODEL + ".ili"),
                fixture(work, "structure-collections/structures.xtf"));
    }

    static void assertDelivery(Path path) throws Exception {
        var basket = basket(readDataSection(path, 24), 24, MODEL + ".Data", "structures");
        var asset = child(basket, "Asset");
        assertEquals(List.of("original"), items(asset, "Title"));
        var marker = child(child(asset, "MarkerValue"), "DetailedMarker");
        assertEquals(List.of("top", "end"), items(marker, "Tags"));
        assertEquals(List.of("same", "same"), items(marker, "Details"));
        var section = child(child(asset, "Sections"), "SectionEntry");
        assertEquals(List.of("second", "first"), items(section, "Labels"));
        var notes = children(section).stream().filter(field -> field.getLocalName().equals("Notes"))
                .flatMap(field -> children(field).stream()).toList();
        assertEquals(2, notes.size());
        assertEquals("TaggedNote", notes.getFirst().getLocalName());
        assertEquals("NoteEntry", notes.getLast().getLocalName());
        assertEquals(List.of("added", "again"), items(notes.getFirst(), "Keywords"));
        assertEquals(List.of("a", "b", "b"), items(notes.getFirst(), "Codes").stream().sorted().toList());
        assertEquals(List.of("initial"), items(notes.getFirst(), "SingleCode"));
        assertEquals(List.of("c"), items(notes.getLast(), "Codes"));
        assertEquals(List.of(), items(notes.getLast(), "SingleCode"));
    }
}
