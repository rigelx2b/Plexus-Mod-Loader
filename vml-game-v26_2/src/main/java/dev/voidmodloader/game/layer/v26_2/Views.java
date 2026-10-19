package dev.voidmodloader.game.layer.v26_2;

import dev.voidmodloader.api.content.block.entity.BlockEntityView;
import dev.voidmodloader.api.content.block.state.BlockProperty;
import dev.voidmodloader.api.content.block.state.BlockStateView;
import dev.voidmodloader.api.entity.EntityView;
import dev.voidmodloader.api.entity.PlayerView;
import dev.voidmodloader.api.resource.ResourceId;
import dev.voidmodloader.api.world.BlockPos;
import dev.voidmodloader.api.world.StoredData;
import dev.voidmodloader.api.world.WorldView;
import dev.voidmodloader.game.layer.v26_2.content.BlockStates;
import dev.voidmodloader.game.layer.v26_2.content.ModBlockEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Converts between game objects and the Native API's views and value types. */
public final class Views {

    private Views() {}

    public static WorldView world(Level level) {
        return new LevelView(level);
    }

    public static PlayerView player(Player player) {
        return new PlayerEntityView(player);
    }

    public static EntityView entity(Entity entity) {
        return entity instanceof Player player ? player(player) : new GenericEntityView(entity);
    }

    /** The game player behind a view created by this layer. */
    public static Player gamePlayer(PlayerView view) {
        if (view instanceof PlayerEntityView player) {
            return player.player;
        }
        throw new IllegalArgumentException("Not a player view created by VML: " + view);
    }

    public static BlockPos pos(net.minecraft.core.BlockPos pos) {
        return new BlockPos(pos.getX(), pos.getY(), pos.getZ());
    }

    public static net.minecraft.core.BlockPos pos(BlockPos pos) {
        return new net.minecraft.core.BlockPos(pos.x(), pos.y(), pos.z());
    }

    public static ResourceId id(Identifier id) {
        return ResourceId.of(id.getNamespace(), id.getPath());
    }

    public static Identifier id(ResourceId id) {
        return Identifier.fromNamespaceAndPath(id.namespace(), id.path());
    }

    public static ResourceId blockId(Block block) {
        return id(BuiltInRegistries.BLOCK.getKey(block));
    }

    /** The registered block with this ID; {@link IllegalArgumentException} when there is none. */
    public static Block block(ResourceId id) {
        Identifier identifier = id(id);
        if (!BuiltInRegistries.BLOCK.containsKey(identifier)) {
            throw new IllegalArgumentException("No block " + id + " is registered");
        }
        return BuiltInRegistries.BLOCK.getValue(identifier);
    }

    /** The registered item with this ID; {@link IllegalArgumentException} when there is none. */
    public static Item item(ResourceId id) {
        Identifier identifier = id(id);
        if (!BuiltInRegistries.ITEM.containsKey(identifier)) {
            throw new IllegalArgumentException("No item " + id + " is registered");
        }
        return BuiltInRegistries.ITEM.getValue(identifier);
    }

    private record LevelView(Level level) implements WorldView {

        @Override
        public ResourceId dimension() {
            return id(level.dimension().identifier());
        }

        @Override
        public boolean isClientSide() {
            return level.isClientSide();
        }

        @Override
        public ResourceId blockAt(BlockPos pos) {
            return blockId(level.getBlockState(pos(pos)).getBlock());
        }

        @Override
        public boolean setBlock(BlockPos pos, ResourceId block) {
            Block gameBlock = block(block);
            if (level.isClientSide()) {
                throw new IllegalStateException("The client copy of the world cannot be changed");
            }
            return level.setBlock(
                    pos(pos), gameBlock.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
        }

        @Override
        public long gameTime() {
            return level.getGameTime();
        }

        @Override
        public List<PlayerView> players() {
            return level.players().stream().map(Views::player).toList();
        }

        @Override
        public BlockStateView stateAt(BlockPos pos) {
            return BlockStates.view(level.getBlockState(pos(pos)));
        }

        @Override
        public <T> boolean setProperty(BlockPos pos, BlockProperty<T> property, T value) {
            if (level.isClientSide()) {
                throw new IllegalStateException("The client copy of the world cannot be changed");
            }
            net.minecraft.core.BlockPos gamePos = pos(pos);
            BlockState current = level.getBlockState(gamePos);
            BlockState changed = BlockStates.with(current, property, value);
            return changed != current && level.setBlock(gamePos, changed, Block.UPDATE_ALL);
        }

        @Override
        public Optional<BlockEntityView> blockEntityAt(BlockPos pos) {
            return level.getBlockEntity(pos(pos)) instanceof ModBlockEntity entity
                    ? Optional.of(entity.view())
                    : Optional.empty();
        }

        @Override
        public StoredData storage(ResourceId id) {
            return WorldServices.storage(serverLevel(), id);
        }

        @Override
        public void schedule(int ticks, Runnable task) {
            WorldServices.schedule(serverLevel(), ticks, task);
        }

        private ServerLevel serverLevel() {
            if (level instanceof ServerLevel server) {
                return server;
            }
            throw new IllegalStateException("Only available on the server side");
        }
    }

    private static class GenericEntityView implements EntityView {

        final Entity entity;

        GenericEntityView(Entity entity) {
            this.entity = entity;
        }

        @Override
        public UUID uuid() {
            return entity.getUUID();
        }

        @Override
        public ResourceId type() {
            return id(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
        }

        @Override
        public String name() {
            return entity.getName().getString();
        }

        @Override
        public double x() {
            return entity.getX();
        }

        @Override
        public double y() {
            return entity.getY();
        }

        @Override
        public double z() {
            return entity.getZ();
        }

        @Override
        public BlockPos blockPos() {
            return pos(entity.blockPosition());
        }

        @Override
        public WorldView world() {
            return Views.world(entity.level());
        }

        @Override
        public String toString() {
            return type() + " " + name();
        }
    }

    private static final class PlayerEntityView extends GenericEntityView implements PlayerView {

        private final Player player;

        PlayerEntityView(Player player) {
            super(player);
            this.player = player;
        }

        @Override
        public void sendMessage(String text) {
            player.sendSystemMessage(Component.literal(text));
        }

        @Override
        public void give(ResourceId item, int count) {
            Item gameItem = item(item);
            if (count < 1) {
                throw new IllegalArgumentException("count must be >= 1: " + count);
            }
            if (player.level().isClientSide()) {
                throw new IllegalStateException("Items can only be given on the server");
            }
            int left = count;
            while (left > 0) {
                ItemStack stack = new ItemStack(gameItem, Math.min(left, gameItem.getDefaultMaxStackSize()));
                left -= stack.getCount();
                if (!player.getInventory().add(stack)) {
                    player.drop(stack, false);
                }
            }
        }

        @Override
        public int countItem(ResourceId item) {
            Item gameItem = item(item);
            Inventory inventory = player.getInventory();
            int total = 0;
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (stack.getItem() == gameItem) {
                    total += stack.getCount();
                }
            }
            return total;
        }

        @Override
        public ResourceId mainHandItem() {
            return id(BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()));
        }
    }
}
