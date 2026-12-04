package guru.interlis.cli;

import guru.interlis.diagnostics.DiagnosticLanguage;
import guru.interlis.diagnostics.Severity;
import guru.interlis.repository.RepositorySearchStep;

import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

import static guru.interlis.cli.ConsoleDiagnosticRenderer.delimitedLocation;
import static guru.interlis.cli.ConsoleDiagnosticRenderer.renderLog;
import static guru.interlis.cli.ConsoleDiagnosticRenderer.safeLogValue;

/** Pure presentation of current repository observations; never performs IO or model selection. */
public final class RepositoryResolutionRenderer {
    String renderLocalSearch(Path directory, DiagnosticLanguage language, boolean ansiEnabled) {
        String prefix = language == DiagnosticLanguage.DE ? "Suche nach Modellen in " : "Searching for models in ";
        return renderLog(Severity.INFO, prefix + delimitedLocation(directory.toString()), ansiEnabled);
    }

    String renderSkippedInvalidEncoding(Path source, DiagnosticLanguage language, boolean ansiEnabled) {
        String path = delimitedLocation(source.toString());
        String message = language == DiagnosticLanguage.DE
                ? "Überspringe " + path + ": ungültiges UTF-8"
                : "Skipping " + path + ": invalid UTF-8";
        return renderLog(Severity.INFO, message, ansiEnabled);
    }

    /** Renders lookup and selection progress. The existing diagnostic owner reports search warnings. */
    public Optional<String> render(RepositorySearchStep step, DiagnosticLanguage language,
                                   boolean ansiEnabled) {
        Objects.requireNonNull(step, "step");
        Objects.requireNonNull(language, "language");
        if (step.warning()) return Optional.empty();
        boolean german = language == DiagnosticLanguage.DE;
        String model = delimitedLocation(step.modelName());
        String message = step.kind() == RepositorySearchStep.Kind.LOOKUP
                ? (german ? "Suche nach Modell " : "Searching for model ") + model
                        + " in " + delimitedLocation(step.repository().toString())
                : (german ? "Ausgewähltes Modell " : "Selected model ") + model + selectedDetail(step.detail(), german);
        return Optional.of(renderLog(Severity.INFO, message, ansiEnabled));
    }

    private static String selectedDetail(String detail, boolean german) {
        // RepositorySearch stores the version followed by a space and the URI, whose spaces are encoded.
        int separator = detail.lastIndexOf(' ');
        if (separator < 0 || separator == detail.length() - 1) return "";
        String source = detail.substring(separator + 1);
        return (german ? ", Version " : ", version ") + safeLogValue(detail.substring(0, separator))
                + ": " + delimitedLocation(RepositorySearchStep.safeUri(source));
    }
}
