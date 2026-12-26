package dev.plexusmodloader.internal.transform.engine;

import dev.plexusmodloader.internal.transform.AccessWidening;
import dev.plexusmodloader.internal.transform.HeadHookResult;
import dev.plexusmodloader.internal.transform.InvokeHookAtHead;
import dev.plexusmodloader.internal.transform.InvokeHookBeforeReturn;
import dev.plexusmodloader.internal.transform.MethodTarget;
import dev.plexusmodloader.internal.transform.MethodTransformAction;
import dev.plexusmodloader.internal.transform.RedirectCall;
import dev.plexusmodloader.internal.transform.TransformFailurePolicy;
import dev.plexusmodloader.internal.transform.TransformProblem;
import dev.plexusmodloader.internal.transform.TransformProblemCode;
import dev.plexusmodloader.internal.transform.TransformRuleDefinition;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.util.CheckClassAdapter;

/**
 * Applies a {@link TransformPlan} to class bytes as classes are loaded. The input array is never
 * modified; a transformed class is returned as a new array.
 *
 * <p>The writer copies the original constant pool and does not recompute frames or max stack.
 * Recomputing frames would require loading other classes from inside class loading, which is a
 * recursion risk (design doc §12.4); the current actions never change stack shape, so it is not
 * needed. Every transformed class is checked structurally with ASM's {@link CheckClassAdapter}
 * before it is handed back.
 */
public final class ClassTransformExecutor {

    private final TransformPlan plan;
    private final Optional<Path> dumpDirectory;
    private final Consumer<TransformReportEntry> transformListener;
    private final Optional<TransformCache> cache;
    private final String engineFingerprint;
    private final List<TransformReportEntry> report = new CopyOnWriteArrayList<>();

    /** Creates an executor without a cache. */
    public ClassTransformExecutor(
            TransformPlan plan, Optional<Path> dumpDirectory, Consumer<TransformReportEntry> transformListener) {
        this(plan, dumpDirectory, transformListener, Optional.empty(), fingerprint("unversioned"));
    }

    /**
     * @param plan the validated plan
     * @param dumpDirectory when present, before/after class files are written there for debugging
     * @param transformListener called once per transformed class, e.g. to log the transformation report
     * @param cache when present, transformed classes are stored and reused across launches
     * @param engineFingerprint identifies the engine build; see {@link #fingerprint(String)}
     */
    public ClassTransformExecutor(
            TransformPlan plan,
            Optional<Path> dumpDirectory,
            Consumer<TransformReportEntry> transformListener,
            Optional<TransformCache> cache,
            String engineFingerprint) {
        this.plan = plan;
        this.dumpDirectory = dumpDirectory;
        this.transformListener = transformListener;
        this.cache = cache;
        this.engineFingerprint = engineFingerprint;
    }

    /**
     * Fingerprint of everything in the engine that can change transformation output: the Plexus Mod Loader
     * version, the engine revision, and the ASM API level and version.
     */
    public static String fingerprint(String plexusVersion) {
        String asmVersion = Optional.ofNullable(ClassReader.class.getPackage().getImplementationVersion())
                .orElse("unknown");
        // engine=2: rules on one method are combined in declared order; access widening.
        // engine=3: extendable constructors; interface fields stay final when made mutable.
        // engine=4: call-site observers (InvokeHookAtCall).
        return "plexus=" + plexusVersion + ";engine=4;asm-api=" + Opcodes.ASM9 + ";asm=" + asmVersion;
    }

    /** Whether the plan has rules or access widenings for {@code internalName}. */
    public boolean hasRulesFor(String internalName) {
        return plan.rulesByClass().containsKey(internalName)
                || plan.wideningsByClass().containsKey(internalName);
    }

    /**
     * Returns the transformed class file, or {@code original} itself when no rule or access widening
     * targets the class.
     *
     * @throws dev.plexusmodloader.internal.transform.TransformException when a planned rule no longer
     *     matches or the result fails verification
     */
    public byte[] transform(String internalName, byte[] original) {
        List<TransformRuleDefinition> rules = plan.rulesByClass().getOrDefault(internalName, List.of());
        List<AccessWidening> widenings = plan.wideningsByClass().getOrDefault(internalName, List.of());
        if (rules.isEmpty() && widenings.isEmpty()) {
            return original;
        }
        TransformCacheKey key = TransformCacheKey.of(internalName, original, rules, widenings, engineFingerprint);
        Optional<byte[]> cached = cache.flatMap(store -> store.get(key));
        if (cached.isPresent()) {
            record(internalName, rules, widenings, original, cached.get(), true);
            return cached.get().clone();
        }
        byte[] transformed = transformUncached(internalName, original, rules, widenings);
        cache.ifPresent(store -> store.put(key, transformed));
        record(internalName, rules, widenings, original, transformed, false);
        return transformed;
    }

    /**
     * The first of two passes for a class that another transformer (a loader bridge's Mixin) changes in between: every
     * rule and access widening except call redirects ({@link RedirectCall}), head hooks that can end the call and hooks
     * before returns ({@link InvokeHookBeforeReturn}), which {@link #transformLate} applies afterwards (ADR-0020). The other transformer then
     * sees each call Plexus Mod Loader redirects as the game has it, so its own injections at that call still find it,
     * and the frames of a method with a hook before its returns as the game has them, so the locals it captures there
     * are the game's.
     */
    public byte[] transformEarly(String internalName, byte[] original) {
        List<TransformRuleDefinition> rules = earlyRules(internalName);
        List<AccessWidening> widenings = plan.wideningsByClass().getOrDefault(internalName, List.of());
        if (rules.isEmpty() && widenings.isEmpty()) {
            return original;
        }
        TransformCacheKey key = TransformCacheKey.of(internalName, original, rules, widenings, engineFingerprint);
        Optional<byte[]> cached = cache.flatMap(store -> store.get(key));
        if (cached.isPresent()) {
            record(internalName, rules, widenings, original, cached.get(), true);
            return cached.get().clone();
        }
        byte[] transformed = transformUncached(internalName, original, rules, widenings);
        cache.ifPresent(store -> store.put(key, transformed));
        record(internalName, rules, widenings, original, transformed, false);
        return transformed;
    }

    /**
     * The second pass: call redirects, head hooks that can end the call and hooks before returns, on the class as the
     * other transformer left it. A redirect whose call is no
     * longer there (the other transformer replaced or moved it, as Mixin's {@code @Redirect} and {@code @WrapOperation}
     * do) is left out and reported to {@code skipped}; the class still loads, and only that rule does not apply to it.
     *
     * <p>Access widenings that make a method extendable apply again in this pass, because a host loader's access
     * transformer in the other stage may make that method {@code final} again (MinecraftForge's {@code public+f} on
     * {@code Ingredient.toNetwork}, ADR-0047); applying them twice changes nothing else.
     *
     * @param skipped receives one message per rule left out
     * @throws dev.plexusmodloader.internal.transform.TransformException when a host rename brings a required rule
     *     into conflict or the result fails verification
     */
    public byte[] transformLate(String internalName, byte[] bytes, Consumer<String> skipped) {
        List<TransformRuleDefinition> rules = lateRules(internalName);
        List<AccessWidening> reopened = lateWidenings(internalName);
        if (rules.isEmpty() && reopened.isEmpty()) {
            return bytes;
        }
        ClassNode classNode = new ClassNode();
        new ClassReader(bytes).accept(classNode, 0);
        Map<MethodNode, List<TransformRuleDefinition>> byMethod = new LinkedHashMap<>();
        for (TransformRuleDefinition rule : rules) {
            Optional<MethodNode> method = ClassTransformPlanner.findMethod(classNode, rule);
            Optional<String> problem = method.isEmpty()
                    ? Optional.of("the method is gone")
                    : MethodActionApplier.checkPrecondition(rule.action(), method.get());
            if (problem.isPresent()) {
                skipped.accept(TransformProblemCode.REDIRECT_TAKEN_BY_OTHER_TRANSFORMER.code() + " rule "
                        + rule.ruleId() + " (" + rule.ownerModId() + ") does not apply"
                        + " to " + internalName + " after another loader's transformer changed it: "
                        + problem.get());
            } else {
                byMethod.computeIfAbsent(method.orElseThrow(), ignored -> new ArrayList<>())
                        .add(rule);
            }
        }
        // An early observer may already be on the method a redirect now matches. Check it too,
        // but never apply or report an early rule a second time.
        for (TransformRuleDefinition early : earlyRules(internalName)) {
            ClassTransformPlanner.findMethod(classNode, early)
                    .map(byMethod::get)
                    .ifPresent(group -> group.add(early));
        }
        List<TransformRuleDefinition> applicable = new ArrayList<>();
        byMethod.forEach((method, group) -> {
            List<TransformRuleDefinition> ordered = orderLateRules(internalName, method, group, skipped);
            ordered.stream().filter(ClassTransformExecutor::late).forEach(applicable::add);
        });
        if (applicable.isEmpty() && reopened.isEmpty()) {
            return bytes;
        }
        // A host's access transformer in the other stage may make such a method final again (Forge's public+f).
        byte[] transformed = transformUncached(internalName, bytes, applicable, reopened);
        record(internalName, applicable, reopened, bytes, transformed, false);
        return transformed;
    }

    private List<TransformRuleDefinition> orderLateRules(
            String owner, MethodNode method, List<TransformRuleDefinition> group, Consumer<String> skipped) {
        // Filtering the plan preserves its order even when the host took a call in the middle
        // of an "after" chain. Only a merge of previously distinct methods needs a new check.
        if (group.stream().map(plan::plannedTarget).distinct().limit(2).count() == 1) {
            return group;
        }
        // Early rules were appended after late ones. Walk the original plan to link surviving
        // neighbours within each method, leaving the order across methods to explicit "after" edges.
        Set<String> surviving = new LinkedHashSet<>();
        group.forEach(rule -> surviving.add(rule.ruleId()));
        Map<MethodTarget, String> last = new LinkedHashMap<>();
        Map<String, String> predecessors = new LinkedHashMap<>();
        for (TransformRuleDefinition rule : plan.rulesByClass().get(owner)) {
            if (surviving.contains(rule.ruleId())) {
                String previous = last.put(plan.plannedTarget(rule), rule.ruleId());
                if (previous != null) {
                    predecessors.put(rule.ruleId(), previous);
                }
            }
        }
        Optional<List<TransformRuleDefinition>> order = ClassTransformPlanner.declaredOrder(group, predecessors);
        Optional<String> conflict = ClassTransformPlanner.combinationProblem(group, order.isPresent());
        if (conflict.isEmpty()) {
            return order.orElseThrow();
        }
        String reason =
                "after host transformation of " + owner + "." + method.name + method.desc + ": " + conflict.get();
        for (TransformRuleDefinition rule : group) {
            if (!late(rule)) {
                continue;
            }
            if (rule.failurePolicy() == TransformFailurePolicy.ABORT_STARTUP) {
                throw failure(TransformProblemCode.CONFLICTING_RULES, rule, reason);
            }
            skipped.accept(new TransformProblem(TransformProblemCode.CONFLICTING_RULES, rule, reason).toString());
        }
        return List.of();
    }

    /**
     * The widenings that make a method of {@code internalName} extendable, which {@link #transformLate} applies again.
     */
    private List<AccessWidening> lateWidenings(String internalName) {
        return plan.wideningsByClass().getOrDefault(internalName, List.of()).stream()
                .filter(widening -> widening.kind() == AccessWidening.Kind.METHOD
                        && widening.access().contains(AccessWidening.Access.EXTENDABLE))
                .toList();
    }

    private List<TransformRuleDefinition> earlyRules(String internalName) {
        return plan.rulesByClass().getOrDefault(internalName, List.of()).stream()
                .filter(rule -> !late(rule))
                .toList();
    }

    private List<TransformRuleDefinition> lateRules(String internalName) {
        return plan.rulesByClass().getOrDefault(internalName, List.of()).stream()
                .filter(ClassTransformExecutor::late)
                .toList();
    }

    /**
     * Call redirects, head hooks that can end the call, and hooks before each return: such a hook loads {@code this} and the parameters at every return,
     * so the method's frames must hold them there ({@link ParameterFrames}), and the other transformer reads locals
     * from those frames (Mixin 0.8.7's {@code Locals}): Apoli's {@code ServerPlayerInteractionManagerMixin} captures
     * {@code ServerPlayerGameMode.destroyBlock}'s locals at its last return on 1.20.1, where the obfuscator's full frame
     * holds no locals and Mixin keeps the ones stored before it; with {@code this} and the parameter in that frame,
     * Mixin dropped them ("LVT ... has incompatible changes").
     */
    private static boolean late(TransformRuleDefinition rule) {
        return switch (rule.action()) {
            case RedirectCall redirect -> true;
            case InvokeHookBeforeReturn hook -> true;
            // A head hook that can end the call adds a return the game does not have, and the other transformer counts
            // returns (Mixin's @At("RETURN", ordinal = 4) in Apoli's ServerPlayerInteractionManagerMixin found
            // destroyBlock's fourth return instead of its last one on 1.20.1).
            case InvokeHookAtHead hook -> hook.result() != HeadHookResult.CONTINUE;
            default -> false;
        };
    }

    /**
     * Returns what {@link #transformEarly} would return, for a class that is only being read, not defined (a loader's
     * own transformer inspecting targets and supertypes). Nothing is reported, logged or dumped; the cache is
     * used as by {@link #transformEarly}.
     */
    public byte[] inspect(String internalName, byte[] original) {
        List<TransformRuleDefinition> rules = earlyRules(internalName);
        List<AccessWidening> widenings = plan.wideningsByClass().getOrDefault(internalName, List.of());
        if (rules.isEmpty() && widenings.isEmpty()) {
            return original;
        }
        TransformCacheKey key = TransformCacheKey.of(internalName, original, rules, widenings, engineFingerprint);
        Optional<byte[]> cached = cache.flatMap(store -> store.get(key));
        if (cached.isPresent()) {
            return cached.get().clone();
        }
        byte[] transformed = transformUncached(internalName, original, rules, widenings);
        cache.ifPresent(store -> store.put(key, transformed));
        return transformed;
    }

    private void record(
            String internalName,
            List<TransformRuleDefinition> rules,
            List<AccessWidening> widenings,
            byte[] original,
            byte[] transformed,
            boolean fromCache) {
        List<String> applied = new ArrayList<>();
        rules.forEach(rule -> applied.add(rule.ruleId()));
        widenings.stream()
                .map(widening -> "access widening by " + widening.ownerModId())
                .distinct()
                .forEach(applied::add);
        Set<String> owners = new LinkedHashSet<>();
        rules.forEach(rule -> owners.add(rule.ownerModId()));
        widenings.forEach(widening -> owners.add(widening.ownerModId()));
        TransformReportEntry entry = new TransformReportEntry(
                internalName, applied, sha256(original), sha256(transformed), fromCache, List.copyOf(owners));
        report.add(entry);
        transformListener.accept(entry);
        dumpDirectory.ifPresent(directory -> dump(directory, internalName, original, transformed));
    }

    private static byte[] transformUncached(
            String internalName, byte[] original, List<TransformRuleDefinition> rules, List<AccessWidening> widenings) {
        ClassReader reader = new ClassReader(original);
        ClassNode classNode = new ClassNode();
        reader.accept(classNode, 0);
        // Rules are in plan order; those on one method are applied together, after every
        // precondition was checked on the untouched method.
        Map<MethodNode, List<MethodTransformAction>> byMethod = new LinkedHashMap<>();
        for (TransformRuleDefinition rule : rules) {
            MethodNode method = ClassTransformPlanner.findMethod(classNode, rule)
                    .orElseThrow(() -> failure(
                            TransformProblemCode.TARGET_METHOD_NOT_FOUND,
                            rule,
                            "method disappeared between planning and class loading"));
            Optional<String> preconditionFailure = MethodActionApplier.checkPrecondition(rule.action(), method);
            if (preconditionFailure.isPresent()) {
                throw failure(TransformProblemCode.PRECONDITION_FAILED, rule, preconditionFailure.get());
            }
            byMethod.computeIfAbsent(method, ignored -> new ArrayList<>()).add(rule.action());
        }
        byMethod.forEach((method, actions) -> {
            // The obfuscated game's frames drop dead parameters; a hook before a return loads them (ParameterFrames).
            // The other actions load them only where the method starts or take their values from the stack.
            if (actions.stream().anyMatch(InvokeHookBeforeReturn.class::isInstance)) {
                ParameterFrames.keepParameters(internalName, method);
            }
            MethodActionApplier.applyInOrder(actions, internalName, method);
        });
        if (!widenings.isEmpty()) {
            for (AccessWidening widening : widenings) {
                Optional<String> missing = AccessWideningApplier.checkTarget(widening, classNode);
                if (missing.isPresent()) {
                    throw new dev.plexusmodloader.internal.transform.TransformException(
                            new dev.plexusmodloader.internal.transform.AccessWideningProblem(
                                    TransformProblemCode.ACCESS_TARGET_NOT_FOUND,
                                    widening,
                                    missing.get() + " (it disappeared between planning and class loading)"));
                }
            }
            AccessWideningApplier.apply(classNode, widenings);
        }
        ClassWriter writer = new ClassWriter(reader, 0);
        classNode.accept(writer);
        byte[] transformed = writer.toByteArray();
        try {
            new ClassReader(transformed).accept(new CheckClassAdapter(new ClassWriter(0), false), 0);
        } catch (RuntimeException verificationError) {
            throw new dev.plexusmodloader.internal.transform.TransformException(
                    new TransformProblem(
                            TransformProblemCode.VERIFICATION_FAILED,
                            rules.getFirst(),
                            "transformed " + internalName + " failed verification: " + verificationError.getMessage()),
                    verificationError);
        }
        return transformed;
    }

    /** Classes transformed so far, in load order. */
    public List<TransformReportEntry> report() {
        return List.copyOf(report);
    }

    private static dev.plexusmodloader.internal.transform.TransformException failure(
            TransformProblemCode code, TransformRuleDefinition rule, String message) {
        return new dev.plexusmodloader.internal.transform.TransformException(new TransformProblem(code, rule, message));
    }

    private static void dump(Path directory, String internalName, byte[] original, byte[] transformed) {
        try {
            Path before = directory.resolve("before").resolve(internalName + ".class");
            Path after = directory.resolve("after").resolve(internalName + ".class");
            Files.createDirectories(before.getParent());
            Files.createDirectories(after.getParent());
            Files.write(before, original);
            Files.write(after, transformed);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to write transformation dump for " + internalName, e);
        }
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
