package guru.interlis.repository;

import guru.interlis.compiler.*;
import guru.interlis.execution.*;
import guru.interlis.model.LanguageVersion;
import guru.interlis.source.*;
import guru.interlis.syntax.*;
import guru.interlis.workspace.*;
import guru.interlis.workspace.resolution.*;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.BiPredicate;

/**
 * Explicit JVM discovery loop over the shared syntax service and pure resolver.
 * IO happens outside the user's workspace monitor. All downloaded materials are
 * staged privately; only PreparedRepositoryUpdate.apply can install them, with
 * one atomic revision check. No analysis or schema is certified by this service.
 * Instances have no run-local mutable state and may be used concurrently.
 */
public final class RepositoryClosureService {
    private final SourceLoader loader;
    private final ContentStore store;
    private final Consumer<RepositoryCacheObservation> cacheObserver;
    private final boolean httpLoaderPersists;

    public RepositoryClosureService(SourceLoader loader, ContentStore store) {
        this(loader,store,event -> { });
    }
    /** Accepts a non-null observer for sanitized cache observations. Callback failures are isolated. */
    public RepositoryClosureService(SourceLoader loader, ContentStore store,
                                    Consumer<RepositoryCacheObservation> cacheObserver) {
        this(loader, store, cacheObserver, RoutingSourceLoader.persistsHttpWith(loader, store));
    }

    RepositoryClosureService(SourceLoader loader, ContentStore store,
                             Consumer<RepositoryCacheObservation> cacheObserver, boolean httpLoaderPersists) {
        this.cacheObserver = Objects.requireNonNull(cacheObserver, "cacheObserver");
        this.loader = Objects.requireNonNull(loader, "loader");
        this.store = Objects.requireNonNull(store, "store");
        this.httpLoaderPersists = httpLoaderPersists;
    }

    /**
     * Prepares one requested closure. Does not mutate workspace sources,
     * configuration or accepted analysis. Loaded bytes, identities, actual parsed
     * headers and published MD5 (when supplied) must agree. Each named remote
     * dependency is selected through the index and must satisfy all of its
     * importers. Unqualified versions follow the ili2c predecessor chain; exact
     * identities override it. Online cache reuse follows explicit age and index-MD5 rules;
     * no remote completion reread is performed. Later workspace edits reject
     * application of the entire batch. Cancellation never returns a partial batch.
     */
    public RepositoryResolutionOutcome resolve(Workspace workspace, AnalysisRequest request,
                                               RepositoryResolveOptions options, CancellationToken token) {
        return resolve(workspace, request, options, event -> { }, token);
    }

    /**
     * Prepares the same closure while observing current search decisions. All inputs are non-null.
     * The observer belongs to this invocation, is called synchronously in occurrence
     * order and is never retained after return. RuntimeExceptions from observation
     * are ignored; cancellation remains controlled by {@code token}. Concurrent
     * invocations do not share observers. No historical lock steps are replayed.
     * Other failure, revision and atomic-application conditions match {@link
     * #resolve(Workspace, AnalysisRequest, RepositoryResolveOptions, CancellationToken)}.
     */
    public RepositoryResolutionOutcome resolve(Workspace workspace, AnalysisRequest request,
                                               RepositoryResolveOptions options,
                                               Consumer<RepositorySearchStep> observer,
                                               CancellationToken token) {
        Objects.requireNonNull(observer, "observer");
        Objects.requireNonNull(workspace, "workspace"); Objects.requireNonNull(request, "request");
        Objects.requireNonNull(options, "options"); Objects.requireNonNull(token, "token");
        try {
            var configuration=workspace.configuration();
            var capture=workspace.capture(request,token);
            var outcome=resolveCaptured(workspace,capture,configuration,options,List.of(),ParseMode.EDITOR,observer,token,new LinkedHashMap<>());
            return workspace.currentRevision().equals(capture.workspaceRevision())?outcome:stale(workspace,capture.workspaceRevision());
        } catch(OperationCancelledException cancelled) { return new RepositoryResolutionOutcome.Cancelled(cancelled.reason()); }
    }

    /**
     * Resolves an owner-captured immutable input outside the owner's queue. The
     * owner parameter is retained solely to bind the conditional update; this
     * method never calls it. Apply must run on the owner's queue and rejects any
     * intervening source/configuration change atomically. Caller must capture
     * configuration and capture in the same serialized owner action.
     */
    public RepositoryResolutionOutcome resolveCaptured(Workspace workspace, WorkspaceCapture initial,
            WorkspaceConfiguration originalConfig, RepositoryResolveOptions options, CancellationToken token) {
        return resolveCaptured(workspace, initial, originalConfig, options, List.of(), ParseMode.EDITOR, event -> { }, token, new LinkedHashMap<>());
    }

    /**
     * Resolves a detached workspace input with lexical candidates from the host's
     * loose file search. Candidates must name file sources and include their
     * discovery digests in the source pins. They never modify the owner.
     */
    public CapturedResolution resolveCaptured(Workspace workspace, WorkspaceCapture initial,
            WorkspaceConfiguration originalConfig, RepositoryResolveOptions options, List<ModelHeader> localCandidates,
            ParseMode mode, Consumer<RepositorySearchStep> observer, CancellationToken token) {
        var syntax = new LinkedHashMap<SourceId, SyntaxSnapshot>();
        var outcome = resolveCaptured(workspace, initial, originalConfig, options, localCandidates, mode, observer, token, syntax);
        return new CapturedResolution(outcome, syntax);
    }

    /** Detached syntax hints for the sources actually parsed during this preparation. */
    public record CapturedResolution(RepositoryResolutionOutcome outcome, Map<SourceId, SyntaxSnapshot> syntax) {
        public CapturedResolution {
            Objects.requireNonNull(outcome, "outcome");
            syntax = Map.copyOf(syntax);
        }
    }

    private RepositoryResolutionOutcome resolveCaptured(Workspace workspace, WorkspaceCapture initial,
            WorkspaceConfiguration originalConfig, RepositoryResolveOptions options, List<ModelHeader> localCandidates,
            ParseMode mode, Consumer<RepositorySearchStep> observer, CancellationToken token,
            Map<SourceId, SyntaxSnapshot> syntax) {
        Consumer<RepositorySearchStep> safeObserver = event -> {
            try { observer.accept(event); } catch (RuntimeException ignored) { /* observation only */ }
        };
        Objects.requireNonNull(workspace, "workspace"); Objects.requireNonNull(initial, "initial");
        Objects.requireNonNull(originalConfig, "originalConfig");
        Objects.requireNonNull(options, "options"); Objects.requireNonNull(token, "token");
        var remainingCandidates = new ArrayList<>(List.copyOf(localCandidates));
        for (var candidate : remainingCandidates) {
            if (!candidate.source().value().startsWith("file:") || !options.sourcePins().containsKey(candidate.source())) {
                throw new IllegalArgumentException("local candidate requires a file source with a digest");
            }
        }
        var expected = initial.workspaceRevision();
        var sources = new LinkedHashMap<>(initial.request().sources().sources());
        var failureSites = new ArrayList<ImportSite>();
        List<RepositorySearchStep> failureSteps = List.of();
        var failureDiagnostics = new ArrayList<guru.interlis.diagnostics.Diagnostic>();
        String failureModel = "";
        SourceId failureSource = null;
        try {
            token.throwIfCancellationRequested();
            var selections = new LinkedHashMap<>(originalConfig.resolutionPolicy().modelSelections());
            var ranks = new LinkedHashMap<>(originalConfig.resolutionPolicy().sourcePriorities());
            var pins = new LinkedHashMap<>(options.modelPins());
            options.lock().ifPresent(lock -> lock.models().forEach((name, group) -> {
                var explicit = pins.get(name);
                if (explicit != null && !group.contains(explicit)) reject(RepositoryProblem.Reason.LOCK_MISMATCH, name);
                if (group.size() == 1) pins.putIfAbsent(name, group.getFirst());
            }));
            pins.forEach((name, pin) -> {
                var previous = selections.putIfAbsent(name, pin.selector());
                if (previous != null && !compatible(previous, pin.selector())) reject(options.modelPins().containsKey(name) ? RepositoryProblem.Reason.PIN_MISMATCH : RepositoryProblem.Reason.LOCK_MISMATCH, name);
                selections.put(name, pin.selector());
            });
            var bytePins = new LinkedHashMap<>(options.sourcePins());
            pins.values().forEach(pin -> addPin(bytePins, pin.source(), pin.digest()));
            options.lock().ifPresent(lock -> lock.models().values().forEach(group -> group.forEach(pin -> addPin(bytePins, pin.source(), pin.digest()))));
            options.lock().ifPresent(lock -> lock.indexes().forEach((id, digest) -> addPin(bytePins, id, digest)));
            var verified = new VerifiedLoader(bytePins, options.lock(), options.repositories().fetchPolicy(), token,
                    originalConfig.compilerOptions().budget().maxTotalSourceUtf16Length());
            var search = new RepositorySearch(verified, options.repositories(), token,
                    originalConfig.compilerOptions().budget().maxSemanticWorkUnits(),originalConfig.compilerOptions().budget().maxDiagnostics(),safeObserver);
            LockedRepositoryCatalog lockedCatalog = null;
            var catalog = originalConfig.resolverCatalog().entries();
            var indexDigests = new LinkedHashMap<SourceId, ContentDigest>();
            options.lock().ifPresent(lock -> indexDigests.putAll(lock.indexes()));
            if (options.lock().isEmpty()) catalog.forEach((key, digest) -> {
                if (key.startsWith("index:") && digest.matches("[0-9a-f]{64}"))
                    indexDigests.put(new SourceId(key.substring(6)), new ContentDigest("sha256", digest));
            });
            var added = new LinkedHashSet<SourceId>();
            var selectedPins = new LinkedHashMap<String, List<ModelPin>>();
            var trace = new ArrayList<String>();
            var budget = originalConfig.compilerOptions().budget();
            var parseOptions = new ParseOptions(mode, Optional.empty(), budget);
            var batch = SyntaxServices.batch(parseOptions, token);
            var indexedSources = new HashSet<SourceId>();
            long totalUtf16 = 0;
            for (var source : sources.values()) {
                totalUtf16 += source.length();
                syntax.put(source.id(), batch.prepare(source, initial.reuse().previousSyntax().get(source.id())));
                if (!catalog.isEmpty() && source.contentFingerprint().value().equals(catalog.get("indexed-source:" + source.id().value()))) {
                    indexedSources.add(source.id());
                }
            }
            var previousLock = catalog.get("repository-lock");
            var previous = previousLock == null ? null : new ResolutionLockCodec().decode(previousLock);
            // Procurement proves a choice for one lookup, even if the file also
            // contains other definitions or was obtained for a different selector.
            var indexedChoices = new HashMap<ModelSelector.ByName, ModelSelector.ByName>();
            BiPredicate<ModelSelector.ByName, ModelHeader> visible = (query, header) -> {
                var id = header.source();
                if (!indexedSources.contains(id)) return true;
                var choice = indexedChoices.get(query);
                if (choice != null) return matches(choice, header);
                if (added.contains(id)) return false;
                if (syntax.get(id).root().models().size() < 2) return true;
                return previous != null && previous.models().getOrDefault(header.modelName(), List.of()).stream()
                        .anyMatch(pin -> pin.source().equals(id) && pin.modelVersion().equals(header.modelVersion()));
            };
            var resolver = new DefaultModelResolutionService();
            failureSteps = options.lock().map(ResolutionLock::steps).orElse(List.of());
            long steps = 0;
            while (true) {
                token.throwIfCancellationRequested();
                if (++steps > originalConfig.compilerOptions().budget().maxSemanticWorkUnits())
                    throw new OperationCancelledException(CancellationReason.RESOURCE_LIMIT);
                var inventory = new SourceInventory(expected, sources, originalConfig.resolverCatalog(), syntax);
                var policy = new ResolutionPolicy(originalConfig.resolutionPolicy().preferWorkspaceSource(), selections, ranks);
                var request = new ResolutionRequest(initial.request().roots(), policy, budget, originalConfig.compilerOptions().overlays());
                var outcome = indexedSources.isEmpty()
                        ? resolver.prepare(request, inventory, remainingCandidates, token)
                        : resolver.prepare(request, inventory, remainingCandidates, visible, token);
                var closure = switch (outcome) {
                    case ResolutionOutcome.Prepared prepared -> prepared.closure();
                    case ResolutionOutcome.ResolutionCancelled cancelled ->
                            throw new OperationCancelledException(cancelled.reason());
                    case ResolutionOutcome.ResolutionFailed failed ->
                            throw new IllegalStateException("model resolution failed: " + failed.failureId());
                };
                if (closure.complete()) {
                    // The workspace will resolve the same frozen texts after assigning
                    // revisions. Reject any bundle lookup it would resolve differently.
                    if (!indexedSources.isEmpty()) {
                        var conflict = bindingConflict(inventory, closure, request, visible);
                        if (conflict.isPresent()) {
                            failureSites.clear();
                            failureSource = null;
                            failureDiagnostics.clear();
                            collectImportSites(closure, conflict.orElseThrow().modelName(), failureSites);
                            throw new Rejection(conflict.orElseThrow());
                        }
                        for (var binding : closure.sourceSet().imports()) {
                            if (binding.resolution() instanceof ImportResolution.Resolved resolved
                                    && indexedSources.contains(resolved.target().source())
                                    && languageOf(binding.site().nameRange().source(), syntax)
                                            != languageOf(resolved.target().source(), syntax)) {
                                failureModel = binding.site().importedModel();
                                failureSites.clear();
                                collectImportSites(closure, failureModel, failureSites);
                                reject(languageConflict(options, failureModel), failureModel);
                            }
                        }
                    }
                    // Existing workspace metadata remains part of the frozen provenance.
                    // Complete already-loaded closures deliberately perform no IO.
                    verified.seen.forEach((id, loaded) -> {
                        if (!indexedSources.contains(id)) indexDigests.put(id,new ContentDigest("sha256",loaded.byteSha256()));
                    });
                    if (options.lock().isPresent() && !options.lock().orElseThrow().indexes().equals(indexDigests))
                        reject(RepositoryProblem.Reason.LOCK_MISMATCH, failureModel);
                    var entries = new TreeMap<String,String>();
                    entries.put("repository-profile",ResolutionLock.ILI2C_PROFILE);
                    indexedSources.forEach(id -> entries.put("indexed-source:" + id.value(), sources.get(id).contentFingerprint().value()));
                    indexDigests.forEach((id,digest) -> entries.put("index:"+id.value(),digest.value()));
                    var warnings = new ArrayList<>(originalConfig.resolutionDiagnostics());
                    warnings.addAll(RepositoryDiagnostics.warnings(options.lock().map(ResolutionLock::steps).orElse(search.steps())));
                    recordSelected(closure, ranks.keySet(), pins, options.sourcePins(), options.lock(),
                            verified.seen, selectedPins);
                    trace.addAll(closure.trace().decisions());
                    var combinedSteps = new ArrayList<RepositorySearchStep>();
                    var combinedUnavailable = new LinkedHashMap<SourceId,SourceLoadException.Reason>();
                    if(previous != null) {combinedSteps.addAll(previous.steps());combinedUnavailable.putAll(previous.unavailable());}
                    combinedSteps.addAll(search.steps());combinedUnavailable.putAll(search.unavailable());
                    combinedUnavailable.keySet().removeAll(indexDigests.keySet());
                    var lock = new ResolutionLock(selectedPins, indexDigests,
                            options.lock().map(ResolutionLock::steps).orElse(combinedSteps),
                            options.lock().map(ResolutionLock::unavailable).orElse(combinedUnavailable));
                    entries.put("repository-lock",new ResolutionLockCodec().encode(lock));
                    var configuration = new WorkspaceConfiguration(originalConfig.compilerOptions(), policy,
                            new ResolverCatalog(entries), originalConfig.cacheLimits(), warnings.stream().distinct().toList());
                    if (options.lock().isPresent() && !lock.equals(options.lock().orElseThrow()))
                        reject(RepositoryProblem.Reason.LOCK_MISMATCH, failureModel);
                    var updates = added.stream().map(id -> update(id, sources.get(id).text())).toList();
                    token.throwIfCancellationRequested();
                    return new RepositoryResolutionOutcome.Prepared(new PreparedRepositoryUpdate(workspace, expected,
                            updates, configuration, originalConfig.fullFingerprint(), lock, trace));
                }
                failureSites.clear();
                failureDiagnostics.clear();
                failureModel = "";
                failureSource = null;
                if (closure.pendingFetches().stream().anyMatch(pending -> pending.modelName().isEmpty()))
                    reject(RepositoryProblem.Reason.NOT_FOUND, "");
                if (closure.negativeDependencies().isEmpty()) reject(RepositoryProblem.Reason.INVALID_SOURCE, "");
                var dependency = closure.negativeDependencies().stream()
                        .filter(d -> d.candidates().stream().anyMatch(candidate -> !sources.containsKey(candidate.source())))
                        .findFirst().orElseGet(() -> closure.negativeDependencies().getFirst());
                var query = (ModelSelector.ByName) dependency.selector();
                failureModel = query.modelName();
                var importQuery = policy.qualify(new ModelSelector.ByName(query.modelName(), Optional.empty(), Optional.empty()));
                if (query.equals(importQuery)) collectImportSites(closure, failureModel, failureSites);
                if (dependency.kind() == ResolutionDependency.Kind.AMBIGUOUS) {
                    var candidates = dependency.candidates().stream().map(ModelLocation::source).distinct().toList();
                    throw new Rejection(new RepositoryProblem(RepositoryProblem.Reason.AMBIGUOUS,
                            query.modelName(), candidates, Optional.empty()));
                }
                var pin = pins.get(query.modelName());
                if (pin != null && !compatible(query, pin.selector())) reject(options.modelPins().containsKey(query.modelName()) ? RepositoryProblem.Reason.PIN_MISMATCH : RepositoryProblem.Reason.LOCK_MISMATCH, query.modelName());
                var frozen = options.lock().orElse(null);
                if (frozen != null && !frozen.models().containsKey(query.modelName()))
                    reject(RepositoryProblem.Reason.LOCK_MISMATCH, query.modelName());
                if (!dependency.candidates().isEmpty()) {
                    var candidate = dependency.candidates().getFirst();
                    var id = candidate.source();
                    failureSource = id;
                    var parsed = syntax.get(id);
                    if (parsed == null) {
                        var loaded = loader.load(new SourceLocator(id.value()), FetchPolicy.defaults(), token);
                        if (!loaded.sourceId().equals(id) || !loaded.byteSha256().equals(bytePins.get(id).value()))
                            reject(frozen != null ? RepositoryProblem.Reason.LOCK_MISMATCH
                                    : RepositoryProblem.Reason.PIN_MISMATCH, candidate.modelName());
                        parsed = batch.prepare(new SourceText(id, candidate.revision(), loaded.text()), null);
                        syntax.put(id, parsed);
                    }
                    var models = parsed.root().models();
                    if (models.stream().noneMatch(m -> m.name().equals(query.modelName())
                            && query.modelVersion().filter(version -> !version.equals(m.modelVersion())).isEmpty())) {
                        remainingCandidates.removeIf(header -> header.source().equals(id)
                                && models.stream().noneMatch(m -> m.name().equals(header.modelName())
                                        && m.modelVersion().equals(header.modelVersion())));
                        continue;
                    }
                    var source = parsed.source();
                    totalUtf16 += source.length();
                    if (totalUtf16 > budget.maxTotalSourceUtf16Length())
                        throw new OperationCancelledException(CancellationReason.RESOURCE_LIMIT);
                    sources.put(id, source);
                    added.add(id);
                    continue;
                }
                List<ModelCandidate> matching;
                if (indexedChoices.containsKey(query)) reject(RepositoryProblem.Reason.INVALID_SOURCE, failureModel);
                var importLanguages = failureSites.stream()
                        .map(site -> languageOf(site.nameRange().source(), syntax)).distinct().toList();
                if (importLanguages.size() > 1) reject(languageConflict(options, failureModel), failureModel);
                Optional<LanguageVersion> language = importLanguages.stream().findFirst();
                if (language.isEmpty()) {
                    var languages = syntax.values().stream().flatMap(snapshot -> snapshot.root().models().stream())
                            .filter(m -> m.translationSource().filter(n -> n.text().equals(query.modelName())).isPresent())
                            .filter(m -> query.modelVersion().isEmpty() || m.translationVersion().equals(query.modelVersion()))
                            .map(m -> m.languageVersion()).distinct().toList();
                    if (languages.size() == 1) language=Optional.of(languages.getFirst());
                }
                if(options.lock().isPresent()) {
                    if(lockedCatalog==null) lockedCatalog=new LockedRepositoryCatalog(options.lock().orElseThrow(),options.repositories(),verified,token);
                    matching=lockedCatalog.select(query,language,options.lock().orElseThrow());
                    if(matching.isEmpty())reject(RepositoryProblem.Reason.LOCK_MISMATCH,query.modelName());
                } else {
                    try { matching = search.find(query,language).map(List::of).orElse(List.of()); }
                    finally { failureSteps = search.steps(); }
                }
                if (matching.isEmpty()) {
                    if (search.hasIndexFailures()) reject(RepositoryProblem.Reason.INDEX_FAILURE,query.modelName());
                    var unavailable = search.unavailableIndexes().values().stream().filter(r -> r != SourceLoadException.Reason.NOT_FOUND).findFirst();
                    if (unavailable.isPresent()) {
                        var missing = search.unavailableIndexes().entrySet().stream().filter(e -> e.getValue()==unavailable.orElseThrow()).findFirst().orElseThrow();
                        throw new Rejection(new RepositoryProblem(RepositoryProblem.Reason.LOAD_FAILURE,query.modelName(),List.of(),
                                Optional.of(missing.getValue()),Optional.of(missing.getKey()),List.of()));
                    }
                    boolean otherVersions = search.hasOtherVersion(query);
                    reject(otherVersions ? RepositoryProblem.Reason.VERSION_MISMATCH : RepositoryProblem.Reason.NOT_FOUND, query.modelName());
                }
                int rank = matching.stream().mapToInt(ModelCandidate::priority).min().orElseThrow();
                var winners = matching.stream().filter(c -> c.priority() == rank)
                        .map(ModelCandidate::metadata).distinct().toList();
                if (winners.size() != 1) throw new Rejection(new RepositoryProblem(RepositoryProblem.Reason.AMBIGUOUS,
                        query.modelName(), winners.stream().map(m -> new SourceId(m.location().toString())).distinct().toList(), Optional.empty(),Optional.empty(),winners));
                var metadata = winners.getFirst();
                var id = new SourceId(metadata.location().toString());
                failureSource = id;
                var source = sources.get(id);
                var parsed = syntax.get(id);
                if (source != null && !ranks.containsKey(id)) {
                    // A repository lookup must never replace an open source.
                    reject(RepositoryProblem.Reason.INVALID_SOURCE, query.modelName());
                }
                var cacheRequest = RepositoryCacheRequest.model(metadata.md5());
                var loaded = verified.seen.get(id);
                if (loaded == null) {
                    loaded = verified.load(new SourceLocator(id.value()), options.repositories().fetchPolicy(), cacheRequest, token);
                } else if (metadata.md5().isPresent()
                        && !cacheRequest.matchesExpectedMd5(loaded.text().getBytes(StandardCharsets.UTF_8))) {
                    reject(RepositoryProblem.Reason.PIN_MISMATCH, metadata.name());
                }
                if (source == null) {
                    source = new SourceText(id, new SourceRevision(1), loaded.text());
                    totalUtf16 += source.length();
                    if (totalUtf16 > budget.maxTotalSourceUtf16Length())
                        throw new OperationCancelledException(CancellationReason.RESOURCE_LIMIT);
                    parsed = batch.prepare(source, null);
                    sources.put(id, source);
                    syntax.put(id, parsed);
                    added.add(id);
                } else if (!source.text().equals(loaded.text())) {
                    reject(RepositoryProblem.Reason.CHANGED_SOURCE, metadata.name());
                }
                failureDiagnostics.addAll(parsed.diagnostics());
                var actual = parsed.root().models().stream().filter(m -> m.name().equals(metadata.name())
                        && m.modelVersion().equals(metadata.version()) && schemaLanguage(m.languageVersion()).equals(metadata.schemaLanguage())).toList();
                if (actual.isEmpty() && parsed.root().models().stream().anyMatch(m -> m.name().equals(metadata.name())
                        && !m.modelVersion().equals(metadata.version()))) reject(RepositoryProblem.Reason.VERSION_MISMATCH, metadata.name());
                if (actual.size() != 1 || !parsed.coverage().parseComplete() || !parsed.consumedEntireInput())
                    reject(RepositoryProblem.Reason.INVALID_SOURCE, metadata.name());
                indexedSources.add(id);
                indexedChoices.put(query, new ModelSelector.ByName(metadata.name(),
                        Optional.of(metadata.version()), Optional.of(id)));
                ranks.merge(id, rank, Math::min);
                trace.add("selected " + metadata.name() + " version " + metadata.version() + " priority " + rank);
            }
        } catch (OperationCancelledException cancelled) {
            return new RepositoryResolutionOutcome.Cancelled(cancelled.reason());
        } catch (UpdateRejectedException stale) {
            throw stale;
        } catch (RepositorySearch.AmbiguousSelection ambiguous) {
            var problem=new RepositoryProblem(RepositoryProblem.Reason.AMBIGUOUS,ambiguous.model,
                    ambiguous.candidates.stream().map(m->new SourceId(m.location().toString())).toList(),Optional.empty(),Optional.empty(),ambiguous.candidates);
            return rejected(problem,failureSites,failureSteps,sources,failureDiagnostics,originalConfig.compilerOptions().budget().maxDiagnostics());
        } catch (RepositoryIndexException failure) {
            var problem=new RepositoryProblem(RepositoryProblem.Reason.INDEX_FAILURE,failureModel,List.of(),Optional.empty());
            return rejected(problem,failureSites,failureSteps,sources,failureDiagnostics,originalConfig.compilerOptions().budget().maxDiagnostics());
        } catch (SourceLoadException failure) {
            var problem=new RepositoryProblem(RepositoryProblem.Reason.LOAD_FAILURE,failureModel,List.of(),Optional.of(failure.reason()),Optional.ofNullable(failureSource),List.of());
            return rejected(problem,failureSites,failureSteps,sources,failureDiagnostics,originalConfig.compilerOptions().budget().maxDiagnostics());
        } catch (Rejection rejected) {
            var problem = rejected.problem;
            if(problem.modelName().isEmpty()) problem=new RepositoryProblem(problem.reason(),failureModel,problem.candidates(),problem.loadReason(),problem.source(),problem.candidateModels());
            if(problem.source().isEmpty() && failureSource != null)
                problem=new RepositoryProblem(problem.reason(),problem.modelName(),problem.candidates(),problem.loadReason(),Optional.of(failureSource),problem.candidateModels());
            return rejected(problem,failureSites,failureSteps,sources,failureDiagnostics,originalConfig.compilerOptions().budget().maxDiagnostics());
        }
    }

    private static RepositoryResolutionOutcome rejected(RepositoryProblem problem,List<ImportSite> sites,
            List<RepositorySearchStep> steps,Map<SourceId,SourceText> sources,List<guru.interlis.diagnostics.Diagnostic> sourceDiagnostics,int maxDiagnostics) {
        var rebased=sites.stream().map(site -> {
            var r=site.nameRange();var source=sources.get(r.source());
            return source == null ? site : new ImportSite(new SourceRange(r.source(),source.revision(),r.startOffset(),r.endOffset()),site.importingModel(),site.importedModel());
        }).toList();
        var diagnostics=new ArrayList<>(RepositoryDiagnostics.rejection(problem,rebased,steps));
        diagnostics.addAll(sourceDiagnostics);
        if (diagnostics.size() > maxDiagnostics) return new RepositoryResolutionOutcome.Cancelled(CancellationReason.RESOURCE_LIMIT);
        return new RepositoryResolutionOutcome.Rejected(List.of(problem),diagnostics,sources,steps);
    }

    private static void collectImportSites(PreparedClosure closure, String model, List<ImportSite> sites) {
        closure.sourceSet().imports().stream().map(ImportBinding::site)
                .filter(site -> site.importedModel().equals(model)).distinct().forEach(sites::add);
    }

    private static LanguageVersion languageOf(SourceId source, Map<SourceId, SyntaxSnapshot> syntax) {
        // The header applies to every model in the description unit.
        return syntax.get(source).root().models().getFirst().languageVersion();
    }

    private static RepositoryProblem.Reason languageConflict(RepositoryResolveOptions options, String model) {
        if (options.modelPins().containsKey(model)) return RepositoryProblem.Reason.PIN_MISMATCH;
        if (options.lock().isPresent()) return RepositoryProblem.Reason.LOCK_MISMATCH;
        return RepositoryProblem.Reason.VERSION_MISMATCH;
    }

    private static boolean matches(ModelSelector.ByName choice, ModelHeader header) {
        return choice.sourceHint().orElseThrow().equals(header.source())
                && choice.modelVersion().orElseThrow().equals(header.modelVersion());
    }

    private static Optional<RepositoryProblem> bindingConflict(SourceInventory inventory, PreparedClosure closure,
            ResolutionRequest request, BiPredicate<ModelSelector.ByName, ModelHeader> visible) {
        var queries = new LinkedHashSet<ModelSelector.ByName>();
        for (var root : request.roots()) {
            if (root instanceof ModelSelector.ByName name) queries.add(request.policy().qualify(name));
        }
        for (var dependency : closure.dependencies()) {
            if (dependency.selector() instanceof ModelSelector.ByName name) {
                queries.add(dependency.importSites().isEmpty() ? name : request.policy().qualify(
                        new ModelSelector.ByName(name.modelName(), Optional.empty(), Optional.empty())));
            }
        }
        var byName = new HashMap<String, List<ModelHeader>>();
        for (var header : inventory.headers()) {
            byName.computeIfAbsent(header.modelName(), ignored -> new ArrayList<>()).add(header);
        }
        for (var query : queries) {
            var candidates = byName.getOrDefault(query.modelName(), List.of());
            var installed = request.policy().select(query, candidates);
            if (installed.stream().allMatch(header -> visible.test(query, header))) continue;
            var selected = request.policy().select(query, candidates.stream()
                    .filter(header -> visible.test(query, header)).toList());
            var sources = java.util.stream.Stream.concat(selected.stream(), installed.stream())
                    .map(ModelHeader::source).distinct().sorted(Comparator.comparing(SourceId::value)).toList();
            return Optional.of(new RepositoryProblem(RepositoryProblem.Reason.AMBIGUOUS,
                    query.modelName(), sources, Optional.empty()));
        }
        return Optional.empty();
    }

    private static boolean compatible(ModelSelector.ByName a, ModelSelector.ByName b) {
        return a.modelName().equals(b.modelName())
                && (a.modelVersion().isEmpty() || b.modelVersion().isEmpty() || a.modelVersion().equals(b.modelVersion()))
                && (a.sourceHint().isEmpty() || b.sourceHint().isEmpty() || a.sourceHint().equals(b.sourceHint()));
    }
    private static SourceUpdate update(SourceId id, String text) {
        return new SourceUpdate(id, new SourceExpectation.Absent(), new SourceChange.Replace(text));
    }
    private static RepositoryResolutionOutcome stale(Workspace workspace, WorkspaceRevision expected) {
        return new RepositoryResolutionOutcome.Stale(expected, workspace.currentRevision());
    }
    private static String schemaLanguage(LanguageVersion language) { return language == LanguageVersion.ILI23 ? "ili2_3" : "ili2_4"; }

    private static void recordSelected(PreparedClosure closure, Set<SourceId> remoteSources,
            Map<String, ModelPin> pins, Map<SourceId, ContentDigest> sourcePins, Optional<ResolutionLock> lock,
            Map<SourceId, LoadedSource> verifiedSources, Map<String, List<ModelPin>> selected) {
        var locations = new ArrayList<ModelLocation>();
        closure.dependencies().forEach(d -> locations.addAll(d.candidates()));
        locations.addAll(closure.rootLocations());
        for (var location : locations) {
            boolean remote = remoteSources.contains(location.source()) || lock.map(l -> l.models().containsKey(location.modelName())).orElse(false);
            var sourcePin = sourcePins.get(location.source());
            var expected = pins.get(location.modelName());
            if (!remote && sourcePin == null && expected == null) continue;
            var text = closure.sourceSet().sources().get(location.source()).text();
            var loaded = verifiedSources.get(location.source());
            var digest = loaded != null && loaded.text().equals(text)
                    ? new ContentDigest("sha256", loaded.byteSha256())
                    : ContentDigest.sha256(text.getBytes(StandardCharsets.UTF_8));
            var pin = new ModelPin(location.modelName(), location.modelVersion().orElse(""), location.source(), digest);
            if (sourcePin != null && !sourcePin.equals(pin.digest())) reject(RepositoryProblem.Reason.PIN_MISMATCH, pin.modelName());
            if (expected != null && !expected.equals(pin)) reject(RepositoryProblem.Reason.PIN_MISMATCH, pin.modelName());
            if (remote && lock.isPresent() && !lock.orElseThrow().models().getOrDefault(pin.modelName(), List.of()).contains(pin))
                reject(RepositoryProblem.Reason.LOCK_MISMATCH, pin.modelName());
            var group = selected.computeIfAbsent(pin.modelName(), ignored -> new ArrayList<>());
            if (!group.contains(pin)) group.add(pin);
        }
    }
    private static void addPin(Map<SourceId, ContentDigest> pins, SourceId id, ContentDigest digest) {
        var previous = pins.putIfAbsent(id, digest);
        if (previous != null && !previous.equals(digest)) reject(RepositoryProblem.Reason.PIN_MISMATCH, "");
    }
    private static void reject(RepositoryProblem.Reason reason, String model) {
        throw new Rejection(new RepositoryProblem(reason, model, List.of(), Optional.empty()));
    }
    private static final class Rejection extends RuntimeException {
        final RepositoryProblem problem;
        Rejection(RepositoryProblem problem) { super(problem.reason().name()); this.problem = problem; }
    }

    private final class VerifiedLoader implements SourceLoader {
        final Map<SourceId, ContentDigest> pins;
        final Optional<ResolutionLock> lock;
        final FetchPolicy policy;
        final CancellationToken token;
        final long maxTotalText;
        long totalText;
        final Map<SourceId, LoadedSource> seen = new LinkedHashMap<>();
        VerifiedLoader(Map<SourceId, ContentDigest> pins, Optional<ResolutionLock> lock, FetchPolicy policy, CancellationToken token,long maxTotalText) {
            this.pins = Map.copyOf(pins); this.lock = lock; this.policy = policy; this.token = token;this.maxTotalText=maxTotalText;
        }
        @Override public LoadedSource load(SourceLocator locator, FetchPolicy ignored, CancellationToken ignoredToken) {
            return load(locator, policy, RepositoryCacheRequest.metadata(), token);
        }
        @Override public LoadedSource load(SourceLocator locator, FetchPolicy ignored, RepositoryCacheRequest request, CancellationToken ignoredToken) {
            Objects.requireNonNull(request, "request");
            token.throwIfCancellationRequested();
            var id = new SourceId(locator.location());
            ContentDigest expected = pins.get(id);
            if (lock.isPresent()) {
                var frozen=lock.orElseThrow();
                var unavailable=frozen.unavailable().get(id);
                if(unavailable!=null) throw new SourceLoadException(unavailable,"locked repository input unavailable",null);
                boolean listed=frozen.indexes().containsKey(id) || frozen.models().values().stream().flatMap(List::stream).anyMatch(p -> p.source().equals(id));
                if(!listed) reject(RepositoryProblem.Reason.LOCK_MISMATCH, "");
            }
            LoadedSource result;
            byte[] bytes;
            ContentDigest digest;
            if (policy.offline() && expected != null) {
                try {
                    var hit = store.lookup(expected);
                    boolean decoded = false;
                    try {
                        var cached = hit.orElseThrow(() -> new SourceLoadException(SourceLoadException.Reason.OFFLINE, "verified content unavailable offline", null));
                        digest = cached.digest();
                        if (!expected.equals(digest)) reject(RepositoryProblem.Reason.PIN_MISMATCH, "");
                        bytes = cached.bytes();
                        if (bytes.length > policy.maxBytes()) throw new SourceLoadException(SourceLoadException.Reason.TOO_LARGE, "cached source exceeds byte limit", null);
                        String text;
                        try { text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString(); }
                        catch (java.nio.charset.CharacterCodingException invalid) { throw new SourceLoadException(SourceLoadException.Reason.INVALID_ENCODING, "invalid cached UTF-8", invalid); }
                        result = new LoadedSource(id, text, digest.value(), "verified-cache");
                        decoded = true;
                    } finally {
                        var event = hit.isPresent() ? RepositoryCacheEvent.OFFLINE_HIT : RepositoryCacheEvent.OFFLINE_MISS;
                        var observation = decoded
                                ? RepositoryCacheObservation.hit(event, id, request, store, expected)
                                : RepositoryCacheObservation.forSource(event, id);
                        observation.publishTo(cacheObserver);
                    }
                } catch (SourceLoadException failure) {
                    throw new Rejection(new RepositoryProblem(RepositoryProblem.Reason.LOAD_FAILURE,"",List.of(),
                            Optional.of(failure.reason()),Optional.of(id),List.of()));
                }
                token.throwIfCancellationRequested();
            } else {
                result = policy.offline() ? loader.loadCached(locator, policy, request, token)
                        : loader.load(locator, policy, request, token);
                token.throwIfCancellationRequested();
                bytes = result.text().getBytes(StandardCharsets.UTF_8);
                digest = ContentDigest.sha256(bytes);
                if (!id.equals(result.sourceId()) || !digest.value().equals(result.byteSha256())) reject(RepositoryProblem.Reason.INVALID_SOURCE, "");
                if (bytes.length > policy.maxBytes()) throw new Rejection(new RepositoryProblem(RepositoryProblem.Reason.LOAD_FAILURE, "", List.of(), Optional.of(SourceLoadException.Reason.TOO_LARGE)));
                if (expected != null && !expected.equals(digest)) reject(lock.isPresent() ? RepositoryProblem.Reason.LOCK_MISMATCH : RepositoryProblem.Reason.PIN_MISMATCH, "");
            }
            if (!seen.containsKey(id)) {
                totalText += result.text().length();
                if (totalText > maxTotalText) throw new OperationCancelledException(CancellationReason.RESOURCE_LIMIT);
            }
            var previous = seen.putIfAbsent(id, result);
            if (previous != null && !previous.byteSha256().equals(result.byteSha256())) reject(RepositoryProblem.Reason.CHANGED_SOURCE, "");
            if (!request.matchesExpectedMd5(bytes)) reject(RepositoryProblem.Reason.PIN_MISMATCH, "");
            boolean loaderPersists = httpLoaderPersists && RoutingSourceLoader.isHttp(locator.location());
            if (!loaderPersists && !result.origin().equals("http-no-store")
                    && (!policy.offline() || (expected == null && store.lookup(digest).isEmpty()))) {
                store.put(new VerifiedContent(id, digest, bytes));
            }
            return result;
        }
    }
}
