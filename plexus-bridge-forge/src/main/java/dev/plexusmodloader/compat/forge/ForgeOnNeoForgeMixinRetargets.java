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
 */
final class ForgeOnNeoForgeMixinRetargets {

    private static final String CONTAINER_SCREEN = "net/minecraft/client/gui/screens/inventory/AbstractContainerScreen";

    private ForgeOnNeoForgeMixinRetargets() {}

    static List<ForeignMixinRetarget> all() {
        return List.of(
                new ForeignMixinRetarget(
                        CONTAINER_SCREEN,
                        "extractSlot",
                        "Lnet/minecraft/client/gui/GuiGraphicsExtractor;itemDecorations(Lnet/minecraft/client/gui/Font;"
                                + "Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V",
                        "L" + CONTAINER_SCREEN + ";renderSlotContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;"
                                + "Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/inventory/Slot;Ljava/lang/String;)V"));
    }
}
