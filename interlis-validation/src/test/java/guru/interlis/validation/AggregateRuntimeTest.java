package guru.interlis.validation;

import org.junit.jupiter.api.Test;

import java.util.List;

import static guru.interlis.validation.DatasetRuleTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class AggregateRuntimeTest {
    @Test
    void resolvesReferenceFilterAndRetainsAnUnknownCandidate() {
        var plan = plan("""
                CLASS Target = active: BOOLEAN; END Target;
                CLASS Item =
                  peer: REFERENCE TO (EXTERNAL) Target;
                  SET CONSTRAINT WHERE peer->active:
                    INTERLIS.objectCount(ALL) == 1 AND INTERLIS.objectCount(ALL) == 1;
                END Item;
                """);
        var first = basket("first", "<Item i:tid='item'><peer i:ref='target'/></Item>");
        var witnesses = basket("second", "<Target i:tid='target'><active>true</active></Target>");
        var complete = validate(plan, DatasetScope.SUPPLIED_DATASET, primary("p", first + witnesses));
        assertEquals(DatasetRuleCoverage.Outcome.SATISFIED, complete.coverage().datasetRules().getFirst().outcome());

        var partial = validate(plan, DatasetScope.PARTIAL_DATASET, primary("p", first));
        assertEquals(0, partial.detectedViolations());
        var coverage = partial.coverage().datasetRules().getFirst();
        assertEquals(DatasetRuleCoverage.Outcome.UNDETERMINED, coverage.outcome());
        assertEquals(1, coverage.undecidedCandidates());
        assertEquals(0, coverage.evaluations());
    }

    @Test
    void evaluatesTheFilteredCountOfEachSelectedBasket() {
        var plan = plan("""
                CLASS Item =
                  active: BOOLEAN;
                  SET CONSTRAINT (BASKET) WHERE active: INTERLIS.objectCount(ALL) == 1;
                END Item;
                """);
        var report = validate(plan, DatasetScope.PARTIAL_DATASET,
                primary("first-file", basket("shared", """
                        <Item i:tid='first-active'><active>true</active></Item>
                        <Item i:tid='first-inactive'><active>false</active></Item>
                        """) + basket("empty", "")),
                primary("second-file", basket("shared", """
                        <Item i:tid='second-active'><active>true</active></Item>
                        <Item i:tid='third-active'><active>true</active></Item>
                        """)),
                reference("support", basket("shared", "<Item i:tid='reference'><active>true</active></Item>")));

        assertEquals(2, report.detectedViolations());
        assertTrue(report.examples().stream().allMatch(diagnostic -> diagnostic.code() == ValidationCode.SET_CONSTRAINT_FALSE));
        assertEquals(List.of("empty", "shared"), report.examples().stream()
                .map(diagnostic -> diagnostic.data().basket().orElseThrow().value()).toList());
        assertEquals(List.of(List.of("0"), List.of("2")),
                report.examples().stream().map(ValidationDiagnostic::arguments).toList());
        var rule = plan.datasetRules().getFirst().key();
        var kind = DatasetRuleCoverage.ScopeKind.BASKET;
        assertEquals(List.of(new DatasetRuleCoverage(rule, kind, DatasetRuleCoverage.Outcome.SATISFIED, 1, 1, 1, 0, 0),
                        new DatasetRuleCoverage(rule, kind, DatasetRuleCoverage.Outcome.VIOLATED, 2, 2, 2, 2, 0)),
                report.coverage().datasetRules());
    }
}
