package guru.interlis.compiler;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.AssignmentContext;
import guru.interlis.model.AttributeSymbol;
import guru.interlis.model.CollectionType;
import guru.interlis.model.DomainSymbol;
import guru.interlis.model.EnumerationType;
import guru.interlis.model.EnumerationValue;
import guru.interlis.model.ExtensionContext;
import guru.interlis.model.LanguageVersion;
import guru.interlis.model.RelationDecision;
import guru.interlis.model.SemanticGraph;
import guru.interlis.model.StructureValueType;
import guru.interlis.model.TypeRef;
import guru.interlis.model.query.TypeRelations;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static guru.interlis.compiler.CompilerTestSupport.request;
import static guru.interlis.compiler.CompilerTestSupport.source;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TypeSpecializationContractTest {
    @ParameterizedTest
    @CsvSource({
            "2.3, HALIGNMENT, VALIGNMENT", "2.4, HALIGNMENT, VALIGNMENT",
            "2.3, VALIGNMENT, HALIGNMENT", "2.4, VALIGNMENT, HALIGNMENT",
            "2.3, BLACKBOX XML, BLACKBOX BINARY", "2.4, BLACKBOX XML, BLACKBOX BINARY",
            "2.3, BLACKBOX BINARY, BLACKBOX XML", "2.4, BLACKBOX BINARY, BLACKBOX XML"
    })
    void scalarVariantsUseTheSameRelationInExtensionsAndArguments(String version, String kind, String other) {
        String declarations = "DOMAIN Base = " + kind + "; Peer = " + kind + "; Other = " + other + "; ";
        var graph = compile(version, declarations);
        var relations = new TypeRelations(graph);
        var base = domain(graph, "Base");
        var peer = domain(graph, "Peer");
        var different = domain(graph, "Other");
        assertEquals(RelationDecision.ALLOWED, extend(relations, peer, base, version));
        assertEquals(RelationDecision.DISALLOWED, extend(relations, different, base, version));
        for (var context : AssignmentContext.values()) {
            assertEquals(RelationDecision.ALLOWED, assign(relations, peer, base, context));
            assertEquals(RelationDecision.DISALLOWED, assign(relations, different, base, context));
        }

        compile(version, declarations + "Derived EXTENDS Base = " + kind + ";");
        reject(version, declarations + "Derived EXTENDS Base = " + other + ";");
        String call = """
                FUNCTION accepts(v : Base): BOOLEAN;
                TOPIC T =
                  CLASS C =
                    candidate : %s;
                    copied : Base := candidate;
                    MANDATORY CONSTRAINT accepts(candidate);
                  END C;
                END T;
                """;
        compile(version, declarations + call.formatted("Peer"));
        reject(version, declarations + call.formatted("Other"));
        reject(version, declarations + call.formatted("Other").replace("copied : Base := candidate;", ""));
        reject(version, declarations + call.formatted("Other").replace("MANDATORY CONSTRAINT accepts(candidate);", ""));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.3", "2.4"})
    void onlyUnrestrictedStructureValueCanBeExtendedToClassValue(String version) {
        String declarations = """
                CLASS A = END A;
                CLASS B EXTENDS A = END B;
                CLASS C = END C;
                STRUCTURE S = END S;
                DOMAIN
                  Open = STRUCTURE;
                  Restricted = STRUCTURE RESTRICTION (A);
                  Narrow = STRUCTURE RESTRICTION (B);
                  ClassOnly = CLASS RESTRICTION (B);
                """;
        var graph = compile(version, declarations);
        var relations = new TypeRelations(graph);
        var restricted = domain(graph, "Restricted");
        var classOnly = domain(graph, "ClassOnly");
        assertEquals(RelationDecision.DISALLOWED, extend(relations, classOnly, restricted, version));
        assertEquals(RelationDecision.ALLOWED, extend(relations, classOnly, domain(graph, "Open"), version));
        assertEquals(RelationDecision.ALLOWED, extend(relations, domain(graph, "Narrow"), restricted, version));
        assertEquals(RelationDecision.ALLOWED, assign(relations, classOnly, restricted, AssignmentContext.NORMAL));
        assertEquals(RelationDecision.DISALLOWED, assign(relations, restricted, classOnly, AssignmentContext.NORMAL));

        compile(version, declarations + """
                Allowed EXTENDS Open = CLASS RESTRICTION (B);
                Contained EXTENDS Restricted = STRUCTURE RESTRICTION (B);
                """);
        reject(version, declarations + "Invalid EXTENDS Restricted = CLASS RESTRICTION (B);");
        reject(version, declarations + "Invalid EXTENDS Restricted = STRUCTURE RESTRICTION (C);");
        String call = """
                FUNCTION accepts(value : Restricted): BOOLEAN;
                CLASS Holder = MANDATORY CONSTRAINT accepts(>%s); END Holder;
                """;
        compile(version, declarations + call.formatted("B"));
        reject(version, declarations + call.formatted("C"));
        reject(version, declarations + call.formatted("S"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"LIST", "BAG"})
    void inlineEnumOverrideSpecializesTheInheritedElement(String kind) {
        String body = """
                TOPIC T =
                  CLASS Base =
                    values : %1$s {1..3} OF (sun, moon) ORDERED;
                  END Base;
                  CLASS Derived EXTENDS Base =
                    values (EXTENDED) : %1$s {1..3} OF (sun(pale, dark));
                  END Derived;
                  CLASS Independent =
                    values : %1$s {1..3} OF (sun, moon) ORDERED;
                  END Independent;
                END T;
                """.formatted(kind);
        var graph = compile("2.4", body);
        var base = attribute(graph, "Base");
        var derived = attribute(graph, "Derived");
        var independent = attribute(graph, "Independent");
        var inherited = assertInstanceOf(CollectionType.class, graph.type(base.type()).orElseThrow());
        var collection = assertInstanceOf(CollectionType.class, graph.type(derived.type()).orElseThrow());
        var element = assertInstanceOf(EnumerationType.class, graph.type(collection.elementType()).orElseThrow());
        assertEquals(inherited.elementType(), element.baseType().orElseThrow());
        assertEquals(List.of("sun", "sun.pale", "sun.dark", "moon"),
                element.values().stream().map(EnumerationValue::path).toList());
        assertTrue(element.ordered());
        var relations = new TypeRelations(graph);
        assertEquals(RelationDecision.ALLOWED, extend(relations, derived, base, "2.4"));
        assertEquals(RelationDecision.ALLOWED, assign(relations, derived, base, AssignmentContext.NORMAL));
        assertEquals(RelationDecision.DISALLOWED, assign(relations, independent, base, AssignmentContext.NORMAL));
        assertEquals(RelationDecision.DISALLOWED, assign(relations, base, derived, AssignmentContext.NORMAL));
        String functionArgument = """
                DOMAIN Palette = (sun, moon) ORDERED;
                FUNCTION accepts(value : %s {1..3} OF Palette): BOOLEAN;
                """.formatted(kind) + body.replace("OF (sun, moon) ORDERED;\n  END Base;", "OF Palette;\n  END Base;")
                .replace("END Derived;", "MANDATORY CONSTRAINT accepts(values);\n  END Derived;");
        compile("2.4", functionArgument);
        reject("2.4", functionArgument.replace("END Independent;",
                "MANDATORY CONSTRAINT accepts(values);\n  END Independent;"));
        var closed = reject("2.4", body.replace("(sun, moon) ORDERED", "(sun, moon : FINAL)")
                .replace("(sun(pale, dark))", "(star)"));
        assertTrue(closed.analysis().requestDiagnostics().toString().contains("ENUM_FINAL"));
        reject("2.4", body.replace("(sun, moon) ORDERED", "BOOLEAN"));
        reject("2.3", body);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.3", "2.4"})
    void collectionRestrictionCannotReplaceTheWrittenElement(String version) {
        String model = """
                TOPIC T =
                  STRUCTURE Part = END Part;
                  STRUCTURE Detail EXTENDS Part = END Detail;
                  STRUCTURE Foreign = END Foreign;
                  STRUCTURE Holder =
                    values : LIST {0..3} OF %s;
                  END Holder;
                END T;
                """;
        var graph = compile(version, model.formatted("Part RESTRICTION (Detail)"));
        var collection = assertInstanceOf(CollectionType.class, graph.type(attribute(graph, "Holder").type()).orElseThrow());
        var element = assertInstanceOf(StructureValueType.class, graph.type(collection.elementType()).orElseThrow());
        assertEquals("Part", graph.symbol(element.target().orElseThrow()).orElseThrow().name().value());
        assertEquals(List.of("Detail"), element.targetRoots().stream()
                .map(id -> graph.symbol(id).orElseThrow().name().value()).toList());
        for (var invalid : List.of("Part RESTRICTION (Foreign)", "0..9 RESTRICTION (Detail)",
                "BOOLEAN RESTRICTION (Detail)", "(amber, blue) RESTRICTION (Detail)")) {
            reject(version, model.formatted(invalid));
        }
    }

    private static CompilationOutcome outcome(String version, String body) {
        var input = source("memory:/specialization.ili", """
                INTERLIS %s;
                CONTRACTED MODEL M AT "https://example.org" VERSION "1" =
                %s
                END M.
                """.formatted(version, body));
        return CompilerEngines.create().compile(request(List.of("M"), Map.of(input.id(), input), List.of(),
                CompilerOptions.defaults()), CancellationToken.none());
    }

    private static SemanticGraph compile(String version, String body) {
        var result = outcome(version, body);
        return assertInstanceOf(CompilationOutcome.Succeeded.class, result,
                () -> result instanceof CompilationOutcome.Rejected rejected
                        ? rejected.analysis().requestDiagnostics().toString() : result.toString()).schema().semanticGraph();
    }

    private static CompilationOutcome.Rejected reject(String version, String body) {
        var rejected = assertInstanceOf(CompilationOutcome.Rejected.class, outcome(version, body), body);
        assertEquals(Set.of(RejectionReason.SOURCE_ERRORS), rejected.rejection().reasons());
        return rejected;
    }

    private static TypeRef domain(SemanticGraph graph, String name) {
        var domain = graph.symbols().stream().filter(DomainSymbol.class::isInstance).map(DomainSymbol.class::cast)
                .filter(symbol -> symbol.name().value().equals(name)).findFirst().orElseThrow();
        return new TypeRef(graph.snapshotId(), domain.typeId());
    }

    private static TypeRef attribute(SemanticGraph graph, String owner) {
        var attribute = graph.symbols().stream().filter(AttributeSymbol.class::isInstance)
                .map(AttributeSymbol.class::cast).filter(symbol -> symbol.name().value().equals("values"))
                .filter(symbol -> graph.symbol(symbol.owner().orElseThrow()).orElseThrow().name().value().equals(owner))
                .findFirst().orElseThrow();
        return new TypeRef(graph.snapshotId(), attribute.declaredType());
    }

    private static RelationDecision extend(TypeRelations relations, TypeRef derived, TypeRef base, String version) {
        return relations.canExtend(derived, base, ExtensionContext.DOMAIN_EXTENSION,
                version.equals("2.3") ? LanguageVersion.ILI23 : LanguageVersion.ILI24).known().orElseThrow().decision();
    }

    private static RelationDecision assign(TypeRelations relations, TypeRef source, TypeRef target,
                                           AssignmentContext context) {
        return relations.canAssign(source, target, context).known().orElseThrow().decision();
    }
}
