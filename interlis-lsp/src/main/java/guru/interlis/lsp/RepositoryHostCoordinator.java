package guru.interlis.lsp;

import guru.interlis.compiler.ImportResolution;
import guru.interlis.execution.*;
import guru.interlis.repository.*;
import guru.interlis.repository.RepositoryClosureService.CapturedResolution;
import guru.interlis.syntax.ParseMode;
import guru.interlis.workspace.*;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Bounded host IO over immutable captures. Only the caller's owner queue may apply returned batches. */
final class RepositoryHostCoordinator implements AutoCloseable {
    private final ThreadPoolExecutor io=new ThreadPoolExecutor(2,2,0,TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(2),r -> { var t=new Thread(r,"interlis-lsp-repositories");t.setDaemon(true);return t; });
    private final AtomicBoolean closed=new AtomicBoolean();
    private final Consumer<String> operations;
    private final java.util.Set<CompletableFuture<?>> pending=ConcurrentHashMap.newKeySet();
    private RepositorySettings settings=RepositorySettings.defaults();
    private HostRepositories.Access access;
    private CoalescingSourceLoader loader;
    RepositoryHostCoordinator(Consumer<String> operations) { this.operations=operations; reconfigure(settings); }
    void reconfigure(RepositorySettings value) {
        // A repeated client settings notification must not cancel the current capture.
        // Diagnostic language does not change repository IO authority.
        if (loader != null && value.options().equals(settings.options()) && value.cache().equals(settings.cache())) {
            settings = value;
            return;
        }
        if(loader!=null)loader.cancelPending(CancellationReason.SUPERSEDED);
        settings=value;
        access=HostRepositories.createObserved(Path.of(System.getProperty("user.dir")),value.cache(),event -> {
            if(event.event()==RepositoryCacheEvent.WRITE_UNAVAILABLE) operations.accept("Repository cache is unavailable; downloaded sources remain usable for this session.");
        });
        loader=new CoalescingSourceLoader(access.loader());
    }
    static boolean needsResolution(WorkspaceCapture capture, WorkspaceConfiguration configuration,
                                   boolean verifiesLoadedSources) {
        if (!capture.resolution().complete() || verifiesLoadedSources) return true;
        var ranked = configuration.resolutionPolicy().sourcePriorities();
        if (ranked.isEmpty()) return false;
        var syntax = capture.reuse().previousSyntax();
        for (var binding : capture.request().sources().imports()) {
            if (binding.resolution() instanceof ImportResolution.Resolved resolved
                    && ranked.containsKey(resolved.target().source())) {
                var importer = syntax.get(binding.site().nameRange().source()).root().models().getFirst();
                var target = syntax.get(resolved.target().source()).root().models().getFirst();
                if (importer.languageVersion() != target.languageVersion()) return true;
            }
        }
        // A previously installed bundle can contain an unchecked declaration
        // which a new root, import or translation now selects.
        return java.util.stream.Stream.concat(capture.resolution().rootLocations().stream(),
                        capture.resolution().dependencies().stream().flatMap(dependency -> dependency.candidates().stream()))
                .anyMatch(location -> ranked.containsKey(location.source())
                        && syntax.get(location.source()).root().models().size() > 1);
    }
    boolean verifiesLoadedSources() {
        var options = settings.options();
        return !options.modelPins().isEmpty() || !options.sourcePins().isEmpty() || options.lock().isPresent();
    }
    CompletableFuture<CapturedResolution> resolve(Workspace owner,WorkspaceCapture capture,
            WorkspaceConfiguration configuration,CancellationToken token) {
        var result=new CompletableFuture<CapturedResolution>();
        pending.add(result);result.whenComplete((value,failure) -> pending.remove(result));
        var service=access.closureService(loader);var options=settings.options();
        CancellationToken bounded=new CancellationToken() {
            public boolean isCancellationRequested() { return closed.get() || result.isCancelled() || token.isCancellationRequested(); }
            public CancellationReason reason() { return closed.get()?CancellationReason.HOST_SHUTDOWN:token.reason(); }
        };
        try { io.execute(() -> {
            try {
                result.complete(service.resolveCaptured(owner, capture, configuration, options,
                        List.of(), ParseMode.EDITOR, event -> { }, bounded));
            }
            catch(RuntimeException failure) { result.completeExceptionally(failure); }
        }); } catch(RejectedExecutionException full) { result.completeExceptionally(LspFailures.error(
                org.eclipse.lsp4j.jsonrpc.messages.ResponseErrorCode.RequestFailed,"repository queue is full or closed")); }
        return result;
    }
    @Override public void close() { closed.set(true);loader.cancelPending(CancellationReason.HOST_SHUTDOWN);pending.forEach(f -> f.cancel(false));pending.clear();io.shutdownNow(); }
}
