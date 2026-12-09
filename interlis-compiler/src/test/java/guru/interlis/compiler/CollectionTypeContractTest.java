package guru.interlis.compiler;

import guru.interlis.execution.CancellationToken;
import guru.interlis.model.AttributeSymbol;
import guru.interlis.model.Cardinality;
import guru.interlis.model.CardinalityUpper;
import guru.interlis.model.ClassSymbol;
import guru.interlis.model.CollectionKind;
import guru.interlis.model.CollectionType;
import guru.interlis.model.Origin;
import guru.interlis.model.QualifiedName;
import guru.interlis.model.TextType;
import guru.interlis.source.SourceId;
import guru.interlis.source.SourceRevision;
import guru.interlis.source.SourceText;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** INTERLIS 2.4 LIST/BAG over scalar types must not crash the syntax lowering. */
class CollectionTypeContractTest {
    @Test
    void omittedBoundsFollowTheEffectiveBaseButExplicitBoundsAndTargetsMustRefineIt() {
        for (String version : List.of("2.3", "2.4")) {
            for (CollectionKind kind : CollectionKind.values()) {
                var result = assertInstanceOf(CompilationOutcome.Succeeded.class,
                        compileOverride(version, kind, "", ""));
                assertEquals(List.of(Cardinality.of(2, 4), Cardinality.of(2, 4),
                                Cardinality.of(2, 4), Cardinality.unboundedFrom(0)),
                        bounds(result));
                assertEquals(List.of(Cardinality.of(2, 4), Cardinality.of(2, 3),
                                Cardinality.of(2, 3), Cardinality.unboundedFrom(0)),
                        bounds(assertInstanceOf(CompilationOutcome.Succeeded.class,
                                compileOverride(version, kind, "{2..3}", ""))));
                for (var invalid : List.of(
                        compileOverride(version, kind, "{2..5}", ""),
                        compileOverride(version, kind, "{*}", ""),
                        compileOverride(version, kind, "", " RESTRICTION (Other)"))) {
                    assertEquals(Set.of(RejectionReason.SOURCE_ERRORS),
                            assertInstanceOf(CompilationOutcome.Rejected.class, invalid).rejection().reasons());
                }
            }
        }
    }

    private static List<Cardinality> bounds(CompilationOutcome.Succeeded result) {
        var graph = result.schema().semanticGraph();
        return graph.symbols().stream().filter(AttributeSymbol.class::isInstance).map(AttributeSymbol.class::cast)
                .map(attribute -> assertInstanceOf(CollectionType.class,
                        graph.type(attribute.declaredType()).orElseThrow()).cardinality()).toList();
    }

    @Test
    void editingTheBaseBoundsRebindsAnUnchangedChild() {
        var engine = CompilerEngines.create();
        AnalysisSnapshot previous = null;
        long revision = 0;
        for (int upper : List.of(4, 7)) {
            var request = overrideRequest("2.4", CollectionKind.BAG, "", "", upper, ++revision);
            var fresh = engine.analyze(request, CancellationToken.none());
            var analysis = previous == null ? fresh : engine.analyze(request,
                    new AnalysisReuse(Optional.of(previous), previous.syntaxSnapshots()), CancellationToken.none());
            assertTrue(analysis.requestDiagnostics().isEmpty());
            assertEquals(fresh.requestDiagnostics(), analysis.requestDiagnostics());
            var child = leafType(analysis);
            assertEquals(leafType(fresh), child);
            assertEquals(Cardinality.of(2, upper), child.cardinality());
            assertEquals(new SourceRevision(revision), ((Origin.DeclaredOrigin) child.origin()).range().revision());
            if (previous != null) assertEquals(Cardinality.of(2, 4), leafType(previous).cardinality());
            previous = analysis;
        }
    }

    private static CollectionType leafType(AnalysisSnapshot snapshot) {
        var graph = snapshot.semanticGraph();
        var id = graph.qualifiedNames().get(QualifiedName.of("Collections", "T", "Leaf", "items")).getFirst();
        return assertInstanceOf(CollectionType.class, graph.type(graph.declaredType(id).orElseThrow()).orElseThrow());
    }

    private static CompilationOutcome compileOverride(String version, CollectionKind kind, String bounds, String restriction) {
        return CompilerEngines.create().compile(overrideRequest(version, kind, bounds, restriction, 4, 1),
                CancellationToken.none());
    }

    private static CompilationRequest overrideRequest(String version, CollectionKind kind, String bounds,
                                                       String restriction, int upper, long revision) {
        var source = new SourceText(new SourceId("memory:/collection-override.ili"), new SourceRevision(revision), """
                INTERLIS %s;
                MODEL Collections AT "https://example.org" VERSION "1" =
                  TOPIC T =
                    STRUCTURE Part = END Part;
                    STRUCTURE Other = END Other;
                    CLASS Base = items: %s {2..%d} OF Part; END Base;
                    CLASS Mid EXTENDS Base = items (EXTENDED): %s %s OF Part%s; END Mid;
                    CLASS Leaf EXTENDS Mid = items (EXTENDED): %s OF Part; END Leaf;
                    CLASS Separate = items: %s OF Part; END Separate;
                  END T;
                END Collections.
                """.formatted(version, kind, upper, kind, bounds, restriction, kind, kind));
        return CompilerTestSupport.request(List.of("Collections"),
                Map.of(source.id(), source), List.of(), CompilerOptions.defaults());
    }

    @Test
    void listOfTextBuildsExactCollectionDescriptor() {
        SourceText source = new SourceText(new SourceId("memory:/collection.ili"),
                new SourceRevision(1), """
                INTERLIS 2.4;
                MODEL Collections AT "https://example.interlis.ch" VERSION "1.0" =
                  TOPIC Data =
                    CLASS Item =
                      values : LIST {0..*} OF TEXT*20;
                    END Item;
                  END Data;
                END Collections.
                """);
        CompilationRequest request = new CompilationRequest(
                List.of(new ModelSelector.ByName("Collections", Optional.empty(),
                        Optional.empty())),
                SourceSet.of(Map.of(source.id(), source)), CompilerOptions.defaults());
        CompilationOutcome.Succeeded succeeded = assertInstanceOf(
                CompilationOutcome.Succeeded.class,
                CompilerEngines.create().compile(request, CancellationToken.none()));
        ClassSymbol item = succeeded.analysis().semanticGraph().symbols().stream()
                .filter(ClassSymbol.class::isInstance).map(ClassSymbol.class::cast)
                .findFirst().orElseThrow();
        AttributeSymbol attribute = (AttributeSymbol) succeeded.analysis().semanticGraph()
                .symbol(item.members().getFirst()).orElseThrow();
        CollectionType collection = assertInstanceOf(CollectionType.class,
                succeeded.analysis().semanticGraph().type(attribute.declaredType()).orElseThrow());
        assertEquals(CollectionKind.LIST, collection.collectionKind());
        assertEquals(0, collection.cardinality().lower().intValueExact());
        assertInstanceOf(CardinalityUpper.Unbounded.class, collection.cardinality().upper());
        TextType element = assertInstanceOf(TextType.class,
                succeeded.analysis().semanticGraph().type(collection.elementType()).orElseThrow());
        assertTrue(element.maxLength().isPresent());
        assertEquals(20, element.maxLength().getAsInt());
    }
}
