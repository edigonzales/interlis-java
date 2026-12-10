package guru.interlis.packaging;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Runs the public validation example against the built SDK artifacts. */
public final class ModulePathContract {
    @TempDir Path output;

    @Test
    void validationExampleUsesBuiltLibraries() throws Exception {
        var root = Path.of(System.getProperty("repo.root"));
        var path = System.getProperty("sdk.example.modulepath");
        var sources = root.resolve("examples/sdk/validation");
        var named = Files.createDirectory(output.resolve("named"));
        var unnamed = Files.createDirectory(output.resolve("classpath"));
        var source = sources.resolve("ValidationExample.java").toString();
        var expected = "XTF 2.3: TEXT_TOO_LONG\nXTF 2.4: TEXT_TOO_LONG";
        process(root, "javac", "--release", "25", "--module-path", path, "-d", named.toString(),
                sources.resolve("module-info.java").toString(), source);
        var example = process(root, "java", "--module-path", path + File.pathSeparator + named, "--module",
                "interlis.validation.example/example.validation.ValidationExample");
        assertEquals(expected, example.stdout().strip().replace("\r\n", "\n"));

        process(root, "javac", "--release", "25", "-cp", path, "-d", unnamed.toString(), source);
        example = process(root, "java", "-cp", path + File.pathSeparator + unnamed,
                "example.validation.ValidationExample");
        assertEquals(expected, example.stdout().strip().replace("\r\n", "\n"));

        var probe = output.resolve("ValidationExampleContract.java");
        Files.writeString(probe, """
                package example.validation;

                import guru.interlis.compiler.CompilerEngines;
                import guru.interlis.documentation.DocumentationOptions;
                import guru.interlis.documentation.DocumentationProjector;
                import guru.interlis.execution.CancellationToken;
                import guru.interlis.validation.DatasetScope;
                import guru.interlis.validation.ValidationCode;
                import guru.interlis.xtf23.Xtf23Reader;
                import guru.interlis.xtf24.Xtf24Reader;
                import java.util.List;
                import java.util.Optional;

                public class ValidationExampleContract {
                    public static void main(String[] args) throws Exception {
                        var consumer = ValidationExample.class.getModule();
                        if (consumer.isNamed() != (args.length == 0)
                                || Xtf23Reader.class.getModule() != Xtf24Reader.class.getModule()
                                || consumer.isNamed()
                                && (!"guru.interlis.xtf".equals(Xtf24Reader.class.getModule().getName())
                                    || !"guru.interlis.projection".equals(DocumentationProjector.class.getModule().getName())
                                    || CompilerEngines.class.getModule().isExported("guru.interlis.compiler.internal", consumer))) {
                            throw new AssertionError("Unexpected SDK module layout");
                        }
                        if (ModuleLayer.boot().findModule("com.h2database.mvstore").isPresent()
                                || ModuleLayer.boot().findModule("guru.interlis.compiler.gui").isPresent()) {
                            throw new AssertionError("Unexpected dependency in the standard validator");
                        }
                        for (var version : List.of("2.3", "2.4")) {
                            var documentation = new DocumentationProjector().project(ValidationExample.compile(version).schema(),
                                    DocumentationOptions.defaults(), CancellationToken.none());
                            if (documentation.sections().stream().noneMatch(section -> section.name().equals("Delivery.Data.Item"))) {
                                throw new AssertionError("Missing Item in the documentation projection");
                            }
                            var report = version.equals("2.3") ? ValidationExample.validate23() : ValidationExample.validate24();
                            if (report.inspectedObjects() != 1 || report.detectedViolations() != 1
                                    || !report.datasetScope().equals(Optional.of(DatasetScope.SUPPLIED_DATASET))
                                    || report.examples().getFirst().code() != ValidationCode.TEXT_TOO_LONG
                                    || !report.examples().getFirst().data().tid().orElseThrow().value().equals("bad")) {
                                throw new AssertionError("Unexpected delivery result for " + version + ": " + report);
                            }
                        }
                    }
                }
                """);
        process(root, "javac", "--release", "25", "--module-path", path,
                "--add-modules", "guru.interlis.projection",
                "--add-reads", "interlis.validation.example=guru.interlis.projection",
                "-d", named.toString(), sources.resolve("module-info.java").toString(), source, probe.toString());
        process(root, "java", "--module-path", path + File.pathSeparator + named,
                "--add-modules", "guru.interlis.projection",
                "--add-reads", "interlis.validation.example=guru.interlis.projection",
                "--module", "interlis.validation.example/example.validation.ValidationExampleContract");
        process(root, "javac", "--release", "25", "-cp", path + File.pathSeparator + unnamed, "-d",
                unnamed.toString(), probe.toString());
        process(root, "java", "-cp", path + File.pathSeparator + unnamed,
                "example.validation.ValidationExampleContract", "classpath");
    }

    private static DistributionChecks.Result process(Path root, String executable, String... arguments) throws Exception {
        var command = new ArrayList<String>();
        command.add(Path.of(System.getProperty("java.home"), "bin", executable).toString());
        command.addAll(List.of(arguments));
        var result = DistributionChecks.run(root, command);
        result.requireExit(0);
        return result;
    }
}
