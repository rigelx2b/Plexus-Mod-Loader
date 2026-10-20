package dev.polyloader.internal.transform.engine.fixture;

/** Hooks for {@link CallSiteTarget}; defined by the same class loader as the transformed target. */
public final class CallSiteTargetHooks {

    private CallSiteTargetHooks() {}

    /** Replaces {@code Math.abs(int)}: static, so no receiver. */
    public static int abs(int n) {
        return Math.abs(n) + 1000;
    }

    /** Replaces {@code String.trim()}: the receiver comes first. */
    public static String trim(String receiver) {
        return receiver.trim() + "!";
    }

    public static void visitHeadFirst(CallSiteTarget target, String who) {
        target.log.add("head1");
    }

    public static void visitHeadSecond(CallSiteTarget target, String who) {
        target.log.add("head2");
    }

    public static String visitReturnFirst(CallSiteTarget target, String who, String returned) {
        target.log.add("return1");
        return returned + "1";
    }

    public static String visitReturnSecond(CallSiteTarget target, String who, String returned) {
        target.log.add("return2");
        return returned + "2";
    }

    /** Replaces the {@code toUpperCase()} call inside {@code visit}. */
    public static String shout(String receiver) {
        return receiver.toUpperCase() + "?";
    }
}
