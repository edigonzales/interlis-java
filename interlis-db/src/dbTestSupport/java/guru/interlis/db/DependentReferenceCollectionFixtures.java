package guru.interlis.db;

import guru.interlis.db.DbTestSupport.Target;
import org.w3c.dom.Element;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static guru.interlis.db.DbTestSupport.assertSchemaWithIdentityColumns;
import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.ModelFixtures.assertName;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.ModelFixtures.fixture;
import static guru.interlis.db.ModelFixtures.headerModels;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class DependentReferenceCollectionFixtures {
    static final String MODEL = "DependentCollections24";
    static final String CATALOGUE_MODEL = "DependentCatalogue24";
    static final String SOURCE_BASKET = "source";
    private static final String DIRECTORY = "dependent-reference-collections/";

    private final Path modelFile;
    private final Path catalogueModelFile;
    final Path owners;
    final Path catalogue;

    DependentReferenceCollectionFixtures(Path work) throws Exception {
        modelFile = fixture(work, DIRECTORY + MODEL + ".ili");
        catalogueModelFile = fixture(work, DIRECTORY + CATALOGUE_MODEL + ".ili");
        owners = fixture(work, DIRECTORY + "owners.xtf");
        catalogue = fixture(work, DIRECTORY + "catalogue.xtf");
    }

    void schema(Target db, String... options) {
        var flags = new ArrayList<>(List.of("--model-file", catalogueModelFile.toString()));
        flags.addAll(List.of(options));
        assertSchemaWithIdentityColumns(db, MODEL, modelFile, flags.toArray(String[]::new));
    }

    static void assertDelivery(Path output, boolean includesCatalogue) throws Exception {
        var data = readDataSection(output, 24);
        assertEquals(includesCatalogue ? List.of(CATALOGUE_MODEL, MODEL) : List.of(MODEL),
                headerModels(data, 24).stream().sorted().toList());
        assertEquals(includesCatalogue ? 2 : 1, children(data).size());
        var assets = children(basket(data, 24, MODEL + ".Data", SOURCE_BASKET));
        assertEquals(List.of("empty", "owner"), assets.stream().map(asset -> id(asset, 24, "tid")).sorted().toList());
        for (var asset : assets) assertName(asset, 24, MODEL + ".Data.Asset");
        var owner = assets.stream().filter(asset -> id(asset, 24, "tid").equals("owner")).findFirst().orElseThrow();
        assertEquals(List.of("b", "a", "b"), references(owner, "Links"));
        assertEquals(List.of("a", "a"), references(owner, "Related"));
        assertEquals(List.of("a"), references(owner, "SingleLink"));
        assertEquals(List.of("b"), references(owner, "SingleRelated"));
        var empty = assets.stream().filter(asset -> id(asset, 24, "tid").equals("empty")).findFirst().orElseThrow();
        assertEquals(List.of(), children(empty));
        if (includesCatalogue) {
            var entries = children(basket(data, 24, CATALOGUE_MODEL + ".Catalog", "catalogue"));
            assertEquals(List.of("a", "b"), entries.stream().map(entry -> id(entry, 24, "tid")).sorted().toList());
            for (var entry : entries) assertName(entry, 24, CATALOGUE_MODEL + ".Catalog.Entry");
        }
    }

    private static List<String> references(Element asset, String field) {
        return children(asset).stream().filter(element -> field.equals(element.getLocalName())).map(element -> {
            assertEquals("", id(element, 24, "bid"), field);
            return id(element, 24, "ref");
        }).toList();
    }
}
