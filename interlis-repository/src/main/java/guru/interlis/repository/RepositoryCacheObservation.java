package guru.interlis.repository;

import guru.interlis.source.SourceId;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Immutable host cache observation. The optional display address is stripped of
 * user information, query and fragment before publication. It is deliberately
 * not a SourceId and must not be used for loading, cache keys or model binding.
 * Global cache write failures may omit the address. No HTTP headers are exposed.
 * Host-observed model hits may also carry the absolute path of the digest-verified
 * persistent file that supplied the source. The path describes that read, not
 * the current availability of the file or a successful compilation.
 */
public record RepositoryCacheObservation(RepositoryCacheEvent event, Optional<String> safeSource,
                                         Optional<Path> modelCacheFile) {
    /** Creates an observation with no local model file. */
    public RepositoryCacheObservation(RepositoryCacheEvent event, Optional<String> safeSource) {
        this(event, safeSource, Optional.empty());
    }

    public RepositoryCacheObservation {
        Objects.requireNonNull(event, "event");
        safeSource = Objects.requireNonNull(safeSource, "safeSource").map(RepositorySearchStep::safeUri);
        Objects.requireNonNull(modelCacheFile, "modelCacheFile");
    }
    public static RepositoryCacheObservation forSource(RepositoryCacheEvent event, SourceId source) {
        return new RepositoryCacheObservation(event, Optional.of(Objects.requireNonNull(source,"source").value()));
    }
    public static RepositoryCacheObservation global(RepositoryCacheEvent event) {
        return new RepositoryCacheObservation(event, Optional.empty());
    }

    /** Called by the cache owner after a verified persistent or in-memory read. */
    static RepositoryCacheObservation hit(RepositoryCacheEvent event, SourceId source,
                                          RepositoryCacheRequest request, ContentStore store, ContentDigest digest) {
        var file = request.modelSource() && store instanceof DirectoryContentStore directory
                ? Optional.of(directory.contentPath(digest)) : Optional.<Path>empty();
        return new RepositoryCacheObservation(event, Optional.of(source.value()), file);
    }

    void publishTo(Consumer<RepositoryCacheObservation> observer) {
        try {
            observer.accept(this);
        } catch (RuntimeException ignored) {
            // Observation does not affect loading.
        }
    }
}
