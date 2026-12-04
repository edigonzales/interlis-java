package guru.interlis.projection;

/** Deterministic Mermaid text renderer. */
public final class MermaidRenderer {
    /**
     * Renders the supplied diagram in its projected order.
     *
     * @param document non-null immutable diagram document
     * @return Mermaid source text
     */
    public String render(DiagramDocument document) {
        return GraphTextFormatter.render(document, GraphTextFormatter.Format.MERMAID);
    }
}
