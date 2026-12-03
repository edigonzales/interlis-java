package guru.interlis.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.referenceDatasetFixture;

record JsonCollectionFixture(String model, Path source, Path input) {
    static JsonCollectionFixture scalars(Path work) throws IOException {
        return create(work, "JsonScalarCollections24", """
                STRUCTURE Digits = Numeral : 0 .. 9999; END Digits;
                DOMAIN
                  Ticket = FORMAT BASED ON Digits (Numeral/4) "0000" .. "9999";
                  Grade = (One, Two);
                CLASS Asset =
                  !!@ili2db.mapping=JSON
                  Labels : LIST OF TEXT*20;
                  !!@ili2db.mapping=JSON
                  Flags : BAG OF BOOLEAN;
                  !!@ili2db.mapping=JSON
                  GradeValues : LIST OF Grade;
                  !!@ili2db.mapping=JSON
                  Amount : BAG {0..1} OF -9999999999999999.125 .. 9999999999999999.125;
                  !!@ili2db.mapping=JSON
                  Wide : LIST OF -10000000000000000 .. 10000000000000000;
                  !!@ili2db.mapping=JSON
                  Times : LIST OF TIMEOFDAY;
                  !!@ili2db.mapping=JSON
                  Tickets : BAG OF Ticket;
                  !!@ili2db.mapping=JSON
                  Keys : LIST OF INTERLIS.I32OID;
                  !!@ili2db.mapping=JSON
                  Binaries : LIST OF BLACKBOX BINARY;
                END Asset;
                """, """
                <Asset i:tid="values">
                  <Labels>second</Labels><Labels>first</Labels>
                  <Flags>true</Flags><Flags>false</Flags><Flags>true</Flags>
                  <GradeValues>Two</GradeValues><GradeValues>One</GradeValues>
                  <Amount>9007199254740993.125</Amount><Wide>9007199254740993</Wide>
                  <Times>12:12:12.125</Times><Tickets>0012</Tickets><Keys>0009</Keys>
                  <Binaries>YQ==</Binaries><Binaries>Yg==</Binaries>
                </Asset>
                <Asset i:tid="empty"/>
                """);
    }

    static JsonCollectionFixture references(Path work) throws IOException {
        return create(work, "JsonReferenceCollections24", """
                CLASS LocalTarget = END LocalTarget;
                CLASS Catalogue =
                  OID AS INTERLIS.UUIDOID;
                END Catalogue;
                CLASS Asset =
                  !!@ili2db.mapping=JSON
                  Links : LIST OF REFERENCE TO LocalTarget;
                  !!@ili2db.mapping=JSON
                  Related : BAG OF REFERENCE TO (EXTERNAL) Catalogue;
                END Asset;
                """, """
                <Asset i:tid="values">
                  <Links i:ref="b"/><Links i:ref="a"/><Links i:ref="b"/>
                  <Related i:ref="%s"/><Related i:ref="%s"/>
                </Asset>
                <Asset i:tid="empty"/>
                <LocalTarget i:tid="a"/><LocalTarget i:tid="b"/>
                """.formatted(ExternalArrayFixture.FIRST, ExternalArrayFixture.FIRST));
    }

    static JsonCollectionFixture nested(Path work, int version) throws IOException {
        String model = "NestedJsonCollections" + version;
        String definitions = """
                STRUCTURE Leaf = Label : TEXT*20; END Leaf;
                STRUCTURE Parent =
                  Children : LIST OF Leaf;
                  Notes : BAG OF Leaf;
                END Parent;
                CLASS Asset =
                  !!@ili2db.mapping=JSON
                  Entries : LIST OF Parent;
                END Asset;
                """;
        String objects = """
                <Asset i:tid="missing"><Entries><Parent/></Entries></Asset>
                <Asset i:tid="single"><Entries><Parent>
                  <Children><Leaf><Label>only</Label></Leaf></Children>
                  <Notes><Leaf><Label>one note</Label></Leaf></Notes>
                </Parent></Entries></Asset>
                <Asset i:tid="multiple"><Entries><Parent>
                  <Children><Leaf><Label>second</Label></Leaf><Leaf><Label>first</Label></Leaf></Children>
                  <Notes><Leaf><Label>twice</Label></Leaf><Leaf><Label>twice</Label></Leaf></Notes>
                </Parent></Entries></Asset>
                """;
        if (version == 23) {
            for (String type : new String[] {"Asset", "Parent", "Leaf"}) {
                objects = objects.replace("<" + type, "<" + model + ".Data." + type)
                        .replace("</" + type, "</" + model + ".Data." + type);
            }
            objects = objects.replace("i:tid", "TID");
        }
        return create(work, model, version, definitions, objects);
    }

    private static JsonCollectionFixture create(Path work, String model, String definitions, String objects)
            throws IOException {
        return create(work, model, 24, definitions, objects);
    }

    private static JsonCollectionFixture create(Path work, String model, int version, String definitions, String objects)
            throws IOException {
        var source = Files.writeString(work.resolve(model + ".ili"), """
                INTERLIS 2.%d;
                MODEL %s (en) AT "https://example.org/interlis/db" VERSION "1" =
                  TOPIC Data =
                %s
                  END Data;
                END %s.
                """.formatted(version - 20, model, definitions.indent(4), model));
        var input = Files.writeString(work.resolve(model + ".xtf"), referenceDatasetFixture(model, version, "json-b", objects));
        return new JsonCollectionFixture(model, source, input);
    }
}
