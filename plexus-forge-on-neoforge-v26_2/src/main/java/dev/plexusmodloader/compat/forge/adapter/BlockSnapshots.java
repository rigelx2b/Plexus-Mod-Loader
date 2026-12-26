package dev.plexusmodloader.compat.forge.adapter;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.util.BlockSnapshot;

/**
 * Forge's {@code BlockSnapshot} of a NeoForge one. Forge's public factories read the block that is in the level now; in a
 * placement event that is the new block, so the snapshot of the replaced one is made with Forge's private constructor.
 */
final class BlockSnapshots {

    private static final MethodHandle CREATE;

    static {
        try {
            CREATE = MethodHandles.privateLookupIn(BlockSnapshot.class, MethodHandles.lookup())
                    .findConstructor(
                            BlockSnapshot.class,
                            MethodType.methodType(
                                    void.class,
                                    ResourceKey.class,
                                    LevelAccessor.class,
                                    BlockPos.class,
                                    BlockState.class,
                                    CompoundTag.class,
                                    int.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private BlockSnapshots() {}

    /** Runs the class initializer, so a Forge release without the constructor fails at start and not in an event. */
    static void prepare() {}

    static BlockSnapshot forge(net.neoforged.neoforge.common.util.BlockSnapshot snapshot) {
        try {
            return (BlockSnapshot) CREATE.invokeExact(
                    snapshot.getDimension(),
                    snapshot.getLevel(),
                    snapshot.getPos(),
                    snapshot.getState(),
                    snapshot.getTag(),
                    snapshot.getFlags());
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException("Forge's BlockSnapshot could not be made", e);
        }
    }
}
