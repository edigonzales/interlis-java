package guru.interlis.syntax;

import guru.interlis.compiler.internal.antlr.AntlrSyntaxService;
import guru.interlis.execution.CancellationToken;
import guru.interlis.model.LanguageVersion;

import java.util.List;

/** Public factory for the compiler's own syntax implementation. */
public final class SyntaxServices {
    private SyntaxServices() {
    }

    /** Starts a fresh budget for preparing syntax across multiple sources. */
    public static SyntaxBatch batch(ParseOptions options, guru.interlis.execution.CancellationToken cancellation) {
        return new SyntaxBatch(options, cancellation);
    }

    /**
     * Executes {@code create}.
     *
     * @return the result
     */
    public static SyntaxService create() {
        return parser();
    }

    /**
     * Finds candidate declarations in source order using the compiler lexer. The
     * text and token must be non-null. Results are immutable and may include
     * damaged declarations. A selected source still requires a full parse.
     */
    public static List<ModelDeclaration> scanModels(String text, CancellationToken cancellation) {
        return AntlrSyntaxService.scanModels(text, cancellation);
    }

    /** A lexical model identity. The offset is the start of the declaration in UTF-16 units. */
    public record ModelDeclaration(String name, String version, LanguageVersion language, int offset) {}

    static AntlrSyntaxService parser() {
        return new AntlrSyntaxService(SyntaxSnapshot::fromParser);
    }
}
