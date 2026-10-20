package dev.polyloader.internal.transform;

import dev.polyloader.api.stability.ApiStability;
import dev.polyloader.api.stability.StabilityLevel;
import java.io.Serial;

/** Thrown when a transformation fails in a way that must stop the launch. */
@ApiStability(StabilityLevel.INTERNAL)
public final class TransformException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final transient TransformProblem problem;

    public TransformException(TransformProblem problem) {
        super(problem.toString());
        this.problem = problem;
    }

    public TransformException(TransformProblem problem, Throwable cause) {
        super(problem.toString(), cause);
        this.problem = problem;
    }

    /** The structured problem behind this exception. */
    public TransformProblem problem() {
        return problem;
    }
}
