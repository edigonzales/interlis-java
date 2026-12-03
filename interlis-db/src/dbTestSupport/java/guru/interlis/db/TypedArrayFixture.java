package guru.interlis.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static guru.interlis.db.DbTestSupport.referenceDatasetFixture;

record TypedArrayFixture(String model, Path source, Path input) {
    static TypedArrayFixture temporal(Path work) throws IOException {
        return create(work, "TemporalArrays24", "", """
                !!@ili2db.mapping=ARRAY
                Dates : LIST OF DATE;
                !!@ili2db.mapping=ARRAY
                Times : BAG OF TIMEOFDAY;
                !!@ili2db.mapping=ARRAY
                Stamps : LIST OF DATETIME;
                !!@ili2db.mapping=ARRAY
                Identifiers : LIST OF INTERLIS.UUIDOID;
                !!@ili2db.mapping=ARRAY
                Alignment : BAG OF HALIGNMENT;
                """, """
                <Dates>2024-02-29</Dates><Dates>2025-03-01</Dates>
                <Times>12:12:12.000</Times><Times>01:02:03.000</Times><Times>01:02:03.000</Times>
                <Stamps>2024-02-29T12:12:12.125</Stamps><Stamps>2025-03-01T01:02:03.005</Stamps>
                <Identifiers>d167b292-89c8-4f97-9d9d-ef1111111111</Identifiers>
                <Identifiers>d167b292-89c8-4f97-9d9d-ef2222222222</Identifiers>
                <Alignment>Center</Alignment><Alignment>Left</Alignment><Alignment>Center</Alignment>
                """);
    }

    static TypedArrayFixture geoPackageValues(Path work) throws IOException {
        return create(work, "GeoPackageArrays24", """
                STRUCTURE Digits = Numeral : 0 .. 9999; END Digits;
                DOMAIN
                  Ticket = FORMAT BASED ON Digits (Numeral/4) "0000" .. "9999";
                  Family = (parent(child), other);
                  Nodes = ALL OF Family;
                  TextKey = OID TEXT*40;
                """, """
                !!@ili2db.mapping=ARRAY
                WideValues : LIST OF -10000000000000000 .. 10000000000000000;
                !!@ili2db.mapping=ARRAY
                Tickets : BAG OF Ticket;
                !!@ili2db.mapping=ARRAY
                Models : LIST OF CLASS;
                !!@ili2db.mapping=ARRAY
                StructureNames : LIST OF STRUCTURE;
                !!@ili2db.mapping=ARRAY
                Properties : LIST OF ATTRIBUTE;
                !!@ili2db.mapping=ARRAY
                TextKeys : LIST OF TextKey;
                !!@ili2db.mapping=ARRAY
                NumberKeys : LIST OF INTERLIS.I32OID;
                !!@ili2db.mapping=ARRAY
                Tree : BAG OF Nodes;
                !!@ili2db.mapping=ARRAY
                Binaries : LIST OF BLACKBOX BINARY;
                """, """
                <WideValues>9007199254740993</WideValues><WideValues>-2</WideValues>
                <Tickets>0012</Tickets><Tickets>0012</Tickets>
                <Models>GeoPackageArrays24.Data.Asset</Models>
                <StructureNames>GeoPackageArrays24.Data.Digits</StructureNames>
                <Properties>GeoPackageArrays24.Data.Digits.Numeral</Properties>
                <TextKeys>0012</TextKeys><NumberKeys>0012</NumberKeys>
                <Tree>parent</Tree><Tree>parent.child</Tree>
                <Binaries>YQ==</Binaries><Binaries>Yg==</Binaries>
                """);
    }

    private static TypedArrayFixture create(Path work, String model, String definitions, String attributes, String values)
            throws IOException {
        var source = Files.writeString(work.resolve(model + ".ili"), """
                INTERLIS 2.4;
                MODEL %s (en) AT "https://example.org/interlis/db" VERSION "1" =
                  TOPIC Data =
                %s
                    CLASS Asset =
                %s
                    END Asset;
                  END Data;
                END %s.
                """.formatted(model, definitions.indent(4), attributes.indent(6), model));
        var input = Files.writeString(work.resolve(model + ".xtf"), referenceDatasetFixture(model, 24, "arrays-b", """
                <Asset i:tid="values">%s</Asset>
                <Asset i:tid="empty"/>
                """.formatted(values)));
        return new TypedArrayFixture(model, source, input);
    }
}
