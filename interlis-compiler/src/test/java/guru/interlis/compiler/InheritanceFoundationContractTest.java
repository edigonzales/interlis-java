package guru.interlis.compiler;

import guru.interlis.execution.CancellationToken;
import guru.interlis.compiler.query.LanguageQueries;
import guru.interlis.model.*;
import guru.interlis.source.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static guru.interlis.compiler.CompilerTestSupport.*;

/** AC1-05/07: actual inheritance paths, effective positions and source-order-independent rules. */
class InheritanceFoundationContractTest {
    private static final CancellationToken TOKEN=CancellationToken.none();
    private static final List<String> VERSIONS=List.of("2.3","2.4");
    private static String model(String v,String name,String body) {
        return "INTERLIS "+v+";CONTRACTED MODEL "+name+" AT \"https://example.org\" VERSION \"1\"="+body+"END "+name+".";
    }
    private static CompilationRequest input(String v,String body) {
        var s=source("memory:/inheritance.ili",model(v,"F",body));
        return request(List.of("F"),Map.of(s.id(),s),List.of(),CompilerOptions.defaults());
    }
    private static CompilationOutcome.Succeeded ok(CompilationRequest in) {
        var out=CompilerEngines.create().compile(in,TOKEN);
        return assertInstanceOf(CompilationOutcome.Succeeded.class,out,()->out instanceof CompilationOutcome.Rejected r?r.analysis().diagnostics().toString():out.toString());
    }
    private static CompilationOutcome.Rejected bad(CompilationRequest in,String reason) {
        var out=assertInstanceOf(CompilationOutcome.Rejected.class,CompilerEngines.create().compile(in,TOKEN));
        assertEquals(Set.of(RejectionReason.SOURCE_ERRORS),out.rejection().reasons());
        assertTrue(out.analysis().diagnostics().stream().anyMatch(d->d.arguments().toString().contains(reason)),()->out.analysis().diagnostics().toString());
        assertTrue(out.analysis().diagnostics().stream().allMatch(d->d.failureId().isEmpty()));
        for(var d:out.analysis().diagnostics().stream().filter(d->d.arguments().toString().contains(reason)).toList()) {
            assertEquals("ILI-SEM-0010",d.code().value());assertEquals(guru.interlis.diagnostics.Severity.ERROR,d.severity());
            assertEquals(guru.interlis.diagnostics.Phase.SEMANTIC_CHECKING,d.phase());
            var range=d.primaryRange().orElseThrow();var source=in.sources().sources().get(range.source());
            assertNotNull(source);assertEquals(source.revision(),range.revision());assertFalse(source.slice(range).isEmpty());
        }
        return out;
    }
    private static Symbol named(SemanticGraph g,String name) {
        return g.symbols().stream().filter(s->s.name().value().equals(name)).findFirst().orElseThrow();
    }
    private static AttributeSymbol attribute(SemanticGraph g,String owner,String name) {
        return g.symbols().stream().filter(AttributeSymbol.class::isInstance).map(AttributeSymbol.class::cast)
                .filter(a->a.name().value().equals(name)&&a.owner().filter(named(g,owner).id()::equals).isPresent()).findFirst().orElseThrow();
    }
    private static String family(String kind) {
        return "TOPIC T="+kind+" Root=alpha:TEXT*10;beta:0..10;END Root;"
                +kind+" Middle EXTENDS Root=alpha(EXTENDED):TEXT*5;middle:BOOLEAN;END Middle;"
                +kind+" Leaf EXTENDS Middle=beta(EXTENDED):0..5;leaf:TEXT*3;END Leaf;END T;";
    }
    @Test void effectivePathsRunFromTheActualDeclaringOwnerThroughEveryIntermediateOwner() {
        for(String v:VERSIONS)for(String kind:List.of("CLASS","STRUCTURE")) {
            var g=ok(input(v,family(kind))).schema().semanticGraph();
            var root=named(g,"Root");var middle=named(g,"Middle");var leaf=named(g,"Leaf");
            var members=g.effectiveMembers(leaf.id());
            assertEquals(List.of(attribute(g,"Middle","alpha").id(),attribute(g,"Leaf","beta").id(),
                    attribute(g,"Middle","middle").id(),attribute(g,"Leaf","leaf").id()),members.stream().map(EffectiveMember::declaredSymbol).toList());
            assertEquals(List.of(List.of(middle.id(),leaf.id()),List.of(leaf.id()),List.of(middle.id(),leaf.id()),List.of(leaf.id())),
                    members.stream().map(EffectiveMember::inheritancePath).toList());
            assertEquals(List.of(EffectiveMemberOrigin.INHERITED,EffectiveMemberOrigin.OVERRIDDEN,EffectiveMemberOrigin.INHERITED,EffectiveMemberOrigin.LOCAL),
                    members.stream().map(EffectiveMember::origin).toList());
            assertEquals(List.of(true,true,false,false),members.stream().map(EffectiveMember::overridden).toList());
            assertEquals(List.of(0,1,2,3),members.stream().map(EffectiveMember::position).toList());
            assertTrue(members.stream().allMatch(m->m.effectiveOwner().equals(leaf.id())));
            assertEquals(List.of(root.id(),middle.id()),g.effectiveMembers(middle.id()).get(1).inheritancePath());
            assertEquals(List.of(root.id()),g.effectiveMembers(root.id()).getFirst().inheritancePath());
            assertEquals(attribute(g,"Root","alpha").id(),attribute(g,"Middle","alpha").overrides().orElseThrow());
            assertEquals(attribute(g,"Root","beta").id(),attribute(g,"Leaf","beta").overrides().orElseThrow());
            assertThrows(UnsupportedOperationException.class,()->members.add(members.getFirst()));
            assertThrows(UnsupportedOperationException.class,()->members.getFirst().inheritancePath().add(root.id()));
        }
    }
    private static CompilationRequest imported(String v,String base,String child,boolean baseFirst,long revision) {
        var b=new SourceText(new SourceId("memory:/"+(baseFirst?"a":"z")+"-base.ili"),new SourceRevision(revision),model(v,"F",base));
        var use=source("memory:/"+(baseFirst?"z":"a")+"-use.ili",model(v,"M","IMPORTS F;"+child));
        var sources=new LinkedHashMap<SourceId,SourceText>();sources.put(use.id(),use);sources.put(b.id(),b);
        return request(List.of("M"),sources,List.of(binding(parse(use),"F",b,parse(b))),CompilerOptions.defaults());
    }
    @Test void finalImportedClassesAndStructuresAreRejectedInBothCanonicalSourceOrders() {
        for(String v:VERSIONS)for(boolean order:List.of(true,false))for(String kind:List.of("CLASS","STRUCTURE")) {
            String base="TOPIC T="+kind+" Parent(FINAL)=value:TEXT*10;END Parent;END T;";
            String use="TOPIC T=DEPENDS ON F.T;"+kind+" Child EXTENDS F.T.Parent=END Child;END T;";
            bad(imported(v,base,use,order,7),"OBJECT_FINAL");
            ok(imported(v,base.replace("(FINAL)",""),use,order,8));
        }
    }
    @Test void constantOverridesAreFinalInThePublishedAndInheritedAttribute() {
        for (String version : VERSIONS) for (String kind : List.of("CLASS", "STRUCTURE")) {
            String base = "TOPIC T = " + kind + " Parent = n : 0..10; other : 0..10; END Parent; "
                    + kind + " Fixed EXTENDS Parent = n (EXTENDED) : 0..10 := 1; END Fixed; ";
            String child = kind + " Child EXTENDS Fixed = ";
            for (String body : List.of("n (EXTENDED) : 0..10 := 1;", "n (EXTENDED) : 0..10 := 2;",
                    "n (EXTENDED) : 0..5;")) {
                bad(input(version, base + child + body + " END Child; END T;"), "ATTRIBUTE_FINAL");
            }
            bad(input(version, base.replace("(EXTENDED)", "(EXTENDED, FINAL)") + child
                    + "n (EXTENDED) : 0..5; END Child; END T;"), "ATTRIBUTE_FINAL");
            var success = ok(input(version, base + child + "END Child; END T;"));
            var graph = success.schema().semanticGraph();
            var fixed = attribute(graph, "Fixed", "n");
            assertTrue(fixed.header().has(Modifier.FINAL));
            assertEquals(attribute(graph, "Parent", "n").id(), fixed.overrides().orElseThrow());
            assertEquals(fixed.id(), graph.effectiveMembers(named(graph, "Child").id()).getFirst().declaredSymbol());
            var syntax = success.analysis().syntaxSnapshots().values().iterator().next();
            var topic = (guru.interlis.syntax.TopicSyntax) syntax.root().models().getFirst().members().getFirst();
            var declaration = topic.members().get(1);
            assertFalse(syntax.source().slice(declaration.range()).contains("FINAL"));
            var nonconstant = ok(input(version, base.replace(":= 1", ":= other") + child
                    + "n (EXTENDED) : 0..5; END Child; END T;"));
            assertFalse(attribute(nonconstant.schema().semanticGraph(), "Fixed", "n").header().has(Modifier.FINAL));
        }
    }

    @Test void importedConstantOverridesKeepFinalityAcrossOrdersAndRevisions() {
        for (String version : VERSIONS) for (boolean baseFirst : List.of(true, false)) {
            String base = "TOPIC T = CLASS Parent = n : 0..10; other : 0..10; END Parent; "
                    + "CLASS Fixed EXTENDS Parent = n (EXTENDED) : 0..10 := %s; END Fixed; END T;";
            String use = "TOPIC T = DEPENDS ON F.T; CLASS Child EXTENDS F.T.Fixed = "
                    + "n (EXTENDED) : 0..5; END Child; END T;";
            var engine = CompilerEngines.create();
            AnalysisSnapshot previous = null;
            AttributeSymbol original = null;
            for (int revision = 1; revision <= 3; revision++) {
                boolean constant = revision != 2;
                var request = imported(version, base.formatted(constant ? "1" : "other"), use, baseFirst, revision);
                var fresh = engine.analyze(request, TOKEN);
                var reused = engine.analyze(request, previous == null ? AnalysisReuse.none()
                        : new AnalysisReuse(Optional.of(previous), previous.syntaxSnapshots()), TOKEN);
                assertEquals(fresh.diagnostics(), reused.diagnostics());
                assertEquals(constant, reused.diagnostics().stream().anyMatch(d -> d.arguments().toString().contains("ATTRIBUTE_FINAL")));
                var fixed = attribute(reused.semanticGraph(), "Fixed", "n");
                assertEquals(constant, fixed.header().has(Modifier.FINAL));
                if (revision == 1) original = fixed;
                previous = reused;
            }
            assertTrue(Objects.requireNonNull(original).header().has(Modifier.FINAL));
        }
    }

    @Test void constantAssociationAttributesAreFinal() {
        for (String version : VERSIONS) {
            String body = association("TEXT*10", "TEXT*5 := \"fixed\"");
            var graph = ok(input(version, body)).schema().semanticGraph();
            assertTrue(attribute(graph, "Middle", "value").header().has(Modifier.FINAL));
            bad(input(version, body.replace("tail:BOOLEAN", "value (EXTENDED):TEXT*5")), "ATTRIBUTE_FINAL");
        }
    }

    @Test void finalAttributesCannotBeOverriddenEvenByAnOtherwiseValidRestriction() {
        for(String v:VERSIONS)for(String kind:List.of("CLASS","STRUCTURE"))for(String type:List.of("TEXT*5","MANDATORY")) {
            String body="TOPIC T="+kind+" Parent=value(FINAL):TEXT*10;END Parent;"
                    +kind+" Child EXTENDS Parent=value(EXTENDED):"+type+";END Child;END T;";
            bad(input(v,body),"ATTRIBUTE_FINAL");
            ok(input(v,body.replace("value(FINAL)","value")));
        }
    }
    @Test void extendedAttributeRequiresAnActualInheritedAttribute() {
        for(String v:VERSIONS)for(String kind:List.of("CLASS","STRUCTURE")) {
            bad(input(v,"TOPIC T="+kind+" C=value(EXTENDED):TEXT*10;END C;END T;"),"EXTENDED_BASE");
            bad(input(v,"TOPIC T="+kind+" Parent=other:TEXT*10;END Parent;"
                    +kind+" Child EXTENDS Parent=value(EXTENDED):TEXT*10;END Child;END T;"),"EXTENDED_BASE");
        }
    }
    @Test void finalTopicsCannotBeExtended() {
        for(String v:VERSIONS) {
            var body="TOPIC Parent(FINAL)=CLASS C=END C;END Parent;TOPIC Child EXTENDS Parent=END Child;";
            bad(input(v,body),"TOPIC_FINAL");
            ok(input(v,body.replace("(FINAL)","")));
        }
    }

    @Test void topicContinuationsBindTheSameClassChainInEverySourceOrderAndRevision() {
        for (String version : VERSIONS) for (String order : List.of("012", "021", "102", "120", "201", "210")) {
            var first = source("memory:/" + order.charAt(0) + ".ili", model(version, "First",
                    "TOPIC T0 = CLASS Item = code:TEXT*10; count:0..12; END Item; END T0;"));
            var last = source("memory:/" + order.charAt(2) + ".ili", model(version, "Last",
                    "IMPORTS Middle; TOPIC T2 EXTENDS Middle.T1 = CLASS Item (EXTENDED) = "
                            + "code (EXTENDED):MANDATORY TEXT*6; flag:BOOLEAN; END Item; END T2;"));
            var engine = CompilerEngines.create();
            AnalysisSnapshot previous = null;
            SemanticGraph original = null;
            for (int revision = 1; revision <= 4; revision++) {
                boolean gap = revision == 2;
                boolean conflict = revision == 3;
                var middle = new SourceText(new SourceId("memory:/" + order.charAt(1) + ".ili"),
                        new SourceRevision(revision), model(version, "Middle", "IMPORTS First; "
                        + "TOPIC T1 EXTENDS First.T0 = "
                        + (conflict ? "CLASS Side EXTENDS First.T0.Item = END Side;"
                                : gap ? "" : "CLASS Item (EXTENDED) = label:TEXT*5; END Item;") + " END T1;"));
                var input = request(List.of("Last"), Map.of(first.id(), first, middle.id(), middle, last.id(), last),
                        List.of(binding(parse(last), "Middle", middle, parse(middle)),
                                binding(parse(middle), "First", first, parse(first))), CompilerOptions.defaults());
                var reuse = previous == null ? AnalysisReuse.none()
                        : new AnalysisReuse(Optional.of(previous), previous.syntaxSnapshots());
                if (conflict) {
                    var fresh = bad(input, "EXTENDED_CLASS_CONFLICT");
                    var reused = assertInstanceOf(CompilationOutcome.Rejected.class, engine.compile(input, reuse, TOKEN));
                    assertEquals(fresh.rejection().reasons(), reused.rejection().reasons());
                    assertEquals(fresh.analysis().diagnostics(), reused.analysis().diagnostics());
                    previous = reused.analysis();
                    continue;
                }
                var fresh = ok(input);
                var reused = assertInstanceOf(CompilationOutcome.Succeeded.class, engine.compile(input, reuse, TOKEN),
                        () -> version + " / " + order + " / " + middle.revision());
                assertEquals(fresh.analysis().diagnostics(), reused.analysis().diagnostics());
                assertContinuation(fresh.schema().semanticGraph(), gap, middle.revision());
                assertContinuation(reused.schema().semanticGraph(), gap, middle.revision());
                if (original == null) original = reused.schema().semanticGraph();
                previous = reused.analysis();
            }
            assertContinuation(Objects.requireNonNull(original), false, new SourceRevision(1));
        }
    }

    private static void assertContinuation(SemanticGraph graph, boolean gap, SourceRevision middleRevision) {
        var root = named(graph, "T0");
        var middle = assertInstanceOf(TopicSymbol.class, named(graph, "T1"));
        var last = assertInstanceOf(TopicSymbol.class, named(graph, "T2"));
        assertEquals(root.id(), middle.baseTopic().orElseThrow());
        assertEquals(middle.id(), last.baseTopic().orElseThrow());
        var base = topicClass(graph, (TopicSymbol) root);
        var leaf = topicClass(graph, last);
        var predecessor = gap ? base : topicClass(graph, middle);
        if (!gap) {
            assertEquals(base.id(), predecessor.baseType().orElseThrow());
            assertEquals(middleRevision, predecessor.header().nameRange().orElseThrow().revision());
        }
        assertEquals(predecessor.id(), leaf.baseType().orElseThrow());
        var members = graph.effectiveMembers(leaf.id());
        assertEquals(gap ? List.of("code", "count", "flag") : List.of("code", "count", "label", "flag"),
                members.stream().map(m -> graph.symbol(m.declaredSymbol()).orElseThrow().name().value()).toList());
        var code = assertInstanceOf(AttributeSymbol.class, graph.symbol(members.getFirst().declaredSymbol()).orElseThrow());
        assertEquals(base.members().getFirst(), code.overrides().orElseThrow());
        assertTrue(code.mandatory());
        assertEquals(6, assertInstanceOf(TextType.class,
                graph.type(code.declaredType()).orElseThrow()).maxLength().orElseThrow());
        assertEquals(List.of(leaf.id()), members.getFirst().inheritancePath());
        assertEquals(gap ? List.of(base.id(), leaf.id()) : List.of(base.id(), predecessor.id(), leaf.id()),
                members.get(1).inheritancePath());
        assertEquals(List.of(EffectiveMemberOrigin.OVERRIDDEN, EffectiveMemberOrigin.INHERITED),
                members.subList(0, 2).stream().map(EffectiveMember::origin).toList());
        for (int slot = 0; slot < members.size(); slot++) assertEquals(slot, members.get(slot).position());
    }

    private static ClassSymbol topicClass(SemanticGraph graph, TopicSymbol topic) {
        return topic.members().stream().map(graph::symbol).flatMap(Optional::stream)
                .filter(ClassSymbol.class::isInstance).map(ClassSymbol.class::cast).findFirst().orElseThrow();
    }

    @Test void topicClassContinuationRejectsCompetingExplicitSpecializations() {
        for (String version : VERSIONS) {
            String middle = "TOPIC Middle EXTENDS Base = %s END Middle;";
            String last = "TOPIC Last EXTENDS Middle = CLASS Item (EXTENDED) = END Item; %s END Last;";
            String base = "TOPIC Base = CLASS Item = END Item; %s END Base;";
            String side = "CLASS Side EXTENDS F.Base.Item = END Side;";
            bad(input(version, base.formatted(side) + middle.formatted("") + last.formatted("")),
                    "EXTENDED_CLASS_CONFLICT");
            bad(input(version, base.formatted("") + middle.formatted(side) + last.formatted("")),
                    "EXTENDED_CLASS_CONFLICT");
            bad(input(version, base.formatted("") + middle.formatted("") + last.formatted(side)),
                    "EXTENDED_CLASS_CONFLICT");
            var graph = ok(input(version, base.formatted("") + middle.formatted("") + last.formatted("")))
                    .schema().semanticGraph();
            assertEquals(topicClass(graph, (TopicSymbol) named(graph, "Base")).id(),
                    topicClass(graph, (TopicSymbol) named(graph, "Last")).baseType().orElseThrow());
            ok(input(version, base.formatted("") + middle.formatted(side)
                    + last.formatted("").replace("CLASS Item (EXTENDED) = END Item;", "")));
        }
    }

    @Test void associationOverridesPreserveMemberKindAndRejectLocalDuplicates() {
        for (String version : VERSIONS) {
            String body = association("TEXT*10", "TEXT*5");
            for (String declaration : List.of("right (EXTENDED):TEXT*5;", "right:TEXT*5;")) {
                var rejected = bad(input(version, body.replace("tail:BOOLEAN;", declaration)),
                        "ROLE_ATTRIBUTE_CONFLICT");
                var graph = rejected.analysis().semanticGraph();
                assertTrue(attribute(graph, "Leaf", "right").overrides().isEmpty());
                var role = named(graph, "right");
                assertEquals(role.id(),
                        graph.effectiveMembers(named(graph, "Leaf").id()).get(1).declaredSymbol());
                var collision = rejected.analysis().diagnostics().stream()
                        .filter(d -> d.arguments().toString().contains("ROLE_ATTRIBUTE_CONFLICT")).findFirst().orElseThrow();
                assertEquals(List.of(role.header().nameRange().orElseThrow()),
                        collision.relatedLocations().stream().map(guru.interlis.diagnostics.RelatedLocation::range).toList());
            }
            var rejected = bad(input(version, body.replace("tail:BOOLEAN;", "value (EXTENDED)--{1}B;")),
                    "ROLE_ATTRIBUTE_CONFLICT");
            var graph = rejected.analysis().semanticGraph();
            assertEquals(attribute(graph, "Middle", "value").id(),
                    graph.effectiveMembers(named(graph, "Leaf").id()).get(2).declaredSymbol());
            var duplicate = bad(input(version, body.replace("tail:BOOLEAN;",
                    "tail:TEXT*8; tail (EXTENDED):TEXT*5;")), "SCOPE_ATTRIBUTE_NAME_UNIQUE");
            assertTrue(duplicate.analysis().semanticGraph().symbols().stream()
                    .filter(AttributeSymbol.class::isInstance).map(AttributeSymbol.class::cast)
                    .filter(a -> a.name().value().equals("tail")).allMatch(a -> a.overrides().isEmpty()));
        }
    }

    @Test void associationAndViewChooseEitherExplicitBaseOrTopicContinuation() {
        for (String version : VERSIONS) {
            String roles = association("TEXT*10", "TEXT*5");
            bad(input(version, roles.replace("Leaf EXTENDS Middle", "Leaf (EXTENDED) EXTENDS Middle")),
                    "EXTENDED_EXPLICIT_BASE");
            var graph = ok(input(version, roles)).schema().semanticGraph();
            assertEquals(named(graph, "Middle").id(),
                    assertInstanceOf(AssociationSymbol.class, named(graph, "Leaf")).baseAssociation().orElseThrow());
            String view = "TOPIC T = CLASS Item=code:TEXT*10; END Item; "
                    + "VIEW Original PROJECTION OF Item; = ALL OF Item; END Original; "
                    + "VIEW Next %s = END Next; END T;";
            bad(input(version, view.formatted("(EXTENDED) EXTENDS Original")), "EXTENDED_EXPLICIT_BASE");
            graph = ok(input(version, view.formatted("EXTENDS Original"))).schema().semanticGraph();
            assertEquals(named(graph, "Original").id(),
                    assertInstanceOf(ViewSymbol.class, named(graph, "Next")).baseView().orElseThrow());
            String continuation = view.formatted("EXTENDS Original").replace(
                    "VIEW Next EXTENDS Original = END Next; END T;",
                    "END T; TOPIC T2 EXTENDS T = VIEW Original (EXTENDED) = END Original; END T2;");
            graph = ok(input(version, continuation)).schema().semanticGraph();
            var topic = (TopicSymbol) named(graph, "T2");
            var continued = assertInstanceOf(ViewSymbol.class, graph.symbol(topic.members().getFirst()).orElseThrow());
            assertEquals(named(graph, "Original").id(), continued.baseView().orElseThrow());
            String link = "TOPIC T = CLASS A=END A; CLASS B=END B; ASSOCIATION Link = "
                    + "left--{1}A; right--{1}B; END Link; END T; "
                    + "TOPIC T2 EXTENDS T = ASSOCIATION Link (EXTENDED) = END Link; END T2;";
            graph = ok(input(version, link)).schema().semanticGraph();
            topic = (TopicSymbol) named(graph, "T2");
            var association = assertInstanceOf(AssociationSymbol.class, graph.symbol(topic.members().getFirst()).orElseThrow());
            assertEquals(named(graph, "Link").id(), association.baseAssociation().orElseThrow());
        }
    }

    @Test void isolatedClassInheritanceRequiresAnUnrelatedBaseOrTheWholeTopic() {
        for (String version : VERSIONS) {
            String base = "TOPIC T = OID AS INTERLIS.UUIDOID; CLASS Item=END Item; CLASS Other=END Other; "
                    + "CLASS Free=END Free; ASSOCIATION Link = left--{1}Item; right--{1}Other; END Link; END T; ";
            String extension = "CLASS Special EXTENDS F.T.%s = END Special; END Child;";
            bad(input(version, base + "TOPIC Child = DEPENDS ON T; " + extension.formatted("Item")),
                    "CLASS_RELATION_TOPIC");
            var graph = ok(input(version, base + "TOPIC Child = DEPENDS ON T; " + extension.formatted("Free")))
                    .schema().semanticGraph();
            assertEquals(named(graph, "Free").id(), ((ClassSymbol) named(graph, "Special")).baseType().orElseThrow());
            graph = ok(input(version, base + "TOPIC Child EXTENDS T = " + extension.formatted("Item")))
                    .schema().semanticGraph();
            assertEquals(named(graph, "Item").id(), ((ClassSymbol) named(graph, "Special")).baseType().orElseThrow());
            assertEquals(List.of(named(graph, "Item").id()), ((RoleSymbol) named(graph, "left")).targetRoots());
        }
    }

    @Test void topicAbstractionFollowsDefinitionsAndTheirActualSpecializations() {
        for (String version : VERSIONS) {
            var graph = ok(input(version, "TOPIC Parent (ABSTRACT) = END Parent; "
                    + "TOPIC Child EXTENDS Parent = END Child;")).schema().semanticGraph();
            assertEquals(named(graph, "Parent").id(), ((TopicSymbol) named(graph, "Child")).baseTopic().orElseThrow());
        }
        String definition = "STRUCTURE Item (ABSTRACT) = value (ABSTRACT):TEXT*8; END Item;";
        String concrete = "STRUCTURE Complete EXTENDS F.Parent.Item = value (EXTENDED):TEXT*5; END Complete;";
        bad(input("2.4", "TOPIC T = " + definition + " END T;"), "ABSTRACT_TOPIC");
        ok(input("2.3", "TOPIC T = " + definition + " END T;"));
        String parent = "TOPIC Parent (ABSTRACT) = " + definition + " END Parent;";
        String middle = "TOPIC Middle (ABSTRACT) EXTENDS Parent = END Middle;";
        bad(input("2.4", parent + middle + "TOPIC Child EXTENDS Middle = CLASS Other=END Other; END Child;"),
                "ABSTRACT_TOPIC");
        ok(input("2.4", parent + middle + "TOPIC Child (ABSTRACT) EXTENDS Middle = END Child;"));
        var graph = ok(input("2.4", parent + middle + "TOPIC Child EXTENDS Middle = " + concrete + " END Child;"))
                .schema().semanticGraph();
        assertEquals(named(graph, "Item").id(), ((StructureSymbol) named(graph, "Complete")).baseType().orElseThrow());
        assertEquals(attribute(graph, "Item", "value").id(), attribute(graph, "Complete", "value").overrides().orElseThrow());
        ok(input("2.4", parent + middle.replace("END Middle;", concrete + " END Middle;")
                + "TOPIC Child EXTENDS Middle = END Child;"));
    }

    @Test void concreteUnitsResolveAbstractUnitsInTheTopicChain() {
        String parent = "TOPIC Parent (ABSTRACT) = UNIT Extent (ABSTRACT); END Parent;";
        String child = "TOPIC Child EXTENDS Parent = %s END Child;";
        var open = bad(input("2.4", parent + child.formatted("UNIT Other;")), "ABSTRACT_TOPIC");
        assertTrue(open.analysis().diagnostics().stream()
                .anyMatch(d -> d.arguments().toString().contains("F.Parent.Extent")));
        bad(input("2.4", parent + child.formatted("UNIT Intermediate (ABSTRACT) EXTENDS Extent;")),
                "ABSTRACT_TOPIC");

        String concrete = "UNIT Gauge EXTENDS Extent;";
        var graph = ok(input("2.4", parent + child.formatted(concrete))).schema().semanticGraph();
        var gauge = assertInstanceOf(UnitSymbol.class, named(graph, "Gauge"));
        assertEquals(named(graph, "Extent").id(), gauge.base().orElseThrow());
        assertFalse(gauge.abstractUnit());
        ok(input("2.4", "TOPIC T = UNIT Extent (ABSTRACT); " + concrete + " END T;"));

        String libraryUnit = "UNIT Standard EXTENDS F.Parent.Extent;";
        String converted = "UNIT SmallGauge = 0.1 [Standard];";
        graph = ok(input("2.4", libraryUnit + parent + child.formatted(converted))).schema().semanticGraph();
        var smallGauge = assertInstanceOf(UnitSymbol.class, named(graph, "SmallGauge"));
        var standard = assertInstanceOf(UnitSymbol.class, named(graph, "Standard"));
        assertEquals(standard.id(), smallGauge.derivedFrom().orElseThrow());
        assertEquals(named(graph, "Extent").id(), standard.base().orElseThrow());
    }

    @Test void completeAbstractDomainsStillRequireAbstractAttributes() {
        for (String version : VERSIONS) for (String type : List.of("TEXT*8", "0.0..100.0")) {
            String domain = "DOMAIN SourceDomain (ABSTRACT) = " + type + "; ";
            String topic = "TOPIC T = CLASS Item = value : %s; END Item; END T;";
            bad(input(version, domain + topic.formatted("SourceDomain")), "ATTRIBUTE_ABSTRACT_DOMAIN");
            if ("2.4".equals(version))
                bad(input(version, domain + topic.formatted("LIST OF SourceDomain")), "ATTRIBUTE_ABSTRACT_DOMAIN");
            var graph = ok(input(version, domain + "Concrete EXTENDS SourceDomain = " + type + "; "
                    + topic.formatted("Concrete")))
                    .schema().semanticGraph();
            var value = attribute(graph, "Item", "value");
            var ref = assertInstanceOf(DomainReferenceType.class, graph.type(value.declaredType()).orElseThrow());
            assertEquals(named(graph, "Concrete").id(), ref.targetDomain());
            assertFalse(value.header().has(Modifier.ABSTRACT));
            ok(input(version, domain + "TOPIC T (ABSTRACT) = CLASS Item (ABSTRACT) = "
                    + "value (ABSTRACT):SourceDomain; END Item; END T;"));
        }
    }
    private static String association(String value,String childValue) {
        return "TOPIC T=OID AS INTERLIS.UUIDOID;CLASS A=END A;CLASS A1 EXTENDS A=END A1;CLASS B=END B;"
                +"ASSOCIATION Root=left--{1}A;right--{1}B;value:"+value+";END Root;"
                +"ASSOCIATION Middle EXTENDS Root=left(EXTENDED)--{1}A1;value(EXTENDED):"+childValue+";END Middle;"
                +"ASSOCIATION Leaf EXTENDS Middle=tail:BOOLEAN;END Leaf;END T;";
    }
    @Test void associationsKeepActualRoleTargetsAttributePositionsAndEveryInheritanceStep() {
        for(String v:VERSIONS) {
            var out=ok(input(v,association("TEXT*10","TEXT*5")));var g=out.schema().semanticGraph();
            var root=named(g,"Root");var middle=named(g,"Middle");var leaf=named(g,"Leaf");
            var members=out.analysis().queries().effectiveMembers(new SymbolRef(g.snapshotId(),leaf.id())).known().orElseThrow();
            assertEquals(List.of("left","right","value","tail"),members.stream().map(m->g.symbol(m.declaredSymbol()).orElseThrow().name().value()).toList());
            assertEquals(List.of(List.of(middle.id(),leaf.id()),List.of(root.id(),middle.id(),leaf.id()),
                    List.of(middle.id(),leaf.id()),List.of(leaf.id())),members.stream().map(EffectiveMember::inheritancePath).toList());
            assertEquals(List.of(EffectiveMemberOrigin.INHERITED,EffectiveMemberOrigin.INHERITED,EffectiveMemberOrigin.INHERITED,EffectiveMemberOrigin.LOCAL),
                    members.stream().map(EffectiveMember::origin).toList());
            var role=assertInstanceOf(RoleSymbol.class,g.symbol(members.getFirst().declaredSymbol()).orElseThrow());
            assertEquals(List.of(named(g,"A1").id()),role.targetRoots());
            assertEquals(Cardinality.exactly(1),role.cardinality());
            assertEquals(attribute(g,"Middle","value").id(),members.get(2).declaredSymbol());
            assertEquals(attribute(g,"Root","value").id(),attribute(g,"Middle","value").overrides().orElseThrow());
        }
    }
    @Test void associationAttributesUseTheSameOverrideRulesAsClassAttributes() {
        for(String v:VERSIONS) {
            bad(input(v,association("TEXT*5","TEXT*10")),"ATTRIBUTE_OVERRIDE_TYPE");
            bad(input(v,association("MANDATORY TEXT*10","TEXT*5")),"ATTRIBUTE_OVERRIDE_MANDATORY");
            ok(input(v,association("TEXT*10","MANDATORY")));
        }
    }
    @Test void inheritedAbstractRoleDeclarationsKeepTheirIdentityAndEstablishedProfile() {
        for(String v:VERSIONS) {
            String roles="TOPIC T=OID AS INTERLIS.UUIDOID;CLASS A=END A;CLASS B=END B;ASSOCIATION Root(ABSTRACT)="
                    +"left(ABSTRACT)--{1}A;right--{1}B;END Root;ASSOCIATION Leaf EXTENDS Root=END Leaf;END T;";
            var g=ok(input(v,roles)).schema().semanticGraph();
            var member=g.effectiveMembers(named(g,"Leaf").id()).getFirst();
            var role=assertInstanceOf(RoleSymbol.class,g.symbol(member.declaredSymbol()).orElseThrow());
            assertTrue(role.header().has(Modifier.ABSTRACT));assertEquals(named(g,"Root").id(),role.owner().orElseThrow());
            assertEquals(List.of(named(g,"Root").id(),named(g,"Leaf").id()),member.inheritancePath());
            assertEquals(EffectiveMemberOrigin.INHERITED,member.origin());
            ok(input(v,roles.replace("EXTENDS Root=END Leaf","EXTENDS Root=left(EXTENDED)--{1}A;END Leaf")));
            bad(input(v,roles.replace("Root(ABSTRACT)","Root")),"ABSTRACT_ROLE");
        }
    }
    @Test void concreteAssociationsMustConcretizeInheritedAbstractAttributes() {
        for(String v:VERSIONS) {
            String roles="TOPIC T=OID AS INTERLIS.UUIDOID;CLASS A=END A;CLASS B=END B;ASSOCIATION Root(ABSTRACT)="
                    +"left--{1}A;right--{1}B;END Root;ASSOCIATION Leaf EXTENDS Root=END Leaf;END T;";
            String attrs=roles.replace("left(ABSTRACT)","left").replace("END Root;","value(ABSTRACT):TEXT*10;END Root;");
            bad(input(v,attrs),"ABSTRACT_MEMBER");
            ok(input(v,attrs.replace("EXTENDS Root=END Leaf","EXTENDS Root=value(EXTENDED):TEXT*5;END Leaf")));
        }
    }
    @Test void importedEditsKeepPublicOrderPathsAndQueriesEqualToFreshAnalysis() {
        for(String v:VERSIONS)for(boolean order:List.of(true,false)) {
            var engine=CompilerEngines.create();AnalysisSnapshot previous=null;List<EffectiveMember> published=null;SemanticGraph original=null;
            String use="TOPIC T=DEPENDS ON F.T;STRUCTURE Leaf EXTENDS F.T.Middle=alpha(EXTENDED):TEXT*5;END Leaf;END T;";
            for(int revision=1;revision<=4;revision++) {
                String base="TOPIC T=STRUCTURE Root="+(revision<3?"alpha"+(revision==2?"(FINAL)":"")+":TEXT*10;beta:0..10;":"beta:0..10;alpha:TEXT*10;")
                        +"END Root;STRUCTURE Middle EXTENDS Root="+(revision<4?"middle":"tail")+":BOOLEAN;END Middle;END T;";
                var in=imported(v,base,use,order,revision);
                var reused=engine.analyze(in,previous==null?AnalysisReuse.none():new AnalysisReuse(Optional.of(previous),previous.syntaxSnapshots()),TOKEN);
                var fresh=CompilerEngines.create().analyze(in,TOKEN);
                assertEquals(fresh.diagnostics(),reused.diagnostics());assertEquals(revision!=2,reused.diagnostics().isEmpty());
                var g=reused.semanticGraph();var leaf=named(g,"Leaf");
                var members=reused.queries().effectiveMembers(new SymbolRef(g.snapshotId(),leaf.id())).known().orElseThrow();
                // Reuse may retain stable declaration IDs that a fresh index
                // allocates differently after reordering. Compare bound meaning.
                assertEquals(memberShapes(fresh.semanticGraph(),fresh.semanticGraph().effectiveMembers(named(fresh.semanticGraph(),"Leaf").id())),memberShapes(g,members));
                assertEquals(revision<3?List.of("alpha","beta","middle"):revision==3?List.of("beta","alpha","middle"):List.of("beta","alpha","tail"),
                        members.stream().map(m->g.symbol(m.declaredSymbol()).orElseThrow().name().value()).toList());
                var baseSource=in.sources().sources().values().stream().filter(s->s.text().contains("MODEL F ")).findFirst().orElseThrow();
                var useSource=in.sources().sources().values().stream().filter(s->s.text().contains("MODEL M ")).findFirst().orElseThrow();
                int cursor=useSource.text().indexOf("F.T.Middle")+4;
                var definition=LanguageQueries.create().definition(reused,useSource.range(cursor,cursor),TOKEN).known().orElseThrow();
                assertEquals(named(g,"Middle").id(),definition.symbol().symbol());
                assertEquals(baseSource.id(),definition.nameRange().source());assertEquals(new SourceRevision(revision),definition.nameRange().revision());
                assertEquals("Middle",baseSource.slice(definition.nameRange()));
                if(revision==1){published=members;original=g;}
                previous=reused;
            }
            var frozen=original;
            assertEquals(List.of("alpha","beta","middle"),published.stream().map(m->originalName(m,frozen)).toList());
        }
    }
    private static String originalName(EffectiveMember member,SemanticGraph g) {return g.symbol(member.declaredSymbol()).orElseThrow().name().value();}
    private static List<List<Object>> memberShapes(SemanticGraph g,List<EffectiveMember> members) {
        return members.stream().map(m->{var declaration=g.symbol(m.declaredSymbol()).orElseThrow();
            return List.<Object>of(g.symbol(declaration.owner().orElseThrow()).orElseThrow().name().value(),declaration.name().value(),
                    g.symbol(m.effectiveOwner()).orElseThrow().name().value(),m.inheritancePath().stream().map(id->g.symbol(id).orElseThrow().name().value()).toList(),
                    m.position(),m.origin(),m.overridden());}).toList();
    }
    @Test void cyclicTopicClassAndStructureInheritanceCannotProduceACompiledSchema() {
        for(String v:VERSIONS)for(String body:List.of("TOPIC A EXTENDS B=END A;TOPIC B EXTENDS A=END B;",
                "TOPIC T=CLASS A EXTENDS B=END A;CLASS B EXTENDS A=END B;END T;",
                "STRUCTURE A EXTENDS B=END A;STRUCTURE B EXTENDS A=END B;")) {
            var out=assertInstanceOf(CompilationOutcome.Rejected.class,CompilerEngines.create().compile(input(v,body),TOKEN));
            assertEquals(Set.of(RejectionReason.SOURCE_ERRORS),out.rejection().reasons());
            assertTrue(out.analysis().diagnostics().stream().anyMatch(d->d.code().value().equals("ILI-SEM-0006")));
            assertTrue(out.analysis().diagnostics().stream().allMatch(d->d.failureId().isEmpty()));
        }
    }
    @Test void extendedTopicClassesKeepDistinctBindingsInheritedPropertiesAndOidProvenance() {
        for(String v:VERSIONS) {
            var out=ok(input(v,"TOPIC Base=OID AS INTERLIS.UUIDOID;CLASS A=inherited:MANDATORY TEXT*10;END A;END Base;"
                    +"TOPIC Child EXTENDS Base=CLASS A(EXTENDED)=local:BOOLEAN;END A;END Child;"));
            var g=out.schema().semanticGraph();var q=out.analysis().queries();
            var base=assertInstanceOf(TopicSymbol.class,named(g,"Base"));var child=assertInstanceOf(TopicSymbol.class,named(g,"Child"));
            var baseClass=assertInstanceOf(ClassSymbol.class,q.symbol(q.findQualifiedName(QualifiedName.of("F","Base","A")).getFirst()).known().orElseThrow());
            var childClass=assertInstanceOf(ClassSymbol.class,q.symbol(q.findQualifiedName(QualifiedName.of("F","Child","A")).getFirst()).known().orElseThrow());
            assertNotEquals(baseClass.id(),childClass.id());assertEquals(base.id(),child.baseTopic().orElseThrow());
            assertEquals(baseClass.id(),childClass.baseType().orElseThrow());assertTrue(childClass.header().has(Modifier.EXTENDED));
            assertEquals(base.header().oidRules(),child.header().oidRules());
            assertEquals(baseClass.header().oidRules(),childClass.header().oidRules());
            var members=q.effectiveMembers(new SymbolRef(g.snapshotId(),childClass.id())).known().orElseThrow();
            assertEquals(List.of("inherited","local"),members.stream().map(m->g.symbol(m.declaredSymbol()).orElseThrow().name().value()).toList());
            var inherited=assertInstanceOf(AttributeSymbol.class,g.symbol(members.getFirst().declaredSymbol()).orElseThrow());
            assertTrue(inherited.mandatory());assertEquals(baseClass.id(),inherited.owner().orElseThrow());
            assertEquals(List.of(baseClass.id(),childClass.id()),members.getFirst().inheritancePath());
            assertEquals(EffectiveMemberOrigin.INHERITED,members.getFirst().origin());
            assertInstanceOf(Origin.DeclaredOrigin.class,inherited.origin());
        }
    }

    @Test void classMayOnlyPromoteAReferenceBearingStructureIn24() {
        String body = """
                TOPIC T =
                    CLASS Target = END Target;
                    STRUCTURE Ref = target: REFERENCE TO Target; END Ref;
                    STRUCTURE Inherited EXTENDS Ref = END Inherited;
                    STRUCTURE Nested = entries: BAG OF Inherited; END Nested;
                    CLASS Promoted EXTENDS %s = END Promoted;
                END T;
                """;
        for (String base : List.of("Ref", "Inherited", "Nested")) {
            bad(input("2.3", body.formatted(base)), "CLASS_EXTENDS_REFERENCE_STRUCTURE");
            var graph = ok(input("2.4", body.formatted(base))).schema().semanticGraph();
            var promoted = assertInstanceOf(ClassSymbol.class, named(graph, "Promoted"));
            assertEquals(named(graph, base).id(), promoted.baseType().orElseThrow());
        }
        ok(input("2.3", body.formatted("Nested").replace("EXTENDS Nested = END", "= sub: Nested; END")));
        ok(input("2.3", body.formatted("Nested").replace("target: REFERENCE TO Target", "target: TEXT")));
    }
}
