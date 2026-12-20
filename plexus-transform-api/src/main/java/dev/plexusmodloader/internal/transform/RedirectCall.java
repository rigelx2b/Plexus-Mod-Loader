package dev.plexusmodloader.internal.transform;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;
import java.util.Objects;
import java.util.Optional;

/**
 * Replaces calls from the target method to {@link #invoked()} with a call to a static hook, which can
 * call the original method, pass other arguments, or return something else (a call-site redirect).
 *
 * <p><b>Matching:</b> a call matches when its instruction names exactly {@code invoked}'s owner, name and
 * descriptor. The owner is the class written in the call instruction, which can be a subclass of the
 * declaring class (for example {@code ServerLevel} instead of {@code Level}); check it with {@code
 * javap -c}.
 *
 * <p><b>Precondition:</b> the target has a body, and at least {@code ordinal + 1} matching calls (at
 * least one when {@code ordinal} is {@link #ALL}). Constructor calls ({@code <init>}), {@code super} and
 * other {@code invokespecial} calls, and an {@code invokedynamic} itself cannot be redirected; only the method
 * handles among an {@code invokedynamic}'s arguments can, with {@link #methodReferences()}.
 *
 * <p><b>Hook signature:</b> {@code static R hook(Owner receiver, P1 p1, ..., Pn pn)} with {@code invoked}'s
 * parameters and return type {@code R}; the receiver is omitted when {@code invoked} is static. The
 * stack shape does not change, so no stack map frame changes.
 *
 * <p><b>Method references</b> ({@link #methodReferences()}, ADR-0051 141): the rule also replaces each method handle
 * of {@code invoked} among the bootstrap arguments of the target's {@code invokedynamic} instructions, such as the
 * {@code Owner::method} of a lambda, with a handle of the hook. The hook's method type is the handle's, the receiver
 * first, so {@code LambdaMetafactory} links it in the same place. A handle that calls {@code invoked} as {@code
 * invokespecial} ({@code super::method}) fails the precondition. Only with {@link #ALL}; the target needs one matching
 * call or handle.
 *
 * @param invoked the called method, as written in the call instruction
 * @param ordinal which matching call to replace, counted from 0 in instruction order, or {@link #ALL}
 * @param hookOwnerInternalName JVM internal name of the class declaring the hook
 * @param hookMethodName name of the public static hook method
 * @param methodReferences whether the method handles of {@code invoked} in {@code invokedynamic} instructions are
 *     replaced too
 * @param renamedCallerDescriptor exact descriptor of the enclosing method after a host type rename, if different
 */
@ApiStability(StabilityLevel.INTERNAL)
public record RedirectCall(
        MethodTarget invoked,
        int ordinal,
        String hookOwnerInternalName,
        String hookMethodName,
        boolean methodReferences,
        Optional<String> renamedCallerDescriptor)
        implements MethodTransformAction {

    /** {@link #ordinal()} value that replaces every matching call. */
    public static final int ALL = -1;

    public RedirectCall {
        Objects.requireNonNull(invoked, "invoked");
        Objects.requireNonNull(renamedCallerDescriptor, "renamedCallerDescriptor");
        if (ordinal < ALL) {
            throw new IllegalArgumentException("ordinal must be " + ALL + " (all calls) or at least 0, got " + ordinal);
        }
        if (invoked.name().equals("<init>") || invoked.name().equals("<clinit>")) {
            throw new IllegalArgumentException("constructor and class initialiser calls cannot be redirected");
        }
        if (methodReferences && ordinal != ALL) {
            throw new IllegalArgumentException("method references are redirected only with every call (ALL)");
        }
        HookReference.validate(hookOwnerInternalName, hookMethodName);
    }

    /** A redirect whose enclosing method keeps its descriptor. */
    public RedirectCall(
            MethodTarget invoked,
            int ordinal,
            String hookOwnerInternalName,
            String hookMethodName,
            boolean methodReferences) {
        this(invoked, ordinal, hookOwnerInternalName, hookMethodName, methodReferences, Optional.empty());
    }

    /** A redirect of calls only, not of method references. */
    public RedirectCall(MethodTarget invoked, int ordinal, String hookOwnerInternalName, String hookMethodName) {
        this(invoked, ordinal, hookOwnerInternalName, hookMethodName, false);
    }

    @Override
    public String describe() {
        return "redirect " + (ordinal == ALL ? "every call" : "call #" + ordinal)
                + (methodReferences ? " and method reference" : "") + " to " + invoked + " to "
                + hookOwnerInternalName.replace('/', '.') + "." + hookMethodName;
    }
}
