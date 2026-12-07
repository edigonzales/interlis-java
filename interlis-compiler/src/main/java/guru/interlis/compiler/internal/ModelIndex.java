package guru.interlis.compiler.internal;

import guru.interlis.compiler.ModelLocation;
import guru.interlis.source.SourceId;
import guru.interlis.syntax.SyntaxSnapshot;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Deterministic index of all parsed models. */
final class ModelIndex {
    private final Map<String, List<ModelDecl>> byName;
    private final Map<SourceId, List<ModelDecl>> bySource;
    private final Map<SourceId, SyntaxSnapshot> syntaxBySource;

    /** Preserves the declaration index's source and model order within each group. */
    ModelIndex(IndexedDeclarations declarations, Map<SourceId, SyntaxSnapshot> syntax) {
        Map<String, List<ModelDecl>> names = new LinkedHashMap<>();
        Map<SourceId, List<ModelDecl>> sources = new LinkedHashMap<>();
        for (ModelDecl model : declarations.models()) {
            names.computeIfAbsent(model.name(), ignored -> new ArrayList<>()).add(model);
            sources.computeIfAbsent(model.sourceId(), ignored -> new ArrayList<>()).add(model);
        }
        Map<String, List<ModelDecl>> frozenNames = new LinkedHashMap<>();
        names.forEach((name, values) -> frozenNames.put(name, List.copyOf(values)));
        this.byName = Map.copyOf(frozenNames);
        Map<SourceId, List<ModelDecl>> frozenSources = new LinkedHashMap<>();
        sources.forEach((id, values) -> frozenSources.put(id, List.copyOf(values)));
        this.bySource = Map.copyOf(frozenSources);
        this.syntaxBySource = Map.copyOf(syntax);
    }

    List<ModelDecl> byName(String name) {
        return byName.getOrDefault(name, List.of());
    }

    Optional<SyntaxSnapshot> syntax(SourceId source) {
        return Optional.ofNullable(syntaxBySource.get(source));
    }

    List<ModelDecl> bySource(SourceId source) {
        return bySource.getOrDefault(source, List.of());
    }

    Optional<ModelDecl> atLocation(ModelLocation location) {
        return bySource(location.source()).stream()
                .filter(model -> model.source().revision().equals(location.revision())
                        && model.declarationOffset() == location.declarationOffset())
                .findFirst();
    }
}
