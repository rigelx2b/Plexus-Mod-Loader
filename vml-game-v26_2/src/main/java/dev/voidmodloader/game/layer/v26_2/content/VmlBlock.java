package dev.voidmodloader.game.layer.v26_2.content;

import dev.voidmodloader.api.content.block.BlockBehavior;
import dev.voidmodloader.api.content.block.BlockUse;
import dev.voidmodloader.game.layer.v26_2.Views;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** A mod block: a plain game block whose callbacks forward to the mod's {@link BlockBehavior}. */
final class VmlBlock extends Block {

    private final BlockBehavior behavior;

    VmlBlock(Properties properties, BlockBehavior behavior) {
        super(properties);
        this.behavior = behavior;
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return Interactions.toGame(
                behavior.onUse(new BlockUse(Views.world(level), Views.pos(pos), Views.player(player))),
                () -> super.useWithoutItem(state, level, pos, player, hit));
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        behavior.onSteppedOn(Views.world(level), Views.pos(pos), Views.entity(entity));
        super.stepOn(level, pos, state, entity);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer != null) {
            behavior.onPlaced(Views.world(level), Views.pos(pos), Views.entity(placer));
        }
    }
}
