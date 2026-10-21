package dev.polyloader.game.layer.v26_2.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.polyloader.api.devtools.gametest.GameTestContext;
import dev.polyloader.api.entity.EntityView;
import dev.polyloader.api.entity.PlayerView;
import dev.polyloader.api.resource.ResourceId;
import dev.polyloader.api.world.BlockPos;
import dev.polyloader.api.world.Direction;
import dev.polyloader.api.world.InteractionResult;
import dev.polyloader.api.world.WorldView;
import dev.polyloader.game.layer.v26_2.Views;
import dev.polyloader.game.layer.v26_2.content.BlockStates;
import dev.polyloader.game.layer.v26_2.content.Interactions;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** {@link GameTestContext} over the game's {@link GameTestHelper}. */
final class GameTestContextView implements GameTestContext {

    private static final Logger LOGGER = LoggerFactory.getLogger("PolyLoader");

    private final GameTestHelper helper;

    GameTestContextView(GameTestHelper helper) {
        this.helper = helper;
    }

    @Override
    public WorldView world() {
        return Views.world(helper.getLevel());
    }

    @Override
    public BlockPos absolute(BlockPos relative) {
        return Views.pos(helper.absolutePos(Views.pos(relative)));
    }

    @Override
    public void setBlock(BlockPos relative, ResourceId block) {
        helper.setBlock(Views.pos(relative), Views.block(block));
    }

    @Override
    public void assertBlock(BlockPos relative, ResourceId expected) {
        helper.assertBlockPresent(Views.block(expected), Views.pos(relative));
    }

    @Override
    public void assertTrue(boolean condition, String message) {
        helper.assertTrue(condition, message);
    }

    @Override
    public PlayerView createMockPlayer() {
        return Views.player(helper.makeMockPlayer(GameType.SURVIVAL));
    }

    @Override
    public PlayerView createMockServerPlayer() {
        return Views.player(helper.makeMockServerPlayer(GameType.SURVIVAL));
    }

    @Override
    public void useBlock(BlockPos relative, PlayerView player) {
        helper.useBlock(Views.pos(relative), Views.gamePlayer(player));
    }

    @Override
    public InteractionResult interactBlock(PlayerView player, BlockPos relative, Direction face) {
        ServerPlayer serverPlayer = serverPlayer(player);
        net.minecraft.core.BlockPos pos = helper.absolutePos(Views.pos(relative));
        net.minecraft.core.Direction direction = BlockStates.toGame(face);
        Vec3 hit = Vec3.atCenterOf(pos).add(direction.getUnitVec3().scale(0.5));
        return Interactions.fromGame(serverPlayer.gameMode.useItemOn(
                serverPlayer,
                helper.getLevel(),
                serverPlayer.getMainHandItem(),
                InteractionHand.MAIN_HAND,
                new BlockHitResult(hit, direction, pos, false)));
    }

    @Override
    public InteractionResult interactItem(PlayerView player) {
        ServerPlayer serverPlayer = serverPlayer(player);
        return Interactions.fromGame(serverPlayer.gameMode.useItem(
                serverPlayer, helper.getLevel(), serverPlayer.getMainHandItem(), InteractionHand.MAIN_HAND));
    }

    @Override
    public InteractionResult interactEntity(PlayerView player, EntityView target) {
        ServerPlayer serverPlayer = serverPlayer(player);
        Entity entity = entity(target);
        return Interactions.fromGame(serverPlayer.interactOn(entity, InteractionHand.MAIN_HAND, entity.position()));
    }

    @Override
    public void attackEntity(PlayerView player, EntityView target) {
        serverPlayer(player).attack(entity(target));
    }

    @Override
    public boolean breakBlock(PlayerView player, BlockPos relative) {
        return serverPlayer(player).gameMode.destroyBlock(helper.absolutePos(Views.pos(relative)));
    }

    private static ServerPlayer serverPlayer(PlayerView player) {
        if (Views.gamePlayer(player) instanceof ServerPlayer serverPlayer) {
            return serverPlayer;
        }
        throw new IllegalArgumentException(
                "Interactions need a server player from createMockServerPlayer(), got " + player.name());
    }

    private Entity entity(EntityView target) {
        Entity entity = helper.getLevel().getEntity(target.uuid());
        if (entity == null) {
            throw new IllegalArgumentException("No entity " + target.uuid() + " in the test world");
        }
        return entity;
    }

    @Override
    public int runCommand(String command) {
        MinecraftServer server = helper.getLevel().getServer();
        CommandSourceStack source = server.createCommandSourceStack()
                .withLevel(helper.getLevel())
                .withPosition(Vec3.atBottomCenterOf(helper.absolutePos(net.minecraft.core.BlockPos.ZERO)));
        try {
            return server.getCommands().getDispatcher().execute(command, source);
        } catch (CommandSyntaxException e) {
            LOGGER.info("[PolyLoader] Game test command '{}' failed: {}", command, e.getMessage());
            return 0;
        }
    }

    @Override
    public void runAfter(int ticks, Runnable action) {
        helper.runAfterDelay(ticks, action);
    }

    @Override
    public void succeed() {
        helper.succeed();
    }

    @Override
    public void fail(String message) {
        helper.fail(message);
    }
}
