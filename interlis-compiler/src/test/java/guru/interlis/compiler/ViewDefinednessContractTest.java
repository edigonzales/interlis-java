package guru.interlis.compiler;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.AttributeSymbol;
import guru.interlis.model.QualifiedName;
import guru.interlis.model.SemanticGraph;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ViewDefinednessContractTest {
    @ParameterizedTest
    @ValueSource(strings = {"2.3", "2.4"})
    void aMandatoryJoinValueRequiresItsPartnerThroughLocalAttributes(String edition) {
        for (var attributes : List.of(
                "outval : MANDATORY TEXT := rhs->code;",
                "tmp := rhs->code; outval : MANDATORY TEXT := tmp;",
                "ALL OF rhs; outval : MANDATORY TEXT := code;")) {
            var body = """
                    CLASS A = END A;
                    CLASS B = code: MANDATORY TEXT; END B;
                    VIEW Joined JOIN OF lhs~A,rhs~B%s; = %s END Joined;
                    """;
            var inner = succeeds(edition, body.formatted("", attributes));
            assertTrue(attribute(inner, "Joined", "outval").mandatory());
            rejects(edition, body.formatted(" (OR NULL)", attributes), "VIEW_NULLABLE_ATTRIBUTE");
            var outer = succeeds(edition, body.formatted(" (OR NULL)", attributes.replace("MANDATORY ", "")));
            assertFalse(attribute(outer, "Joined", "outval").mandatory());
            if (attributes.startsWith("ALL OF")) {
                assertTrue(attribute(inner, "Joined", "code").mandatory());
                assertFalse(attribute(outer, "Joined", "code").mandatory());
            }
        }
    }

    @Test
    void testingWhetherAnOptionalPartnerValueIsDefinedStillProducesABoolean() {
        var graph = succeeds("2.4", """
                CLASS A = END A;
                CLASS B = code: MANDATORY TEXT; END B;
                VIEW Joined JOIN OF lhs~A,rhs~B (OR NULL); =
                  tmp := rhs->code;
                  definedValue := DEFINED(tmp);
                  result : MANDATORY BOOLEAN := definedValue;
                END Joined;
                """);
        assertTrue(attribute(graph, "Joined", "result").mandatory());
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.3", "2.4"})
    void aSubtypeAliasCannotSupplyAMandatoryValueForEveryBaseRow(String edition) {
        var body = """
                CLASS A = END A;
                CLASS Child EXTENDS A = extra: MANDATORY TEXT; END Child;
                VIEW P PROJECTION OF src~A; = END P;
                VIEW Refined EXTENDS P BASE src EXTENDED BY ext~Child = %s END Refined;
                """;
        var copy = succeeds(edition, body.formatted("ALL OF ext;"));
        assertFalse(attribute(copy, "Refined", "extra").mandatory());
        rejects(edition, body.formatted("outval : MANDATORY TEXT := ext->extra;"), "VIEW_NULLABLE_ATTRIBUTE");
        var present = succeeds(edition, body.formatted("ALL OF ext;").replace("src~A", "src~Child"));
        assertTrue(attribute(present, "Refined", "extra").mandatory());
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.3", "2.4"})
    void aDefinedAlternativeCanSupplyAMandatoryValueWithoutAnOptionalBasis(String edition) {
        var body = """
                CLASS A = label: MANDATORY TEXT; END A;
                CLASS Child EXTENDS A = extra: MANDATORY TEXT; END Child;
                VIEW P (ABSTRACT) PROJECTION OF src~A; BASE src EXTENDED BY ext~Child =
                  w: TEXT := ext->extra;
                END P;
                """;
        var override = "VIEW Q EXTENDS P = w (EXTENDED): MANDATORY TEXT := %s; END Q;";
        for (var fallback : List.of("\"fallback\"", "src->label")) {
            var graph = succeeds(edition, body + override.formatted(fallback));
            var result = attribute(graph, "Q", "w");
            assertTrue(result.mandatory());
            assertEquals(attribute(graph, "P", "w").id(), result.overrides().orElseThrow());
        }
        for (var undefined : List.of("ext->extra", "UNDEFINED", "\"\"", "\"\u0301\"")) {
            rejects(edition, body + override.formatted(undefined), "VIEW_NULLABLE_ATTRIBUTE");
        }
        var local = succeeds(edition, body + """
                VIEW Q EXTENDS P =
                  localValue: TEXT := "fallback", w;
                  result: MANDATORY TEXT := localValue;
                END Q;
                """);
        assertTrue(attribute(local, "Q", "result").mandatory());
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.3", "2.4"})
    void aJoinCanUseADefinedLocalOrStructuredFallback(String edition) {
        var body = """
                STRUCTURE Detail = label: MANDATORY TEXT; END Detail;
                CLASS A = detail: MANDATORY Detail; END A;
                CLASS B = code: MANDATORY TEXT; END B;
                VIEW Joined JOIN OF lhs~A,rhs~B (OR NULL); =
                  safe: TEXT := "fallback";
                  copied := safe;
                  partner := rhs->code;
                  result: MANDATORY TEXT := %s, partner;
                END Joined;
                """;
        for (var fallback : List.of("copied", "lhs->detail->label", "THIS->lhs->detail->label")) {
            var graph = succeeds(edition, body.formatted(fallback));
            assertTrue(attribute(graph, "Joined", "result").mandatory());
        }
        rejects(edition, body.formatted("copied").replace("\"fallback\"", "UNDEFINED"), "VIEW_NULLABLE_ATTRIBUTE");
        rejects(edition, body.formatted("lhs->detail->label").replace("detail: MANDATORY", "detail:"),
                "VIEW_NULLABLE_ATTRIBUTE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.3", "2.4"})
    void thisPreservesDefinednessOfTheCurrentStructure(String edition) {
        var model = """
                STRUCTURE Detail = label: MANDATORY TEXT; END Detail;
                CLASS A = detail: %s Detail; END A;
                CLASS B = other: MANDATORY Detail; END B;
                VIEW Joined JOIN OF lhs~A,rhs~B (OR NULL); =
                  ALL OF lhs;
                  partner := rhs->other;
                  %s
                END Joined;
                """;
        for (var declaration : List.of(
                "result: MANDATORY TEXT := lhs->detail->THIS->label, partner->label;",
                "result: MANDATORY Detail := detail->THIS, partner;")) {
            var graph = succeeds(edition, model.formatted("MANDATORY", declaration));
            assertTrue(attribute(graph, "Joined", "result").mandatory());
            rejects(edition, model.formatted("", declaration), "VIEW_NULLABLE_ATTRIBUTE");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.3", "2.4"})
    void concreteViewsRequireConcreteFieldsInGroupingAndInheritedRules(String edition) {
        var fields = """
                CLASS Parent (ABSTRACT) = field (ABSTRACT): TEXT; END Parent;
                CLASS Child EXTENDS Parent = field (EXTENDED): TEXT*10; END Child;
                """;
        for (var view : List.of(
                "VIEW V AGGREGATION OF src~Parent EQUAL (src->field); = END V;",
                "VIEW V PROJECTION OF src~Parent; = MANDATORY CONSTRAINT DEFINED(src->field); END V;",
                "VIEW P (ABSTRACT) PROJECTION OF src~Parent; WHERE DEFINED(src->field); = END P; VIEW V EXTENDS P = END V;",
                "VIEW P (ABSTRACT) PROJECTION OF src~Parent; = MANDATORY CONSTRAINT DEFINED(src->field); END P; VIEW V EXTENDS P = END V;")) {
            rejects(edition, fields + view, "VIEW_ABSTRACT_ATTRIBUTE");
            succeeds(edition, fields + view.replace("VIEW V ", "VIEW V (ABSTRACT) "));
            succeeds(edition, fields + view.replace("src~Parent", "src~Child"));
        }
    }

    private static AttributeSymbol attribute(SemanticGraph graph, String view, String attribute) {
        var symbol = graph.qualifiedNames().get(QualifiedName.of("M", "T", view, attribute)).getFirst();
        return assertInstanceOf(AttributeSymbol.class, graph.symbol(symbol).orElseThrow());
    }

    private static SemanticGraph succeeds(String edition, String body) {
        var outcome = compile(edition, body);
        return assertInstanceOf(CompilationOutcome.Succeeded.class, outcome,
                () -> outcome instanceof CompilationOutcome.Rejected rejected
                        ? rejected.analysis().diagnostics().toString() : outcome.toString()).schema().semanticGraph();
    }

    private static void rejects(String edition, String body, String reason) {
        var result = assertInstanceOf(CompilationOutcome.Rejected.class, compile(edition, body), body);
        assertEquals(Set.of(RejectionReason.SOURCE_ERRORS), result.rejection().reasons());
        assertTrue(result.analysis().diagnostics().toString().contains(reason), result.analysis().diagnostics()::toString);
    }

    private static CompilationOutcome compile(String edition, String body) {
        var source = CompilerTestSupport.source("memory:/view.ili", """
                INTERLIS %s;
                MODEL M AT "https://example.org" VERSION "1" =
                  TOPIC T (ABSTRACT) =
                    %s
                  END T;
                END M.
                """.formatted(edition, body));
        return CompilerEngines.create().compile(
                CompilerTestSupport.request(List.of("M"), Map.of(source.id(), source), List.of(), CompilerOptions.defaults()),
                CancellationToken.none());
    }
}
