package guru.interlis.compiler;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.*;
import guru.interlis.source.SourceRevision;
import guru.interlis.source.SourceText;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DerivedAssociationContractTest {
    private static final String CLASSES = """
            CLASS A = mark: BOOLEAN; END A;
            CLASS B = END B;
            """;
    private static final String VIEWS = """
            VIEW Pair JOIN OF A, B; = END Pair;
            VIEW SubView EXTENDS Pair = END SubView;
            VIEW Other JOIN OF A, B; = END Other;
            """;
    private static final String LINK = """
            ASSOCIATION Link DERIVED FROM Pair =
              a -- {1} A := Pair->A;
              b -- {1} B := Pair->B;
              active: BOOLEAN := Pair->A->mark;
            END Link;
            """;

    @Test void requiresViewPathsForEveryEffectiveMember() {
        for (String version : List.of("2.3", "2.4")) {
            var valid = assertInstanceOf(CompilationOutcome.Succeeded.class, compile(version, VIEWS + LINK));
            var graph = valid.schema().semanticGraph();
            var link = association(valid.schema(), "Link");
            var basis = assertInstanceOf(ViewSymbol.Base.class, graph.symbol(link.derivedFrom().orElseThrow()).orElseThrow());
            var active = assertInstanceOf(AttributeSymbol.class, graph.symbol(link.attributes().getFirst()).orElseThrow());
            var path = assertInstanceOf(PathExpression.class, graph.expression(active.derivations().getFirst()).orElseThrow());
            assertEquals(basis.id(), assertInstanceOf(PathStep.ViewBaseStep.class, path.path().steps().getFirst()).base());
            var target = assertInstanceOf(PathStep.AttributeStep.class, path.path().steps().getLast()).target();
            assertEquals("mark", graph.symbol(target).orElseThrow().name().value());

            rejected(compile(version, VIEWS + LINK.replace(" := Pair->B", "")), "ASSOCIATION_DERIVED_PATH");
            rejected(compile(version, VIEWS + LINK.replace(" := Pair->A->mark", "")), "ASSOCIATION_DERIVED_PATH");
            rejected(compile(version, VIEWS + LINK.replace("Pair->A->mark", "#true")), "ASSOCIATION_DERIVED_PATH");
            rejected(compile(version, VIEWS + LINK.replace("Link DERIVED", "Link (ABSTRACT) DERIVED")),
                    "ASSOCIATION_DERIVED_ABSTRACT");
            rejected(compile(version, VIEWS + LINK.replace("FROM Pair", "FROM A")), "ASSOCIATION_VIEW_BASE");
            rejected(compile(version, VIEWS + LINK.replace("FROM Pair", "FROM Missing")), "ILI-SEM-0001");
            rejected(compile(version, VIEWS + LINK.replace("B := Pair->B", "B := Pair->A")), "ILI-SEM-0005");

            String base = "ASSOCIATION Base (ABSTRACT) = a -- {1} A; b -- {1} B; END Base;";
            String child = LINK.replace("Link DERIVED", "Link EXTENDS Base DERIVED")
                    .replace("a --", "a (EXTENDED) --").replace("b --", "b (EXTENDED) --");
            assertInstanceOf(CompilationOutcome.Succeeded.class, compile(version, VIEWS + base + child));
            rejected(compile(version, VIEWS + base + child.replace("b (EXTENDED) -- {1} B := Pair->B;", "")),
                    "ASSOCIATION_DERIVED_PATH");
            rejected(compile(version, VIEWS + base.replace(" (ABSTRACT)", "") + child), "ASSOCIATION_VIEW_EXTENSION");
        }
    }

    @Test void aDerivedExtensionAcceptsItsViewFamilyInFreshAndReusedAnalysis() {
        var token = CancellationToken.none();
        for (String version : List.of("2.3", "2.4")) {
            String declarations = VIEWS + LINK + """
                    ASSOCIATION Child EXTENDS Link = END Child;
                    ASSOCIATION Last EXTENDS Child DERIVED FROM SubView =
                      a (EXTENDED) -- {1} A := SubView->A;
                    END Last;
                    """;
            var source = CompilerTestSupport.source("memory:/derived-association.ili", model(version, declarations));
            var engine = CompilerEngines.create();
            var before = assertInstanceOf(CompilationOutcome.Succeeded.class, engine.compile(request(source), token));
            var last = association(before.schema(), "Last");
            var members = before.schema().queries().effectiveMembers(new SymbolRef(before.schema().snapshotId(), last.id()))
                    .known().orElseThrow();
            assertEquals(List.of(EffectiveMemberOrigin.OVERRIDDEN, EffectiveMemberOrigin.INHERITED,
                    EffectiveMemberOrigin.INHERITED), members.stream().map(EffectiveMember::origin).toList());
            var edited = new SourceText(source.id(), new SourceRevision(2),
                    source.text().replace("FROM SubView", "FROM Other").replace(":= SubView->A", ":= Other->A"));
            var previous = before.analysis();
            var reused = engine.compile(request(edited), new AnalysisReuse(Optional.of(previous), previous.syntaxSnapshots()), token);
            var fresh = CompilerEngines.create().compile(request(edited), token);
            var actual = rejected(reused, "ASSOCIATION_VIEW_EXTENSION");
            assertEquals(rejected(fresh, "ASSOCIATION_VIEW_EXTENSION").analysis().requestDiagnostics(),
                    actual.analysis().requestDiagnostics());
            assertTrue(actual.analysis().requestDiagnostics().stream().allMatch(
                    diagnostic -> diagnostic.primaryRange().orElseThrow().revision().equals(edited.revision())));
            assertEquals(last.id(), association(before.schema(), "Last").id());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.3", "2.4"})
    void localPathsUseTheNearestInheritedViewBasis(String version) {
        String declarations = VIEWS + LINK + """
                ASSOCIATION Middle EXTENDS Link = END Middle;
                ASSOCIATION Child EXTENDS Middle =
                  childActive: BOOLEAN := Pair->A->mark;
                END Child;
                ASSOCIATION Special EXTENDS Child DERIVED FROM SubView = END Special;
                ASSOCIATION Last EXTENDS Special =
                  a (EXTENDED) -- {1} A := SubView->A;
                  lastActive: BOOLEAN := SubView->A->mark;
                END Last;
                """;
        var outcome = compile(version, declarations);
        var schema = assertInstanceOf(CompilationOutcome.Succeeded.class, outcome,
                () -> outcome instanceof CompilationOutcome.Rejected rejected
                        ? rejected.analysis().requestDiagnostics().toString() : outcome.toString()).schema();
        var graph = schema.semanticGraph();
        var child = association(schema, "Child");
        var last = association(schema, "Last");
        var linkBasis = association(schema, "Link").derivedFrom().orElseThrow();
        var specialBasis = association(schema, "Special").derivedFrom().orElseThrow();
        assertTrue(child.derivedFrom().isEmpty());
        assertTrue(last.derivedFrom().isEmpty());
        for (var owner : List.of(child, last)) {
            var attribute = assertInstanceOf(AttributeSymbol.class, graph.symbol(owner.attributes().getFirst()).orElseThrow());
            var path = assertInstanceOf(PathExpression.class, graph.expression(attribute.derivations().getFirst()).orElseThrow());
            var start = assertInstanceOf(PathStep.ViewBaseStep.class, path.path().steps().getFirst());
            assertEquals(owner.equals(child) ? linkBasis : specialBasis, start.base());
            var target = assertInstanceOf(PathStep.AttributeStep.class, path.path().steps().getLast()).target();
            assertEquals(schema.queries().findQualifiedName(QualifiedName.of("F", "T", "A", "mark")).getFirst().symbol(), target);
            assertInstanceOf(BooleanType.class, graph.type(path.typeId()).orElseThrow());
        }
        var role = assertInstanceOf(RoleSymbol.class, graph.symbol(last.roles().getFirst()).orElseThrow());
        var path = assertInstanceOf(PathExpression.class, graph.expression(role.derivation().orElseThrow()).orElseThrow());
        assertEquals(specialBasis, assertInstanceOf(PathStep.ViewBaseStep.class, path.path().steps().getFirst()).base());

        rejected(compile(version, declarations.replace("childActive: BOOLEAN := Pair->A->mark", "childActive: BOOLEAN")),
                "ASSOCIATION_DERIVED_PATH");
        rejected(compile(version, declarations.replace("lastActive: BOOLEAN := SubView", "lastActive: BOOLEAN := Pair")),
                "ASSOCIATION_DERIVED_PATH");
    }

    @Test void aViewAndItsDerivedAssociationCannotDependOnEachOther() {
        String view = "VIEW Pair PROJECTION OF Link; = END Pair;";
        String link = """
                ASSOCIATION Link DERIVED FROM Pair =
                  a -- A := Pair->Link->a;
                  b -- B := Pair->Link->b;
                END Link;
                """;
        for (String version : List.of("2.3", "2.4")) {
            rejected(compile(version, view + link), "VIEW_CYCLE");
            rejected(compile(version, link + view), "VIEW_CYCLE");
            rejected(compile(version, VIEWS + LINK.replace("Pair->A->mark", "Pair->A->b->mark")),
                    "ILI-SEM-0001");
        }
    }

    @Test void implicitAssociationNamesResolveInRoleOrderWithoutASourceName() {
        for (String version : List.of("2.3", "2.4")) {
            String unnamed = "ASSOCIATION = fromA -- {1} A; toB -- {0..1} B; END;";
            var schema = assertInstanceOf(CompilationOutcome.Succeeded.class, compile(version, unnamed + """
                    ASSOCIATION = second -- {1} B; first -- {0..1} A; END;
                    ASSOCIATION Child EXTENDS fromAtoB = END Child;
                    """)).schema();
            var implicit = association(schema, "fromAtoB");
            assertTrue(implicit.nameRange().isEmpty());
            assertNotEquals(implicit.id(), association(schema, "secondfirst").id());
            assertEquals(Optional.of(implicit.id()), association(schema, "Child").baseAssociation());
            assertTrue(schema.semanticGraph().references().stream().anyMatch(reference ->
                    reference.usage() == ReferenceUsage.BASE_TYPE
                            && reference.segments().getLast().target().equals(Optional.of(implicit.id()))));
            rejected(compile(version, unnamed + "ASSOCIATION fromAtoB = c -- A; d -- B; END fromAtoB;"),
                    "SCOPE_TYPE_NAME_UNIQUE");
        }
    }

    private static AssociationSymbol association(CompiledSchema schema, String name) {
        var ref = schema.queries().findQualifiedName(QualifiedName.of("F", "T", name)).getFirst();
        return assertInstanceOf(AssociationSymbol.class, schema.queries().symbol(ref).known().orElseThrow());
    }

    private static CompilationOutcome compile(String version, String declarations) {
        var source = CompilerTestSupport.source("memory:/derived-association.ili", model(version, declarations));
        return CompilerEngines.create().compile(request(source), CancellationToken.none());
    }

    private static CompilationRequest request(SourceText source) {
        return CompilerTestSupport.request(List.of("F"), Map.of(source.id(), source), List.of(), CompilerOptions.defaults());
    }

    private static String model(String version, String declarations) {
        return "INTERLIS " + version + "; MODEL F AT \"https://example.org\" VERSION \"1\" = TOPIC T = "
                + CLASSES + declarations + "END T; END F.";
    }

    private static CompilationOutcome.Rejected rejected(CompilationOutcome result, String reason) {
        var rejected = assertInstanceOf(CompilationOutcome.Rejected.class, result);
        assertEquals(Set.of(RejectionReason.SOURCE_ERRORS), rejected.rejection().reasons());
        assertTrue(rejected.analysis().requestDiagnostics().stream().anyMatch(diagnostic ->
                diagnostic.code().value().equals(reason) || diagnostic.arguments().toString().contains(reason)),
                () -> rejected.analysis().requestDiagnostics().toString());
        return rejected;
    }
}
