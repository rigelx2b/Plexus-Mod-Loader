package dev.voidmodloader.internal.transform.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.voidmodloader.api.runtime.GameSide;
import dev.voidmodloader.internal.transform.MethodTarget;
import dev.voidmodloader.internal.transform.ReplaceReturnedStringConstant;
import dev.voidmodloader.internal.transform.TransformFailurePolicy;
import dev.voidmodloader.internal.transform.TransformRuleDefinition;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

class TransformCacheTest {

    private static final String OWNER = "test/CachedBrand";
    private static final MethodTarget TARGET = new MethodTarget(OWNER, "brand", "()Ljava/lang/String;");
    private static final byte[] ORIGINAL = brandClass("vanilla");

    @TempDir
    Path cacheDirectory;

    private final List<String> warnings = new ArrayList<>();

    @Test
    void secondRunReusesTheCachedResult() {
        List<TransformReportEntry> first = run(rule("vml"), "fingerprint");
        List<TransformReportEntry> second = run(rule("vml"), "fingerprint");

        assertFalse(first.getFirst().fromCache());
        assertTrue(second.getFirst().fromCache());
        assertEquals(first.getFirst().sha256After(), second.getFirst().sha256After());
    }

    @Test
    void changingTheRuleInvalidatesTheEntry() {
        run(rule("vml"), "fingerprint");

        List<TransformReportEntry> changed = run(rule("something-else"), "fingerprint");

        assertFalse(changed.getFirst().fromCache());
    }

    @Test
    void changingTheEngineInvalidatesTheEntry() {
        run(rule("vml"), "engine-1");

        assertFalse(run(rule("vml"), "engine-2").getFirst().fromCache());
    }

    @Test
    void changingTheOriginalClassChangesTheKey() {
        TransformCacheKey vanilla = TransformCacheKey.of(OWNER, ORIGINAL, List.of(rule("vml")), "f");
        TransformCacheKey other = TransformCacheKey.of(OWNER, brandClass("vanilla "), List.of(rule("vml")), "f");

        assertNotEquals(vanilla, other);
    }

    @Test
    void keyDoesNotDependOnSetIterationOrder() {
        TransformRuleDefinition enumSet = new TransformRuleDefinition(
                "test:brand",
                "test",
                "26.2",
                EnumSet.allOf(GameSide.class),
                TARGET,
                new ReplaceReturnedStringConstant("vanilla", "vml"),
                TransformFailurePolicy.DISABLE_RULE);
        TransformRuleDefinition reversed = new TransformRuleDefinition(
                "test:brand",
                "test",
                "26.2",
                Set.of(GameSide.DEDICATED_SERVER, GameSide.CLIENT),
                TARGET,
                new ReplaceReturnedStringConstant("vanilla", "vml"),
                TransformFailurePolicy.DISABLE_RULE);

        assertEquals(
                TransformCacheKey.of(OWNER, ORIGINAL, List.of(enumSet), "f"),
                TransformCacheKey.of(OWNER, ORIGINAL, List.of(reversed), "f"));
    }

    @Test
    void damagedEntriesAreDiscardedAndRecomputed() throws Exception {
        List<TransformReportEntry> first = run(rule("vml"), "fingerprint");
        DirectoryTransformCache cache = new DirectoryTransformCache(cacheDirectory, warnings::add);
        Path entry = cache.entryPath(TransformCacheKey.of(OWNER, ORIGINAL, List.of(rule("vml")), "fingerprint"));
        byte[] bytes = Files.readAllBytes(entry);
        bytes[bytes.length - 1] ^= 0x5A;
        Files.write(entry, bytes);

        List<TransformReportEntry> afterDamage = run(rule("vml"), "fingerprint");

        assertFalse(afterDamage.getFirst().fromCache());
        assertEquals(first.getFirst().sha256After(), afterDamage.getFirst().sha256After());
        assertTrue(
                warnings.getFirst().startsWith("VML-TRANSFORM-008 damaged cache entry for " + OWNER),
                warnings::toString);
    }

    @Test
    void cachedBytesAreACopy() {
        run(rule("vml"), "fingerprint");
        TransformPlan plan = plan(rule("vml"));
        ClassTransformExecutor executor = executor(plan, "fingerprint", new ArrayList<>());

        byte[] first = executor.transform(OWNER, ORIGINAL);
        first[0] = 0;
        byte[] second = executor.transform(OWNER, ORIGINAL);

        assertEquals((byte) 0xCA, second[0], "mutating a returned array must not corrupt later results");
    }

    private List<TransformReportEntry> run(TransformRuleDefinition rule, String fingerprint) {
        List<TransformReportEntry> report = new ArrayList<>();
        executor(plan(rule), fingerprint, report).transform(OWNER, ORIGINAL);
        return report;
    }

    private ClassTransformExecutor executor(TransformPlan plan, String fingerprint, List<TransformReportEntry> report) {
        return new ClassTransformExecutor(
                plan,
                Optional.empty(),
                report::add,
                Optional.of(new DirectoryTransformCache(cacheDirectory, warnings::add)),
                fingerprint);
    }

    private static TransformPlan plan(TransformRuleDefinition rule) {
        return new ClassTransformPlanner()
                .plan(List.of(rule), "26.2", GameSide.CLIENT, name -> Optional.of(ORIGINAL.clone()));
    }

    private static TransformRuleDefinition rule(String replacement) {
        return new TransformRuleDefinition(
                "test:brand",
                "test",
                "26.2",
                EnumSet.allOf(GameSide.class),
                TARGET,
                new ReplaceReturnedStringConstant("vanilla", replacement),
                TransformFailurePolicy.DISABLE_RULE);
    }

    private static byte[] brandClass(String brand) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V25, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, OWNER, null, "java/lang/Object", null);
        MethodVisitor method = writer.visitMethod(
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "brand", "()Ljava/lang/String;", null, null);
        method.visitCode();
        method.visitLdcInsn(brand);
        method.visitInsn(Opcodes.ARETURN);
        method.visitMaxs(0, 0);
        method.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }
}
