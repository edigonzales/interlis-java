package guru.interlis.db;

import org.w3c.dom.Element;

import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.ModelFixtures.fixture;
import static guru.interlis.db.ModelFixtures.headerModels;
import static guru.interlis.db.ScalarCollectionFixtures.assertXmlValues;
import static guru.interlis.db.ScalarCollectionFixtures.items;
import static guru.interlis.db.ScalarCollectionFixtures.references;
import static org.junit.jupiter.api.Assertions.assertEquals;

record ScalarTextCollectionFixtures(Path source, Path input) {
    static final String MODEL = "ScalarTextCollections24";
    static final String HIGH_DECIMAL = "9007199254740993.125";

    static ScalarTextCollectionFixtures copy(Path work) throws Exception {
        return new ScalarTextCollectionFixtures(fixture(work, "scalar-text-collections/" + MODEL + ".ili"),
                fixture(work, "scalar-text-collections/lexemes.xtf"));
    }

    static void assertTransfer(Path transfer) throws Exception {
        var data = readDataSection(transfer, 24);
        assertEquals(List.of(MODEL), headerModels(data, 24));
        assertEquals(1, children(data).size());
        var objects = children(basket(data, 24, MODEL + ".Data", "lexemes-basket"));
        assertEquals(List.of("absent", "first", "present", "second"),
                objects.stream().map(object -> id(object, 24, "tid")).sorted().toList());
        var present = object(objects, "present");
        assertEquals(List.of(), children(object(objects, "absent")));
        assertEquals(List.of(HIGH_DECIMAL, "-10.250"), items(present, "Amounts"));
        assertEquals(List.of("10:15:20.120"), items(present, "Times"));
        assertEquals(List.of("Active.Review", "Active.Review", "Open"), items(present, "States").stream().sorted().toList());
        assertEquals(List.of("AAEC/w=="), items(present, "BinaryValues"));
        assertXmlValues(present, "XmlValues", List.of("ascii"));
        assertEquals(List.of("0.500"), items(present, "SingleAmount"));
        assertEquals(List.of("0012"), items(present, "SingleKey"));
        assertEquals(List.of("second", "first", "second"), references(present, "Links"));
        assertEquals(List.of("first"), references(present, "SingleLink"));
    }

    private static Element object(List<Element> objects, String tid) {
        return objects.stream().filter(object -> id(object, 24, "tid").equals(tid)).findFirst().orElseThrow();
    }
}
