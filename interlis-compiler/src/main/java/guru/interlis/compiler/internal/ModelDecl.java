package guru.interlis.compiler.internal;

import guru.interlis.model.SymbolId;
import guru.interlis.source.SourceId;
import guru.interlis.source.SourceText;
import guru.interlis.syntax.ModelSyntax;

import java.util.Objects;

/** One indexed model declaration with its source revision and snapshot-local identity. */
record ModelDecl(DeclInfo declaration, SourceText source) {
    ModelDecl {
        Objects.requireNonNull(declaration, "declaration");
        Objects.requireNonNull(source, "source");
    }

    SymbolId id() {
        return declaration.id();
    }

    ModelSyntax syntax() {
        return (ModelSyntax) declaration.syntax();
    }

    String name() {
        return declaration.name();
    }

    String version() {
        return syntax().modelVersion();
    }

    int declarationOffset() {
        return syntax().range().startOffset();
    }

    SourceId sourceId() {
        return source.id();
    }
}
