package dev.polyloader.game.layer.v26_1.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.polyloader.api.devtools.gametest.GameTestContext;
import dev.polyloader.api.entity.PlayerView;
import dev.polyloader.api.resource.ResourceId;
import dev.polyloader.api.world.BlockPos;
import dev.polyloader.api.world.WorldView;
import dev.polyloader.game.layer.v26_1.Views;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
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
        // 26.1's GameTestHelper has no makeMockServerPlayer(GameType); this is what 26.2's does (javap): a
        // server player that is not added to the level, in survival.
        ServerLevel level = helper.getLevel();
        ServerPlayer player =
                new ServerPlayer(
                        level.getServer(),
                        level,
                        new GameProfile(UUID.randomUUID(), "test-mock-player"),
                        ClientInformation.createDefault()) {
                    @Override
                    public GameType gameMode() {
                        return GameType.SURVIVAL;
                    }
                };
        GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
        return Views.player(player);
    }

    @Override
    public void useBlock(BlockPos relative, PlayerView player) {
        helper.useBlock(Views.pos(relative), Views.gamePlayer(player));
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
