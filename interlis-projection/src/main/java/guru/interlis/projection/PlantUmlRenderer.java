package guru.interlis.projection;

/** Deterministic PlantUML text renderer. */
public final class PlantUmlRenderer {
    /**
     * Renders the supplied diagram in its projected order.
     *
     * @param document non-null immutable diagram document
     * @return PlantUML source text
     */
    public String render(DiagramDocument document) {
        return GraphTextFormatter.render(document, GraphTextFormatter.Format.PLANT_UML);
    }
}
