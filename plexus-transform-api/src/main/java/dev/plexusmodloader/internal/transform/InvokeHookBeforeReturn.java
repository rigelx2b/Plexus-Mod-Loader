package dev.plexusmodloader.internal.transform;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;

/**
 * Calls a static hook immediately before every return instruction of a method, so Plexus Mod Loader can react
 * after the original body finished or replace the returned value.
 *
 * <p><b>Precondition:</b> the target has a body, is not a class initialiser, and never writes to
 * its parameter slots, so the arguments are still the values the caller passed at every return.
 * Constructors are allowed: {@code this} is fully initialised at their return instructions.
 *
 * <p><b>Hook signature:</b> {@code static R hook(Owner this, P1 p1, ..., R returned)}: the receiver
 * is omitted for static targets and {@code returned} for {@code void} targets. For non-void targets
 * the hook's result is what the target returns.
 *
 * <p>With {@link #receiverAsObject()} the hook takes the receiver as {@code Object}: {@code static R hook(Object
 * this, P1 p1, ..., R returned)}. That is for a target in a class the hook's code cannot name, such as another
 * loader's mod class (ADR-0025, Sodium's FRAPI on NeoForge).
 *
 * @param hookOwnerInternalName JVM internal name of the class declaring the hook
 * @param hookMethodName name of the public static hook method
 * @param receiverAsObject whether the hook's first parameter is {@code Object} instead of the target's class (no
 *     effect on static targets)
 */
@ApiStability(StabilityLevel.INTERNAL)
public record InvokeHookBeforeReturn(String hookOwnerInternalName, String hookMethodName, boolean receiverAsObject)
        implements MethodTransformAction {

    public InvokeHookBeforeReturn {
        HookReference.validate(hookOwnerInternalName, hookMethodName);
    }

    /** A hook that takes the receiver as the target's class. */
    public InvokeHookBeforeReturn(String hookOwnerInternalName, String hookMethodName) {
        this(hookOwnerInternalName, hookMethodName, false);
    }

    @Override
    public String describe() {
        return "call " + hookOwnerInternalName.replace('/', '.') + "." + hookMethodName + " before each return"
                + (receiverAsObject ? " (receiver as Object)" : "");
    }
}
