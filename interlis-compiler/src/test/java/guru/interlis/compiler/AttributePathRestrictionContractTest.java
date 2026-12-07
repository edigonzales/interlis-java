package guru.interlis.compiler;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.AssignmentContext;
import guru.interlis.model.AttributePathType;
import guru.interlis.model.FunctionSymbol;
import guru.interlis.model.RelationDecision;
import guru.interlis.model.TypeRef;
import guru.interlis.model.query.TypeRelations;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AttributePathRestrictionContractTest {
    @Test
    void mandatoryRestrictionAppliesToTheSelectedAttributeAndEachAlternative() {
        for (String version : List.of("2.3", "2.4")) {
            for (String declaration : List.of("MANDATORY TEXT*7", "Required", "BOOLEAN")) {
                assertInstanceOf(CompilationOutcome.Succeeded.class, compile(version, declaration));
            }
            for (String declaration : List.of("TEXT*7", "MANDATORY TEXT*8", "0..9")) {
                var rejected = assertInstanceOf(CompilationOutcome.Rejected.class, compile(version, declaration));
                assertEquals(Set.of(RejectionReason.SOURCE_ERRORS), rejected.rejection().reasons());
                assertTrue(rejected.analysis().requestDiagnostics().stream()
                        .anyMatch(d -> d.arguments().toString().contains("FUNCTION_ATTRIBUTE")));
            }
        }
    }

    @Test
    void publicAssignmentUsesTheSameRestrictionContainmentAsAFunctionCall() {
        for (String version : List.of("2.3", "2.4")) {
            var result = assertInstanceOf(CompilationOutcome.Succeeded.class, compile(version, "MANDATORY TEXT*7"));
            var graph = result.schema().semanticGraph();
            var functions = graph.symbols().stream().filter(FunctionSymbol.class::isInstance)
                    .map(FunctionSymbol.class::cast).filter(function -> Set.of("pick", "optional")
                            .contains(function.name().value())).toList();
            var pick = functions.stream().filter(f -> f.name().value().equals("pick")).findFirst().orElseThrow();
            var optional = functions.stream().filter(f -> f.name().value().equals("optional")).findFirst().orElseThrow();
            assertFalse(pick.parameters().getFirst().mandatory());
            var required = new TypeRef(graph.snapshotId(), pick.parameters().getFirst().typeId());
            var allowed = new TypeRef(graph.snapshotId(), optional.parameters().getFirst().typeId());
            var requiredPath = assertInstanceOf(AttributePathType.class, graph.type(required.type()).orElseThrow());
            assertEquals(2, requiredPath.restrictions().size());
            assertEquals(Set.of(0), requiredPath.mandatoryRestrictions());
            var syntax = result.analysis().syntaxSnapshots().values().iterator().next();
            var function = syntax.root().models().getFirst().children().stream()
                    .filter(guru.interlis.syntax.FunctionDeclarationSyntax.class::isInstance)
                    .map(guru.interlis.syntax.FunctionDeclarationSyntax.class::cast).findFirst().orElseThrow();
            var path = assertInstanceOf(guru.interlis.syntax.AttributePathTypeSyntax.class, function.parameters().getFirst().type());
            assertEquals(Set.of(0), path.mandatoryRestrictions());
            var relations = new TypeRelations(graph);
            assertEquals(RelationDecision.ALLOWED,
                    relations.canAssign(required, allowed, AssignmentContext.FUNCTION_ARGUMENT).known().orElseThrow().decision());
            assertEquals(RelationDecision.DISALLOWED,
                    relations.canAssign(allowed, required, AssignmentContext.FUNCTION_ARGUMENT).known().orElseThrow().decision());
        }
    }

    private static CompilationOutcome compile(String version, String declaration) {
        var source = CompilerTestSupport.source("memory:/attribute-restriction.ili", """
                INTERLIS %s;
                CONTRACTED MODEL M AT "https://example.org" VERSION "1" =
                  DOMAIN Required = MANDATORY TEXT*7;
                  FUNCTION pick(p: ATTRIBUTE RESTRICTION (MANDATORY TEXT*7; BOOLEAN)): BOOLEAN;
                  FUNCTION optional(p: ATTRIBUTE RESTRICTION (TEXT*7; BOOLEAN)): BOOLEAN;
                  TOPIC T = CLASS C =
                    label: %s;
                    MANDATORY CONSTRAINT pick(>>label);
                  END C; END T;
                END M.
                """.formatted(version, declaration));
        return CompilerEngines.create().compile(CompilerTestSupport.request(List.of("M"),
                Map.of(source.id(), source), List.of(), CompilerOptions.defaults()), CancellationToken.none());
    }
}
