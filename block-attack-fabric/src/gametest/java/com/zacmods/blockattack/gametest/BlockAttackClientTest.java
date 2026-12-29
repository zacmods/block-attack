package com.zacmods.blockattack.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.zacmods.blockattack.core.BlockAttackGame;
import com.zacmods.blockattack.core.Difficulty;
import com.zacmods.blockattack.fabric.block.GameBaseBlock;
import com.zacmods.blockattack.fabric.block.ModBlocks;
import com.zacmods.blockattack.fabric.block.entity.GameBaseBlockEntity;
import com.zacmods.blockattack.fabric.game.BlockTheme;
import com.zacmods.blockattack.fabric.game.BoardSettings;
import com.zacmods.blockattack.fabric.game.FrameStyle;
import com.zacmods.blockattack.fabric.item.ModItems;
import com.zacmods.blockattack.fabric.item.RemoteLink;
import com.zacmods.blockattack.fabric.network.SetupNetworking;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/**
 * Runs the real game: a player stands back from a board with a Remote and plays with real key presses.
 * Checks that the keys reach the game, and takes screenshots to look at. Not part of the mod jar.
 */
public class BlockAttackClientTest implements FabricClientGameTest {
	/** How far back the player stands. */
	private static final int BACK = 40;

	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			mc.options.renderDistance().set(10);
			mc.options.simulationDistance().set(10);
		});
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getServer().runOnServer(server -> setUp(server, new BlockPos(0, groundY(server), 0), Direction.NORTH,
					new BoardSettings(Difficulty.EASY, FrameStyle.FULL, BlockTheme.CONCRETE)));
			context.waitTicks(80);
			world.getServer().runOnServer(server -> SetupNetworking.open(player(server), base(server, new BlockPos(0, groundY(server), 0))));
			context.waitTicks(10);
			context.takeScreenshot("1-setup-menu");
			context.setScreen(() -> null);

			playOne(context, world, new BlockPos(0, groundOf(world), 0), "north");

			// A second board facing another way, at night, with beams and another theme.
			BlockPos second = new BlockPos(200, groundOf(world), 200);
			world.getServer().runOnServer(server -> {
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "time set midnight");
				setUp(server, second, Direction.EAST, new BoardSettings(Difficulty.NORMAL, FrameStyle.BEAMS, BlockTheme.WOOL));
			});
			context.waitTicks(100);
			playOne(context, world, second, "east-night");
		}
	}

	private static void playOne(ClientGameTestContext context, TestSingleplayerContext world, BlockPos at, String name) {
		world.getServer().runOnServer(server -> {
			Component problem = base(server, at).prepare(server.overworld());
			check(problem == null, "the board was refused: " + (problem == null ? "" : problem.getString()));
		});
		context.waitTicks(20);
		context.getInput().pressKey(InputConstants.KEY_UP);
		context.waitTicks(10);
		world.getServer().runOnServer(server -> check(!base(server, at).isReady() || !base(server, at).isRunning(), "unexpected state"));
		context.takeScreenshot("2-countdown-" + name);
		context.waitTicks(64);
		context.takeScreenshot("3-fleet-dropping-in-" + name);
		context.waitTicks(40);
		int start = world.getServer().computeOnServer(server -> game(server, at).cannonX());
		context.takeScreenshot("4-playing-" + name);

		context.getInput().holdKeyFor(InputConstants.KEY_LEFT, 8);
		context.waitTicks(3);
		int moved = world.getServer().computeOnServer(server -> game(server, at).cannonX());
		check(moved < start, "the left arrow didn't move the cannon: " + start + " to " + moved);

		context.getInput().holdKey(InputConstants.KEY_UP);
		boolean hit = false;
		for (int i = 0; i < 200 && !hit; i++) {
			context.waitTicks(2);
			hit = world.getServer().computeOnServer(server -> game(server, at) == null || game(server, at).shipsDestroyed() > 1);
		}
		context.waitTicks(4);
		context.takeScreenshot("5-ship-destroyed-" + name);
		context.waitTicks(60);
		context.takeScreenshot("6-later-" + name);
		context.getInput().releaseKey(InputConstants.KEY_UP);
		check(hit, "holding the fire key never hit a ship");
		context.getInput().pressKey(InputConstants.KEY_BACKSPACE);
		context.waitTicks(10);
		world.getServer().runOnServer(server -> check(base(server, at).isWaitingToResume() || !base(server, at).isRunning(),
				"Backspace didn't pause the game"));
		context.takeScreenshot("7-paused-" + name);
		world.getServer().runOnServer(server -> base(server, at).stop());
		context.waitTicks(100);
		context.takeScreenshot("8-scores-" + name);
	}

	private static void setUp(MinecraftServer server, BlockPos at, Direction facing, BoardSettings settings) {
		ServerLevel level = server.overworld();
		ServerPlayer player = player(server);
		BlockPos stand = at.relative(facing.getOpposite(), BACK);
		player.teleportTo(level, stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, Set.of(), facing.toYRot(), -24f, true);
		level.setBlock(at, ModBlocks.GAME_BASE.defaultBlockState().setValue(GameBaseBlock.FACING, facing), Block.UPDATE_ALL);
		base(server, at).applySettings(settings);
		ItemStack remote = new ItemStack(ModItems.REMOTE);
		remote.set(ModItems.REMOTE_LINK, new RemoteLink(GlobalPos.of(level.dimension(), at)));
		player.setItemInHand(InteractionHand.MAIN_HAND, remote);
	}

	private static int groundOf(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(BlockAttackClientTest::groundY);
	}

	private static int groundY(MinecraftServer server) {
		return server.overworld().getMinY() + 4;
	}

	private static ServerPlayer player(MinecraftServer server) {
		return server.getPlayerList().getPlayers().get(0);
	}

	private static GameBaseBlockEntity base(MinecraftServer server, BlockPos at) {
		return (GameBaseBlockEntity) server.overworld().getBlockEntity(at);
	}

	private static BlockAttackGame game(MinecraftServer server, BlockPos at) {
		return base(server, at).game();
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
