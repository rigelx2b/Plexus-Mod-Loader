package dev.plexusmodloader.internal.transform.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.internal.transform.AccessWidening;
import dev.plexusmodloader.internal.transform.AccessWidening.Access;
import dev.plexusmodloader.internal.transform.AccessWidening.Kind;
import dev.plexusmodloader.internal.transform.AccessWideningProblem;
import dev.plexusmodloader.internal.transform.HeadHookResult;
import dev.plexusmodloader.internal.transform.InvokeHookAtCall;
import dev.plexusmodloader.internal.transform.InvokeHookAtHead;
import dev.plexusmodloader.internal.transform.InvokeHookBeforeReturn;
import dev.plexusmodloader.internal.transform.MethodTarget;
import dev.plexusmodloader.internal.transform.MethodTransformAction;
import dev.plexusmodloader.internal.transform.RedirectCall;
import dev.plexusmodloader.internal.transform.ReplaceReturnedStringConstant;
import dev.plexusmodloader.internal.transform.TransformException;
import dev.plexusmodloader.internal.transform.TransformFailurePolicy;
import dev.plexusmodloader.internal.transform.TransformProblem;
import dev.plexusmodloader.internal.transform.TransformProblemCode;
import dev.plexusmodloader.internal.transform.TransformRuleDefinition;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Call-site redirects, rules combined on one method in declared order, and access widening, applied
 * to a javac-compiled class that is then loaded and run, so the JVM verifier checks every result.
 */
class CallSiteAndAccessTest {

    private static final String FIXTURE = "dev/plexusmodloader/internal/transform/engine/fixture/";
    private static final String TARGET = FIXTURE + "CallSiteTarget";
    private static final String HOOKS = FIXTURE + "CallSiteTargetHooks";
    private static final String VISIT = "(Ljava/lang/String;)Ljava/lang/String;";
    private static final String OVERLOAD = "(Ljava/lang/String;)Ljava/lang/CharSequence;";
    private static final MethodTarget ABS = new MethodTarget("java/lang/Math", "abs", "(I)I");
    private static final MethodTarget TRIM = new MethodTarget("java/lang/String", "trim", "()Ljava/lang/String;");
    private static final MethodTarget APPEND =
            new MethodTarget("java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;");
    private static final MethodTarget CLEAR = new MethodTarget("java/util/List", "clear", "()V");
    private static final MethodTarget UPPER =
            new MethodTarget("java/lang/String", "toUpperCase", "()Ljava/lang/String;");

    @Test
    void redirectReplacesEveryOrOneStaticCall() throws Exception {
        Class<?> all = load(
                plan(rule("test:abs_all", "twice", "(I)I", new RedirectCall(ABS, RedirectCall.ALL, HOOKS, "abs"))));
        assertEquals(1003 + 1030, all.getMethod("twice", int.class).invoke(null, -3));

        Class<?> second = load(plan(rule("test:abs_second", "twice", "(I)I", new RedirectCall(ABS, 1, HOOKS, "abs"))));
        assertEquals(3 + 1030, second.getMethod("twice", int.class).invoke(null, -3));
    }

    @Test
    void redirectPassesTheReceiverOfAVirtualCall() throws Exception {
        Class<?> type =
                load(plan(rule("test:trim", "greet", VISIT, new RedirectCall(TRIM, RedirectCall.ALL, HOOKS, "trim"))));
        Object target = type.getConstructor().newInstance();

        assertEquals("hi  x!", type.getMethod("greet", String.class).invoke(target, " x "));
    }

    /**
     * ADR-0051 141: with method references, the {@code String::trim} handles of a lambda go to the hook too, and
     * {@code LambdaMetafactory} links the hook in their place, unbound and bound; without them the method has nothing
     * to redirect.
     */
    @Test
    void redirectWithMethodReferencesReplacesTheHandlesOfLambdas() throws Exception {
        String target = FIXTURE + "MethodReferenceTarget";
        MethodTarget trimmed = new MethodTarget(target, "trimmed", VISIT);
        TransformPlan plan = plan(new TransformRuleDefinition(
                "test:trim_references",
                "test",
                "26.2",
                EnumSet.allOf(GameSide.class),
                trimmed,
                new RedirectCall(TRIM, RedirectCall.ALL, HOOKS, "trim", true),
                TransformFailurePolicy.ABORT_STARTUP));
        assertEquals(List.of(), plan.rejected());

        Class<?> type = load(plan, target);

        assertEquals("x!|x!", type.getMethod("trimmed", String.class).invoke(null, " x "));

        TransformPlan callsOnly = plan(new TransformRuleDefinition(
                "test:trim_calls",
                "test",
                "26.2",
                EnumSet.allOf(GameSide.class),
                trimmed,
                new RedirectCall(TRIM, RedirectCall.ALL, HOOKS, "trim"),
                TransformFailurePolicy.ABORT_STARTUP));
        assertEquals(
                List.of(TransformProblemCode.PRECONDITION_FAILED),
                callsOnly.rejected().stream().map(TransformProblem::code).toList());
        assertThrows(IllegalArgumentException.class, () -> new RedirectCall(TRIM, 0, HOOKS, "trim", true));
    }

    @Test
    void redirectWithoutAMatchingCallIsRejected() {
        TransformPlan plan = plan(
                rule("test:none", "greet", VISIT, new RedirectCall(ABS, RedirectCall.ALL, HOOKS, "abs")),
                rule("test:too_far", "twice", "(I)I", new RedirectCall(ABS, 2, HOOKS, "abs")));

        assertEquals(
                List.of(TransformProblemCode.PRECONDITION_FAILED, TransformProblemCode.PRECONDITION_FAILED),
                plan.rejected().stream().map(TransformProblem::code).toList());
        assertTrue(plan.rejected().get(0).message().contains("never calls java/lang/Math.abs(I)I"));
        assertTrue(plan.rejected().get(1).message().contains("only 2 such call(s)"));
    }

    @Test
    void orderedRulesOnOneMethodRunInDeclaredOrder() throws Exception {
        // Listed out of order on purpose: "after" decides.
        TransformPlan plan = plan(
                rule(
                        "test:return_second",
                        VISIT,
                        new InvokeHookBeforeReturn(HOOKS, "visitReturnSecond"),
                        "test:return_first"),
                rule("test:head_second", VISIT, head("visitHeadSecond"), "test:head_first"),
                rule(
                        "test:shout",
                        VISIT,
                        new RedirectCall(UPPER, RedirectCall.ALL, HOOKS, "shout"),
                        "test:head_second"),
                rule("test:return_first", VISIT, new InvokeHookBeforeReturn(HOOKS, "visitReturnFirst"), "test:shout"),
                rule("test:head_first", VISIT, head("visitHeadFirst")));
        assertEquals(List.of(), plan.rejected());
        assertEquals(
                List.of("test:head_first", "test:head_second", "test:shout", "test:return_first", "test:return_second"),
                plan.rulesByClass().get(TARGET).stream()
                        .map(TransformRuleDefinition::ruleId)
                        .toList());

        Class<?> type = load(plan);
        Object target = type.getConstructor().newInstance();

        assertEquals("X?12", type.getMethod("visit", String.class).invoke(target, "x"));
        assertEquals(
                List.of("head1", "head2", "body:x", "return1", "return2"),
                type.getField("log").get(target));
    }

    @Test
    void rulesOnOneMethodWithoutOneOrderAreRejectedTogether() {
        TransformPlan unordered =
                plan(rule("test:a", VISIT, head("visitHeadFirst")), rule("test:b", VISIT, head("visitHeadSecond")));
        TransformPlan cycle = plan(
                rule("test:a", VISIT, head("visitHeadFirst"), "test:b"),
                rule("test:b", VISIT, head("visitHeadSecond"), "test:a"));

        for (TransformPlan plan : List.of(unordered, cycle)) {
            assertEquals(
                    List.of(TransformProblemCode.CONFLICTING_RULES, TransformProblemCode.CONFLICTING_RULES),
                    plan.rejected().stream().map(TransformProblem::code).toList());
            assertTrue(plan.rejected().getFirst().message().contains("declare an order"));
            assertEquals(0, plan.acceptedRuleCount());
        }
    }

    @Test
    void originalAndRenamedDescriptorsShareConflictAndOrderChecks() {
        TransformRuleDefinition original = rule(
                "test:original",
                "greet",
                "(Lexample/Original;)Ljava/lang/String;",
                new RedirectCall(TRIM, RedirectCall.ALL, HOOKS, "trim", false, Optional.of(VISIT)));
        TransformRuleDefinition renamed =
                rule("test:renamed", "greet", VISIT, new RedirectCall(TRIM, RedirectCall.ALL, HOOKS, "trim"));

        assertEquals(1, plan(original).acceptedRuleCount());
        assertEquals(1, plan(renamed).acceptedRuleCount());
        TransformPlan conflict = plan(original, renamed);
        assertEquals(0, conflict.acceptedRuleCount());
        assertEquals(
                List.of(TransformProblemCode.CONFLICTING_RULES, TransformProblemCode.CONFLICTING_RULES),
                conflict.rejected().stream().map(TransformProblem::code).toList());
        assertTrue(conflict.rejected().getFirst().message().contains("both redirect calls"));

        TransformRuleDefinition append = rule(
                "test:append",
                "greet",
                VISIT,
                new InvokeHookAtCall(APPEND, 0, InvokeHookAtCall.Timing.BEFORE, HOOKS, "seeAppend"),
                "test:original");
        TransformPlan ordered = plan(append, original);
        assertEquals(List.of(), ordered.rejected());
        assertEquals(List.of(original, append), ordered.rulesByClass().get(TARGET));
    }

    @Test
    void latePassKeepsPlannedOrderWhenTheHostTakesTheMiddleCallAcrossDescriptors() {
        byte[] original = visitWithTrim(false);
        TransformRuleDefinition first = visitRedirect(OVERLOAD, "test:first");
        TransformRuleDefinition middle = rule(
                "test:middle",
                "(Lexample/Original;)Ljava/lang/String;",
                new RedirectCall(TRIM, RedirectCall.ALL, HOOKS, "trim", false, Optional.of(VISIT)),
                "test:first");
        TransformRuleDefinition last =
                rule("test:last", VISIT, new InvokeHookBeforeReturn(HOOKS, "visitReturnFirst"), "test:middle");
        TransformPlan plan = new ClassTransformPlanner()
                .plan(List.of(last, middle, first), "26.2", GameSide.CLIENT, name -> Optional.of(original));
        assertEquals(List.of(first, middle, last), plan.rulesByClass().get(TARGET));
        ClassTransformExecutor executor = new ClassTransformExecutor(plan, Optional.empty(), entry -> {});
        List<String> skipped = new ArrayList<>();

        byte[] late = executor.transformLate(TARGET, bytes(TARGET), skipped::add);

        assertEquals(1, skipped.size());
        assertTrue(skipped.getFirst().startsWith("PLEXUS-TRANSFORM-011 rule test:middle"));
        assertEquals(
                List.of("test:first", "test:last"), executor.report().getFirst().appliedRuleIds());
        assertTrue(calls(late).contains("visit: " + HOOKS + ".shout"));
        assertTrue(calls(late).contains("visit: " + HOOKS + ".visitReturnFirst"));
    }

    @Test
    void lateMergeKeepsTheOrderAcrossATakenRedirectWhenAnotherOverloadJoins() {
        byte[] original = visitWithTrim(true);
        TransformRuleDefinition first = rule("test:a", VISIT, new InvokeHookBeforeReturn(HOOKS, "visitReturnFirst"));
        TransformRuleDefinition middle =
                rule("test:b", VISIT, new RedirectCall(TRIM, RedirectCall.ALL, HOOKS, "trim"), "test:a");
        TransformRuleDefinition last =
                rule("test:c", VISIT, new InvokeHookBeforeReturn(HOOKS, "visitReturnSecond"), "test:b");
        TransformRuleDefinition joining = visitRedirect(OVERLOAD, "test:d", "test:c");
        // D is planned first on its own overload. Only the late merge makes its dependency on C relevant.
        TransformPlan plan = new ClassTransformPlanner()
                .plan(List.of(joining, last, middle, first), "26.2", GameSide.CLIENT, name -> Optional.of(original));
        assertEquals(List.of(joining, first, middle, last), plan.rulesByClass().get(TARGET));
        ClassTransformExecutor executor = new ClassTransformExecutor(plan, Optional.empty(), entry -> {});
        List<String> skipped = new ArrayList<>();

        byte[] late = executor.transformLate(TARGET, bytes(TARGET), skipped::add);

        assertEquals(1, skipped.size());
        assertTrue(skipped.getFirst().startsWith("PLEXUS-TRANSFORM-011 rule test:b"));
        assertEquals(
                List.of("test:a", "test:c", "test:d"),
                executor.report().getFirst().appliedRuleIds());
        assertEquals(
                List.of(
                        "visit: " + HOOKS + ".shout",
                        "visit: " + HOOKS + ".visitReturnFirst",
                        "visit: " + HOOKS + ".visitReturnSecond"),
                calls(late).stream()
                        .filter(call -> call.startsWith("visit: " + HOOKS))
                        .toList());
    }

    private static byte[] visitWithTrim(boolean overload) {
        // Plan against who.trim().toUpperCase(). The host leaves only who.toUpperCase().
        ClassNode node = parse(bytes(TARGET));
        MethodNode visit = node.methods.stream()
                .filter(method -> method.name.equals("visit") && method.desc.equals(VISIT))
                .findFirst()
                .orElseThrow();
        for (AbstractInsnNode instruction : visit.instructions) {
            if (instruction instanceof MethodInsnNode call && call.name.equals("toUpperCase")) {
                visit.instructions.insertBefore(
                        call,
                        new MethodInsnNode(
                                Opcodes.INVOKEVIRTUAL,
                                TRIM.ownerInternalName(),
                                TRIM.name(),
                                TRIM.descriptor(),
                                false));
                break;
            }
        }
        if (overload) {
            visit.accept(node.visitMethod(visit.access, visit.name, OVERLOAD, null, null));
        }
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }

    @Test
    void lateRedirectsThatConvergeOnTheSameCallAreSkippedTogether() {
        TransformRuleDefinition other =
                rule("test:abs", "twice", "(I)I", new RedirectCall(ABS, RedirectCall.ALL, HOOKS, "abs"));
        ClassTransformExecutor executor = withVisitOverload(
                visitRedirect(OVERLOAD, "test:original"),
                other,
                visitRedirect(VISIT, "test:existing", "test:original"));
        List<String> skipped = new ArrayList<>();

        byte[] late = executor.transformLate(TARGET, bytes(TARGET), skipped::add);

        assertEquals(2, skipped.size());
        assertTrue(skipped.stream()
                .allMatch(message -> message.startsWith("PLEXUS-TRANSFORM-004")
                        && message.contains("visit" + VISIT)
                        && message.contains("both redirect calls")));
        assertTrue(skipped.getFirst().contains("rule=test:original"));
        assertTrue(skipped.getLast().contains("rule=test:existing"));
        assertTrue(calls(late).contains("visit: java/lang/String.toUpperCase"));
        assertFalse(calls(late).contains("visit: " + HOOKS + ".shout"));
        assertTrue(calls(late).contains("twice: " + HOOKS + ".abs"));
        assertEquals(List.of("test:abs"), executor.report().getFirst().appliedRuleIds());
    }

    @Test
    void lateMergeRequiresOneOrderAndHonoursItAcrossOverloads() {
        TransformRuleDefinition hook =
                rule("test:return", VISIT, new InvokeHookBeforeReturn(HOOKS, "visitReturnFirst"));
        ClassTransformExecutor rejected = withVisitOverload(visitRedirect(OVERLOAD, "test:original"), hook);
        List<String> skipped = new ArrayList<>();
        byte[] bytes = bytes(TARGET);

        TransformException failure =
                assertThrows(TransformException.class, () -> rejected.transformLate(TARGET, bytes, skipped::add));
        assertEquals(TransformProblemCode.CONFLICTING_RULES, failure.code());
        assertTrue(failure.getMessage().contains("declare an order"));
        assertTrue(rejected.report().isEmpty());

        // The only order runs through an early hook. It must not run a second time.
        TransformRuleDefinition early = rule("test:head", VISIT, head("visitHeadFirst"), "test:return");
        ClassTransformExecutor executor =
                withVisitOverload(visitRedirect(OVERLOAD, "test:original", "test:head"), hook, early);
        skipped.clear();
        byte[] late = executor.transformLate(TARGET, executor.transformEarly(TARGET, bytes), skipped::add);

        assertTrue(skipped.isEmpty());
        assertEquals(List.of("test:head"), executor.report().getFirst().appliedRuleIds());
        assertEquals(
                List.of("test:return", "test:original"),
                executor.report().getLast().appliedRuleIds());
        assertEquals(
                1,
                calls(late).stream()
                        .filter(("visit: " + HOOKS + ".visitHeadFirst")::equals)
                        .count());
        assertTrue(calls(late).contains("visit: " + HOOKS + ".shout"));
        assertTrue(calls(late).contains("visit: " + HOOKS + ".visitReturnFirst"));
    }

    @Test
    void constantReplacementsAndRepeatedRedirectsCannotBeCombined() {
        TransformPlan constant = plan(
                rule("test:a", VISIT, head("visitHeadFirst")),
                rule("test:b", VISIT, new ReplaceReturnedStringConstant("x", "y"), "test:a"));
        TransformPlan twice = plan(
                rule("test:a", VISIT, new RedirectCall(UPPER, RedirectCall.ALL, HOOKS, "shout")),
                rule("test:b", VISIT, new RedirectCall(UPPER, RedirectCall.ALL, HOOKS, "shout"), "test:a"));

        assertTrue(constant.rejected().getFirst().message().contains("cannot be combined"));
        assertTrue(twice.rejected().getFirst().message().contains("both redirect calls"));
    }

    @Test
    void wideningMakesPrivateMembersPublicAndFinalFieldsWritable() throws Exception {
        TransformPlan plan = new ClassTransformPlanner()
                .plan(
                        List.of(),
                        List.of(
                                widening(TARGET, Kind.METHOD, "secret", "()I", Access.ACCESSIBLE),
                                widening(TARGET, Kind.FIELD, "locked", "I", Access.ACCESSIBLE),
                                widening(TARGET, Kind.FIELD, "locked", "I", Access.MUTABLE)),
                        "26.2",
                        GameSide.CLIENT,
                        CallSiteAndAccessTest::bytesOf);
        assertEquals(List.of(), plan.rejectedWidenings());

        Class<?> type = load(plan);
        Object target = type.getConstructor().newInstance();
        Method secret = type.getMethod("secret");
        assertTrue(Modifier.isPublic(secret.getModifiers()));
        assertTrue(Modifier.isFinal(secret.getModifiers()), "a formerly private method stays unoverridable");
        assertEquals(7, secret.invoke(target));
        Field locked = type.getField("locked");
        assertFalse(Modifier.isFinal(locked.getModifiers()));
        locked.setInt(target, 5);
        assertEquals(5, type.getMethod("locked").invoke(target));
    }

    @Test
    void extendableClassesAndMethodsLoseFinalAndCallsBecomeVirtual() throws Exception {
        String nested = TARGET + "$Sealed";
        TransformPlan plan = new ClassTransformPlanner()
                .plan(
                        List.of(),
                        List.of(
                                widening(nested, Kind.CLASS, "", "", Access.EXTENDABLE),
                                widening(TARGET, Kind.METHOD, "secret", "()I", Access.EXTENDABLE)),
                        "26.2",
                        GameSide.CLIENT,
                        CallSiteAndAccessTest::bytesOf);
        ClassTransformExecutor executor = new ClassTransformExecutor(plan, Optional.empty(), entry -> {});

        Class<?> sealed = load(plan, nested);
        assertFalse(Modifier.isFinal(sealed.getModifiers()));
        assertTrue(Modifier.isPublic(sealed.getModifiers()));

        ClassNode target = parse(executor.transform(TARGET, bytes(TARGET)));
        MethodNode secret = target.methods.stream()
                .filter(method -> method.name.equals("secret"))
                .findFirst()
                .orElseThrow();
        assertEquals(
                Opcodes.ACC_PROTECTED,
                secret.access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED | Opcodes.ACC_PRIVATE));
        assertEquals(0, secret.access & Opcodes.ACC_FINAL);
        for (MethodNode method : target.methods) {
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.name.equals("secret")) {
                    assertEquals(Opcodes.INVOKEVIRTUAL, call.getOpcode(), "calls to an extendable method are virtual");
                }
            }
        }
        Object instance = load(plan).getConstructor().newInstance();
        assertEquals(7, instance.getClass().getMethod("callSecret").invoke(instance));
    }

    /**
     * Late pass reopens extendable methods bridge-stage access transformers made final (Forge 47 public+f {@code
     * Ingredient.toNetwork}, ADR-0047), changing nothing else.
     */
    @Test
    void anExtendableMethodMadeFinalBetweenThePassesIsOpenedAgain() throws Exception {
        TransformPlan plan = new ClassTransformPlanner()
                .plan(
                        List.of(),
                        List.of(widening(TARGET, Kind.METHOD, "secret", "()I", Access.EXTENDABLE)),
                        "26.2",
                        GameSide.CLIENT,
                        CallSiteAndAccessTest::bytesOf);
        ClassTransformExecutor executor = new ClassTransformExecutor(plan, Optional.empty(), entry -> {});
        ClassNode early = parse(executor.transformEarly(TARGET, bytes(TARGET)));
        for (MethodNode method : early.methods) {
            if (method.name.equals("secret")) {
                method.access |= Opcodes.ACC_FINAL;
            }
        }
        ClassWriter writer = new ClassWriter(0);
        early.accept(writer);
        List<String> skipped = new ArrayList<>();

        ClassNode late = parse(executor.transformLate(TARGET, writer.toByteArray(), skipped::add));

        MethodNode secret = late.methods.stream()
                .filter(method -> method.name.equals("secret"))
                .findFirst()
                .orElseThrow();
        assertEquals(0, secret.access & Opcodes.ACC_FINAL);
        assertEquals(List.of(), skipped);
        // A class with only other widenings gets no late pass.
        TransformPlan accessible = new ClassTransformPlanner()
                .plan(
                        List.of(),
                        List.of(widening(TARGET, Kind.METHOD, "secret", "()I", Access.ACCESSIBLE)),
                        "26.2",
                        GameSide.CLIENT,
                        CallSiteAndAccessTest::bytesOf);
        byte[] unchanged = writer.toByteArray();
        assertSame(
                unchanged,
                new ClassTransformExecutor(accessible, Optional.empty(), entry -> {})
                        .transformLate(TARGET, unchanged, skipped::add));
    }

    @Test
    void wideningOfAMissingMemberIsRejectedWithWhatExists() {
        TransformPlan plan = new ClassTransformPlanner()
                .plan(
                        List.of(),
                        List.of(
                                widening(TARGET, Kind.METHOD, "secret", "()J", Access.ACCESSIBLE),
                                widening(FIXTURE + "Missing", Kind.CLASS, "", "", Access.ACCESSIBLE)),
                        "26.2",
                        GameSide.CLIENT,
                        name -> name.endsWith("Missing") ? Optional.empty() : Optional.of(bytes(name)));

        assertEquals(
                List.of(TransformProblemCode.ACCESS_TARGET_NOT_FOUND, TransformProblemCode.ACCESS_TARGET_NOT_FOUND),
                plan.rejectedWidenings().stream()
                        .map(AccessWideningProblem::code)
                        .toList());
        assertTrue(plan.rejectedWidenings().getFirst().message().contains("descriptors [()I]"));
        assertEquals(2, plan.abortingWideningProblems().size());
    }

    @Test
    void wideningsRejectAccessThatDoesNotFitTheKind() {
        assertThrows(
                IllegalArgumentException.class, () -> widening(TARGET, Kind.METHOD, "secret", "()I", Access.MUTABLE));
        assertThrows(
                IllegalArgumentException.class, () -> widening(TARGET, Kind.FIELD, "locked", "I", Access.EXTENDABLE));
        assertThrows(IllegalArgumentException.class, () -> widening(TARGET, Kind.CLASS, "x", "", Access.ACCESSIBLE));
        assertThrows(
                IllegalArgumentException.class,
                () -> widening(TARGET, Kind.METHOD, "<clinit>", "()V", Access.ACCESSIBLE));
    }

    /** As Fabric's access widener: subclasses may call the constructor, and calls to it stay invokespecial. */
    @Test
    void anExtendableConstructorBecomesProtectedAndKeepsItsCalls() throws Exception {
        TransformPlan plan = new ClassTransformPlanner()
                .plan(
                        List.of(),
                        List.of(widening(TARGET, Kind.METHOD, "<init>", "(I)V", Access.EXTENDABLE)),
                        "26.2",
                        GameSide.CLIENT,
                        CallSiteAndAccessTest::bytesOf);
        assertEquals(List.of(), plan.rejectedWidenings());
        ClassTransformExecutor executor = new ClassTransformExecutor(plan, Optional.empty(), entry -> {});

        ClassNode target = parse(executor.transform(TARGET, bytes(TARGET)));
        MethodNode constructor = target.methods.stream()
                .filter(method -> method.name.equals("<init>") && method.desc.equals("(I)V"))
                .findFirst()
                .orElseThrow();
        assertEquals(
                Opcodes.ACC_PROTECTED,
                constructor.access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED | Opcodes.ACC_PRIVATE));
        for (MethodNode method : target.methods) {
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.name.equals("<init>")) {
                    assertEquals(Opcodes.INVOKESPECIAL, call.getOpcode(), "constructor calls stay invokespecial");
                }
            }
        }
        Object instance = load(plan).getConstructor().newInstance();
        assertEquals(1, instance.getClass().getMethod("locked").invoke(instance));
    }

    @Test
    void aMutableInterfaceFieldStaysFinal() throws Exception {
        String limits = TARGET + "$Limits";
        TransformPlan plan = new ClassTransformPlanner()
                .plan(
                        List.of(),
                        List.of(widening(limits, Kind.FIELD, "NAMES", "Ljava/util/List;", Access.MUTABLE)),
                        "26.2",
                        GameSide.CLIENT,
                        CallSiteAndAccessTest::bytesOf);

        Field names = load(plan, limits).getField("NAMES");
        assertTrue(Modifier.isFinal(names.getModifiers()));
        assertEquals(List.of("limit"), names.get(null));
    }

    @Test
    void cacheKeyDependsOnWideningsButNotTheirOrder() {
        AccessWidening first = widening(TARGET, Kind.METHOD, "secret", "()I", Access.ACCESSIBLE);
        AccessWidening second = widening(TARGET, Kind.FIELD, "locked", "I", Access.MUTABLE);
        byte[] original = bytes(TARGET);

        assertEquals(
                TransformCacheKey.of(TARGET, original, List.of(), List.of(first, second), "f"),
                TransformCacheKey.of(TARGET, original, List.of(), List.of(second, first), "f"));
        assertFalse(TransformCacheKey.of(TARGET, original, List.of(), List.of(first), "f")
                .equals(TransformCacheKey.of(TARGET, original, List.of(), List.of(first, second), "f")));
    }

    /** Call observers keep the call (ADR-0020): the method's result is the original one, the hook sees the values. */
    @Test
    void observersRunBeforeOrAfterACallAndKeepIt() throws Exception {
        TransformPlan plan = plan(
                rule(
                        "test:see_abs",
                        "twice",
                        "(I)I",
                        new InvokeHookAtCall(
                                ABS, InvokeHookAtCall.ALL, InvokeHookAtCall.Timing.BEFORE, HOOKS, "seeAbs")),
                rule(
                        "test:see_append",
                        "greet",
                        VISIT,
                        new InvokeHookAtCall(
                                APPEND, InvokeHookAtCall.ALL, InvokeHookAtCall.Timing.BEFORE, HOOKS, "seeAppend")),
                rule(
                        "test:after_clear",
                        "tidy",
                        "()V",
                        new InvokeHookAtCall(CLEAR, 0, InvokeHookAtCall.Timing.AFTER, HOOKS, "afterClear")));
        assertEquals(List.of(), plan.rejected());
        Class<?> type = load(plan);
        @SuppressWarnings("unchecked")
        List<String> seen = (List<String>) type.getClassLoader()
                .loadClass(HOOKS.replace('/', '.'))
                .getField("SEEN")
                .get(null);
        Object target = type.getConstructor().newInstance();

        assertEquals(33, type.getMethod("twice", int.class).invoke(null, -3));
        assertEquals("hi  x", type.getMethod("greet", String.class).invoke(target, " x "));
        type.getMethod("tidy").invoke(target);

        assertEquals(
                List.of("abs -3", "abs -30", "append 'hi ' to ''", "append ' x ' to 'hi '", "cleared, size 0"), seen);
        assertEquals(List.of("c"), type.getField("log").get(target));
        ClassNode transformed =
                parse(new ClassTransformExecutor(plan, Optional.empty(), entry -> {}).transform(TARGET, bytes(TARGET)));
        long absCalls = transformed.methods.stream()
                .filter(method -> method.name.equals("twice"))
                .flatMap(method -> java.util.stream.StreamSupport.stream(method.instructions.spliterator(), false))
                .filter(instruction -> instruction instanceof org.objectweb.asm.tree.MethodInsnNode call
                        && call.owner.equals("java/lang/Math")
                        && call.name.equals("abs"))
                .count();
        assertEquals(2, absCalls, "the observed calls stay in place");
    }

    /**
     * With another transformer in between (a bridge's Mixin), redirects come in a late pass; one whose call the other
     * transformer already took is left out with a warning instead of failing the class (ADR-0020).
     */
    @Test
    void redirectsComeLateAndYieldToAnotherTransformer() throws Exception {
        TransformPlan plan = plan(
                rule("test:abs_all", "twice", "(I)I", new RedirectCall(ABS, RedirectCall.ALL, HOOKS, "abs")),
                rule(
                        "test:see_append",
                        "greet",
                        VISIT,
                        new InvokeHookAtCall(APPEND, 0, InvokeHookAtCall.Timing.BEFORE, HOOKS, "seeAppend")));
        ClassTransformExecutor executor = new ClassTransformExecutor(plan, Optional.empty(), entry -> {});
        byte[] original = bytes(TARGET);
        List<String> skipped = new ArrayList<>();

        byte[] early = executor.transformEarly(TARGET, original);
        byte[] late = executor.transformLate(TARGET, early, skipped::add);

        assertEquals(List.of(), skipped);
        assertEquals(
                calls(executor.transform(TARGET, original)), calls(late), "two passes make the calls one pass makes");
        // Another transformer that already replaced Math.abs leaves the redirect nothing to do.
        byte[] taken = executor.transformLate(TARGET, executor.transform(TARGET, original), skipped::add);
        assertEquals(1, skipped.size());
        assertTrue(skipped.getFirst().startsWith("PLEXUS-TRANSFORM-011 rule test:abs_all"), skipped.getFirst());
        assertTrue(skipped.getFirst().contains("never calls java/lang/Math.abs(I)I"), skipped.getFirst());
        assertEquals(calls(executor.transform(TARGET, original)), calls(taken));
    }

    /**
     * Hooks before returns and head hooks that can end the call come in the late pass too, so another transformer in
     * between reads the method's own frames and counts its own returns (Mixin's local capture at a return, Apoli on
     * 1.20.1); a head hook that only observes stays early.
     */
    @Test
    void hooksBeforeReturnsAndEndingHeadHooksComeLate() throws Exception {
        TransformPlan plan = plan(
                rule(
                        "test:intercept",
                        VISIT,
                        new InvokeHookAtHead(HOOKS, "visitIntercept", HeadHookResult.RETURN_IF_NON_NULL)),
                rule(
                        "test:return_first",
                        VISIT,
                        new InvokeHookBeforeReturn(HOOKS, "visitReturnFirst"),
                        "test:intercept"));
        ClassTransformExecutor executor = new ClassTransformExecutor(plan, Optional.empty(), entry -> {});
        byte[] original = bytes(TARGET);
        List<String> skipped = new ArrayList<>();

        byte[] early = executor.transformEarly(TARGET, original);
        assertEquals(calls(original), calls(early), "the early pass leaves the method as the game has it");

        byte[] late = executor.transformLate(TARGET, early, skipped::add);
        assertEquals(List.of(), skipped);
        assertEquals(
                calls(executor.transform(TARGET, original)), calls(late), "two passes make the calls one pass makes");

        // A head hook that only observes adds no return: it stays early.
        ClassTransformExecutor observing = new ClassTransformExecutor(
                plan(rule("test:head", VISIT, head("visitHeadFirst"))), Optional.empty(), entry -> {});
        assertTrue(calls(observing.transformEarly(TARGET, original)).contains("visit: " + HOOKS + ".visitHeadFirst"));
    }

    @Test
    void observersThatCannotApplyAreRejected() {
        TransformPlan plan = plan(
                rule(
                        "test:after_abs",
                        "twice",
                        "(I)I",
                        new InvokeHookAtCall(ABS, 0, InvokeHookAtCall.Timing.AFTER, HOOKS, "seeAbs")),
                rule("test:redirect_trim", "greet", VISIT, new RedirectCall(TRIM, RedirectCall.ALL, HOOKS, "trim")),
                rule(
                        "test:see_trim",
                        "greet",
                        VISIT,
                        new InvokeHookAtCall(
                                TRIM, InvokeHookAtCall.ALL, InvokeHookAtCall.Timing.BEFORE, HOOKS, "seeAppend"),
                        "test:redirect_trim"));

        List<String> messages =
                plan.rejected().stream().map(TransformProblem::message).toList();
        assertTrue(messages.stream().anyMatch(message -> message.contains("needs a void call")), messages.toString());
        assertTrue(
                messages.stream()
                        .anyMatch(message -> message.contains("redirects the calls to java/lang/String.trim()")),
                messages.toString());
    }

    /** Every call instruction of every method, as {@code method: owner.name}, in order. */
    private static List<String> calls(byte[] classFile) {
        List<String> calls = new ArrayList<>();
        for (org.objectweb.asm.tree.MethodNode method : parse(classFile).methods) {
            for (org.objectweb.asm.tree.AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof org.objectweb.asm.tree.MethodInsnNode call) {
                    calls.add(method.name + ": " + call.owner + "." + call.name);
                }
            }
        }
        return calls;
    }

    private static InvokeHookAtHead head(String hook) {
        return new InvokeHookAtHead(HOOKS, hook, HeadHookResult.CONTINUE);
    }

    private static TransformRuleDefinition rule(
            String id, String descriptor, MethodTransformAction action, String... after) {
        return rule(id, "visit", descriptor, action, after);
    }

    private static TransformRuleDefinition rule(
            String id, String method, String descriptor, MethodTransformAction action, String... after) {
        return new TransformRuleDefinition(
                id,
                "test",
                "26.2",
                EnumSet.allOf(GameSide.class),
                new MethodTarget(TARGET, method, descriptor),
                action,
                TransformFailurePolicy.ABORT_STARTUP,
                List.of(after));
    }

    private static AccessWidening widening(String owner, Kind kind, String name, String descriptor, Access access) {
        return new AccessWidening(
                "test",
                "26.2",
                EnumSet.allOf(GameSide.class),
                owner,
                kind,
                name,
                descriptor,
                Set.of(access),
                TransformFailurePolicy.ABORT_STARTUP);
    }

    private static TransformRuleDefinition visitRedirect(String descriptor, String id, String... after) {
        Optional<String> renamed = descriptor.equals(VISIT) ? Optional.empty() : Optional.of(VISIT);
        return new TransformRuleDefinition(
                id,
                "test",
                "26.2",
                EnumSet.allOf(GameSide.class),
                new MethodTarget(TARGET, "visit", descriptor),
                new RedirectCall(UPPER, RedirectCall.ALL, HOOKS, "shout", false, renamed),
                TransformFailurePolicy.DISABLE_RULE,
                List.of(after));
    }

    /** Only the planning bytes have both descriptors, as with a covariant return and its bridge. */
    private static ClassTransformExecutor withVisitOverload(TransformRuleDefinition... rules) {
        ClassNode node = parse(bytes(TARGET));
        MethodNode visit = node.methods.stream()
                .filter(method -> method.name.equals("visit") && method.desc.equals(VISIT))
                .findFirst()
                .orElseThrow();
        visit.accept(node.visitMethod(visit.access, visit.name, OVERLOAD, null, null));
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        TransformPlan plan = new ClassTransformPlanner()
                .plan(List.of(rules), "26.2", GameSide.CLIENT, name -> Optional.of(writer.toByteArray()));
        assertEquals(List.of(), plan.rejected());
        assertEquals(rules.length, plan.acceptedRuleCount());
        return new ClassTransformExecutor(plan, Optional.empty(), entry -> {});
    }

    private static TransformPlan plan(TransformRuleDefinition... rules) {
        return new ClassTransformPlanner()
                .plan(List.of(rules), "26.2", GameSide.CLIENT, name -> Optional.of(bytes(name)));
    }

    private static Class<?> load(TransformPlan plan) throws ClassNotFoundException {
        return load(plan, TARGET);
    }

    /** Loads {@code className} and the other fixtures through the plan in a fresh class loader. */
    private static Class<?> load(TransformPlan plan, String className) throws ClassNotFoundException {
        ClassTransformExecutor executor = new ClassTransformExecutor(plan, Optional.empty(), entry -> {});
        ClassLoader loader = new ClassLoader(CallSiteAndAccessTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                synchronized (getClassLoadingLock(name)) {
                    if (!name.startsWith(FIXTURE.replace('/', '.'))) {
                        return super.loadClass(name, resolve);
                    }
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded == null) {
                        String internalName = name.replace('.', '/');
                        byte[] classFile = executor.transform(internalName, bytes(internalName));
                        loaded = defineClass(name, classFile, 0, classFile.length);
                    }
                    return loaded;
                }
            }
        };
        return loader.loadClass(className.replace('/', '.'));
    }

    private static ClassNode parse(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        return node;
    }

    private static Optional<byte[]> bytesOf(String internalName) {
        return Optional.of(bytes(internalName));
    }

    private static byte[] bytes(String internalName) {
        try (InputStream input =
                CallSiteAndAccessTest.class.getClassLoader().getResourceAsStream(internalName + ".class")) {
            if (input == null) {
                throw new IllegalStateException("missing test class " + internalName);
            }
            return input.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
