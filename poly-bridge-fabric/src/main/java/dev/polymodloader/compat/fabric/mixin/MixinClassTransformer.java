package dev.polymodloader.compat.fabric.mixin;

import dev.polymodloader.compat.bridge.BridgeClassTransformer;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;

/**
 * Applies Mixin to every class the game class loader defines and creates Mixin's synthetic classes, the two calls
 * Fabric Loader's Knot makes ({@code transformClassBytes} with the class bytes, or with {@code null} for a name no
 * jar holds).
 */
final class MixinClassTransformer implements BridgeClassTransformer {

    private final IMixinTransformer transformer;
    private final String name;

    MixinClassTransformer(IMixinTransformer transformer, String name) {
        this.transformer = transformer;
        this.name = name;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public byte[] transform(String className, byte[] bytes) {
        return transformer.transformClassBytes(className, className, bytes);
    }

    @Override
    public byte[] generate(String className) {
        return transformer.transformClassBytes(className, className, null);
    }
}
