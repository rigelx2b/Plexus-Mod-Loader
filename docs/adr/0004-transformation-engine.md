# ADR-0004: Transformation engine with declared rules and a plan made in advance

- Status: accepted, 2026-10-19. The conflict rule was extended by [ADR-0013](0013-transform-order-callsite-access.md)

## Context

A bytecode change that half applies, or applies to the wrong method, is hard to diagnose once the game is running. The engine therefore needs to know every change, its exact target and its preconditions before the game starts.

## Decision

- A rule is data (`TransformRuleDefinition`): rule ID, owning mod, game version, sides, target (class, method name and JVM descriptor), action and failure policy.
- `ClassTransformPlanner` checks all rules before the game starts: duplicate IDs, game version, conflicts, target class, exact name and descriptor, and the bytecode precondition of the action. A rule that fails a check is rejected as a whole.
- Conflicts are not guessed at. Rules that cannot be combined are all rejected with `PLEXUS-TRANSFORM-004`.
- Actions are a closed set. `MethodTransformAction` is `sealed`, and each action has one implementation and its own precondition in the engine.
- Classes are changed with the ASM tree API. Stack map frames are never recomputed, because `COMPUTE_FRAMES` may load other classes while a class is being loaded.
- The result is checked with `CheckClassAdapter`, then by the JVM verifier when the class is defined.
- The failure policy is `ABORT_STARTUP` or `DISABLE_RULE`. A failed rule is never reported as applied.

## Consequences

- Every transformed class is reported with its rules and its SHA-256 before and after. `-Dplexus.transformDumpDir` writes the class files to disk.
- A new kind of change needs a new action in the engine. ADR-0010 and ADR-0013 added hooks, call redirects and access widening.
- This engine does not provide Mixin. See [ADR-0020](0020-fabric-mixin-and-runtime-fidelity.md).
