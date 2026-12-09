package guru.interlis.lsp;

import guru.interlis.compiler.CompilerEngines;
import guru.interlis.workspace.*;
import org.eclipse.lsp4j.*;
import org.junit.jupiter.api.Test;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class CompletionResponseProtocolTest {
    @Test
    void qualifiedCompletionOffersMaterializedPredefinedNames() throws Exception {
        for (String edition : java.util.List.of("2.3", "2.4")) {
            String model = "INTERLIS " + edition + "; " + """
                    MODEL F AT "x" VERSION "1" =
                      IMPORTS UNQUALIFIED INTERLIS; DOMAIN Label = TEXT;
                      UNIT Mile [mi] = 1600 [INTERLIS.m];
                      TOPIC T =
                        CLASS Item =
                          a: Label;
                          b: INTERLIS.NAME; stamp: UUIDOID;
                          MANDATORY CONSTRAINT INTERLIS.len(a) > 0;
                        END Item;
                      END T;
                    END F.
                    """;
            String uri = "memory:/predefined-" + edition + ".ili";
            var server = new InterlisLanguageServer(Workspaces.create(CompilerEngines.create(), WorkspaceConfiguration.defaults()));
            server.initialize(new InitializeParams()).join();
            try {
                server.getTextDocumentService().didOpen(new DidOpenTextDocumentParams(new TextDocumentItem(uri, "interlis", 1, model)));
                for (var probe : java.util.Map.of(6, "UUIDOID", 2, "m", 7, "len").entrySet()) {
                    var lines = model.lines().toList();
                    int start = lines.get(probe.getKey()).indexOf("INTERLIS.") + "INTERLIS.".length();
                    var completion = server.getTextDocumentService().completion(new CompletionParams(new TextDocumentIdentifier(uri),
                            new Position(probe.getKey(), start + (probe.getValue().equals("UUIDOID") ? 0 : probe.getValue().length())))).get(5, TimeUnit.SECONDS);
                    var items = completion.getRight().getItems();
                    assertTrue(items.stream().anyMatch(item -> item.getLabel().equals(probe.getValue())
                            && item.getInsertText().equals(probe.getValue())), edition + " " + probe + " " + items.stream().map(CompletionItem::getLabel).toList());
                }
            } finally {
                server.shutdown().get(5, TimeUnit.SECONDS);
            }
        }
    }

    @Test void completionListPreservesTruncationInsertTextAndTheWholeReplacementRange() throws Exception {
        var text = new StringBuilder("INTERLIS 2.4; MODEL F AT \"x\" VERSION \"1\" = DOMAIN ");
        for (int i=0;i<105;i++) text.append(String.format(java.util.Locale.ROOT,"W%03d = TEXT; ",i));
        text.append("TOPIC T = CLASS C = value: W000; END C; END T; END F.");
        String uri = "memory:/completion-protocol.ili", model = text.toString();
        int start = model.lastIndexOf("W000");
        var server = new InterlisLanguageServer(Workspaces.create(CompilerEngines.create(), WorkspaceConfiguration.defaults()));
        server.initialize(new org.eclipse.lsp4j.InitializeParams()).join();
        try {
            server.getTextDocumentService().didOpen(new DidOpenTextDocumentParams(new TextDocumentItem(uri,"interlis",1,model)));
            var result = server.getTextDocumentService().completion(new CompletionParams(new TextDocumentIdentifier(uri),
                    new Position(0,start+1))).get(5,TimeUnit.SECONDS);
            assertTrue(result.isRight());
            assertTrue(result.getRight().isIncomplete()); assertEquals(100,result.getRight().getItems().size());
            var item = result.getRight().getItems().getFirst();
            assertEquals("W000",item.getInsertText());
            assertEquals(new Range(new Position(0,start),new Position(0,start+4)),item.getTextEdit().getLeft().getRange());
            assertEquals("W000",item.getTextEdit().getLeft().getNewText());
        } finally { server.shutdown().get(5,TimeUnit.SECONDS); }
    }
}
