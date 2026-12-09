package guru.interlis.repository;

import guru.interlis.compiler.*;
import guru.interlis.model.*;
import guru.interlis.syntax.ParseMode;
import guru.interlis.source.SourceId;
import guru.interlis.source.SourceRevision;
import guru.interlis.workspace.*;
import guru.interlis.workspace.resolution.ModelHeader;
import guru.interlis.workspace.resolution.ResolutionPolicy;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

import static guru.interlis.repository.RepositoryClosureContractTest.*;
import static org.junit.jupiter.api.Assertions.*;

class IndexedImportSelectionTest {
    private static final String HIGH = "https://high.example/";
    private static final String LOW = "https://low.example/";

    @Test void reusedFileImportsKeepTheirLooseOrIndexedLanguageRule() {
        var base = "file:///models/";
        var loose = id(base + "loose.ili");
        var indexed = id(base + "indexed.ili");
        var looseText = edition("2.3", model("Loose", "one", "DOMAIN Count=0..14;"));
        var indexedText = model("Indexed", "one", "DOMAIN Count=0..91;");
        var files = Map.of(loose.value(), looseText, indexed.value(), indexedText,
                base + "ilimodels.xml", index(entry("Indexed", "one", "indexed.ili")));
        var repositories = config(base);
        var options = new RepositoryResolveOptions(repositories, Map.of(),
                Map.of(loose, digest(looseText), indexed, digest(indexedText)), Optional.empty());
        var service = new RepositoryClosureService(loader(files), new InMemoryContentStore());
        var noIO = new RepositoryClosureService((l, p, t) -> fail("unexpected load of " + l.location()),
                new InMemoryContentStore());
        try (var w = workspace(model("Root", "one", "IMPORTS Loose, Indexed; "
                + "STRUCTURE Part=a:Loose.Count; b:Indexed.Count; END Part;"))) {
            var defaults = w.configuration();
            w.configure(new WorkspaceConfiguration(defaults.compilerOptions(),
                    new ResolutionPolicy(true, Map.of(), Map.of(loose, 0)), defaults.resolverCatalog(),
                    defaults.cacheLimits()), w.currentRevision());
            var header = new ModelHeader(loose, new SourceRevision(1), "Loose", "one", LanguageVersion.ILI23, 0, List.of());
            var first = prepared(service.resolveCaptured(w, w.capture(request(w), TOKEN), w.configuration(),
                    options, List.of(header), ParseMode.STRICT, ignored -> {}, TOKEN).outcome());
            var lock = first.lock();
            assertEquals(Map.of(id(base + "ilimodels.xml"), digest(files.get(base + "ilimodels.xml"))), lock.indexes());
            assertEquals(Map.of("Loose", List.of(new ModelPin("Loose", "one", loose, digest(looseText))),
                    "Indexed", List.of(new ModelPin("Indexed", "one", indexed, digest(indexedText)))), lock.models());
            first.apply(w);
            var installed = w.currentRevision();
            var repeated = prepared(noIO.resolve(w, request(w), RepositoryResolveOptions.defaults(repositories), TOKEN));
            assertEquals(lock, repeated.lock());
            assertTrue(repeated.sources().isEmpty());
            assertEquals(installed, repeated.apply(w).workspaceRevision());

            var replay = prepared(noIO.resolve(w, request(w), new RepositoryResolveOptions(offline(repositories),
                    Map.of(), Map.of(), Optional.of(lock)), TOKEN));
            assertEquals(lock, replay.lock());
            assertTrue(replay.sources().isEmpty());
            replay.apply(w);
            var schema = compile(w, "Root").schema();
            assertMaximum(schema, "Root", "a", "14");
            assertMaximum(schema, "Root", "b", "91");

            w.update(add("memory:/old.ili", edition("2.3", model("Old", "one", "IMPORTS Indexed;"))));
            var before = w.state();
            var old = new AnalysisRequest(w.currentRevision(), List.of(new ModelSelector.BySource(id("memory:/old.ili"))));
            var conflict = problem(noIO.resolve(w, old, options, TOKEN));
            assertEquals(RepositoryProblem.Reason.VERSION_MISMATCH, conflict.reason());
            assertEquals("Indexed", conflict.modelName());
            assertEquals(before, w.state());
        }
    }

    @Test void bundledModelDoesNotBypassEarlierRepositoryAndBothPinsReplay() {
        for (String language : List.of("2.3", "2.4")) {
            for (boolean bundled : List.of(false, true)) {
                var leaf = bundled ? "branch.ili" : "leaf.ili";
                var preferred = edition(language, model("Leaf", "one", "DOMAIN Count=0..14;"));
                var other = model("Leaf", "one", "DOMAIN Count=0..91;");
                var branch = model("Branch", "one", "");
                var lower = edition(language, bundled ? branch + other.replace("INTERLIS 2.4;", "") : other);
                var contents = Map.of(HIGH + "ilimodels.xml", edition(language, index(entry("Leaf", "one", "preferred.ili"))),
                        LOW + "ilimodels.xml", edition(language, index(entry("Branch", "one", "branch.ili"), entry("Leaf", "one", leaf))),
                        HIGH + "preferred.ili", preferred, LOW + "branch.ili", bundled ? lower : edition(language, branch));
                var files = new HashMap<>(contents);
                files.put(LOW + leaf, lower);
                var repositories = new RepositoryConfig(List.of(source(HIGH), source(LOW)), FetchPolicy.defaults());
                for (String imports : List.of("Branch, Leaf", "Leaf, Branch")) {
                    var root = edition(language, model("Root", "one", "IMPORTS " + imports
                            + "; STRUCTURE Part=amount:Leaf.Count; END Part;"));
                    for (String selection : List.of("automatic", "higher", "lower")) {
                        boolean pinLower = selection.equals("lower");
                        var leafUri = pinLower ? LOW + leaf : HIGH + "preferred.ili";
                        var pin = new ModelPin("Leaf", "one", id(leafUri), digest(files.get(leafUri)));
                        var archive = new InMemoryContentStore();
                        var reads = new ArrayList<String>();
                        var service = new RepositoryClosureService((locator, policy, token) -> {
                            reads.add(locator.location());
                            return loader(files).load(locator, policy, token);
                        }, archive);
                        ResolutionLock lock;
                        try (var w = workspace(root)) {
                            var update = prepared(service.resolve(w, request(w), new RepositoryResolveOptions(repositories,
                                    selection.equals("automatic") ? Map.of() : Map.of("Leaf", pin), Map.of(), Optional.empty()), TOKEN));
                            lock = update.lock();
                            assertEquals(List.of(pin), lock.models().get("Leaf"), language + " " + imports);
                            assertEquals(bundled && pinLower ? 1 : 2, update.sources().size());
                            assertEquals(update.sources().size(), reads.stream().filter(uri -> uri.endsWith(".ili")).count());
                            assertEquals(1, Collections.frequency(reads, leafUri));
                            update.apply(w);
                            assertLeaf(w, "Root", pin, pinLower ? "91" : "14");
                        }
                        try (var w = workspace(root)) {
                            var replay = prepared(new RepositoryClosureService((l, p, t) -> fail("offline IO"), archive)
                                    .resolve(w, request(w), new RepositoryResolveOptions(offline(repositories),
                                            Map.of(), Map.of(), Optional.of(lock)), TOKEN));
                            assertEquals(lock, replay.lock());
                            replay.apply(w);
                            assertLeaf(w, "Root", pin, pinLower ? "91" : "14");
                        }
                    }
                }
            }
        }
    }

    @Test void mixedImportersRejectACommonIndexedModelRegardlessOfRootOrderOrPin() {
        var leaf23 = edition("2.3", model("Leaf", "one", "DOMAIN Count=0..14;"));
        var leaf24 = model("Leaf", "one", "DOMAIN Count=0..91;");
        var files = Map.of(HIGH + "ilimodels.xml", index(edition("2.3", entry("Leaf", "one", "leaf23.ili")),
                entry("Leaf", "one", "leaf24.ili")), HIGH + "leaf23.ili", leaf23, HIGH + "leaf24.ili", leaf24);
        var archive = new InMemoryContentStore();
        var service = new RepositoryClosureService(loader(files), archive);
        var repositories = config(HIGH);
        var pin = new ModelPin("Leaf", "one", id(HIGH + "leaf24.ili"), digest(leaf24));
        var root24 = model("Modern", "one", "IMPORTS Leaf; STRUCTURE Part=amount:Leaf.Count; END Part;");
        var root23 = edition("2.3", model("Old", "one", "IMPORTS Leaf; STRUCTURE Part=amount:Leaf.Count; END Part;"));
        ResolutionLock lock;
        try (var w = workspace(root24)) {
            var update = prepared(service.resolve(w, request(w), RepositoryResolveOptions.defaults(repositories), TOKEN));
            update.apply(w);
            lock = update.lock();
            assertLeaf(w, "Modern", pin, "91");
        }
        for (var roots : List.of(List.of("root", "old"), List.of("old", "root"))) {
            try (var w = workspace(root24)) {
                var old = id("memory:/old.ili");
                w.update(add(old.value(), root23));
                var before = w.state();
                var request = new AnalysisRequest(w.currentRevision(), roots.stream()
                        .<ModelSelector>map(r -> new ModelSelector.BySource(id("memory:/" + r + ".ili"))).toList());
                var rejection = assertInstanceOf(RepositoryResolutionOutcome.Rejected.class,
                        service.resolve(w, request, RepositoryResolveOptions.defaults(repositories), TOKEN));
                assertEquals(RepositoryProblem.Reason.VERSION_MISMATCH, rejection.problems().getFirst().reason());
                assertEquals(Set.of(old, id("memory:/root.ili")), new HashSet<>(rejection.diagnostics().stream()
                        .filter(d -> d.code().value().equals("ILI-RES-0009"))
                        .map(d -> d.primaryRange().orElseThrow().source()).toList()));
                assertEquals(RepositoryProblem.Reason.PIN_MISMATCH, problem(service.resolve(w, request,
                        new RepositoryResolveOptions(repositories, Map.of("Leaf", pin), Map.of(), Optional.empty()), TOKEN)).reason());
                assertEquals(RepositoryProblem.Reason.LOCK_MISMATCH, problem(service.resolve(w, request,
                        new RepositoryResolveOptions(offline(repositories), Map.of(), Map.of(), Optional.of(lock)), TOKEN)).reason());
                assertEquals(before.sourceRevisions(), w.state().sourceRevisions());
                assertEquals(before.revision(), w.currentRevision());
            }
        }
    }

    @Test void bundleWithEqualRankedAlternativeReportsTheSameConflictInEitherOrder() {
        var branch = model("Branch", "one", "") + model("Leaf", "one", "DOMAIN Count=0..91;")
                .replace("INTERLIS 2.4;", "");
        var files = Map.of(HIGH + "ilimodels.xml", index(entry("Branch", "one", "branch.ili"),
                        entry("Leaf", "one", "preferred.ili"), entry("Leaf", "one", "branch.ili")),
                HIGH + "branch.ili", branch, HIGH + "preferred.ili", model("Leaf", "one", "DOMAIN Count=0..14;"));
        var service = new RepositoryClosureService(loader(files), new InMemoryContentStore());
        for (var imports : List.of("Branch, Leaf", "Leaf, Branch")) {
            try (var w = workspace(model("Root", "one", "IMPORTS " + imports + ";"))) {
                var before = w.state();
                var rejection = assertInstanceOf(RepositoryResolutionOutcome.Rejected.class,
                        service.resolve(w, request(w), RepositoryResolveOptions.defaults(config(HIGH)), TOKEN));
                var problem = rejection.problems().getFirst();
                assertEquals(RepositoryProblem.Reason.AMBIGUOUS, problem.reason());
                assertEquals("Leaf", problem.modelName());
                assertEquals(List.of(id(HIGH + "branch.ili"), id(HIGH + "preferred.ili")), problem.candidates());
                var range = rejection.diagnostics().stream().filter(d -> d.code().value().equals("ILI-RES-0002"))
                        .findFirst().orElseThrow().primaryRange().orElseThrow();
                assertEquals("Leaf", w.source(range.source()).orElseThrow().slice(range));
                assertEquals(before, w.state());
            }
        }
    }

    @Test void installationUsesNextSourceRevisionAfterRemoval() {
        var dep = model("Leaf", "one", "DOMAIN Count=0..14;");
        var files = Map.of(HIGH + "ilimodels.xml", index(entry("Leaf", "one", "preferred.ili")), HIGH + "preferred.ili", dep);
        var source = id(HIGH + "preferred.ili");
        try (var w = workspace(model("Root", "one", "IMPORTS Leaf; STRUCTURE Part=amount:Leaf.Count; END Part;"))) {
            w.update(add(source.value(), dep.replace("0..14", "0..91")));
            var prior = w.source(source).orElseThrow().revision();
            var held = compile(w, "Root").schema();
            w.remove(source, prior);
            var configuration = w.configuration();
            var captured = w.capture(request(w), TOKEN);
            var resolution = new RepositoryClosureService(loader(files), new InMemoryContentStore()).resolveCaptured(w, captured,
                    configuration, RepositoryResolveOptions.defaults(config(HIGH)), List.of(), ParseMode.STRICT, ignored -> {}, TOKEN);
            var staged = resolution.syntax().get(source);
            var receipt = prepared(resolution.outcome()).apply(w);
            var installed = w.source(source).orElseThrow().revision();
            assertTrue(installed.value() > prior.value());
            assertEquals(prior, staged.source().revision());
            assertEquals(installed, receipt.updates().getFirst().sourceRevision().orElseThrow());
            var result = compile(w, "Root");
            assertEquals(installed, named(result.schema().semanticGraph(), "Leaf").header().nameRange().orElseThrow().revision());
            assertEquals(prior, named(held.semanticGraph(), "Leaf").header().nameRange().orElseThrow().revision());
            assertLeaf(w, "Root", new ModelPin("Leaf", "one", source, digest(dep)), "14");
        }
    }

    private static ContentDigest digest(String text) {
        return ContentDigest.sha256(text.getBytes(StandardCharsets.UTF_8));
    }

    private static RepositoryConfig offline(RepositoryConfig repositories) {
        return new RepositoryConfig(repositories.sources(),
                new FetchPolicy(true, 100_000, Duration.ofSeconds(1), Duration.ofSeconds(1), Optional.empty()));
    }

    private static String edition(String language, String text) {
        return language.equals("2.3") ? text.replace("INTERLIS 2.4;", "INTERLIS 2.3;").replace("ili2_4", "ili2_3") : text;
    }

    private static void assertLeaf(Workspace w, String root, ModelPin expected, String maximum) {
        var schema = compile(w, root).schema();
        var graph = schema.semanticGraph();
        var leaf = (ModelSymbol) named(graph, "Leaf");
        var importing = (ModelSymbol) named(graph, root);
        assertEquals(leaf.id(), importing.imports().stream().filter(i -> i.importedModel().equals("Leaf"))
                .findFirst().orElseThrow().targetModel().orElseThrow());
        assertEquals(expected.source(), leaf.header().nameRange().orElseThrow().source());
        assertEquals(expected.digest(), digest(w.source(expected.source()).orElseThrow().text()));
        assertMaximum(schema, root, "amount", maximum);
    }

    private static void assertMaximum(CompiledSchema schema, String root, String attribute, String maximum) {
        var id = schema.queries().findQualifiedName(QualifiedName.of(root, "Part", attribute)).getFirst();
        var effective = schema.queries().effectiveType(id).known().orElseThrow().effectiveType();
        var type = assertInstanceOf(NumericType.class, schema.semanticGraph().type(effective).orElseThrow());
        assertEquals(maximum, type.range().maximum().orElseThrow().exactValue().toString());
    }
}
