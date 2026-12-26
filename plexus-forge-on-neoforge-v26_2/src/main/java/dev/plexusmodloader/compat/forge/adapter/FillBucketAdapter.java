package dev.plexusmodloader.compat.forge.adapter;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.common.util.Result;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Forge's {@code FillBucketEvent}, which NeoForge does not have. The game Forge patches posts it at the start of {@code
 * BucketItem.use}, with the block the bucket points at; nothing but the item cooldown stands between that and NeoForge's
 * {@code RightClickItem}, so it is posted there, after every other listener, for an item whose {@code use} is {@code
 * BucketItem}'s own.
 */
public final class FillBucketAdapter implements ForgeAdapter {

    /** Whether an item class uses {@code BucketItem.use} as it is. */
    private static final ClassValue<Boolean> VANILLA_USE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> item) {
            try {
                return item.getMethod("use", Level.class, Player.class, InteractionHand.class)
                                .getDeclaringClass()
                        == BucketItem.class;
            } catch (NoSuchMethodException e) {
                return false;
            }
        }
    };

    @Override
    public void install(AdapterHost host) {
        host.game()
                .addListener(
                        EventPriority.LOWEST,
                        false,
                        PlayerInteractEvent.RightClickItem.class,
                        FillBucketAdapter::useBucket);
    }

    private static void useBucket(PlayerInteractEvent.RightClickItem event) {
        ItemStack bucket = event.getItemStack();
        if (!FillBucketEvent.BUS.hasListeners()
                || !(bucket.getItem() instanceof BucketItem item)
                || !VANILLA_USE.get(item.getClass())) {
            return;
        }
        Player player = event.getEntity();
        HitResult target = Item.getPlayerPOVHitResult(event.getLevel(), player, fluids(item));
        FillBucketEvent forge = new FillBucketEvent(player, bucket, event.getLevel(), target);
        if (FillBucketEvent.BUS.post(forge)) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        } else if (forge.getResult() == Result.ALLOW) {
            if (!player.getAbilities().instabuild) {
                bucket.shrink(1);
                if (bucket.isEmpty()) {
                    player.setItemInHand(event.getHand(), forge.getFilledBucket());
                } else if (!player.getInventory().add(forge.getFilledBucket())) {
                    drop(player, forge.getFilledBucket());
                }
            }
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    /** What the bucket looks at, as {@code BucketItem.use} passes it on every release; 26.1 has no getter for it. */
    private static ClipContext.Fluid fluids(BucketItem bucket) {
        return bucket.content == Fluids.EMPTY ? ClipContext.Fluid.SOURCE_ONLY : ClipContext.Fluid.NONE;
    }

    /** Drops {@code stack} at the player, as {@code Player.drop} does, whose parameters differ between releases. */
    private static void drop(Player player, ItemStack stack) {
        if (!stack.isEmpty() && player.level() instanceof ServerLevel level) {
            ItemEntity item = new ItemEntity(level, player.getX(), player.getEyeY() - 0.3, player.getZ(), stack);
            item.setPickUpDelay(40);
            level.addFreshEntity(item);
        }
    }
}
