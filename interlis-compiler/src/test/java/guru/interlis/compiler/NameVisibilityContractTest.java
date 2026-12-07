package guru.interlis.compiler;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.AttributeSymbol;
import guru.interlis.model.BindingResolution;
import guru.interlis.model.ClassSymbol;
import guru.interlis.model.ReferenceType;
import guru.interlis.model.RoleSymbol;
import guru.interlis.model.DomainReferenceType;
import guru.interlis.model.QualifiedName;
import guru.interlis.model.ReferenceUsage;
import guru.interlis.model.SymbolId;
import guru.interlis.model.TextType;
import guru.interlis.model.UnresolvedReason;
import guru.interlis.source.SourceRevision;
import guru.interlis.source.SourceText;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class NameVisibilityContractTest {
    private static final CancellationToken TOKEN = CancellationToken.none();

    @ParameterizedTest
    @ValueSource(strings = {"2.3", "2.4"})
    void movingTheLocalDomainAcrossItsUseRebindsTheAttribute(String edition) {
        var base = source(edition, "Base", "DOMAIN D = TEXT*13;");
        var engine = CompilerEngines.create();
        String use = holder("D");
        String local = "DOMAIN D = TEXT*47;";
        var initialSource = source(edition, "Root", "IMPORTS UNQUALIFIED Base;" + local + use);
        var initial = succeeded(engine.compile(request(initialSource, base), TOKEN));
        assertDomain(initial, initialSource, "D", 47, "Root", "D");

        var movedSource = new SourceText(initialSource.id(), new SourceRevision(2),
                model(edition, "Root", "IMPORTS UNQUALIFIED Base;" + use + local));
        var moved = request(movedSource, base);
        var fresh = succeeded(CompilerEngines.create().compile(moved, TOKEN));
        var reused = succeeded(engine.compile(moved,
                new AnalysisReuse(Optional.of(initial.analysis()), initial.analysis().syntaxSnapshots()), TOKEN));
        assertDomain(fresh, movedSource, "D", 13, "Base", "D");
        assertDomain(reused, movedSource, "D", 13, "Base", "D");
        assertDomain(initial, initialSource, "D", 47, "Root", "D");

        var qualified = source(edition, "Root", "IMPORTS Base;" + use.replace("value: D", "value: Base.D") + local);
        assertDomain(succeeded(engine.compile(request(qualified, base), TOKEN)), qualified, "Base.D", 13, "Base", "D");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.3", "2.4"})
    void invisibleAndAmbiguousNamesKeepDistinctUseSiteDiagnostics(String edition) {
        var base = source(edition, "Base", "DOMAIN D = TEXT*13;");
        var other = source(edition, "Other", "DOMAIN D = TEXT*22;");
        var engine = CompilerEngines.create();
        for (String name : List.of("Missing", "D", "Root.D")) {
            var missing = source(edition, "Root", holder(name) + "DOMAIN D = TEXT*47;");
            var failure = rejected(engine.compile(request(missing), TOKEN));
            assertUseDiagnostic(failure, missing, name, "ILI-SEM-0001");
        }
        var ambiguous = source(edition, "Root", "IMPORTS UNQUALIFIED Base, UNQUALIFIED Other;"
                + holder("D") + "DOMAIN D = TEXT*47;");
        var failure = rejected(engine.compile(request(ambiguous, base, other), TOKEN));
        assertUseDiagnostic(failure, ambiguous, "D", "ILI-SEM-0002");
        var graph = failure.analysis().semanticGraph();
        var use = graph.references().stream().filter(ref -> ref.range().source().equals(ambiguous.id()))
                .filter(ref -> ref.usage() == ReferenceUsage.TYPE_USE).findFirst().orElseThrow();
        var binding = assertInstanceOf(BindingResolution.UnresolvedTarget.class, use.resolution());
        assertEquals(UnresolvedReason.AMBIGUOUS_NAME, binding.reason());
        assertEquals(Set.of(graph.qualifiedNames().get(QualifiedName.of("Base", "D")).getFirst(),
                graph.qualifiedNames().get(QualifiedName.of("Other", "D")).getFirst()), Set.copyOf(binding.candidates()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.3", "2.4"})
    void modelQualificationDoesNotPickAMemberThroughAnImportedTopic(String edition) {
        var left = source(edition, "Left", "TOPIC West = DOMAIN Inner = TEXT*7; END West;");
        var west = source(edition, "West", "DOMAIN Inner = TEXT*19;");
        var engine = CompilerEngines.create();
        for (String imports : List.of("Left", "UNQUALIFIED Left")) {
            var shortName = source(edition, "Root", "IMPORTS " + imports + ";" + holder("West.Inner"));
            assertUseDiagnostic(rejected(engine.compile(request(shortName, left), TOKEN)),
                    shortName, "West.Inner", "ILI-SEM-0001");
        }
        var fullName = source(edition, "Root", "IMPORTS Left;" + holder("Left.West.Inner"));
        assertDomain(succeeded(engine.compile(request(fullName, left), TOKEN)), fullName,
                "Left.West.Inner", 7, "Left", "West", "Inner");
        var modelName = source(edition, "Root", "IMPORTS West, Left;" + holder("West.Inner"));
        assertDomain(succeeded(engine.compile(request(modelName, west, left), TOKEN)), modelName,
                "West.Inner", 19, "West", "Inner");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.3", "2.4"})
    void basesReferencesAndRolesRequireAlreadyDeclaredTargets(String edition) {
        var engine = CompilerEngines.create();
        String target = "CLASS Target = END Target;";
        String constructions = """
                CLASS Child EXTENDS Target = END Child;
                STRUCTURE Box = ref: REFERENCE TO Target; END Box;
                ASSOCIATION Link = child -- Child; target -- Target; END Link;
                """;
        var early = source(edition, "Root", "TOPIC T = " + target + constructions + "END T;");
        var schema = succeeded(engine.compile(request(early), TOKEN)).schema();
        var graph = schema.semanticGraph();
        var targetId = graph.qualifiedNames().get(QualifiedName.of("Root", "T", "Target")).getFirst();
        var child = assertInstanceOf(ClassSymbol.class, graph.symbol(
                graph.qualifiedNames().get(QualifiedName.of("Root", "T", "Child")).getFirst()).orElseThrow());
        var ref = assertInstanceOf(AttributeSymbol.class, graph.symbol(
                graph.qualifiedNames().get(QualifiedName.of("Root", "T", "Box", "ref")).getFirst()).orElseThrow());
        var role = assertInstanceOf(RoleSymbol.class, graph.symbol(
                graph.qualifiedNames().get(QualifiedName.of("Root", "T", "Link", "target")).getFirst()).orElseThrow());
        assertEquals(Optional.of(targetId), child.baseType());
        assertEquals(Optional.of(targetId), assertInstanceOf(ReferenceType.class,
                graph.type(ref.declaredType()).orElseThrow()).target());
        assertEquals(List.of(targetId), role.targetRoots());

        var late = source(edition, "Root", "TOPIC T = " + constructions + target + "END T;");
        var failure = rejected(engine.compile(request(late), TOKEN));
        var targets = failure.analysis().semanticGraph().references().stream()
                .filter(reference -> late.slice(reference.range()).equals("Target")).toList();
        assertEquals(List.of(ReferenceUsage.BASE_TYPE, ReferenceUsage.TYPE_USE, ReferenceUsage.ROLE_TARGET),
                targets.stream().map(reference -> reference.usage()).toList());
        var invalid = assertInstanceOf(BindingResolution.InvalidTarget.class, targets.getFirst().resolution());
        assertEquals(List.of("ILI-SEM-0004", "ILI-SEM-0001", "ILI-SEM-0001"), targets.stream()
                .map(reference -> failure.analysis().requestDiagnostics().stream()
                        .filter(diagnostic -> diagnostic.primaryRange().orElseThrow().equals(reference.range()))
                        .findFirst().orElseThrow().code().value()).toList());
        assertEquals(List.of(failure.analysis().requestDiagnostics().stream()
                .filter(diagnostic -> diagnostic.code().value().equals("ILI-SEM-0004"))
                .findFirst().orElseThrow().id()), invalid.diagnosticIds());
        for (var usage : targets.subList(1, targets.size())) {
            var binding = assertInstanceOf(BindingResolution.UnresolvedTarget.class, usage.resolution());
            assertEquals(UnresolvedReason.NAME_NOT_FOUND, binding.reason());
        }
    }

    private static String holder(String name) {
        return "TOPIC T = CLASS C = value: " + name + "; END C; END T;";
    }

    private static String model(String edition, String name, String body) {
        return "INTERLIS " + edition + "; MODEL " + name + " AT \"x\" VERSION \"1\" = " + body + " END " + name + ".";
    }

    private static SourceText source(String edition, String name, String body) {
        return CompilerTestSupport.source("memory:/" + name + ".ili", model(edition, name, body));
    }

    private static CompilationRequest request(SourceText root, SourceText... providers) {
        var sources = new LinkedHashMap<guru.interlis.source.SourceId, SourceText>();
        sources.put(root.id(), root);
        var consumer = CompilerTestSupport.parse(root);
        var bindings = java.util.Arrays.stream(providers).map(provider -> {
            sources.put(provider.id(), provider);
            var syntax = CompilerTestSupport.parse(provider);
            return CompilerTestSupport.binding(consumer, syntax.root().models().getFirst().name(), provider, syntax);
        }).toList();
        return CompilerTestSupport.request(List.of("Root"), sources, bindings, CompilerOptions.defaults());
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.3", "2.4"})
    void ordinaryImportsShadowTheOpenPredefinedModelInCompletion(String edition) {
        var base = source(edition, "Base", "DOMAIN UUIDOID = TEXT*13;");
        for (String modifier : List.of("", "UNQUALIFIED ")) {
            var root = source(edition, "Root", "IMPORTS UNQUALIFIED INTERLIS, " + modifier + "Base; "
                    + "TOPIC T = CLASS C = local: UUIDOID; builtin: INTERLIS.UUIDOID; END C; END T;");
            var schema = succeeded(CompilerEngines.create().compile(request(root, base), TOKEN)).schema();
            var queries = schema.queries();
            var owner = queries.findQualifiedName(QualifiedName.of("Root", "T", "C")).getFirst();
            var scope = new guru.interlis.model.ScopeRef(queries.snapshotId(), guru.interlis.model.ScopeId.forOwner(owner.symbol()));
            var selected = queries.findQualifiedName(QualifiedName.of(modifier.isEmpty() ? "INTERLIS" : "Base", "UUIDOID")).getFirst();
            assertEquals(List.of(selected), queries.visibleSymbols(scope, new guru.interlis.model.NamePrefix("UUID")).known().orElseThrow());
        }
    }

    private static CompilationOutcome.Succeeded succeeded(CompilationOutcome outcome) {
        return assertInstanceOf(CompilationOutcome.Succeeded.class, outcome, () ->
                outcome instanceof CompilationOutcome.Rejected rejected
                        ? rejected.analysis().diagnostics().toString() : outcome.toString());
    }

    private static CompilationOutcome.Rejected rejected(CompilationOutcome outcome) {
        var failure = assertInstanceOf(CompilationOutcome.Rejected.class, outcome);
        assertEquals(Set.of(RejectionReason.SOURCE_ERRORS), failure.rejection().reasons());
        return failure;
    }

    private static void assertUseDiagnostic(CompilationOutcome.Rejected failure, SourceText root,
                                            String name, String code) {
        var diagnostic = failure.analysis().requestDiagnostics().stream()
                .filter(d -> d.code().value().equals(code)).findFirst().orElseThrow();
        var range = diagnostic.primaryRange().orElseThrow();
        assertEquals(root.revision(), range.revision());
        assertEquals(root.text().indexOf("value: ") + "value: ".length(), range.startOffset());
        assertEquals(name, root.slice(range));
    }

    private static void assertDomain(CompilationOutcome.Succeeded outcome, SourceText root,
                                     String spelling, int length, String... domainName) {
        var schema = outcome.schema();
        var queries = schema.queries();
        var graph = schema.semanticGraph();
        SymbolId domain = queries.findQualifiedName(QualifiedName.of(domainName)).getFirst().symbol();
        var ref = queries.findQualifiedName(QualifiedName.of("Root", "T", "C", "value")).getFirst();
        var attribute = assertInstanceOf(AttributeSymbol.class, queries.symbol(ref).known().orElseThrow());
        var alias = assertInstanceOf(DomainReferenceType.class, graph.type(attribute.declaredType()).orElseThrow());
        assertEquals(domain, alias.targetDomain());
        var effective = graph.effectiveType(attribute.id()).orElseThrow();
        assertEquals(List.of(domain), effective.aliasPath());
        assertEquals(length, assertInstanceOf(TextType.class, graph.type(effective.effectiveType()).orElseThrow())
                .maxLength().orElseThrow());
        var use = graph.references().stream().filter(r -> r.usage() == ReferenceUsage.TYPE_USE)
                .filter(r -> r.range().source().equals(root.id())).findFirst().orElseThrow();
        assertEquals(domain, assertInstanceOf(BindingResolution.BoundTarget.class, use.resolution()).target());
        assertEquals(root.revision(), use.range().revision());
        assertEquals(spelling, root.slice(use.range()));
    }
}
