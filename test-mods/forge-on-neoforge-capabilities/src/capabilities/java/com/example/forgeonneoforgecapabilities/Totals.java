package com.example.forgeonneoforgecapabilities;

import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.items.IItemHandler;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.slf4j.Logger;

/**
 * NeoForge moves items in and out of a Forge mod's block entities, in transactions that ask for more than one slot or side
 * (ADR-0051 170, 172). What a transaction was told it moved must be what the Forge handlers moved: otherwise items are
 * lost or made. Each result is one log line that {@code forgeOnNeoForgeCapabilities} expects.
 */
public final class Totals {

    private static final BlockPos FROM = new BlockPos(108, 120, 100);
    private static final BlockPos TO = new BlockPos(110, 120, 100);
    private static final BlockState STATE = Blocks.COMPARATOR.defaultBlockState();
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private Totals() {}

    public static void check(ServerLevel level, Logger log) {
        SharedRoom room = new SharedRoom(10, ItemStack.EMPTY, ItemStack.EMPTY);
        ResourceHandler<ItemResource> slots = place(level, TO, side -> room).side(Direction.UP);
        int agreed;
        try (Transaction transaction = Transaction.openRoot()) {
            agreed = slots.insert(0, stone(), 8, transaction) + slots.insert(1, stone(), 8, transaction);
            transaction.commit();
        }
        log(log, "two slots of one room: agreed to {}, hold {}", agreed, room.count());

        SharedRoom pool = new SharedRoom(64, new ItemStack(Items.STONE, 10));
        ResourceHandler<ItemResource> shown =
                place(level, FROM, side -> new SharedRoom.Side(pool, 0, 2)).side(Direction.UP);
        try (Transaction transaction = Transaction.openRoot()) {
            agreed = shown.extract(0, stone(), 10, transaction) + shown.extract(1, stone(), 10, transaction);
            transaction.commit();
        }
        log(log, "two slots that show one stack of 10: gave {}, {} left", agreed, pool.count());

        SharedRoom store = new SharedRoom(10, ItemStack.EMPTY);
        Placed sides = place(level, TO, side -> new SharedRoom.Side(store, 0, 1));
        try (Transaction transaction = Transaction.openRoot()) {
            agreed = sides.side(Direction.UP).insert(0, stone(), 8, transaction)
                    + sides.side(Direction.DOWN).insert(0, stone(), 8, transaction);
            transaction.commit();
        }
        log(log, "two sides of one room: agreed to {}, hold {}", agreed, store.count());

        SharedRoom fickle = new SharedRoom(64, new ItemStack(Items.STONE, 5), new ItemStack(Items.DIRT, 5)) {
            @Override
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return super.extractItem(simulate ? slot : 1, amount, simulate);
            }
        };
        SharedRoom taker = new SharedRoom(64, ItemStack.EMPTY);
        ResourceHandler<ItemResource> gives = place(level, FROM, side -> fickle).side(Direction.UP);
        ResourceHandler<ItemResource> takes = place(level, TO, side -> taker).side(Direction.UP);
        try (Transaction transaction = Transaction.openRoot()) {
            agreed = takes.insert(0, stone(), gives.extract(0, stone(), 5, transaction), transaction);
            transaction.commit();
        }
        log(
                log,
                "a slot that gives dirt for stone: agreed to {}, {} left, {} moved",
                agreed,
                fickle.count(),
                taker.count());

        manyMoves(level, log);
        level.setBlock(FROM, Blocks.AIR.defaultBlockState(), QUIET);
        level.setBlock(TO, Blocks.AIR.defaultBlockState(), QUIET);
    }

    /** Moves sevens from slot to slot; every third transaction is rolled back. */
    private static void manyMoves(ServerLevel level, Logger log) {
        SharedRoom from =
                new SharedRoom(192, new ItemStack(Items.STONE, 64), new ItemStack(Items.STONE, 30), ItemStack.EMPTY);
        SharedRoom to = new SharedRoom(80, ItemStack.EMPTY, new ItemStack(Items.DIRT, 5), ItemStack.EMPTY);
        ResourceHandler<ItemResource> source = place(level, FROM, side -> from).side(Direction.DOWN);
        ResourceHandler<ItemResource> target = place(level, TO, side -> to).side(Direction.UP);
        int least = Integer.MAX_VALUE;
        int most = 0;
        for (int turn = 0; turn < 30; turn++) {
            try (Transaction transaction = Transaction.openRoot()) {
                for (int slot = 0; slot < source.size(); slot++) {
                    try (Transaction one = Transaction.open(transaction)) {
                        int out = source.extract(slot, stone(), 7, one);
                        if (out > 0 && target.insert(stone(), out, one) == out) {
                            one.commit();
                        }
                    }
                }
                if (turn % 3 != 0) {
                    transaction.commit();
                }
            }
            least = Math.min(least, from.count() + to.count());
            most = Math.max(most, from.count() + to.count());
        }
        log(
                log,
                "30 transactions between two blocks with 99 items: {} to {} in all, {} in the second",
                least,
                most,
                to.count());
    }

    private static void log(Logger log, String text, Object... values) {
        log.info("[forge_on_neoforge_capabilities] " + text, values);
    }

    private static ItemResource stone() {
        return ItemResource.of(Items.STONE);
    }

    /** A block entity in the level, asked as NeoForge's own lookup asks it. */
    private record Placed(ServerLevel level, BlockPos pos, SidedBlockEntity block) {
        ResourceHandler<ItemResource> side(Direction side) {
            return Capabilities.Item.BLOCK.getCapability(level, pos, STATE, block, side);
        }
    }

    private static Placed place(ServerLevel level, BlockPos pos, Function<Direction, IItemHandler> sides) {
        level.setBlock(pos, STATE, QUIET);
        SidedBlockEntity block = new SidedBlockEntity(
                BuiltInRegistries.BLOCK_ENTITY_TYPE.getValue(Identifier.withDefaultNamespace("comparator")),
                pos,
                STATE,
                sides);
        level.setBlockEntity(block);
        return new Placed(level, pos, block);
    }
}
