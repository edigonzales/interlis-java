package guru.interlis.compiler;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.BinaryOperator;
import guru.interlis.model.ConstraintSymbol;
import guru.interlis.model.PathExpression;
import guru.interlis.model.PlausibilityConstraint;
import guru.interlis.source.SourceText;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static guru.interlis.compiler.CompilerTestSupport.request;
import static guru.interlis.compiler.CompilerTestSupport.source;
import static org.junit.jupiter.api.Assertions.*;

class PlausibilityPercentageContractTest {
    @Test
    void preservesBothInclusiveBoundariesAndTheBoundCondition() {
        for (String version : List.of("2.3", "2.4")) {
            for (String operator : List.of(">=", "<=")) {
                for (String threshold : List.of("0.000", "100.000")) {
                    var result = assertInstanceOf(CompilationOutcome.Succeeded.class,
                            compile(model(version, operator, threshold)));
                    var graph = result.schema().semanticGraph();
                    var constraint = graph.symbols().stream().filter(ConstraintSymbol.class::isInstance)
                            .map(ConstraintSymbol.class::cast).filter(c -> c.definition() instanceof PlausibilityConstraint)
                            .findFirst().orElseThrow();
                    var definition = assertInstanceOf(PlausibilityConstraint.class, constraint.definition());
                    assertEquals(new BigDecimal(threshold), definition.percentage());
                    assertEquals(operator.equals(">=") ? BinaryOperator.GTE : BinaryOperator.LTE, definition.direction());
                    var condition = assertInstanceOf(PathExpression.class,
                            graph.expression(definition.condition()).orElseThrow());
                    assertEquals("active", result.analysis().syntaxSnapshots().get(condition.range().source())
                            .source().slice(condition.range()));
                }
            }
        }
    }

    @Test
    void rejectsBothOutOfRangeValuesForEitherDirectionAtTheExactNumber() {
        for (String version : List.of("2.3", "2.4")) {
            for (String operator : List.of(">=", "<=")) {
                for (String threshold : List.of("-0.1", "100.0000001")) {
                    var source = model(version, operator, threshold);
                    var rejected = assertInstanceOf(CompilationOutcome.Rejected.class, compile(source), source.text());
                    assertEquals(Set.of(RejectionReason.SOURCE_ERRORS), rejected.rejection().reasons());
                    var diagnostics = rejected.analysis().requestDiagnostics();
                    assertEquals(1, diagnostics.size(), diagnostics.toString());
                    var diagnostic = diagnostics.getFirst();
                    assertEquals("ILI-SEM-0010", diagnostic.code().value());
                    assertTrue(diagnostic.arguments().toString().contains("PLAUSIBILITY_PERCENTAGE"));
                    var range = diagnostic.primaryRange().orElseThrow();
                    assertEquals(source.revision(), range.revision());
                    assertEquals(threshold, source.slice(range));
                }
            }
        }
    }

    private static SourceText model(String version, String operator, String threshold) {
        return source("memory:/plausibility.ili", """
                INTERLIS %s;
                MODEL M AT "https://example.org" VERSION "1" =
                  TOPIC T = CLASS C =
                    active: BOOLEAN;
                    CONSTRAINT %s %s%% active;
                  END C; END T;
                END M.
                """.formatted(version, operator, threshold));
    }

    private static CompilationOutcome compile(SourceText source) {
        return CompilerEngines.create().compile(request(List.of("M"),
                Map.of(source.id(), source), List.of(), CompilerOptions.defaults()), CancellationToken.none());
    }
}
