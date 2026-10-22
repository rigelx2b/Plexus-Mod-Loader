package dev.polyloader.compat.fabric;

import dev.polyloader.compat.bridge.BridgeClassTransformer;
import dev.polyloader.compat.bridge.GameClassBytes;
import java.util.Optional;

/**
 * The Fabric bridge's class stage, in Fabric Loader's order (ADR-0020): first what Fabric Loader's own transformer
 * does ({@code FabricTransformer}) — environment stripping of mod and library classes ({@link EnvironmentStripper})
 * and interface injection into Minecraft classes ({@link InterfaceInjector}; access widenings were already applied by
 * PolyLoader's transformer) — then Mixin. Mixin reads classes as they are after the first part ({@link
 * #preMixinView}), as Fabric Loader hands them to it.
 */
final class FabricClassTransformer implements BridgeClassTransformer {

    private final EnvironmentStripper stripper;
    private final InterfaceInjector injector;
    private final Optional<BridgeClassTransformer> mixin;

    FabricClassTransformer(
            EnvironmentStripper stripper, InterfaceInjector injector, Optional<BridgeClassTransformer> mixin) {
        this.stripper = stripper;
        this.injector = injector;
        this.mixin = mixin;
    }

    @Override
    public String name() {
        StringBuilder name = new StringBuilder("environment stripping");
        if (!injector.isEmpty()) {
            name.append(", interface injection (").append(injector.count()).append(" line(s))");
        }
        mixin.ifPresent(stage -> name.append(", then ").append(stage.name()));
        return name.toString();
    }

    @Override
    public byte[] transform(String className, byte[] bytes) {
        byte[] prepared = preMixin(stripper, injector, className, bytes);
        return mixin.isPresent() ? mixin.get().transform(className, prepared) : prepared;
    }

    @Override
    public byte[] generate(String className) {
        return mixin.map(stage -> stage.generate(className)).orElse(null);
    }

    private static byte[] preMixin(
            EnvironmentStripper stripper, InterfaceInjector injector, String className, byte[] bytes) {
        return injector.apply(className, stripper.apply(className, bytes));
    }

    /**
     * What Mixin reads: the game class loader's classes after environment stripping and interface injection, as
     * Fabric Loader hands Mixin classes after its own transformer.
     */
    static GameClassBytes preMixinView(
            GameClassBytes classes, EnvironmentStripper stripper, InterfaceInjector injector) {
        return new GameClassBytes() {
            @Override
            public Optional<byte[]> classBytes(String className) {
                return classes.classBytes(className).map(bytes -> preMixin(stripper, injector, className, bytes));
            }

            @Override
            public boolean isDefined(String className) {
                return classes.isDefined(className);
            }
        };
    }
}
