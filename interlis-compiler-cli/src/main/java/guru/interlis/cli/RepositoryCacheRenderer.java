package guru.interlis.cli;

import guru.interlis.diagnostics.DiagnosticLanguage;
import guru.interlis.diagnostics.Severity;
import guru.interlis.repository.RepositoryCacheEvent;
import guru.interlis.repository.RepositoryCacheObservation;

import java.util.Objects;
import java.util.Optional;

/** Pure host presentation of repository downloads. */
public final class RepositoryCacheRenderer {
    /** Renders actual downloads. The existing diagnostic owner reports cache write warnings. */
    public Optional<String> render(RepositoryCacheObservation observation, DiagnosticLanguage language, boolean ansiEnabled) {
        Objects.requireNonNull(observation, "observation");
        Objects.requireNonNull(language, "language");
        if (observation.event() != RepositoryCacheEvent.DOWNLOAD) return Optional.empty();
        String source = observation.safeSource().map(ConsoleDiagnosticRenderer::delimitedLocation).orElse("<?>");
        String prefix = language == DiagnosticLanguage.DE ? "Heruntergeladen " : "Downloaded ";
        return Optional.of(ConsoleDiagnosticRenderer.renderLog(Severity.INFO, prefix + source, ansiEnabled));
    }
}
