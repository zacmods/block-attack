package com.zacmods.theyattack.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.zacmods.theyattack.core.TheyAttackGame;
import com.zacmods.theyattack.core.Difficulty;
import com.zacmods.theyattack.core.Input;
import com.zacmods.theyattack.fabric.block.GameBaseBlock;
import com.zacmods.theyattack.fabric.block.ModBlocks;
import com.zacmods.theyattack.fabric.block.entity.GameBaseBlockEntity;
import com.zacmods.theyattack.fabric.game.BlockTheme;
import com.zacmods.theyattack.fabric.game.BoardSettings;
import com.zacmods.theyattack.fabric.game.FrameStyle;
import com.zacmods.theyattack.fabric.item.ModItems;
import com.zacmods.theyattack.fabric.item.RemoteLink;
import com.zacmods.theyattack.fabric.network.SetupNetworking;
import java.lang.reflect.Field;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

/**
 * Runs the real game: a player stands back from a board with a Remote and plays with real key presses.
 * Checks that the keys reach the game, and takes screenshots to look at. Not part of the mod jar.
 */
public class TheyAttackClientTest implements FabricClientGameTest {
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

			bonusShipAndLaterWaves(context, world, new BlockPos(0, groundOf(world), 0));

			// A second board facing another way, at night, with beams and another theme.
			BlockPos second = new BlockPos(200, groundOf(world), 200);
			world.getServer().runOnServer(server -> {
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "time set midnight");
				setUp(server, second, Direction.EAST, new BoardSettings(Difficulty.NORMAL, FrameStyle.BEAMS, BlockTheme.WOOL));
			});
			context.waitTicks(100);
			playOne(context, world, second, "east-night");

			if (FabricLoader.getInstance().isModLoaded("blockfall")) {
				blockfallToo(context, world);
			}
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
		gallery(context, "fleet-" + name);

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
		gallery(context, "action-" + name);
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

	/** Skips ahead to wave 7 with a bonus ship overhead, then plays on to the end of the game. */
	private static void bonusShipAndLaterWaves(ClientGameTestContext context, TestSingleplayerContext world, BlockPos at) {
		world.getServer().runOnServer(server -> check(base(server, at).prepare(server.overworld()) == null, "the board was refused"));
		context.waitTicks(10);
		context.getInput().pressKey(InputConstants.KEY_UP);
		context.waitTicks(110);
		// One ship left, off to the side. The shot and the bonus ship arrive at the same place together.
		world.getServer().runOnServer(server -> {
			skipTo(base(server, at), "phase", "PLAYING", "wave", "7", "fleet", "100000" + "000000".repeat(3), "fleetat", "0,15,1,1000,0",
					"bonus", "15,1", "bonustimers", "-1,2", "cannon", "25,0", "shots", "-", "bombs", "-", "bombtimers", "100000,1");
			game(server, at).press(Input.FIRE);
			game(server, at).release(Input.FIRE);
		});
		context.waitTicks(8);
		context.takeScreenshot("9-bonus-ship");
		context.waitTicks(25);
		world.getServer().runOnServer(server -> {
			check(game(server, at).bonusShipsDestroyed() == 1, "the shot missed the bonus ship");
			skipTo(base(server, at), "fleetat", "25,15,1,1000,0", "cannon", "25,0");
			game(server, at).press(Input.FIRE);
			game(server, at).release(Input.FIRE);
		});
		context.waitTicks(20);
		world.getServer().runOnServer(server -> check(game(server, at).phase() == TheyAttackGame.Phase.WAVE_CLEARED, "wave 7 wasn't cleared"));
		context.takeScreenshot("10-wave-cleared");
		context.waitTicks(90);
		world.getServer().runOnServer(server -> check(game(server, at).wave() == 8 && game(server, at).shipsLeft() == 24
				&& game(server, at).phase() != TheyAttackGame.Phase.ENTERING, "wave 8 didn't arrive"));
		context.takeScreenshot("11-wave-8");
		gallery(context, "wave-8");
		// Nobody at the controls: sooner or later the bombs or the fleet win.
		boolean over = false;
		for (int i = 0; i < 400 && !over; i++) {
			context.waitTicks(5);
			over = world.getServer().computeOnServer(server -> game(server, at) == null);
		}
		check(over, "the game never ended");
		context.takeScreenshot("12-game-over");
		world.getServer().runOnServer(server -> {
			check(player(server).getInventory().countItem(Items.EMERALD) == 1, "no emerald for the bonus ship");
			check(base(server, at).highScores().best() > 700, "the score wasn't recorded");
		});
		context.waitTicks(80);
	}

	/** Swaps the running game for the same one with some of its saved values changed. */
	private static void skipTo(GameBaseBlockEntity base, String... keysAndValues) {
		String save = base.game().save();
		for (int i = 0; i < keysAndValues.length; i += 2) {
			save = save.replaceFirst("(^|;)" + keysAndValues[i] + "=[^;]*;", "$1" + keysAndValues[i] + "=" + keysAndValues[i + 1] + ";");
		}
		try {
			Field field = GameBaseBlockEntity.class.getDeclaredField("game");
			field.setAccessible(true);
			field.set(base, TheyAttackGame.load(save));
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** With Blockfall installed as well, the same arrow keys play whichever game's Remote is in hand. */
	private static void blockfallToo(ClientGameTestContext context, TestSingleplayerContext world) {
		int y = groundOf(world);
		run(world, "time set noon");
		run(world, "tp @a 400.5 " + y + " 422.5 180 -20");
		context.waitTicks(80);
		run(world, "setblock 400 " + y + " 400 blockfall:game_base[facing=north]");
		run(world, "item replace entity @a weapon.mainhand with blockfall:remote[blockfall:remote_link={dimension:\"minecraft:overworld\",pos:[I;400,"
				+ y + ",400]}]");
		context.waitTicks(10); // the base joins in on its first tick
		run(world, "execute as @a at @s run blockfall start easy");
		context.waitTicks(20);
		context.getInput().pressKey(InputConstants.KEY_LEFT);
		context.waitTicks(110);
		int pieces = world.getServer().computeOnServer(server -> server.overworld().getEntities(EntityTypes.BLOCK_DISPLAY,
				e -> e.entityTags().contains("blockfall")).size());
		context.takeScreenshot("13-blockfall-too");
		check(pieces > 0, "Blockfall didn't start from a key press with They Attack! installed");
	}

	/** Full-size pictures for the mod's page, without the interface. */
	private static void gallery(ClientGameTestContext context, String name) {
		// F1 hides the interface, which would be drawn in the wrong place at this size.
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTick();
		context.takeScreenshot(TestScreenshotOptions.of("gallery-" + name).withSize(1920, 1080));
		context.getInput().pressKey(InputConstants.KEY_F1);
		context.waitTick();
	}

	private static void run(TestSingleplayerContext world, String command) {
		world.getServer().runOnServer(server -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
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
		return world.getServer().computeOnServer(TheyAttackClientTest::groundY);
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

	private static TheyAttackGame game(MinecraftServer server, BlockPos at) {
		return base(server, at).game();
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
