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

    private static JsonCollectionFixture create(Path work, String model, String definitions, String objects)
            throws IOException {
        var source = Files.writeString(work.resolve(model + ".ili"), """
                INTERLIS 2.4;
                MODEL %s (en) AT "https://example.org/interlis/db" VERSION "1" =
                  TOPIC Data =
                %s
                  END Data;
                END %s.
                """.formatted(model, definitions.indent(4), model));
        var input = Files.writeString(work.resolve(model + ".xtf"), referenceDatasetFixture(model, 24, "json-b", objects));
        return new JsonCollectionFixture(model, source, input);
    }
}
