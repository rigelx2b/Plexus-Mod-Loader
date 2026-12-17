package dev.plexusmodloader.compat.forge;

import dev.plexusmodloader.compat.bridge.ForeignMixinRetarget;
import java.util.List;

/**
 * Forge on NeoForge (ADR-0051 67): calls NeoForge's patch moved that MinecraftForge mods' mixins inject right after
 * ({@link ForeignMixinRetarget}). Kept apart from {@link NeoForgeInjectionPoints}, which the Fabric bridge reads too:
 * these rules rewrite Forge mods' mixin classes for NeoForge's own Mixin.
 *
 * <p>{@code AbstractContainerScreen.extractSlot} (Highlighter's {@code AbstractContainerScreenMixin}, an {@code @Inject}
 * after {@code itemDecorations} with {@code shift = AFTER}), from {@code javap} on NeoForge {@code 26.2.0.93} and
 * {@code 26.3.0.98}: the patched {@code extractSlot(GuiGraphicsExtractor, Slot, int, int)V} no longer calls {@code
 * GuiGraphicsExtractor.itemDecorations}; its last instruction before {@code return} is {@code invokevirtual
 * AbstractContainerScreen.renderSlotContents(GuiGraphicsExtractor, ItemStack, Slot, String)V}, and {@code
 * renderSlotContents} ends with {@code invokevirtual GuiGraphicsExtractor.itemDecorations(...)V} and then {@code
 * return}. Right after {@code renderSlotContents} in {@code extractSlot} is the point right after {@code itemDecorations}
 * in MinecraftForge's {@code extractSlot}. {@link dev.plexusmodloader.compat.bridge.ForeignMixinRetargets} checks that
 * shape in the patched class before it moves an injection.
 *
 * <p>{@code SoundEngine.play} (Sound Physics Remastered's {@code SoundSystemMixin}, a {@code @ModifyArg} at {@code
 * Multimap.put}), from {@code javap} on NeoForge {@code 26.3.0.98} and {@code 26.3.0.119} (ADR-0051 73): on 26.3.0.98
 * {@code play(SoundInstance)} holds the vanilla body with its {@code Multimap.put}; on 26.3.0.119 it posts NeoForge's
 * sound event ({@code ClientHooks.playSound}), returns {@code NOT_STARTED} when that gives null, and otherwise returns
 * {@code playWithoutEvent(SoundInstance)}, a new private method with the same descriptor that holds the vanilla body,
 * {@code Multimap.put} included (its lambdas are renamed {@code lambda$playWithoutEvent$N}). The rule moves such an
 * injection into {@code playWithoutEvent} only where {@code play} has that shape, so it changes nothing on 26.2 and
 * 26.3.0.98.
 */
final class ForgeOnNeoForgeMixinRetargets {

    private static final String CONTAINER_SCREEN = "net/minecraft/client/gui/screens/inventory/AbstractContainerScreen";
    private static final String SOUND_ENGINE = "net/minecraft/client/sounds/SoundEngine";

    private ForgeOnNeoForgeMixinRetargets() {}

    static List<ForeignMixinRetarget> all() {
        return List.of(
                new ForeignMixinRetarget(
                        CONTAINER_SCREEN,
                        "extractSlot",
                        "Lnet/minecraft/client/gui/GuiGraphicsExtractor;itemDecorations(Lnet/minecraft/client/gui/Font;"
                                + "Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V",
                        "L" + CONTAINER_SCREEN + ";renderSlotContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;"
                                + "Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/inventory/Slot;Ljava/lang/String;)V"),
                new ForeignMixinRetarget(
                        SOUND_ENGINE,
                        "play",
                        "Lcom/google/common/collect/Multimap;put(Ljava/lang/Object;Ljava/lang/Object;)Z",
                        "playWithoutEvent(Lnet/minecraft/client/resources/sounds/SoundInstance;)"
                                + "Lnet/minecraft/client/sounds/SoundEngine$PlayResult;",
                        ForeignMixinRetarget.Kind.MOVED_BODY));
    }
}
