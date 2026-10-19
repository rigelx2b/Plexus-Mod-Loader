package dev.voidmodloader.internal.transform.engine;

import dev.voidmodloader.internal.transform.TransformFailurePolicy;
import dev.voidmodloader.internal.transform.TransformProblem;
import dev.voidmodloader.internal.transform.TransformRuleDefinition;
import java.util.List;
import java.util.Map;

/**
 * The validated set of rules to apply, grouped by target class, plus every rule that was rejected
 * and why. Produced once by {@link ClassTransformPlanner} before game classes load.
 *
 * @param rulesByClass accepted rules keyed by target class internal name
 * @param rejected problems for every rejected rule
 */
public record TransformPlan(Map<String, List<TransformRuleDefinition>> rulesByClass, List<TransformProblem> rejected) {

    public TransformPlan {
        rulesByClass = Map.copyOf(rulesByClass);
        rejected = List.copyOf(rejected);
    }

    /** Number of accepted rules across all classes. */
    public int acceptedRuleCount() {
        return rulesByClass.values().stream().mapToInt(List::size).sum();
    }

    /** Rejections whose rule demands stopping the launch. */
    public List<TransformProblem> abortingProblems() {
        return rejected.stream()
                .filter(problem -> problem.rule().failurePolicy() == TransformFailurePolicy.ABORT_STARTUP)
                .toList();
    }
}
