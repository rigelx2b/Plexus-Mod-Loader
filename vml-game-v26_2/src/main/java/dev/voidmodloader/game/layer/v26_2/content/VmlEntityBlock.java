package dev.voidmodloader.game.layer.v26_2.content;

import dev.voidmodloader.api.content.block.BlockDefinition;
import dev.voidmodloader.api.content.block.BlockUse;
import dev.voidmodloader.api.content.block.entity.BlockEntityDefinition;
import dev.voidmodloader.api.content.block.entity.BlockEntityTicker;
import dev.voidmodloader.game.layer.v26_2.Views;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** A mod block with a block entity. */
final class VmlEntityBlock extends VmlBlock implements EntityBlock {

    private BlockEntityType<? extends BlockEntity> type;

    VmlEntityBlock(Properties properties, BlockDefinition definition) {
        super(properties, definition);
    }

    void setType(BlockEntityType<? extends BlockEntity> type) {
        this.type = type;
    }

    BlockEntityDefinition entityDefinition() {
        return definition().blockEntity().orElseThrow();
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return entityDefinition().inventoryRows() > 0
                ? new VmlContainerBlockEntity(type, pos, state, entityDefinition())
                : new VmlBlockEntity(type, pos, state, entityDefinition());
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> requested) {
        if (level.isClientSide()
                || requested != type
                || entityDefinition().ticker().isEmpty()) {
            return null;
        }
        BlockEntityTicker ticker = entityDefinition().ticker().get();
        return (tickLevel, pos, tickState, entity) -> ticker.tick(((ModBlockEntity) entity).view());
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        dev.voidmodloader.api.world.InteractionResult result =
                behavior().onUse(new BlockUse(Views.world(level), Views.pos(pos), Views.player(player)));
        if (result != dev.voidmodloader.api.world.InteractionResult.PASS) {
            return Interactions.toGame(result, () -> InteractionResult.PASS);
        }
        int rows = entityDefinition().inventoryRows();
        if (rows == 0) {
            return super.useWithoutItem(state, level, pos, player, hit);
        }
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof VmlContainerBlockEntity container) {
            player.openMenu(new SimpleMenuProvider(
                    (id, inventory, opener) ->
                            new ChestMenu(VmlEntityBlockMenus.type(rows), id, inventory, container, rows),
                    Component.translatable(entityDefinition().menuTitle())));
        }
        return InteractionResult.SUCCESS;
    }
}
