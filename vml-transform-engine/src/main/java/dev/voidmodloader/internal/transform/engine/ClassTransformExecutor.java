package dev.voidmodloader.internal.transform.engine;

import dev.voidmodloader.internal.transform.TransformProblem;
import dev.voidmodloader.internal.transform.TransformProblemCode;
import dev.voidmodloader.internal.transform.TransformRuleDefinition;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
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
    private final List<TransformReportEntry> report = new CopyOnWriteArrayList<>();

    /**
     * @param plan the validated plan
     * @param dumpDirectory when present, before/after class files are written there for debugging
     * @param transformListener called once per transformed class, e.g. to log the transformation report
     */
    public ClassTransformExecutor(
            TransformPlan plan, Optional<Path> dumpDirectory, Consumer<TransformReportEntry> transformListener) {
        this.plan = plan;
        this.dumpDirectory = dumpDirectory;
        this.transformListener = transformListener;
    }

    /** Whether the plan has rules for {@code internalName}. */
    public boolean hasRulesFor(String internalName) {
        return plan.rulesByClass().containsKey(internalName);
    }

    /**
     * Returns the transformed class file, or {@code original} itself when no rule targets the class.
     *
     * @throws dev.voidmodloader.internal.transform.TransformException when a planned rule no longer
     *     matches or the result fails verification
     */
    public byte[] transform(String internalName, byte[] original) {
        List<TransformRuleDefinition> rules = plan.rulesByClass().get(internalName);
        if (rules == null) {
            return original;
        }
        ClassReader reader = new ClassReader(original);
        ClassNode classNode = new ClassNode();
        reader.accept(classNode, 0);
        for (TransformRuleDefinition rule : rules) {
            MethodNode method = ClassTransformPlanner.findMethod(classNode, rule.target())
                    .orElseThrow(() -> failure(
                            TransformProblemCode.TARGET_METHOD_NOT_FOUND,
                            rule,
                            "method disappeared between planning and class loading"));
            Optional<String> preconditionFailure = MethodActionApplier.checkPrecondition(rule.action(), method);
            if (preconditionFailure.isPresent()) {
                throw failure(TransformProblemCode.PRECONDITION_FAILED, rule, preconditionFailure.get());
            }
            MethodActionApplier.apply(rule.action(), method);
        }
        ClassWriter writer = new ClassWriter(reader, 0);
        classNode.accept(writer);
        byte[] transformed = writer.toByteArray();
        try {
            new ClassReader(transformed).accept(new CheckClassAdapter(new ClassWriter(0), false), 0);
        } catch (RuntimeException verificationError) {
            throw new dev.voidmodloader.internal.transform.TransformException(
                    new TransformProblem(
                            TransformProblemCode.VERIFICATION_FAILED,
                            rules.getFirst(),
                            "transformed " + internalName + " failed verification: " + verificationError.getMessage()),
                    verificationError);
        }
        TransformReportEntry entry = new TransformReportEntry(
                internalName,
                rules.stream().map(TransformRuleDefinition::ruleId).toList(),
                sha256(original),
                sha256(transformed));
        report.add(entry);
        transformListener.accept(entry);
        dumpDirectory.ifPresent(directory -> dump(directory, internalName, original, transformed));
        return transformed;
    }

    /** Classes transformed so far, in load order. */
    public List<TransformReportEntry> report() {
        return List.copyOf(report);
    }

    private static dev.voidmodloader.internal.transform.TransformException failure(
            TransformProblemCode code, TransformRuleDefinition rule, String message) {
        return new dev.voidmodloader.internal.transform.TransformException(new TransformProblem(code, rule, message));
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
