package guru.interlis.cli;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class RepositoryLogOrderTest {
    @TempDir Path directory;
    final DefaultRepositoryCacheTest fixture = new DefaultRepositoryCacheTest();
    @BeforeEach void setup() { fixture.directory = directory; }
    @AfterEach void stop() { fixture.stop(); }

    @Test void searchAndSelectionAreVisibleBeforeTheirHttpResponses() throws Exception {
        var stderr = new ByteArrayOutputStream();
        var beforeIndex = new AtomicReference<String>();
        var beforeModel = new AtomicReference<String>();
        String base = fixture.repository(path -> {
            if (path.equals("/ilimodels.xml")) beforeIndex.set(stderr.toString(StandardCharsets.UTF_8));
            if (path.equals("/Basis.ili")) beforeModel.set(stderr.toString(StandardCharsets.UTF_8));
        });
        fixture.success(fixture.run(stderr, "check", "Projekt.ili", "--repository", base, "--verbose"));
        assertTrue(beforeIndex.get().contains("INFO Searching for model <Basis> in <" + base + ">"), beforeIndex.get());
        assertFalse(beforeIndex.get().contains("Downloaded"), beforeIndex.get());
        assertTrue(beforeModel.get().contains("INFO Selected model <Basis>, version 1:"), beforeModel.get());
        assertFalse(beforeModel.get().contains("INFO Downloaded <" + base + "Basis.ili>"), beforeModel.get());
    }

    @Test void allCommandsStreamCurrentLookupSelectionAndVerificationInActualAccessOrder() throws Exception {
        String base = fixture.repository();
        for (String command : List.of("check", "compile", "analyze", "diagram")) {
            var run = fixture.run(command, "Projekt.ili", "--repository", base, "--verbose");
            fixture.success(run);
            var lines = run.err().lines().filter(s -> s.startsWith("INFO "))
                    .filter(s -> !s.startsWith("INFO interlis-compiler") && !s.startsWith("INFO Compiler run")).toList();
            var expected = new ArrayList<>(List.of("INFO Searching for model <Basis> in <" + base + ">"));
            if (command.equals("check")) expected.add("INFO Downloaded <" + base + "ilimodels.xml>");
            expected.add("INFO Selected model <Basis>, version 1: <" + base + "Basis.ili>");
            if (command.equals("check")) expected.add("INFO Downloaded <" + base + "Basis.ili>");
            assertEquals(expected, lines, run.err());
            assertEquals(2, fixture.bodies.get(), "fresh application cache avoids all further transfers");
        }
    }

    @Test void lockHistoryIsNotReplayedOfflineAndFailuresRetainEarlierProgress() throws Exception {
        String base = fixture.repository();
        fixture.success(fixture.run("check", "Projekt.ili", "--repository", base, "--write-lock", "project.lock"));
        int requests = fixture.requests.get();
        for (boolean lock : List.of(false, true)) {
            var args = new ArrayList<>(List.of("check", "Projekt.ili", "--repository", base, "--offline", "--verbose"));
            if (lock) args.addAll(List.of("--read-lock", "project.lock"));
            var run = fixture.run(args.toArray(String[]::new)); fixture.success(run);
            assertFalse(run.err().contains("Downloaded") || run.err().contains("Loaded from"), run.err());
            if (lock) {
                assertTrue(run.err().contains("INFO Reading resolution lock <project.lock>"), run.err());
                assertFalse(run.err().contains("Searching for model") || run.err().contains("Selected model"), run.err());
                assertFalse(run.result().repositorySteps().isEmpty(), "Lock history remains available in the structured result");
            }
        }
        assertEquals(requests, fixture.requests.get());
        var missing = fixture.run("check", "--root", "Absent", "--repository", base, "--verbose");
        assertEquals(CliTermination.INPUT_UNRESOLVED, missing.result().termination());
        int search = missing.err().indexOf("INFO Searching for model <Absent>");
        assertTrue(search >= 0 && search < missing.err().indexOf("ERROR "), missing.err());
        Files.writeString(directory.resolve("Projekt.ili"), "INTERLIS 2.4; MODEL Projekt AT \"x\" VERSION \"1\" = IMPORTS Basis; CLASS C = value : Missing; END C; END Projekt.");
        var bad = fixture.run("check", "Projekt.ili", "--repository", base, "--verbose");
        assertEquals(CliTermination.SOURCE_REJECTED, bad.result().termination());
        assertTrue(bad.err().contains("INFO Selected model <Basis>, version 1:"), bad.err());
        assertTrue(bad.err().contains("ERROR "), bad.err());
    }
}
