package example.validation;

import guru.interlis.compiler.CompilationOutcome;
import guru.interlis.compiler.CompilationRequest;
import guru.interlis.compiler.CompilerEngines;
import guru.interlis.compiler.CompilerOptions;
import guru.interlis.compiler.ModelSelector;
import guru.interlis.compiler.SourceSet;
import guru.interlis.execution.CancellationToken;
import guru.interlis.source.SourceId;
import guru.interlis.source.SourceRevision;
import guru.interlis.source.SourceText;
import guru.interlis.transfer.TransferPlanner;
import guru.interlis.transfer.TransferPlanningResult;
import guru.interlis.validation.DatasetOptions;
import guru.interlis.validation.DatasetValidator;
import guru.interlis.validation.InMemoryValidationStorage;
import guru.interlis.validation.InputDescriptor;
import guru.interlis.validation.InputId;
import guru.interlis.validation.InputRole;
import guru.interlis.validation.ValidationPlanner;
import guru.interlis.validation.ValidationPlanningResult;
import guru.interlis.validation.ValidationProfile;
import guru.interlis.validation.ValidationReport;
import guru.interlis.xtf23.Xtf23Reader;
import guru.interlis.xtf24.Xtf24Reader;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Compiles and validates two deliveries using the public SDK artifacts. */
public final class ValidationExample {
    private ValidationExample() { }

    public static void main(String[] args) throws Exception {
        printReport("2.3", validate23());
        printReport("2.4", validate24());
    }

    private static void printReport(String version, ValidationReport report) {
        for (var diagnostic : report.examples()) {
            System.out.println("XTF " + version + ": " + diagnostic.code());
        }
    }

    static ValidationReport validate23() throws Exception {
        return validate("2.3", """
                <?xml version="1.0" encoding="UTF-8"?>
                <TRANSFER xmlns="http://www.interlis.ch/INTERLIS2.3">
                  <HEADERSECTION VERSION="2.3" SENDER="example"><MODELS>
                    <MODEL NAME="Delivery" VERSION="1" URI="https://example.org"/>
                  </MODELS></HEADERSECTION>
                  <DATASECTION><Delivery.Data BID="b">
                    <Delivery.Data.Item TID="bad"><label>toolong</label></Delivery.Data.Item>
                  </Delivery.Data></DATASECTION>
                </TRANSFER>
                """);
    }

    static ValidationReport validate24() throws Exception {
        return validate("2.4", """
                <i:transfer xmlns:i="http://www.interlis.ch/xtf/2.4/INTERLIS"
                            xmlns="http://www.interlis.ch/xtf/2.4/Delivery">
                  <i:headersection><i:models><i:model>Delivery</i:model></i:models></i:headersection>
                  <i:datasection><Data i:bid="b">
                    <Item i:tid="bad"><label>toolong</label></Item>
                  </Data></i:datasection>
                </i:transfer>
                """);
    }

    static CompilationOutcome.Succeeded compile(String version) {
        var source = new SourceText(new SourceId("memory:/Delivery.ili"), new SourceRevision(1), """
                INTERLIS %s;
                MODEL Delivery AT "https://example.org" VERSION "1" =
                  TOPIC Data = CLASS Item = label: TEXT*3; END Item; END Data;
                END Delivery.
                """.formatted(version));
        var request = new CompilationRequest(List.of(new ModelSelector.ByName("Delivery", Optional.empty(), Optional.empty())),
                SourceSet.of(Map.of(source.id(), source)), CompilerOptions.defaults());
        var outcome = CompilerEngines.create().compile(request, CancellationToken.none());
        if (!(outcome instanceof CompilationOutcome.Succeeded compilation)) {
            throw new IllegalArgumentException("Model compilation failed: " + outcome);
        }
        return compilation;
    }

    private static ValidationReport validate(String version, String xml) throws Exception {
        var compilation = compile(version);
        var token = CancellationToken.none();
        var transferResult = TransferPlanner.plan(compilation.schema());
        if (!(transferResult instanceof TransferPlanningResult.Ready transfer)) {
            throw new IllegalArgumentException("Transfer planning failed: " + transferResult);
        }
        var validationResult = ValidationPlanner.plan(transfer.plan(), ValidationProfile.DATASET);
        if (!(validationResult instanceof ValidationPlanningResult.Ready validation)) {
            throw new IllegalArgumentException("Validation planning failed: " + validationResult);
        }

        var input = new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));
        try (var storage = new InMemoryValidationStorage();
             var session = DatasetValidator.session(validation.plan(), DatasetOptions.defaults(), storage);
             var reader = version.equals("2.3") ? new Xtf23Reader(transfer.plan(), input)
                     : new Xtf24Reader(transfer.plan(), input)) {
            session.readInput(new InputDescriptor(new InputId("example"), InputRole.PRIMARY), reader, token);
            return session.finish(token);
        }
    }
}
