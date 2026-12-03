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
