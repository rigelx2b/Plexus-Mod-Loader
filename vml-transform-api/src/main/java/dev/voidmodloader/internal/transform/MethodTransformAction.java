package dev.voidmodloader.internal.transform;

import dev.voidmodloader.api.stability.ApiStability;
import dev.voidmodloader.api.stability.StabilityLevel;

/**
 * What a transformation rule does to its target method. Each action carries its own precondition,
 * which the planner checks against the real bytecode before any class is loaded. The set of actions
 * is closed so every action has a reviewed implementation in the engine.
 */
@ApiStability(StabilityLevel.INTERNAL)
public sealed interface MethodTransformAction
        permits ReplaceReturnedStringConstant,
                ReplaceConstantReturnWithStaticCall,
                InjectStaticCallAtHead,
                InvokeHookAtHead,
                InvokeHookBeforeReturn {

    /** Human-readable summary for diagnostics and transformation reports. */
    String describe();
}
