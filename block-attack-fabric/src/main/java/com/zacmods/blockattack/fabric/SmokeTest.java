package com.zacmods.blockattack.fabric;

import com.zacmods.blockattack.core.BlockAttackGame;
import com.zacmods.blockattack.core.Difficulty;
import com.zacmods.blockattack.core.Input;
import com.zacmods.blockattack.core.Layout;
import com.zacmods.blockattack.fabric.block.BunkerBlock;
import com.zacmods.blockattack.fabric.block.FrameBlock;
import com.zacmods.blockattack.fabric.block.GameBaseBlock;
import com.zacmods.blockattack.fabric.block.ModBlocks;
import com.zacmods.blockattack.fabric.block.entity.GameBaseBlockEntity;
import com.zacmods.blockattack.fabric.game.BlockTheme;
import com.zacmods.blockattack.fabric.game.BoardGeometry;
import com.zacmods.blockattack.fabric.game.BoardOwnership;
import com.zacmods.blockattack.fabric.game.BoardSettings;
import com.zacmods.blockattack.fabric.game.BoardVisuals;
import com.zacmods.blockattack.fabric.game.FrameStyle;
import com.zacmods.blockattack.fabric.game.Part;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * An end-to-end check that runs only when the environment variable BLOCKATTACK_SMOKE_TEST is set (the
 * GitHub build does this with a real dedicated server). It places a Game Base, plays a little, and
 * checks the world at each step, then shuts the server down. Never active in normal play.
 */
public final class SmokeTest {
	private static final String PREFIX = "[Block Attack smoke test] ";
	private static final BlockPos BASE = new BlockPos(8, 200, 8);
	private static final BoardGeometry GEOMETRY = new BoardGeometry(BASE, Direction.NORTH);
	/** A spot no board uses, for the orphan check. */
	private static final BlockPos ORPHAN = new BlockPos(8, 260, 12);
	/** Inside the playfield, nothing to do with the frame or bunkers. */
	private static final BlockPos OBSTACLE = GEOMETRY.cell(50, 20);
	private static final BlockPos GRASS = GEOMETRY.cell(3, 0);

	private static int tick;
	/** Ticks spent on the current step waiting for something that takes a varying time. */
	private static int waited;
	private static boolean finished;
	private static long lastScore;
	/** 1: play, check everything, then leave a game running and save. 2: check that game came back. */
	private static int phase;

	private SmokeTest() {
	}

	public static void registerIfEnabled() {
		String env = System.getenv("BLOCKATTACK_SMOKE_TEST");
		if (env == null) {
			return;
		}
		phase = "2".equals(env) ? 2 : 1;
		BlockAttack.LOGGER.info(PREFIX + "enabled, phase " + phase);
		// Force-load the test chunks at startup, then give them time to load fully (entities included)
		// before placing anything, as they would be with a player standing there.
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			for (int cx = -3; cx <= 3; cx++) {
				for (int cz = -1; cz <= 1; cz++) {
					server.overworld().setChunkForced(cx, cz, true);
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(SmokeTest::onTick);
	}

	private static void onTick(MinecraftServer server) {
		if (finished) {
			return;
		}
		tick++;
		try {
			if (phase == 2) {
				stepAfterReload(server.overworld());
			} else {
				step(server.overworld());
			}
		} catch (Throwable t) {
			BlockAttack.LOGGER.error(PREFIX + "FAIL at tick " + tick + ": " + t.getMessage(), t);
			finish(server);
		}
	}

	/** Holds the clock on this step until the condition is true, for up to {@code limit} ticks. */
	private static boolean waitFor(boolean condition, int limit) {
		if (condition || waited >= limit) {
			waited = 0;
			return true;
		}
		waited++;
		tick--;
		return false;
	}

	private static void step(ServerLevel level) {
		switch (tick) {
			case 1 -> {
				checkGeometry();
				checkLooks();
			}
			case 40 -> placeBase(level);
			case 60 -> {
				level.setBlock(OBSTACLE, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
				GameBaseBlockEntity base = base(level);
				base.applySettings(new BoardSettings(Difficulty.EASY, FrameStyle.BASE_ONLY, BlockTheme.CONCRETE));
				check(base.prepare(level) != null && !base.hasBoard(), "the board was built over a block in the way");
				check(level.getBlockState(GEOMETRY.cell(0, -1)).isAir(), "a refused board left frame blocks");
				level.setBlock(OBSTACLE, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				pass("a block in the way stops the board being built, and nothing is changed");

				level.setBlock(GRASS.below(), Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
				level.setBlock(GRASS, Blocks.SHORT_GRASS.defaultBlockState(), Block.UPDATE_CLIENTS);
				check(base.prepare(level) != null, "dirt should be in the way");
				level.setBlock(GRASS.below(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				Component problem = base.prepare(level);
				check(problem == null, "start refused: " + (problem == null ? "" : problem.getString()));
				check(level.getBlockState(GRASS).isAir(), "grass was left on the board");
				check(base.isReady() && !base.isRunning(), "board should be ready, not running");
				checkFrame(level, FrameBlock.Look.METAL, null);
				pass("grass is cleared; the board is built with just its base, waiting for a key");
				base.applySettings(new BoardSettings(Difficulty.EASY, FrameStyle.BEAMS, BlockTheme.CONCRETE));
			}
			case 63 -> {
				// Lighting is worked out off the main thread, so give it up to 5 seconds on a busy machine.
				if (!waitFor(level.getBrightness(LightLayer.BLOCK, GEOMETRY.cell(0, 5)) >= 13, 100)) {
					return;
				}
				checkFrame(level, FrameBlock.Look.METAL, FrameBlock.Look.LIGHT);
				check(count(level, BoardVisuals.DECOR_TAG) == 4, "expected 4 Light beam parts, found " + count(level, BoardVisuals.DECOR_TAG));
				check(level.getBrightness(LightLayer.BLOCK, GEOMETRY.cell(0, 5)) >= 13, "the playfield beside a beam isn't lit");
				pass("Light beams: lit side columns on a metal base");
				base(level).applySettings(new BoardSettings(Difficulty.EASY, FrameStyle.FULL, BlockTheme.CONCRETE));
			}
			case 66 -> {
				checkFrame(level, FrameBlock.Look.METAL, FrameBlock.Look.METAL);
				check(count(level, BoardVisuals.DECOR_TAG) == 0, "beams were left after switching to the metal frame");
				level.setBlock(ORPHAN, ModBlocks.BUNKER.defaultBlockState(), Block.UPDATE_ALL);
				BoardOwnership.removeIfOrphan(level, ORPHAN);
				check(level.getBlockState(ORPHAN).isAir(), "an orphan bunker block wasn't removed");
				// The far corners are what a board this wide could lose track of.
				for (BlockPos p : GEOMETRY.frame()) {
					check(!BoardOwnership.isOrphan(level, p), "the board's own frame was seen as an orphan at " + p.toShortString());
				}
				pass("orphan blocks remove themselves; the whole frame, corner to corner, stays");
			}
			case 80 -> {
				check(!base(level).isRunning() && pieces(level) == 0, "pieces appeared before any key was pressed");
				check(texts(level) == 1, "expected the Ready text, found " + texts(level));
				base(level).tap(Input.FIRE); // the first key starts the countdown
			}
			case 110 -> {
				check(!base(level).isRunning(), "game started before the countdown finished");
				pass("nothing happens until a key is pressed, then it counts down");
			}
			case 150 -> {
				GameBaseBlockEntity base = base(level);
				check(base.isRunning() && base.game().phase() == BlockAttackGame.Phase.ENTERING, "the fleet should be dropping in");
				double lowest = ships(level).stream().mapToDouble(Display::getY).min().orElse(0);
				check(lowest > GEOMETRY.cell(0, Layout.FLEET_START_Y).getY(), "the fleet isn't above its place while entering");
			}
			case 175 -> {
				BlockAttackGame game = base(level).game();
				check(game.phase() == BlockAttackGame.Phase.PLAYING, "expected PLAYING, was " + game.phase());
				check(ships(level).size() == Layout.FLEET_SIZE, "expected 24 ship displays, found " + ships(level).size());
				check(count(level, BoardVisuals.CANNON_TAG) == 1, "expected 1 cannon display");
				for (BlockAttackGame.Ship ship : game.ships()) {
					BlockPos at = GEOMETRY.cell(ship.x(), ship.y());
					check(ships(level).stream().anyMatch(d -> d.getX() == at.getX() && d.getY() == at.getY() && d.getZ() == at.getZ()),
							"no display where the game says a ship is, " + at.toShortString());
				}
				check(bunkerBlocks(level) == 64, "expected 64 bunker blocks, found " + bunkerBlocks(level));
				pass("the fleet dropped in: 24 ships where the game says they are, a cannon and 4 bunkers");
				base(level).tap(Input.FIRE);
			}
			case 178 -> {
				check(count(level, BoardVisuals.PROJECTILE_TAG) >= 1, "no shot in the air after firing");
				base(level).game().press(Input.FIRE); // keep firing
			}
			case 179 -> {
				BlockAttackGame game = base(level).game();
				if (!waitFor(game == null || game.shipsDestroyed() >= 3, 600)) {
					return;
				}
				check(game != null && game.shipsDestroyed() >= 3, "held fire didn't destroy 3 ships in 30 seconds");
				check(ships(level).size() == game.shipsLeft(), "displays and ships don't match: " + ships(level).size() + ", " + game.shipsLeft());
				check(count(level, BoardVisuals.DEBRIS_TAG) > 0, "no debris from a destroyed ship");
				checkBunkers(level, game);
				pass("firing works: 3 ships destroyed, their displays gone, debris falling, score " + game.score());
				level.setBlock(GEOMETRY.cell(Layout.bunkerX(0) + 3, Layout.BUNKER_TOP), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
			case 181 -> {
				checkBunkers(level, base(level).game());
				pass("a bunker block that goes missing is put back");
				BlockAttack.LOGGER.info(PREFIX + "average server tick: " + level.getServer().getAverageTickTimeNanos() / 1_000_000.0 + " ms");
			}
			case 182 -> {
				lastScore = base(level).game().score();
				base(level).stop();
			}
			case 260 -> {
				check(!base(level).isRunning(), "game still running after stop");
				check(pieces(level) == 0, "displays left after stop: " + pieces(level));
				check(bunkerBlocks(level) == 0, "bunkers left after stop: " + bunkerBlocks(level));
				check(base(level).highScores().best() == lastScore && lastScore > 0, "the game isn't on the high-score table");
				pass("stopping clears the board and records the score");
				level.setBlock(BASE, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
			case 265 -> {
				for (BlockPos p : GEOMETRY.footprint()) {
					check(level.getBlockState(p).isAir(), "not air after breaking base at " + p.toShortString());
				}
				check(count(level, BoardVisuals.TAG) == 0 && texts(level) == 0, "display entities left after breaking base");
				pass("breaking the base removes everything");
			}
			case 280 -> placeBase(level);
			case 285 -> {
				GameBaseBlockEntity base = base(level);
				base.applySettings(new BoardSettings(Difficulty.EASY, FrameStyle.COPPER, BlockTheme.ORES));
				check(base.prepare(level) == null, "second start refused");
				base.tap(Input.FIRE);
			}
			case 390 -> {
				check(base(level).isRunning(), "second game didn't start");
				base(level).game().press(Input.FIRE);
			}
			case 391 -> {
				BlockAttackGame game = base(level).game();
				if (!waitFor(game == null || game.score() > 0, 600)) {
					return;
				}
				check(game != null && game.score() > 0, "nothing hit in the game to save");
				BlockAttack.LOGGER.info(PREFIX + "leaving a game running with score " + game.score());
				BlockAttack.LOGGER.info(PREFIX + "PASS phase 1");
				finish(level.getServer());
			}
			default -> check(tick < 600, "timed out");
		}
	}

	/** Phase 2: the server was stopped mid-game and started again. */
	private static void stepAfterReload(ServerLevel level) {
		switch (tick) {
			case 60 -> {
				GameBaseBlockEntity base = base(level);
				check(base.isWaitingToResume(), "the saved game didn't come back waiting for a key");
				BlockAttackGame game = base.game();
				check(game.score() > 0, "the saved game lost its score");
				check(ships(level).size() == game.shipsLeft(), "displays and ships don't match after a restart: "
						+ ships(level).size() + ", " + game.shipsLeft());
				checkBunkers(level, game);
				checkFrame(level, FrameBlock.Look.COPPER, FrameBlock.Look.COPPER);
				pass("after a restart the game is back, paused, with its fleet, bunkers and score");
				base.tap(Input.LEFT); // any key: countdown, then carry on
			}
			case 100 -> check(base(level).isWaitingToResume(), "resumed before the countdown finished");
			case 180 -> {
				GameBaseBlockEntity base = base(level);
				check(!base.isWaitingToResume() && base.isRunning() && !base.game().isPaused(), "the game didn't carry on after the countdown");
				check(texts(level) == 1, "expected 1 score text after reload, found " + texts(level));
				check(ships(level).size() == base.game().shipsLeft() && count(level, BoardVisuals.CANNON_TAG) <= 1,
						"leftover displays after the restart");
				pass("a key and a countdown carry the saved game on, with no leftover displays");
				base.setPaused(true); // what the Remote's Pause key does
			}
			case 181 -> {
				check(base(level).isWaitingToResume(), "pause didn't hold the game");
				lastScore = base(level).game().save().hashCode();
			}
			case 200 -> {
				check(base(level).game().save().hashCode() == lastScore, "the game moved while paused");
				base(level).setPaused(false);
			}
			case 280 -> {
				check(!base(level).isWaitingToResume(), "didn't carry on after pause and countdown");
				pass("pause holds the game; continuing counts down first");
				BlockAttack.LOGGER.info(PREFIX + "PASS phase 2");
				finish(level.getServer());
			}
			default -> check(tick < 600, "timed out");
		}
	}

	// ------------------------------------------------------------------ checks

	/** Positions and ownership agree whichever way the base faces. */
	private static void checkGeometry() {
		for (Direction facing : Direction.Plane.HORIZONTAL) {
			BoardGeometry g = new BoardGeometry(BASE, facing);
			for (BlockPos p : g.footprint()) {
				check(g.contains(p), facing + " board doesn't contain its own " + p.toShortString());
				check(!g.contains(p.relative(facing)) && !g.contains(p.relative(facing.getOpposite())), facing + " board is too thick");
			}
			check(g.frame().stream().allMatch(g::contains), facing + " frame is outside the board");
			check(!g.contains(g.cell(-2, 5)) && !g.contains(g.cell(BoardGeometry.WIDTH + 1, 5)) && !g.contains(g.cell(5, -2))
					&& !g.contains(g.cell(5, BoardGeometry.HEIGHT)), facing + " board is too big");
			check(g.cell(BoardGeometry.WIDTH / 2, -1).equals(BASE.relative(facing)), facing + " board isn't centred on its base");
		}
		pass("board positions are right for all four directions");
	}

	/** Every vanilla block named by a theme exists. */
	private static void checkLooks() {
		for (BlockTheme theme : BlockTheme.values()) {
			for (Part part : Part.values()) {
				check(!theme.vanillaLook(part).isAir(), "no block called " + theme.blockName(part));
			}
			check(!theme.bunker().vanillaLook().isAir(), "no block for bunker " + theme.bunker());
		}
		pass("every block the themes name exists");
	}

	private static void checkFrame(ServerLevel level, FrameBlock.Look bottom, FrameBlock.Look sides) {
		int bottomY = GEOMETRY.cell(0, -1).getY();
		for (BlockPos p : GEOMETRY.frame()) {
			FrameBlock.Look wanted = p.getY() == bottomY ? bottom : sides;
			BlockState state = level.getBlockState(p);
			check(wanted == null ? state.isAir() : state.is(ModBlocks.FRAME) && state.getValue(FrameBlock.LOOK) == wanted,
					"frame wrong at " + p.toShortString());
		}
	}

	private static void checkBunkers(ServerLevel level, BlockAttackGame game) {
		for (int x = 0; x < Layout.WIDTH; x++) {
			for (int y = Layout.BUNKER_Y; y <= Layout.BUNKER_TOP; y++) {
				int strength = game.bunkerStrength(x, y);
				BlockState state = level.getBlockState(GEOMETRY.cell(x, y));
				check(strength == 0 ? state.isAir() : state.is(ModBlocks.BUNKER) && state.getValue(BunkerBlock.CRACKED) == (strength == 1),
						"bunker block wrong at board " + x + ", " + y);
			}
		}
	}

	// ------------------------------------------------------------------ helpers

	private static void placeBase(ServerLevel level) {
		level.setBlock(BASE, ModBlocks.GAME_BASE.defaultBlockState().setValue(GameBaseBlock.FACING, Direction.NORTH), Block.UPDATE_ALL);
	}

	private static GameBaseBlockEntity base(ServerLevel level) {
		if (level.getBlockEntity(BASE) instanceof GameBaseBlockEntity base) {
			return base;
		}
		throw new IllegalStateException("no Game Base block entity at " + BASE.toShortString());
	}

	private static int bunkerBlocks(ServerLevel level) {
		return (int) GEOMETRY.footprint().stream().filter(p -> level.getBlockState(p).is(ModBlocks.BUNKER)).count();
	}

	private static List<? extends Display> ships(ServerLevel level) {
		return level.getEntities(EntityTypes.BLOCK_DISPLAY, e -> e.entityTags().contains(BoardVisuals.SHIP_TAG));
	}

	/** Every ship, cannon, shot, bomb, bonus ship and piece of debris. */
	private static int pieces(ServerLevel level) {
		return count(level, BoardVisuals.TAG) - count(level, BoardVisuals.DECOR_TAG);
	}

	private static int count(ServerLevel level, String tag) {
		return level.getEntities(EntityTypes.BLOCK_DISPLAY, e -> e.entityTags().contains(tag)).size();
	}

	private static int texts(ServerLevel level) {
		return level.getEntities(EntityTypes.TEXT_DISPLAY, e -> e.entityTags().contains(BoardVisuals.TAG)).size();
	}

	private static void pass(String what) {
		BlockAttack.LOGGER.info(PREFIX + "ok: " + what);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException(message);
		}
	}

	private static void finish(MinecraftServer server) {
		finished = true;
		server.halt(false);
	}
}
