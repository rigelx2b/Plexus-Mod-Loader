package dev.plexusmodloader.game.layer.v1_20_4;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Hooks for player interaction events and block break/place in Minecraft 1.20.4.
 */
public final class InteractionHooks {

    private static final MethodHandle PLACE_BLOCK;

    static {
        try {
            PLACE_BLOCK = MethodHandles.privateLookupIn(BlockItem.class, MethodHandles.lookup())
                    .findVirtual(
                            BlockItem.class,
                            "placeBlock",
                            MethodType.methodType(boolean.class, BlockPlaceContext.class, BlockState.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private InteractionHooks() {}

    /** Head of {@code ServerPlayerGameMode.useItemOn}. */
    public static InteractionResult onUseItemOn(
            ServerPlayerGameMode gameMode,
            ServerPlayer player,
            Level level,
            ItemStack stack,
            InteractionHand hand,
            BlockHitResult hit) {
        return null;
    }

    /** Head of {@code ServerPlayerGameMode.useItem}. */
    public static InteractionResult onUseItem(
            ServerPlayerGameMode gameMode, ServerPlayer player, Level level, ItemStack stack, InteractionHand hand) {
        return null;
    }

    /** Head of {@code Player.interactOn}. */
    public static InteractionResult onInteractOn(Player player, Entity target, InteractionHand hand) {
        return null;
    }

    /** Head of {@code Player.attack}. */
    public static boolean onAttack(Player player, Entity target) {
        return false;
    }

    /** Head of {@code ServerPlayerGameMode.destroyBlock(BlockPos)}. */
    public static Boolean onDestroyBlock(ServerPlayerGameMode gameMode, BlockPos pos) {
        return null;
    }

    /** Replaces the call to {@code placeBlock} in {@code BlockItem.place}. */
    public static boolean onPlaceBlock(BlockItem item, BlockPlaceContext placeContext, BlockState state) {
        try {
            return (boolean) PLACE_BLOCK.invokeExact(item, placeContext, state);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException("BlockItem.placeBlock failed", e);
        }
    }

    /** Before the return of {@code BlockItem.place}. */
    public static InteractionResult onPlaceReturn(
            BlockItem item, BlockPlaceContext placeContext, InteractionResult returned) {
        return returned;
    }
}
