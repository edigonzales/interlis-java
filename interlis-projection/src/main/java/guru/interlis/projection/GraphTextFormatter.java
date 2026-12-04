package guru.interlis.projection;

import guru.interlis.model.CardinalityUpper;
import guru.interlis.model.Modifier;
import guru.interlis.model.RoleAggregation;
import guru.interlis.model.TypeKind;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Shared traversal and semantic notation for textual class diagrams. */
final class GraphTextFormatter {
    enum Format {
        MERMAID("classDiagram\n", "", "  "),
        PLANT_UML("@startuml\nhide <<structure>> circle\nhide <<domain>> circle\nhide <<association>> circle\n",
                "@enduml\n", "");

        private final String header;
        private final String footer;
        private final String indent;

        Format(String header, String footer, String indent) {
            this.header = header;
            this.footer = footer;
            this.indent = indent;
        }

        private String escape(String value) {
            return switch (this) {
                case MERMAID -> value.replace("\"", "#quot;").replace("\n", " ")
                        .replace("\r", " ").replace("{", "#123;").replace("}", "#125;");
                case PLANT_UML -> value.replace("\\", "\\\\").replace("\"", "\\\"")
                        .replace("\n", "\\n").replace("\r", "\\r");
            };
        }

        private String declaration(String name, DiagramNode node, String stereotype) {
            String label = escape(node.label());
            if (this == MERMAID) {
                return "class " + name + "[\"" + label + "\"]";
            }
            String keyword = switch (stereotype) {
                case "enumeration" -> "enum";
                case "abstract" -> "abstract class";
                default -> "class";
            };
            return keyword + " \"" + label + "\" as " + name
                    + (stereotype.isEmpty() ? "" : " <<" + stereotype + ">>");
        }

        private String inheritance(String source, String target) {
            return this == MERMAID ? source + " --|> " + target : target + " <|-- " + source;
        }
    }

    private GraphTextFormatter() {
    }

    static String render(DiagramDocument document, Format format) {
        Objects.requireNonNull(document, "document");
        Map<String, String> names = safeNames(document);
        StringBuilder out = new StringBuilder(format.header);
        for (DiagramNode node : document.nodes()) {
            String stereotype = stereotype(node);
            out.append(format.indent).append(format.declaration(names.get(node.id()), node, stereotype))
                    .append(" {\n");
            if (format == Format.MERMAID && !stereotype.isEmpty()) {
                out.append(format.indent).append("  <<").append(stereotype).append(">>\n");
            }
            for (DiagramCompartment compartment : node.compartments()) {
                if (stereotype.equals("enumeration")
                        && compartment.kind() == DiagramCompartment.CompartmentKind.DETAILS) {
                    continue;
                }
                for (DiagramMember member : compartment.members()) {
                    out.append(format.indent).append("  ").append(format.escape(memberLine(member))).append('\n');
                }
            }
            out.append(format.indent).append("}\n");
        }
        for (DiagramEdge edge : document.edges()) {
            String source = names.get(edge.source().elementId());
            String target = names.get(edge.target().elementId());
            if (source != null && target != null) {
                out.append(format.indent).append(edgeLine(format, edge, source, target)).append('\n');
            }
        }
        return out.append(format.footer).toString();
    }

    static Map<String, String> safeNames(DiagramDocument document) {
        Map<String, String> names = new HashMap<>();
        int index = 1;
        for (DiagramNode node : document.nodes()) {
            names.put(node.id(), "N" + index++);
        }
        return names;
    }

    private static String stereotype(DiagramNode node) {
        return switch (node.kind()) {
            case CLASS -> node.modifiers().contains(Modifier.ABSTRACT) ? "abstract" : "";
            case STRUCTURE -> "structure";
            case DOMAIN -> node.declaredTypeKind().filter(TypeKind.ENUMERATION::equals).isPresent()
                    ? "enumeration" : "domain";
            case ASSOCIATION -> "association";
            default -> "";
        };
    }

    private static String edgeLine(Format format, DiagramEdge edge, String source, String target) {
        return switch (edge.kind()) {
            case INHERITANCE -> format.inheritance(source, target);
            case ASSOCIATION -> source + endLabel(format, edge.sourceEnd())
                    + " " + connector(edge) + endLabel(format, edge.targetEnd()) + " " + target
                    + label(format, edge.label());
            case ASSOCIATION_ROLE -> {
                String relation = edge.targetEnd().aggregation() == RoleAggregation.NONE ? "-->" : connector(edge);
                String label = edge.targetEnd().roleName().isPresent() ? "" : edge.label();
                yield source + " " + relation + endLabel(format, edge.targetEnd()) + " " + target
                        + label(format, label);
            }
            default -> source + " --> " + target + label(format, edge.label());
        };
    }

    private static String label(Format format, String label) {
        return label.isBlank() ? "" : " : " + format.escape(label);
    }

    private static String endLabel(Format format, DiagramEdgeEnd end) {
        String cardinality = end.cardinality().map(value -> {
            String upper = value.upper() instanceof CardinalityUpper.Finite finite ? finite.value().toString() : "*";
            String lower = value.lower().toString();
            return lower.equals(upper) ? upper : lower + ".." + upper;
        }).orElse("");
        String label = (end.roleName().orElse("") + " " + cardinality).strip();
        return label.isEmpty() ? "" : " \"" + format.escape(label) + "\"";
    }

    private static String connector(DiagramEdge edge) {
        return marker(edge.sourceEnd().aggregation()) + "--" + marker(edge.targetEnd().aggregation());
    }

    private static String marker(RoleAggregation value) {
        return switch (value) {
            case NONE -> "";
            case AGGREGATION -> "o";
            case COMPOSITION -> "*";
        };
    }

    private static String memberLine(DiagramMember member) {
        String type = member.typeLabel().map(value -> " : " + value).orElse("");
        String cardinality = member.cardinality().map(value -> " " + value).orElse("");
        return member.label() + type + cardinality + (member.inherited() ? " {inherited}" : "");
    }
}
