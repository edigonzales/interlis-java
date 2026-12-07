package guru.interlis.validation;

import org.junit.jupiter.api.Test;

import java.util.List;

import static guru.interlis.validation.DatasetRuleTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class JoinViewTest {
    @Test
    void optionalJoinValuesReachTheValidatorWithAndWithoutAPartner() {
        for (var edition : List.of("2.3", "2.4")) {
            for (var value : List.of("outval := rhs->amount;", "tmp := rhs->amount; outval := tmp;",
                    "ALL OF rhs; outval := amount;")) {
                for (var outer : List.of(false, true)) {
                    var plan = plan(edition, """
                            CLASS LeftSide = wanted: MANDATORY 0..10; END LeftSide;
                            CLASS RightSide = number: MANDATORY 0..10; amount: MANDATORY 0..10; END RightSide;
                            VIEW Joined JOIN OF lhs~LeftSide,rhs~RightSide%s;
                              WHERE lhs->wanted == rhs->number;
                              =
                                %s
                                MANDATORY CONSTRAINT (lhs->wanted == 1 AND outval == UNDEFINED)
                                  OR (lhs->wanted == 2 AND outval == 5);
                            END Joined;
                            """.formatted(outer ? " (OR NULL)" : "", value));
                    var noPartner = validate(plan, DatasetScope.SUPPLIED_DATASET,
                            primary("p", joinBasket(edition, false, 5)));
                    assertEquals(0, noPartner.detectedViolations(), noPartner.examples()::toString);
                    if (outer) {
                        assertEquals(1, noPartner.coverage().constraints().getFirst().occurrences());
                    } else {
                        assertTrue(noPartner.coverage().constraints().isEmpty());
                    }
                    var matched = validate(plan, DatasetScope.SUPPLIED_DATASET,
                            primary("p", joinBasket(edition, true, 5)));
                    assertEquals(0, matched.detectedViolations(), matched.examples()::toString);
                    assertEquals(outer ? 2 : 1, matched.coverage().constraints().getFirst().occurrences());
                    assertEquals(ValidationCoverage.ConstraintStatus.CHECKED,
                            matched.coverage().constraints().getFirst().status());

                    var wrong = validate(plan, DatasetScope.SUPPLIED_DATASET,
                            primary("p", joinBasket(edition, true, 6)));
                    assertEquals(1, wrong.detectedViolations(), wrong.examples()::toString);
                    assertEquals(ValidationCode.MANDATORY_CONSTRAINT_FALSE, wrong.examples().getFirst().code());
                    assertEquals("matched", wrong.examples().getFirst().data().tid().orElseThrow().value());
                }
            }
        }
    }

    private static String joinBasket(String edition, boolean withPartner, int amount) {
        var prefix = edition.equals("2.3") ? "Checks.Data." : "";
        var basketAttribute = edition.equals("2.3") ? "BID" : "i:bid";
        var objectAttribute = edition.equals("2.3") ? "TID" : "i:tid";
        var basketName = edition.equals("2.3") ? "Checks.Data" : "Data";
        var items = "<%1$sLeftSide %2$s='unmatched'><wanted>1</wanted></%1$sLeftSide>".formatted(prefix, objectAttribute);
        if (withPartner) items += """
                <%1$sLeftSide %2$s='matched'><wanted>2</wanted></%1$sLeftSide>
                <%1$sRightSide %2$s='partner'><number>2</number><amount>%3$d</amount></%1$sRightSide>
                """.formatted(prefix, objectAttribute, amount);
        return "<%1$s %2$s='basket'>%3$s</%1$s>".formatted(basketName, basketAttribute, items);
    }

    @Test
    void usesTheLastDefinedAlternativeWithAndWithoutAJoinPartner() {
        for (var edition : List.of("2.3", "2.4")) for (var alternatives : List.of("0, rhs->amount", "fallback, partner")) {
            var plan = plan(edition, """
                    CLASS LeftSide = wanted: MANDATORY 0..10; END LeftSide;
                    CLASS RightSide = number: MANDATORY 0..10; amount: MANDATORY 0..10; END RightSide;
                    VIEW Joined JOIN OF lhs~LeftSide,rhs~RightSide (OR NULL);
                      WHERE lhs->wanted == rhs->number;
                      =
                        fallback: 0..10 := 0;
                        partner := rhs->amount;
                        outval: MANDATORY 0..10 := %s;
                        MANDATORY CONSTRAINT (lhs->wanted == 1 AND outval == 0)
                          OR (lhs->wanted == 2 AND outval == 5);
                    END Joined;
                    """.formatted(alternatives));
            var matched = validate(plan, DatasetScope.SUPPLIED_DATASET,
                    primary("p", joinBasket(edition, true, 5)));
            assertEquals(0, matched.detectedViolations(), matched.examples()::toString);
            assertEquals(2, matched.coverage().constraints().getFirst().occurrences());
            assertEquals(ValidationCoverage.ConstraintStatus.CHECKED,
                    matched.coverage().constraints().getFirst().status());

            var wrong = validate(plan, DatasetScope.SUPPLIED_DATASET,
                    primary("p", joinBasket(edition, true, 6)));
            assertEquals(1, wrong.detectedViolations(), wrong.examples()::toString);
            assertEquals(ValidationCode.MANDATORY_CONSTRAINT_FALSE, wrong.examples().getFirst().code());
            assertEquals("matched", wrong.examples().getFirst().data().tid().orElseThrow().value());
        }
    }

    @Test
    void navigatesSecondAliasAcrossBasketsWithDifferentGenericBindings() {
        var schema = ValidationPlannerTest.compile("""
                INTERLIS 2.4;
                MODEL Checks (en) AT "https://example.org/checks" VERSION "1" =
                  DOMAIN G (GENERIC) = COORD NUMERIC, NUMERIC;
                    A = COORD 0.0..100.0, 0.0..100.0;
                    B = COORD 200.00..300.00, 200.00..300.00;
                  CONTEXT Choice = G = A OR B;
                  TOPIC Data =
                    DEFERRED GENERICS G;
                    CLASS Group = number: 0..10; END Group;
                    STRUCTURE Link = group: REFERENCE TO (EXTERNAL) Group; END Link;
                    CLASS Item = number: 0..10; point: G; link: Link; END Item;
                    VIEW Pairs JOIN OF a~Item,b~Item;
                      WHERE a->number < b->number;
                      =
                        MANDATORY CONSTRAINT b->link->group->number == b->number;
                    END Pairs;
                  END Data;
                END Checks.
                """);
        var plan = assertInstanceOf(ValidationPlanningResult.Ready.class, ValidationPlanner.plan(
                ValidationPlannerTest.transfer(schema), ValidationProfile.DATASET)).plan();
        var first = """
                <Data i:bid="first" i:domains="Checks.G=Checks.A">
                  <Item i:tid="one"><number>1</number><point><g:coord><g:c1>5.0</g:c1><g:c2>5.0</g:c2></g:coord></point>
                    <link><Link><group i:ref="g1"/></Link></link></Item>
                  <Group i:tid="g1"><number>1</number></Group>
                </Data>
                """;
        var second = """
                <Data i:bid="second" i:domains="Checks.G=Checks.B">
                  <Item i:tid="two"><number>2</number><point><g:coord><g:c1>205.00</g:c1><g:c2>205.00</g:c2></g:coord></point>
                    <link><Link><group i:ref="g2"/></Link></link></Item>
                  <Group i:tid="g2"><number>%d</number></Group>
                </Data>
                """;
        for (int target : List.of(2, 3)) {
            var last = second.formatted(target);
            for (var baskets : List.of(first + last, last + first)) {
                var report = validate(plan, DatasetScope.SUPPLIED_DATASET, primary("p", baskets));
                assertEquals(target == 2 ? List.of() : List.of(ValidationCode.MANDATORY_CONSTRAINT_FALSE),
                        report.examples().stream().map(ValidationDiagnostic::code).toList());
                assertEquals(1, report.coverage().constraints().getFirst().occurrences());
                assertEquals(ValidationCoverage.ConstraintStatus.CHECKED,
                        report.coverage().constraints().getFirst().status());
            }
        }
    }

    @Test
    void navigatesRelationshipsFromTheSecondSelfJoinAlias() {
        var plan = plan("""
                CLASS Item = number: 0..10; END Item;
                CLASS Group = number: 0..10; END Group;
                ASSOCIATION Membership =
                  group -- {1} Group;
                  items -- {0..*} Item;
                END Membership;
                VIEW Pairs JOIN OF a~Item,b~Item;
                  WHERE a->number < b->number;
                  =
                    MANDATORY CONSTRAINT b->group->number == 1;
                END Pairs;
                """);
        var first = "<Item i:tid='one'><number>1</number><group i:ref='g1'/></Item>";
        var second = "<Item i:tid='two'><number>2</number><group i:ref='g2'/></Item>";
        var groups = """
                <Group i:tid='g1'><number>1</number></Group>
                <Group i:tid='g2'><number>2</number></Group>
                """;
        for (var items : List.of(first + second, second + first)) {
            var report = validate(plan, DatasetScope.SUPPLIED_DATASET,
                    primary("p", basket("basket", items + groups)));
            assertEquals(1, report.detectedViolations(), report.examples().toString());
            var diagnostic = report.examples().getFirst();
            assertEquals(ValidationCode.MANDATORY_CONSTRAINT_FALSE, diagnostic.code());
            assertEquals("one", diagnostic.data().tid().orElseThrow().value());
        }
    }

    @Test
    void selfJoinRetainsBothBoundRoles() {
        var plan = plan("""
                CLASS Item = number: 0..10; END Item;
                VIEW Pairs JOIN OF a~Item,b~Item;
                  WHERE a->number < b->number;
                  =
                    MANDATORY CONSTRAINT a->number == 1 AND b->number == 2;
                END Pairs;
                """);
        var report = validate(plan, DatasetScope.SUPPLIED_DATASET, primary("p", basket("basket", """
                <Item i:tid='one'><number>1</number></Item>
                <Item i:tid='two'><number>2</number></Item>
                """)));
        assertTrue(report.examples().isEmpty(), report.examples().toString());
        assertEquals(1, report.coverage().constraints().getFirst().occurrences());
        assertEquals(ValidationCoverage.ConstraintStatus.CHECKED, report.coverage().constraints().getFirst().status());
    }

    @Test
    void distinguishesClosedNullPartnerFromAnOpenExtent() {
        var plan = plan("""
                CLASS LeftSide = amount: 0..10; END LeftSide;
                CLASS RightSide = amount: 0..10; END RightSide;
                VIEW Joined JOIN OF l~LeftSide,r~RightSide (OR NULL); =
                  MANDATORY CONSTRAINT r->amount == UNDEFINED;
                END Joined;
                """);
        var input = primary("p", basket("basket", "<LeftSide i:tid='left'><amount>1</amount></LeftSide>"));
        var complete = validate(plan, DatasetScope.SUPPLIED_DATASET, input);
        assertTrue(complete.examples().isEmpty(), complete.examples().toString());
        assertEquals(ValidationCoverage.ConstraintStatus.CHECKED, complete.coverage().constraints().getFirst().status());
        var open = validate(plan, DatasetScope.PARTIAL_DATASET, input);
        assertEquals(ValidationCoverage.ConstraintStatus.MISSING_RUNTIME_CONTEXT, open.coverage().constraints().getFirst().status());
    }
    @Test
    void emitsANullPartnerForEachUnmatchedRowInANonemptyExtent() {
        var plan = plan("""
                CLASS Item = amount: 0..10; END Item;
                VIEW Pairs JOIN OF a~Item,b~Item (OR NULL);
                  WHERE a->amount < b->amount;
                  =
                    MANDATORY CONSTRAINT (a->amount == 3) => (b->amount == UNDEFINED);
                END Pairs;
                """);
        var report = validate(plan, DatasetScope.SUPPLIED_DATASET, primary("p", basket("basket", """
                <Item i:tid='one'><amount>1</amount></Item>
                <Item i:tid='two'><amount>2</amount></Item>
                <Item i:tid='three'><amount>3</amount></Item>
                """)));
        assertTrue(report.examples().isEmpty(), report.examples().toString());
        assertEquals(4, report.coverage().constraints().getFirst().occurrences());
    }

    @Test
    void aNullPartnerDoesNotOverrideADefinitivelyFalseSelection() {
        var plan = plan("""
                CLASS Item = amount: 0..10; END Item;
                VIEW Pairs JOIN OF a~Item,b~Item (OR NULL);
                  WHERE a->amount > 1;
                  =
                    MANDATORY CONSTRAINT a->amount > 1;
                END Pairs;
                """);
        var report = validate(plan, DatasetScope.SUPPLIED_DATASET, primary("p", basket("basket", """
                <Item i:tid='one'><amount>1</amount></Item>
                <Item i:tid='two'><amount>2</amount></Item>
                """)));
        assertTrue(report.examples().isEmpty(), report.examples().toString());
        assertEquals(2, report.coverage().constraints().getFirst().occurrences());
    }

    @Test
    void aNullPartnerDoesNotMaskAFalseConjunct() {
        for (var where : List.of("b->amount > 99 AND a->amount > 5", "a->amount > 5 AND b->amount > 99")) {
            var plan = plan("""
                    CLASS Item = amount: 0..10; END Item;
                    VIEW Pairs JOIN OF a~Item,b~Item (OR NULL);
                      WHERE %s;
                      =
                        MANDATORY CONSTRAINT #false;
                    END Pairs;
                    """.formatted(where));
            var report = validate(plan, DatasetScope.SUPPLIED_DATASET, primary("p", basket("basket", """
                    <Item i:tid='one'><amount>1</amount></Item>
                    <Item i:tid='two'><amount>2</amount></Item>
                    """)));
            assertTrue(report.examples().isEmpty(), report.examples().toString());
            assertTrue(report.coverage().constraints().isEmpty());
        }
    }

    @Test
    void checksEveryOrderedPairWithThreeJoinCandidates() {
        var plan = plan("""
                CLASS Item = amount: 0..10; END Item;
                VIEW Pairs JOIN OF a~Item,b~Item; =
                  MANDATORY CONSTRAINT a->amount == b->amount;
                END Pairs;
                """);
        var options = new DatasetOptions(ValidationOptions.defaults(), DatasetScope.PARTIAL_DATASET);
        var token = guru.interlis.execution.CancellationToken.none();
        try (var storage = new InMemoryValidationStorage();
             var run = DatasetValidator.session(plan, options, storage);
             var reader = reader(plan, basket("basket", """
                     <Item i:tid='one'><amount>1</amount></Item>
                     <Item i:tid='two'><amount>2</amount></Item>
                     <Item i:tid='three'><amount>3</amount></Item>
                     """))) {
            run.readInput(new InputDescriptor(new InputId("primary"), InputRole.PRIMARY), reader, token);
            var report = run.finish(token);
            assertEquals(6, report.detectedViolations());
            assertThrows(IllegalStateException.class, () -> run.finish(token));
        }
    }
}
