package guru.interlis.db;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static guru.interlis.db.DbTestSupport.children;
import static guru.interlis.db.DbTestSupport.id;
import static guru.interlis.db.DbTestSupport.readDataSection;
import static guru.interlis.db.ModelFixtures.assertName;
import static guru.interlis.db.ModelFixtures.basket;
import static guru.interlis.db.ScalarCollectionFixtures.items;
import static org.junit.jupiter.api.Assertions.assertEquals;

record RefinedCollectionFixture(Path baseSource, Path derivedSource, Path delivery) {
    static final String BASE = "BaseCollections24";
    static final String DERIVED = "RefinedCollections24";

    static RefinedCollectionFixture create(Path work) throws Exception {
        var base = Files.writeString(work.resolve(BASE + ".ili"), """
                INTERLIS 2.4;
                MODEL BaseCollections24 (en) AT "https://example.org/db" VERSION "1" =
                  DOMAIN Codes = (One, Two, Three);
                  TOPIC Core =
                    CLASS Entry =
                      TagValues : BAG OF TEXT*20;
                      StatusCodes : LIST OF Codes;
                      Counts : LIST OF 0 .. 100;
                      Totals : LIST OF 0 .. 9223372036854775807;
                      Values : BAG OF -9999.125 .. 9999.125;
                    END Entry;
                  END Core;
                END BaseCollections24.
                """);
        var derived = Files.writeString(work.resolve(DERIVED + ".ili"), """
                INTERLIS 2.4;
                MODEL RefinedCollections24 (en) AT "https://example.org/db" VERSION "1" =
                  IMPORTS BaseCollections24;
                  TOPIC Region EXTENDS BaseCollections24.Core =
                    CLASS Entry (EXTENDED) =
                      TagValues (EXTENDED) : BAG {0..9} OF TEXT*12;
                      StatusCodes (EXTENDED) : LIST {0..9} OF BaseCollections24.Codes;
                      Counts (EXTENDED) : LIST OF 0 .. 10;
                      Totals (EXTENDED) : LIST OF 9007199254740992 .. 9007199254740993;
                      Values (EXTENDED) : BAG OF -512.125 .. 512.125;
                    END Entry;
                  END Region;
                END RefinedCollections24.
                """);
        var delivery = Files.writeString(work.resolve("refined-collections.xtf"), """
                <i:transfer xmlns:i="http://www.interlis.ch/xtf/2.4/INTERLIS"
                            xmlns:b="http://www.interlis.ch/xtf/2.4/BaseCollections24"
                            xmlns:d="http://www.interlis.ch/xtf/2.4/RefinedCollections24">
                  <i:headersection><i:models><i:model>RefinedCollections24</i:model></i:models><i:sender>test</i:sender></i:headersection>
                  <i:datasection><d:Region i:bid="region">
                    <d:Entry i:tid="one">
                      <b:TagValues>second</b:TagValues><b:TagValues>second</b:TagValues>
                      <b:StatusCodes>Two</b:StatusCodes><b:StatusCodes>One</b:StatusCodes>
                      <b:Counts>10</b:Counts><b:Counts>0</b:Counts>
                      <b:Totals>9007199254740993</b:Totals><b:Totals>9007199254740992</b:Totals>
                      <b:Values>-0.125</b:Values><b:Values>-0.125</b:Values>
                    </d:Entry>
                    <d:Entry i:tid="empty"/>
                  </d:Region></i:datasection>
                </i:transfer>
                """);
        return new RefinedCollectionFixture(base, derived, delivery);
    }

    static void assertDelivery(Path path, List<String> tags, List<String> codes) throws Exception {
        var data = readDataSection(path, 24);
        var objects = children(basket(data, 24, DERIVED + ".Region", "region"));
        assertEquals(2, objects.size());
        for (var object : objects) {
            assertName(object, 24, DERIVED + ".Region.Entry");
            String tid = id(object, 24, "tid");
            if (tid.equals("one")) {
                assertEquals(tags, items(object, "TagValues"));
                assertEquals(codes, items(object, "StatusCodes"));
                assertEquals(List.of("10", "0"), items(object, "Counts"));
                assertEquals(List.of("9007199254740993", "9007199254740992"), items(object, "Totals"));
                assertEquals(List.of("-0.125", "-0.125"), items(object, "Values"));
                for (var field : children(object)) assertName(field, 24, BASE + "." + field.getLocalName());
            } else {
                assertEquals("empty", tid);
                assertEquals(List.of(), children(object));
            }
        }
        assertEquals(List.of("empty", "one"), objects.stream().map(object -> id(object, 24, "tid")).sorted().toList());
    }
}
