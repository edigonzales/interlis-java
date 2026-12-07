package guru.interlis.compiler;

import guru.interlis.compiler.query.*;
import guru.interlis.diagnostics.Phase;
import guru.interlis.execution.CancellationToken;
import guru.interlis.model.*;
import guru.interlis.source.SourceRevision;
import guru.interlis.source.SourceText;
import guru.interlis.syntax.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** INC-005 / SEM-015: editor recovery keeps actual navigable neighbors without granting a schema. */
class EditorPartialStateContractTest {
    @Test void missingAttributeBeforeEndKeepsClosingNamesAndItsOwnDiagnostic() {
        var engine = CompilerEngines.create();
        for (String version : List.of("2.3", "2.4")) {
            for (String siblings : List.of("", " CLASS Sibling=amount:TEXT*7; END Sibling;")) {
                String template = "INTERLIS " + version + "; MODEL M AT \"x\" VERSION \"1\" = /* 🧭 */\r\n"
                        + "TOPIC T=CLASS Broken=value:%s END Broken;" + siblings + " END T; DOMAIN Next=TEXT; END M.";
                AnalysisSnapshot previous = null;
                for (String type : List.of("", ";", "TEXT*4;")) {
                    var original = CompilerTestSupport.source("memory:/M.ili", template.formatted(type));
                    var source = new SourceText(original.id(), new SourceRevision(type.length() + 1), original.text());
                    var input = CompilerTestSupport.request(List.of("M"), Map.of(source.id(), source), List.of(), CompilerOptions.defaults());
                    var fresh = engine.analyze(input, CancellationToken.none());
                    var reusable = previous == null ? fresh : previous;
                    var reused = engine.analyze(input, new AnalysisReuse(Optional.of(reusable), reusable.syntaxSnapshots()), CancellationToken.none());
                    assertEquals(fresh.diagnostics(), reused.diagnostics());
                    previous = fresh;
                    for (var mode : ParseMode.values()) {
                        var syntax = SyntaxServices.create().parse(source, ParseOptions.defaults(mode), CancellationToken.none());
                        assertEquals(source.text(), syntax.reconstruct());
                        var model = syntax.root().models().getFirst();
                        var topic = assertInstanceOf(TopicSyntax.class, model.members().getFirst());
                        var cls = assertInstanceOf(ClassDeclarationSyntax.class, topic.members().getFirst());
                        assertEquals(Optional.of("M"), model.endName());
                        assertEquals(Optional.of("T"), topic.endName());
                        assertEquals(Optional.of("Broken"), cls.endName());
                        var attribute = assertInstanceOf(AttributeDeclarationSyntax.class, cls.members().getFirst());
                        if (type.startsWith("TEXT")) {
                            assertEquals(4, assertInstanceOf(TextTypeSyntax.class, attribute.type()).maxLength().orElseThrow());
                        } else {
                            var error = assertInstanceOf(ErrorSyntax.class, attribute.type());
                            assertTrue(error.synthetic());
                            assertEquals(0, error.width());
                            assertEquals(source.revision(), error.range().revision());
                            var diagnosis = syntax.diagnostics().stream().filter(d -> d.id().equals(error.diagnosticId())).findFirst().orElseThrow();
                            var primary = diagnosis.primaryRange().orElseThrow();
                            assertEquals(error.range().startOffset(), primary.startOffset());
                            assertEquals(type.isEmpty() ? "END" : ";", source.slice(primary));
                        }
                    }
                    for (var snapshot : List.of(fresh, reused)) {
                        String neighbour = siblings.isEmpty() ? "Next" : "Sibling";
                        int name = source.text().indexOf(neighbour);
                        var hit = LanguageQueries.create().symbolAt(snapshot, source.range(name, name), CancellationToken.none())
                                .known().orElseThrow();
                        assertEquals(neighbour, snapshot.semanticGraph().symbol(hit.symbol()).orElseThrow().name().value());
                    }
                    var result = engine.compile(input, CancellationToken.none());
                    if (type.startsWith("TEXT")) assertInstanceOf(CompilationOutcome.Succeeded.class, result);
                    else assertEquals(Set.of(RejectionReason.SOURCE_ERRORS), assertInstanceOf(CompilationOutcome.Rejected.class, result).rejection().reasons());
                }
            }
        }
    }

    @Test void missingAttributeTypeKeepsNeighborDefinitionCompletionAndExactPublicType() {
        for(String version:List.of("2.3","2.4")) {
            String text="INTERLIS "+version+";MODEL F AT \"x\" VERSION \"1\"=TOPIC T=CLASS Broken=missing: ;END Broken;CLASS Neighbor=value:TEXT*4;END Neighbor;CLASS Use EXTENDS Neighbor=END Use;END T;END F.";
            var source=CompilerTestSupport.source("memory:/editor-partial.ili",text);var request=CompilerTestSupport.request(List.of("F"),Map.of(source.id(),source),List.of(),CompilerOptions.defaults());
            var engine=CompilerEngines.create();var analysis=engine.analyze(request,CancellationToken.none());assertFalse(analysis.diagnostics().isEmpty());
            assertEquals(CoverageStatus.BLOCKED_BY_ERROR,
                    analysis.coverage().entry(Phase.PARSING, Optional.of(source.id())).status());
            var neighbor=analysis.queries().findQualifiedName(QualifiedName.of("F","T","Neighbor")).getFirst();assertInstanceOf(ClassSymbol.class,analysis.queries().symbol(neighbor).known().orElseThrow());
            var value=analysis.queries().findQualifiedName(QualifiedName.of("F","T","Neighbor","value")).getFirst();
            assertEquals(4,assertInstanceOf(TextType.class,analysis.queries().declaredType(value).known().orElseThrow()).maxLength().orElseThrow());
            var queries=LanguageQueries.create();int offset=text.lastIndexOf("EXTENDS Neighbor")+8;
            var definition=queries.definition(analysis,source.range(offset,offset),CancellationToken.none()).known().orElseThrow();assertEquals(neighbor,definition.symbol());assertEquals(source.revision(),definition.nameRange().revision());
            var completed=queries.complete(analysis,new CompletionQuery(source.range(offset,offset),new NamePrefix("Nei"),20),CancellationToken.none());
            assertTrue(completed.candidates().stream().anyMatch(c->c.label().equals("Neighbor")),completed.toString());
            var rejected=assertInstanceOf(CompilationOutcome.Rejected.class,engine.compile(request,CancellationToken.none()));assertEquals(Set.of(RejectionReason.SOURCE_ERRORS),rejected.rejection().reasons());
        }
    }

    @Test void versionRestrictedSyntaxBlocksParsingCoverageInTheEditor() {
        for (String version : List.of("2.3", "2.4")) {
            var source = CompilerTestSupport.source("memory:/date.ili",
                    "INTERLIS " + version + "; MODEL F AT \"x\" VERSION \"1\" = "
                            + "TOPIC T = CLASS C = value : DATE; END C; END T; END F.");
            var request = CompilerTestSupport.request(List.of("F"), Map.of(source.id(), source),
                    List.of(), CompilerOptions.defaults());
            var analysis = CompilerEngines.create().analyze(request, CancellationToken.none());
            boolean restricted = version.equals("2.3");
            assertEquals(restricted, analysis.requestDiagnostics().stream()
                    .anyMatch(d -> d.code().value().equals("ILI-SYN-0006") && d.phase() == Phase.PARSING));
            assertEquals(CoverageStatus.COMPLETE,
                    analysis.coverage().entry(Phase.LEXING, Optional.of(source.id())).status());
            assertEquals(restricted ? CoverageStatus.BLOCKED_BY_ERROR : CoverageStatus.COMPLETE,
                    analysis.coverage().entry(Phase.PARSING, Optional.of(source.id())).status());
        }
    }
}
