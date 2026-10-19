package dev.voidmodloader.internal.transform.engine;

import dev.voidmodloader.api.runtime.GameSide;
import dev.voidmodloader.internal.transform.MethodTarget;
import dev.voidmodloader.internal.transform.TransformProblem;
import dev.voidmodloader.internal.transform.TransformProblemCode;
import dev.voidmodloader.internal.transform.TransformRuleDefinition;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Turns declared rules into a {@link TransformPlan} before any game class is loaded (design doc
 * §11 step 6, §12.4). For each rule it checks, in order: unique rule ID, matching game version,
 * conflicts with other rules on the same method, target class presence, exact method
 * name + descriptor, and the action's bytecode precondition. A rule that fails any check is
 * rejected with a {@link TransformProblem}; it is never partially applied.
 */
public final class ClassTransformPlanner {

    /** Plans {@code rules} for {@code side} of Minecraft {@code gameVersion}. */
    public TransformPlan plan(
            List<TransformRuleDefinition> rules, String gameVersion, GameSide side, ClassBytesSource classes) {
        List<TransformProblem> rejected = new ArrayList<>();
        List<TransformRuleDefinition> candidates = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        for (TransformRuleDefinition rule : rules) {
            if (!rule.sides().contains(side)) {
                continue;
            }
            if (!seenIds.add(rule.ruleId())) {
                rejected.add(new TransformProblem(
                        TransformProblemCode.DUPLICATE_RULE_ID, rule, "another rule already uses this ID"));
                continue;
            }
            if (!rule.gameVersion().equals(gameVersion)) {
                rejected.add(new TransformProblem(
                        TransformProblemCode.GAME_VERSION_MISMATCH,
                        rule,
                        "rule was verified against Minecraft " + rule.gameVersion() + " but the game is "
                                + gameVersion));
                continue;
            }
            candidates.add(rule);
        }

        Map<MethodTarget, List<TransformRuleDefinition>> byMethod = new LinkedHashMap<>();
        candidates.forEach(rule -> byMethod.computeIfAbsent(rule.target(), target -> new ArrayList<>())
                .add(rule));

        Map<String, List<TransformRuleDefinition>> accepted = new LinkedHashMap<>();
        Map<String, Optional<ClassNode>> parsedClasses = new LinkedHashMap<>();
        for (Map.Entry<MethodTarget, List<TransformRuleDefinition>> entry : byMethod.entrySet()) {
            List<TransformRuleDefinition> sameMethod = entry.getValue();
            if (sameMethod.size() > 1) {
                // No ordering or cooperation contract exists yet, so competing rules are rejected
                // together instead of picking a winner (design doc §4.4, §5.7).
                List<String> ids =
                        sameMethod.stream().map(TransformRuleDefinition::ruleId).toList();
                for (TransformRuleDefinition rule : sameMethod) {
                    rejected.add(new TransformProblem(
                            TransformProblemCode.CONFLICTING_RULES,
                            rule,
                            "rules " + ids + " all modify " + entry.getKey()
                                    + "; declare an order or remove one of them"));
                }
                continue;
            }
            TransformRuleDefinition rule = sameMethod.getFirst();
            String owner = rule.target().ownerInternalName();
            Optional<ClassNode> classNode = parsedClasses.computeIfAbsent(
                    owner, name -> classes.read(name).map(ClassTransformPlanner::parse));
            if (classNode.isEmpty()) {
                rejected.add(new TransformProblem(
                        TransformProblemCode.TARGET_CLASS_NOT_FOUND, rule, "class " + owner + " is not in the game"));
                continue;
            }
            Optional<MethodNode> method = findMethod(classNode.get(), rule.target());
            if (method.isEmpty()) {
                rejected.add(new TransformProblem(
                        TransformProblemCode.TARGET_METHOD_NOT_FOUND,
                        rule,
                        "no method " + rule.target().name() + rule.target().descriptor() + " in " + owner
                                + describeSameName(
                                        classNode.get(), rule.target().name())));
                continue;
            }
            Optional<String> preconditionFailure = MethodActionApplier.checkPrecondition(rule.action(), method.get());
            if (preconditionFailure.isPresent()) {
                rejected.add(new TransformProblem(
                        TransformProblemCode.PRECONDITION_FAILED, rule, preconditionFailure.get()));
                continue;
            }
            accepted.computeIfAbsent(owner, name -> new ArrayList<>()).add(rule);
        }
        return new TransformPlan(accepted, rejected);
    }

    static ClassNode parse(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        return node;
    }

    static Optional<MethodNode> findMethod(ClassNode classNode, MethodTarget target) {
        return classNode.methods.stream()
                .filter(method -> method.name.equals(target.name()) && method.desc.equals(target.descriptor()))
                .findFirst();
    }

    private static String describeSameName(ClassNode classNode, String name) {
        List<String> descriptors = classNode.methods.stream()
                .filter(method -> method.name.equals(name))
                .map(method -> method.desc)
                .toList();
        return descriptors.isEmpty()
                ? " (no method with that name exists)"
                : " (methods with that name have descriptors " + descriptors + ")";
    }
}
