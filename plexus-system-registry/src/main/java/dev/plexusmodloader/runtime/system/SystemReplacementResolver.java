package dev.plexusmodloader.runtime.system;

import dev.plexusmodloader.api.system.SystemId;
import dev.plexusmodloader.runtime.metadata.ModMetadata;
import dev.plexusmodloader.runtime.metadata.SystemExtensionDeclaration;
import dev.plexusmodloader.runtime.metadata.SystemReplacementDeclaration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Decides, before any mod code runs, which provider is active at every system point and in which order the point's
 * extensions run (design doc §4.4, §11 steps 8–9, ADR-0006, ADR-0056).
 *
 * <p>Replacements, per point:
 *
 * <ol>
 *   <li>No replacement declared — Plexus Mod Loader's default provider.
 *   <li>Exactly one replacement — that provider. A {@code replacesSystems} entry without {@code point} counts as a
 *       replacement of every point of the system.
 *   <li>Several replacements — the one marked {@code "override": true} wins, but only if its mod depends (directly
 *       or transitively) on every other replacing mod. Anything else is a conflict; Plexus Mod Loader never guesses.
 * </ol>
 *
 * <p>Extensions, per point: any number of mods may extend a point and they never conflict. Their order follows the
 * {@code before} and {@code after} mod IDs they declare, then mod dependencies (a mod's dependencies first), then
 * mod ID; one mod's extensions keep their declaration order. A cycle in {@code before}/{@code after} is reported.
 */
public final class SystemReplacementResolver {

    /**
     * The chosen replacement at one point.
     *
     * @param systemId the system
     * @param point the point
     * @param modId mod that provides the replacement
     * @param providerClass the provider class name
     * @param overriddenModIds mods whose replacement for the same point was overridden
     * @param wholeSystem whether the winning entry replaces the whole system rather than this point alone
     */
    public record SelectedReplacement(
            SystemId systemId,
            String point,
            String modId,
            String providerClass,
            List<String> overriddenModIds,
            boolean wholeSystem) {
        public SelectedReplacement {
            overriddenModIds = List.copyOf(overriddenModIds);
        }
    }

    /**
     * One extension at one point, in call order.
     *
     * @param point the extended point
     * @param modId mod that declared the extension
     * @param extensionClass the extension class name
     */
    public record SelectedExtension(SystemPointId point, String modId, String extensionClass) {}

    /**
     * Outcome of resolution.
     *
     * @param replacements chosen replacement per point; points absent here use the default
     * @param extensions extensions per point in call order; points absent here have none
     * @param problems every problem found
     */
    public record Result(
            Map<SystemPointId, SelectedReplacement> replacements,
            Map<SystemPointId, List<SelectedExtension>> extensions,
            List<String> problems) {
        public Result {
            replacements = Map.copyOf(replacements);
            Map<SystemPointId, List<SelectedExtension>> copy = new LinkedHashMap<>();
            extensions.forEach((point, list) -> copy.put(point, List.copyOf(list)));
            extensions = Map.copyOf(copy);
            problems = List.copyOf(problems);
        }

        /** Replacements only, as before extensions existed. */
        public Result(Map<SystemPointId, SelectedReplacement> replacements, List<String> problems) {
            this(replacements, Map.of(), problems);
        }

        /** Number of extensions over all points. */
        public int extensionCount() {
            return extensions.values().stream().mapToInt(List::size).sum();
        }
    }

    private record Candidate(ModMetadata mod, SystemReplacementDeclaration declaration) {}

    private record ExtensionCandidate(ModMetadata mod, SystemExtensionDeclaration declaration) {}

    /** Resolves the replacements and extensions declared by {@code mods} against {@code definitions}. */
    public Result resolve(List<ModMetadata> mods, List<SystemDefinition<?>> definitions) {
        Map<SystemId, SystemDefinition<?>> byId = new LinkedHashMap<>();
        definitions.forEach(definition -> byId.put(definition.id(), definition));
        Map<String, ModMetadata> modsById = new LinkedHashMap<>();
        mods.forEach(mod -> modsById.put(mod.id().value(), mod));

        List<String> problems = new ArrayList<>();
        Map<SystemPointId, SelectedReplacement> selected = resolveReplacements(mods, byId, modsById, problems);
        Map<SystemPointId, List<SelectedExtension>> extensions = resolveExtensions(mods, byId, modsById, problems);
        return new Result(selected, extensions, problems);
    }

    private static Map<SystemPointId, SelectedReplacement> resolveReplacements(
            List<ModMetadata> mods,
            Map<SystemId, SystemDefinition<?>> byId,
            Map<String, ModMetadata> modsById,
            List<String> problems) {
        Map<SystemPointId, List<Candidate>> candidates = new LinkedHashMap<>();
        for (ModMetadata mod : mods) {
            for (SystemReplacementDeclaration declaration : mod.replacesSystems()) {
                SystemId systemId = new SystemId(declaration.systemId());
                SystemDefinition<?> definition = byId.get(systemId);
                if (definition == null) {
                    problems.add(problem(
                            SystemProblemCode.UNKNOWN_SYSTEM,
                            mod,
                            "replaces unknown system " + systemId + "; known systems: " + byId.keySet()));
                } else if (!definition.replaceable()) {
                    problems.add(problem(
                            SystemProblemCode.NOT_REPLACEABLE, mod, "system " + systemId + " cannot be replaced"));
                } else if (!declaration.wholeSystem()
                        && definition.point(declaration.point()).isEmpty()) {
                    problems.add(unknownPoint(mod, "replaces", definition, declaration.point()));
                } else {
                    for (SystemPointDefinition<?, ?> point : definition.points()) {
                        if (declaration.wholeSystem() || point.name().equals(declaration.point())) {
                            candidates
                                    .computeIfAbsent(new SystemPointId(systemId, point.name()), id -> new ArrayList<>())
                                    .add(new Candidate(mod, declaration));
                        }
                    }
                }
            }
        }

        Map<SystemPointId, SelectedReplacement> selected = new LinkedHashMap<>();
        for (Map.Entry<SystemPointId, List<Candidate>> entry : candidates.entrySet()) {
            SystemPointId point = entry.getKey();
            String location = location(byId.get(point.system()), point);
            List<Candidate> contenders = entry.getValue();
            List<String> ids = contenders.stream()
                    .map(candidate -> candidate.mod().id().value())
                    .toList();
            Set<String> repeated = repeated(ids);
            if (!repeated.isEmpty()) {
                problems.add(SystemProblemCode.CONFLICTING_REPLACEMENTS.code() + " " + location + ": mods "
                        + repeated + " declare more than one replacement for it. Keep one replacesSystems entry "
                        + "per mod for each point.");
                continue;
            }
            if (contenders.size() == 1) {
                selected.put(point, selection(point, contenders.getFirst(), List.of()));
                continue;
            }
            Optional<Candidate> winner = overridingWinner(contenders, modsById);
            if (winner.isPresent()) {
                List<String> overridden = contenders.stream()
                        .filter(candidate -> candidate != winner.get())
                        .map(candidate -> candidate.mod().id().value())
                        .toList();
                selected.put(point, selection(point, winner.get(), overridden));
                continue;
            }
            for (Candidate candidate : contenders) {
                if (candidate.declaration().override()) {
                    problems.add(problem(
                            SystemProblemCode.INVALID_OVERRIDE,
                            candidate.mod(),
                            "declares override for " + describe(byId.get(point.system()), point)
                                    + " but does not depend on every other replacing mod " + ids));
                }
            }
            problems.add(SystemProblemCode.CONFLICTING_REPLACEMENTS.code() + " " + location + ": mods " + ids
                    + " all replace it. Remove all but one, or let one mod depend on the others and set "
                    + "\"override\": true in its replacesSystems entry.");
        }
        return selected;
    }

    private static Map<SystemPointId, List<SelectedExtension>> resolveExtensions(
            List<ModMetadata> mods,
            Map<SystemId, SystemDefinition<?>> byId,
            Map<String, ModMetadata> modsById,
            List<String> problems) {
        Map<SystemPointId, List<ExtensionCandidate>> candidates = new LinkedHashMap<>();
        for (ModMetadata mod : mods) {
            for (SystemExtensionDeclaration declaration : mod.extendsSystems()) {
                SystemId systemId = new SystemId(declaration.systemId());
                SystemDefinition<?> definition = byId.get(systemId);
                if (definition == null) {
                    problems.add(problem(
                            SystemProblemCode.UNKNOWN_SYSTEM,
                            mod,
                            "extends unknown system " + systemId + "; known systems: " + byId.keySet()));
                    continue;
                }
                Optional<SystemPointDefinition<?, ?>> point = definition.point(declaration.point());
                if (point.isEmpty()) {
                    problems.add(unknownPoint(mod, "extends", definition, declaration.point()));
                } else if (!point.get().extendable()) {
                    problems.add(problem(
                            SystemProblemCode.NOT_EXTENDABLE,
                            mod,
                            "point " + declaration.point() + " of system " + systemId + " accepts no extensions"));
                } else {
                    candidates
                            .computeIfAbsent(new SystemPointId(systemId, declaration.point()), id -> new ArrayList<>())
                            .add(new ExtensionCandidate(mod, declaration));
                }
            }
        }
        Map<SystemPointId, List<SelectedExtension>> ordered = new LinkedHashMap<>();
        for (Map.Entry<SystemPointId, List<ExtensionCandidate>> entry : candidates.entrySet()) {
            order(entry.getKey(), entry.getValue(), modsById, problems)
                    .ifPresent(list -> ordered.put(entry.getKey(), list));
        }
        return ordered;
    }

    /** Orders one point's extensions, or reports a cycle in their before/after constraints. */
    private static Optional<List<SelectedExtension>> order(
            SystemPointId point,
            List<ExtensionCandidate> candidates,
            Map<String, ModMetadata> modsById,
            List<String> problems) {
        Map<String, List<ExtensionCandidate>> byMod = new LinkedHashMap<>();
        candidates.forEach(
                candidate -> byMod.computeIfAbsent(candidate.mod().id().value(), id -> new ArrayList<>())
                        .add(candidate));
        Set<String> modIds = byMod.keySet();

        // Hard edges from before/after, only between mods that extend this point.
        Map<String, Set<String>> successors = new HashMap<>();
        modIds.forEach(id -> successors.put(id, new TreeSet<>()));
        for (ExtensionCandidate candidate : candidates) {
            String self = candidate.mod().id().value();
            for (String later : candidate.declaration().before()) {
                if (modIds.contains(later) && !later.equals(self)) {
                    successors.get(self).add(later);
                }
            }
            for (String earlier : candidate.declaration().after()) {
                if (modIds.contains(earlier) && !earlier.equals(self)) {
                    successors.get(earlier).add(self);
                }
            }
        }
        Map<String, Integer> rank = dependencyRank(modIds, modsById);
        List<String> modOrder = topologicalOrder(modIds, successors, Comparator.comparing(rank::get));
        if (modOrder.size() < modIds.size()) {
            Set<String> cyclic = new TreeSet<>(modIds);
            modOrder.forEach(cyclic::remove);
            problems.add(SystemProblemCode.EXTENSION_ORDER_CYCLE.code() + " system=" + point.system() + " point="
                    + point.point() + ": the before/after constraints of mods " + cyclic + " form a cycle. Remove one"
                    + " of them.");
            return Optional.empty();
        }
        List<SelectedExtension> result = new ArrayList<>();
        for (String modId : modOrder) {
            for (ExtensionCandidate candidate : byMod.get(modId)) {
                result.add(new SelectedExtension(
                        point, modId, candidate.declaration().extensionClass()));
            }
        }
        return Optional.of(result);
    }

    /**
     * Ranks mods so that each mod's dependencies come first, ties broken by mod ID. The result does not depend on the
     * order mods were discovered in.
     */
    private static Map<String, Integer> dependencyRank(Set<String> modIds, Map<String, ModMetadata> modsById) {
        Map<String, Set<String>> successors = new HashMap<>();
        modIds.forEach(id -> successors.put(id, new TreeSet<>()));
        for (String id : modIds) {
            for (String dependency : transitiveDependencies(modsById.get(id), modsById)) {
                if (modIds.contains(dependency) && !dependency.equals(id)) {
                    successors.get(dependency).add(id);
                }
            }
        }
        List<String> order = topologicalOrder(modIds, successors, Comparator.naturalOrder());
        // Dependency cycles are rejected before this phase; any mod left over still gets a stable rank by ID.
        Set<String> rest = new TreeSet<>(modIds);
        order.forEach(rest::remove);
        List<String> all = new ArrayList<>(order);
        all.addAll(rest);
        Map<String, Integer> rank = new HashMap<>();
        for (int i = 0; i < all.size(); i++) {
            rank.put(all.get(i), i);
        }
        return rank;
    }

    /** Kahn's algorithm, taking the smallest ready node first; stops early when the rest forms a cycle. */
    private static List<String> topologicalOrder(
            Set<String> nodes, Map<String, Set<String>> successors, Comparator<String> priority) {
        Map<String, Integer> incoming = new HashMap<>();
        nodes.forEach(node -> incoming.put(node, 0));
        successors.values().forEach(next -> next.forEach(node -> incoming.merge(node, 1, Integer::sum)));
        TreeSet<String> ready = new TreeSet<>(priority.thenComparing(Comparator.naturalOrder()));
        nodes.stream().filter(node -> incoming.get(node) == 0).forEach(ready::add);
        List<String> order = new ArrayList<>();
        while (!ready.isEmpty()) {
            String node = ready.pollFirst();
            order.add(node);
            for (String next : successors.get(node)) {
                if (incoming.merge(next, -1, Integer::sum) == 0) {
                    ready.add(next);
                }
            }
        }
        return order;
    }

    private static Set<String> repeated(List<String> ids) {
        Set<String> seen = new HashSet<>();
        Set<String> repeated = new LinkedHashSet<>();
        for (String id : ids) {
            if (!seen.add(id)) {
                repeated.add(id);
            }
        }
        return repeated;
    }

    private static Optional<Candidate> overridingWinner(List<Candidate> contenders, Map<String, ModMetadata> modsById) {
        List<Candidate> winners = new ArrayList<>();
        for (Candidate candidate : contenders) {
            if (!candidate.declaration().override()) {
                continue;
            }
            Set<String> reachable = transitiveDependencies(candidate.mod(), modsById);
            boolean dependsOnAllOthers = contenders.stream()
                    .filter(other -> other != candidate)
                    .allMatch(other -> reachable.contains(other.mod().id().value()));
            if (dependsOnAllOthers) {
                winners.add(candidate);
            }
        }
        return winners.size() == 1 ? Optional.of(winners.getFirst()) : Optional.empty();
    }

    private static Set<String> transitiveDependencies(ModMetadata mod, Map<String, ModMetadata> modsById) {
        Set<String> seen = new HashSet<>();
        Deque<String> pending = new ArrayDeque<>(mod.depends().keySet());
        while (!pending.isEmpty()) {
            String id = pending.pop();
            if (seen.add(id) && modsById.containsKey(id)) {
                pending.addAll(modsById.get(id).depends().keySet());
            }
        }
        return seen;
    }

    private static SelectedReplacement selection(SystemPointId point, Candidate candidate, List<String> overridden) {
        return new SelectedReplacement(
                point.system(),
                point.point(),
                candidate.mod().id().value(),
                candidate.declaration().providerClass(),
                overridden,
                candidate.declaration().wholeSystem());
    }

    /** {@code system=<id>}, plus the point when the system has more than one. */
    private static String location(SystemDefinition<?> definition, SystemPointId point) {
        return definition.singlePoint()
                ? "system=" + point.system()
                : "system=" + point.system() + " point=" + point.point();
    }

    private static String describe(SystemDefinition<?> definition, SystemPointId point) {
        return definition.singlePoint() ? point.system().toString() : point.toString();
    }

    private static String unknownPoint(ModMetadata mod, String verb, SystemDefinition<?> definition, String point) {
        return problem(
                SystemProblemCode.UNKNOWN_POINT,
                mod,
                verb + " unknown point " + point + " of system " + definition.id() + "; its points: "
                        + definition.points().stream()
                                .map(SystemPointDefinition::name)
                                .toList());
    }

    private static String problem(SystemProblemCode code, ModMetadata mod, String message) {
        return code.code() + " mod=" + mod.id() + ": " + message;
    }
}
