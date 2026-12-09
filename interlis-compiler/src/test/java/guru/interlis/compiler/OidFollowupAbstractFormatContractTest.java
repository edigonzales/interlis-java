package guru.interlis.compiler;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.*;
import guru.interlis.source.SourceId;
import guru.interlis.source.SourceRevision;
import guru.interlis.source.SourceText;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OidFollowupAbstractFormatContractTest {
    private static CompilationOutcome compile(String version, String body) {
        var source = CompilerTestSupport.source("memory:/oid-followups.ili", "INTERLIS " + version
                + "; CONTRACTED MODEL F AT \"https://example.org\" VERSION \"1\" = " + body + " END F.");
        return CompilerEngines.create().compile(CompilerTestSupport.request(List.of("F"), Map.of(source.id(),source),
                List.of(), CompilerOptions.defaults()), CancellationToken.none());
    }
    private static SemanticGraph ok(String version, String body) {
        var result = compile(version,body);
        return assertInstanceOf(CompilationOutcome.Succeeded.class,result,
                () -> result instanceof CompilationOutcome.Rejected r ? r.analysis().diagnostics().toString() : result.toString())
                .schema().semanticGraph();
    }
    private static void bad(String version, String body, String code) {
        var result = assertInstanceOf(CompilationOutcome.Rejected.class,compile(version,body),body);
        assertTrue(result.analysis().diagnostics().toString().contains(code), () -> result.analysis().diagnostics().toString());
        assertFalse(result.analysis().diagnostics().toString().contains("FORMAT_NUMERIC_PRECISION"));
    }
    private static Symbol symbol(SemanticGraph graph, String name) {
        return graph.symbols().stream().filter(s -> s.name().value().equals(name)).findFirst().orElseThrow();
    }

    @Test void noOidAvailabilityAndConcretizationAreVersioned() {
        bad("2.3","STRUCTURE S = id: INTERLIS.NOOID; END S;", "unresolved");
        ok("2.4","STRUCTURE S = id: INTERLIS.NOOID; END S;");
        String explicit = "TOPIC T (ABSTRACT) = CLASS A = NO OID; END A; "
                + "CLASS B (ABSTRACT) EXTENDS A = OID AS INTERLIS.ANYOID; END B; END T;";
        bad("2.3",explicit,"OID_OVERRIDE"); ok("2.4",explicit);
        for (String version : List.of("2.3","2.4")) {
            bad(version,explicit.replace("CLASS B (ABSTRACT)","CLASS B").replace("INTERLIS.ANYOID","INTERLIS.UUIDOID"),"OID_OVERRIDE");
            ok(version,explicit.replace("OID AS INTERLIS.ANYOID","NO OID"));
        }
    }

    @Test void topicAssignmentsStayFixed() {
        for (String version : List.of("2.3","2.4")) {
            String topics = "TOPIC T (ABSTRACT) = OID AS INTERLIS.ANYOID; END T; "
                    + "TOPIC U (ABSTRACT) EXTENDS T = OID AS INTERLIS.UUIDOID; END U;";
            bad(version,topics,"OID_OVERRIDE");
            ok(version,topics.replace("INTERLIS.UUIDOID","INTERLIS.ANYOID"));
        }

    }

    @Test void inheritedConcreteClassesRequireTheSameOidAsLocalExtensions() {
        String topics = """
                TOPIC Base = CLASS A = END A; END Base;
                TOPIC Child (ABSTRACT) EXTENDS Base =
                  OID AS INTERLIS.ANYOID;
                  %s
                END Child;
                """;
        for (String version : List.of("2.3", "2.4")) {
            bad(version, topics.formatted(""), "OID_ABSTRACT");
            bad(version, topics.formatted("CLASS A (EXTENDED) = END A;"), "OID_ABSTRACT");
            ok(version, topics.formatted("CLASS A (EXTENDED) = OID AS INTERLIS.UUIDOID; END A;"));
            ok(version, topics.formatted("").replace("CLASS A =", "CLASS A = NO OID;"));
        }
    }

    @Test void addedTopicOidDefaultUsesTheCurrentRevisionAfterReuse() {
        for (String version : List.of("2.3", "2.4")) {
            String model = """
                    INTERLIS %s;
                    MODEL F AT "https://example.org" VERSION "1" =
                      TOPIC Base = CLASS A = END A; END Base;
                      TOPIC Child (ABSTRACT) EXTENDS Base = OID AS INTERLIS.UUIDOID; END Child;
                    END F.
                    """.formatted(version);
            var source = new SourceId("memory:/adopted-oid.ili");
            var first = new SourceText(source, new SourceRevision(1), model);
            var changed = new SourceText(source, new SourceRevision(2), model.replace("UUIDOID", "ANYOID"));
            var initial = CompilerTestSupport.request(List.of("F"), Map.of(source, first), List.of(), CompilerOptions.defaults());
            var update = CompilerTestSupport.request(List.of("F"), Map.of(source, changed), List.of(), CompilerOptions.defaults());
            var engine = CompilerEngines.create();
            var previous = assertInstanceOf(CompilationOutcome.Succeeded.class, engine.compile(initial, CancellationToken.none()));
            var reuse = new AnalysisReuse(Optional.of(previous.analysis()), previous.analysis().syntaxSnapshots());
            var fresh = assertInstanceOf(CompilationOutcome.Rejected.class, engine.compile(update, CancellationToken.none()));
            var reused = assertInstanceOf(CompilationOutcome.Rejected.class, engine.compile(update, reuse, CancellationToken.none()));
            assertEquals(Set.of(RejectionReason.SOURCE_ERRORS), fresh.rejection().reasons());
            assertEquals(fresh.rejection().reasons(), reused.rejection().reasons());
            var error = fresh.analysis().diagnostics().getFirst();
            assertEquals(List.of(error), fresh.analysis().diagnostics());
            assertTrue(error.arguments().toString().contains("OID_ABSTRACT"));
            var range = error.primaryRange().orElseThrow();
            assertEquals(changed.range(changed.text().indexOf("TOPIC Child"),
                    changed.text().indexOf("END Child;") + "END Child;".length()), range);
            assertEquals(List.of(error.code()), reused.analysis().diagnostics().stream().map(diagnostic -> diagnostic.code()).toList());
            assertEquals(error.arguments(), reused.analysis().diagnostics().getFirst().arguments());
            assertEquals(error.primaryRange(), reused.analysis().diagnostics().getFirst().primaryRange());
        }
    }

    @Test void oidAttributeOverrideUsesItsDeclaredDomainExtension() {
        String body = """
                DOMAIN Local EXTENDS INTERLIS.ANYOID = OID TEXT*11;
                       Other = OID TEXT*11;
                TOPIC T (ABSTRACT) =
                  CLASS A (ABSTRACT) = externalId (ABSTRACT): INTERLIS.ANYOID; END A;
                  CLASS B EXTENDS A = externalId (EXTENDED): %s; END B;
                END T;
                """;
        for (String version : List.of("2.3", "2.4")) {
            var outcome = assertInstanceOf(CompilationOutcome.Succeeded.class,
                    compile(version, body.formatted("Local")));
            var graph = outcome.schema().semanticGraph();
            var local = (DomainSymbol) symbol(graph, "Local");
            var any = (DomainSymbol) symbol(graph, "INTERLIS.ANYOID");
            assertEquals(Optional.of(any.id()), local.baseDomain());
            var override = graph.effectiveMembers(symbol(graph, "B").id()).getFirst();
            assertEquals(EffectiveMemberOrigin.OVERRIDDEN, override.origin());
            var attr = assertInstanceOf(AttributeSymbol.class, graph.symbol(override.declaredSymbol()).orElseThrow());
            var reference = assertInstanceOf(DomainReferenceType.class, graph.type(attr.declaredType()).orElseThrow());
            assertEquals(local.id(), reference.targetDomain());
            var relations = new guru.interlis.model.query.TypeRelations(graph);
            var language = version.equals("2.3") ? LanguageVersion.ILI23 : LanguageVersion.ILI24;
            var derived = new TypeRef(graph.snapshotId(), local.typeId());
            var base = new TypeRef(graph.snapshotId(), any.typeId());
            assertEquals(RelationDecision.ALLOWED, relations.canExtend(derived, base,
                    ExtensionContext.DOMAIN_EXTENSION, language).known().orElseThrow().decision());
            assertEquals(RelationDecision.DISALLOWED, relations.canAssign(derived, base,
                    AssignmentContext.NORMAL).known().orElseThrow().decision());
            bad(version, body.formatted("Other"), "ATTRIBUTE_OVERRIDE_TYPE");
            for (String builtin : List.of("INTERLIS.UUIDOID", "INTERLIS.STANDARDOID", "INTERLIS.I32OID")) {
                if (language == LanguageVersion.ILI23) bad(version, body.formatted(builtin), "ATTRIBUTE_OVERRIDE_TYPE");
                else {
                    var builtinGraph = ok(version, body.formatted(builtin));
                    var type = (DomainSymbol) symbol(builtinGraph, builtin);
                    var open = (DomainSymbol) symbol(builtinGraph, "INTERLIS.ANYOID");
                    var unstable = (DomainSymbol) symbol(builtinGraph, "INTERLIS.NOOID");
                    var builtinRelations = new guru.interlis.model.query.TypeRelations(builtinGraph);
                    for (var edge : List.of(List.of(type, open), List.of(open, unstable))) {
                        assertEquals(Optional.of(edge.getLast().id()), edge.getFirst().baseDomain());
                        assertEquals(RelationDecision.ALLOWED, builtinRelations.canExtend(
                                new TypeRef(builtinGraph.snapshotId(), edge.getFirst().typeId()),
                                new TypeRef(builtinGraph.snapshotId(), edge.getLast().typeId()),
                                ExtensionContext.DOMAIN_EXTENSION, language).known().orElseThrow().decision());
                    }
                }
            }
        }
    }

    @Test void concreteNumericOidDomainsMayNarrowOnlyInIli23() {
        String body = "DOMAIN Large = OID 1..99; Small EXTENDS Large = OID 2..8;";
        var graph = ok("2.3", body);
        var small = (DomainSymbol) symbol(graph, "Small");
        assertEquals(Optional.of(symbol(graph, "Large").id()), small.baseDomain());
        var oid = assertInstanceOf(OidType.class, graph.type(small.typeId()).orElseThrow());
        var carrier = assertInstanceOf(NumericType.class, graph.type(oid.valueType().orElseThrow()).orElseThrow());
        assertEquals(DecimalLiteral.parse("2"), carrier.range().minimum().orElseThrow());
        assertEquals(DecimalLiteral.parse("8"), carrier.range().maximum().orElseThrow());
        bad("2.3", body.replace("2..8", "0..100"), "OID_EXTENSION");
        bad("2.4", body, "OID_EXTENSION");
    }

    @Test void anyOidRequiresAnAbstractTopicAndAbstractInheritingClasses() {
        for (String version : List.of("2.3", "2.4")) {
            String abstractTopic = "TOPIC T (ABSTRACT) = OID AS INTERLIS.ANYOID; ";
            bad(version, abstractTopic.replace(" (ABSTRACT)", "") + "END T;", "OID_ABSTRACT");
            bad(version, abstractTopic + "CLASS Feature = END Feature; END T;", "OID_ABSTRACT");
            ok(version, abstractTopic + "CLASS Feature (ABSTRACT) = END Feature; END T;");
            ok(version, abstractTopic + "CLASS Feature = OID AS INTERLIS.UUIDOID; END Feature; END T;");
        }
    }

    @Test void concreteTopicsPropagateConcreteObjectOidRules() {
        String topics = """
                TOPIC Streets =
                  OID AS INTERLIS.ANYOID;
                  CLASS Street = END Street;
                  CLASS LocalStreet EXTENDS Street = END LocalStreet;
                END Streets;
                TOPIC ExtendedStreets EXTENDS Streets =
                  CLASS Crossing = END Crossing;
                END ExtendedStreets;
                """;
        for (String version : List.of("2.3", "2.4")) {
            bad(version, topics, "OID_ABSTRACT");
            bad(version, "TOPIC T = BASKET OID AS INTERLIS.ANYOID; END T;", "OID_ABSTRACT");
            bad(version, "TOPIC T = CLASS C = OID AS INTERLIS.ANYOID; END C; END T;", "OID_ABSTRACT");
            String concrete = topics.replace("INTERLIS.ANYOID", "INTERLIS.UUIDOID");
            bad(version, concrete.replace("CLASS Crossing", "OID AS INTERLIS.I32OID; CLASS Crossing"), "OID_OVERRIDE");
            var graph = ok(version, concrete);
            var rules = symbol(graph, "Streets").header().oidRules();
            assertEquals(1, rules.size());
            var rule = rules.getFirst();
            assertFalse(rule.basket());
            assertInstanceOf(Origin.DeclaredOrigin.class, rule.origin());
            assertEquals("INTERLIS.UUIDOID", graph.symbol(rule.domain().orElseThrow()).orElseThrow().name().value());
            for (var name : List.of("Street", "LocalStreet", "ExtendedStreets", "Crossing")) {
                assertEquals(rules, symbol(graph, name).header().oidRules(), name);
            }
        }
    }

    private static final String ABSTRACT = "STRUCTURE S (ABSTRACT) = n (ABSTRACT): NUMERIC; END S; "
            + "DOMAIN Code (ABSTRACT) = FORMAT BASED ON S (n/2); ";
    private static final String CONCRETE = ABSTRACT
            + "STRUCTURE Concrete EXTENDS S = n (EXTENDED): 0.00..99.99; tail: 0..9; END Concrete; "
            + "DOMAIN Value EXTENDS Code = FORMAT BASED ON Concrete (INHERITANCE \"-\" tail) \"01.20-0\" .. \"20.00-9\"; "
            + "TOPIC T = CLASS A = value: Value; MANDATORY CONSTRAINT value == \"12.34-5\"; END A; END T;";

    @Test void abstractFormatIsRepresentableWithoutAnImplementationGap() {
        for (String version : List.of("2.3","2.4")) {
            var graph = ok(version,ABSTRACT);
            var domain = (DomainSymbol)symbol(graph,"Code");
            var format = assertInstanceOf(FormattedType.class,graph.type(domain.typeId()).orElseThrow());
            assertEquals(symbol(graph,"n").id(),format.parts().getFirst().attribute().orElseThrow());
            assertTrue(domain.header().modifiers().contains(Modifier.ABSTRACT));
            bad(version,ABSTRACT.replace("Code (ABSTRACT)","Code"),"FORMAT_ABSTRACT");
            bad(version,ABSTRACT + "STRUCTURE Holder = value: Code; END Holder;","FORMAT_ABSTRACT");
            ok(version,ABSTRACT + "STRUCTURE Holder (ABSTRACT) = value (ABSTRACT): Code; END Holder;");
            ok(version,ABSTRACT.replace("(n/2);","(n/2) \"01\" .. \"20\";"));
        }
    }

    @Test void inheritedFormatPartsUseTheSpecializedAttributeAndPrecision() {
        for (String version : List.of("2.3","2.4")) {
            var graph = ok(version,CONCRETE);
            var value = (DomainSymbol)symbol(graph,"Value");
            var format = assertInstanceOf(FormattedType.class,graph.type(value.typeId()).orElseThrow());
            var attribute = graph.symbol(format.parts().getFirst().attribute().orElseThrow()).orElseThrow();
            assertEquals(symbol(graph,"Concrete").id(),attribute.header().owner().orElseThrow());
            var original = (FormattedType)graph.type(((DomainSymbol)symbol(graph,"Code")).typeId()).orElseThrow();
            assertEquals(original.parts().getFirst().origin(),format.parts().getFirst().origin());
            bad(version,CONCRETE.replace("01.20","01.2"),"FORMAT_BOUNDS");
            bad(version,CONCRETE.replace("12.34","12.3"),"FORMAT");
            bad(version,CONCRETE.replace("n (EXTENDED): 0.00..99.99;", ""),"FORMAT_ABSTRACT");
        }
    }

    @Test void nestedAbstractFormatPropagatesUntilExplicitlyConcretized() {
        for (String version : List.of("2.3","2.4")) {
            String nested = ABSTRACT + "STRUCTURE Box (ABSTRACT) = item (ABSTRACT): S; END Box; "
                    + "DOMAIN Wrapped (ABSTRACT) = FORMAT BASED ON Box (item/Code);";
            ok(version,nested);
            bad(version,nested.replace("Wrapped (ABSTRACT)","Wrapped"),"FORMAT_ABSTRACT");
            bad(version,nested + "STRUCTURE H = value: Wrapped; END H;","FORMAT_ABSTRACT");
        }
    }
    @Test void abstractBoundsRemainEffectiveAfterSpecialization() {
        for (String version : List.of("2.3","2.4")) {
            String bounded = CONCRETE.replace("(n/2);", "(n/2) \"01\" .. \"20\";");
            ok(version,bounded);
            bad(version,bounded.replace("20.00-9", "21.00-9"),"FORMAT_BOUNDS");
            bad(version,bounded.replace("01.20-0", "00.20-0"),"FORMAT_BOUNDS");
            bad(version,bounded.replace("\"01\" .. \"20\"", "\"20\" .. \"01\""),"FORMAT_BOUNDS");
            bad(version,bounded.replace("\"01\" .. \"20\"", "\"1\" .. \"20\""),"FORMAT_BOUNDS");
        }
    }

    @Test void noOidCannotBeExtendedIntoAnArbitraryOidDomain() {
        bad("2.4","DOMAIN D EXTENDS INTERLIS.NOOID = OID TEXT*36;", "OID_EXTENSION");
        bad("2.4","DOMAIN D (ABSTRACT) EXTENDS INTERLIS.NOOID = OID ANY;", "OID_EXTENSION");
        for (String version : List.of("2.3","2.4")) {
            ok(version,"DOMAIN D EXTENDS INTERLIS.ANYOID = OID TEXT*36;");
            bad(version,"DOMAIN D EXTENDS INTERLIS.UUIDOID = OID TEXT*36;", "OID_EXTENSION");
        }
    }

    @Test void cyclicOidDomainIsRejectedWithoutAnInternalFailure() {
        for (String version : List.of("2.3","2.4"))
            bad(version,"DOMAIN D (ABSTRACT) EXTENDS D = OID ANY;", "DOMAIN_TYPE_CYCLE");
    }

}
