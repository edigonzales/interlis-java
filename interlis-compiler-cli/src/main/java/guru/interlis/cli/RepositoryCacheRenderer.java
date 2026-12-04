package guru.interlis.cli;

import guru.interlis.diagnostics.DiagnosticLanguage;
import guru.interlis.diagnostics.Severity;
import guru.interlis.repository.RepositoryCacheEvent;
import guru.interlis.repository.RepositoryCacheObservation;

import java.util.Objects;
import java.util.Optional;

/** Pure host presentation of repository downloads and persistent model reads. */
public final class RepositoryCacheRenderer {
    /** Renders actual downloads and model cache files. Cache write warnings have their own diagnostic. */
    public Optional<String> render(RepositoryCacheObservation observation, DiagnosticLanguage language, boolean ansiEnabled) {
        return render(observation, language, ansiEnabled, false);
    }

    Optional<String> render(RepositoryCacheObservation observation, DiagnosticLanguage language,
                            boolean ansiEnabled, boolean replay) {
        Objects.requireNonNull(observation, "observation");
        Objects.requireNonNull(language, "language");
        boolean german = language == DiagnosticLanguage.DE;
        if (observation.event() == RepositoryCacheEvent.DOWNLOAD) {
            String source = observation.safeSource().map(ConsoleDiagnosticRenderer::delimitedLocation).orElse("<?>");
            return Optional.of(ConsoleDiagnosticRenderer.renderLog(Severity.INFO,
                    (german ? "heruntergeladen " : "downloaded ") + source, ansiEnabled));
        }
        if (observation.modelCacheFile().isEmpty()
                || (observation.event() != RepositoryCacheEvent.FRESH_HIT
                    && observation.event() != RepositoryCacheEvent.OFFLINE_HIT)) return Optional.empty();
        String path = ConsoleDiagnosticRenderer.delimitedLocation(observation.modelCacheFile().orElseThrow().toString());
        String label = german ? "Modellcachedatei gelesen " : "read cached model file ";
        String line = ConsoleDiagnosticRenderer.renderLog(Severity.INFO, label + path, ansiEnabled);
        if (replay && observation.safeSource().isPresent()) {
            line += (german ? "\n      Quelle: " : "\n      source: ")
                    + ConsoleDiagnosticRenderer.delimitedLocation(observation.safeSource().orElseThrow());
        }
        return Optional.of(line);
    }
}
