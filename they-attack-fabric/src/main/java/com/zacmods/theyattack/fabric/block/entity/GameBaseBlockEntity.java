package com.zacmods.theyattack.fabric.block.entity;

import com.zacmods.theyattack.fabric.network.Popups;
import com.zacmods.theyattack.core.TheyAttackGame;
import com.zacmods.theyattack.core.Difficulty;
import com.zacmods.theyattack.core.GameEvent;
import com.zacmods.theyattack.core.Input;
import com.zacmods.theyattack.core.Layout;
import com.zacmods.theyattack.core.Rewards;
import com.zacmods.theyattack.core.HighScores;
import com.zacmods.theyattack.fabric.TheyAttack;
import com.zacmods.theyattack.fabric.block.FrameBlock;
import com.zacmods.theyattack.fabric.block.GameBaseBlock;
import com.zacmods.theyattack.fabric.block.ModBlocks;
import com.zacmods.theyattack.fabric.game.BoardGeometry;
import com.zacmods.theyattack.fabric.game.BoardSettings;
import com.zacmods.theyattack.fabric.game.FrameStyle;
import com.zacmods.theyattack.fabric.game.BoardVisuals;
import com.zacmods.theyattack.fabric.game.LoadedBases;
import com.zacmods.theyattack.fabric.network.RemoteControl;
import com.zacmods.theyattack.fabric.network.StatusPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * Runs one game of They Attack and keeps the world in step with it.
 *
 * <p>The game itself is always the truth. Every tick the bunker blocks are set to what the game says, so
 * one that went missing is put back; everything that moves is drawn by {@link BoardVisuals}. The rest of
 * the playfield is only air, so it isn't checked while playing.
 */
public class GameBaseBlockEntity extends BlockEntity {
	/** How far away players can be to get messages from this board, and to control it by command. */
	public static final int RANGE = 80;
	private static final int FRAME_CHECK_INTERVAL = 20;
	private static final int CONTROLLER_CHECK_INTERVAL = 10;
	private static final int STRAY_SWEEP_INTERVAL = 100;
	private static final int STATUS_INTERVAL = 20;
	/** How long the final scene stays up after a game ends. */
	private static final int ENDING_TICKS = 50;
	/** Blocks in the way of a new board are marked with sparks for this long. */
	private static final int MARK_TICKS = 160;
	private static final int MAX_MARKS = 60;

	@Nullable
	private TheyAttackGame game;
	/** True while the frame is standing. Saved. */
	private boolean built;
	private boolean firstTick = true;
	private int frameCheckTimer;
	/** The last player who sent Remote input, while their keys might still be held. */
	@Nullable
	private UUID controller;
	private int controllerCheckTimer;
	private final BoardVisuals visuals;
	/** The setup-menu choices. Saved. */
	private BoardSettings settings = BoardSettings.DEFAULT;
	private int straySweepTimer;
	/** A game that just ended, still shown for a moment. */
	@Nullable
	private TheyAttackGame ending;
	private int endingTimer;
	/** What was in the way the last time the board didn't fit. */
	private List<BlockPos> blockers = List.of();
	private int markTimer;
	@Nullable
	private StatusPayload lastStatus;
	private int statusTimer;
	/** Set while the board is ready and waiting for the first game key. */
	@Nullable
	private Difficulty readyDifficulty;
	/** Ticks left in the 3-2-1 countdown, or -1 when not counting down. */
	private int countdown = -1;
	private static final int COUNTDOWN_TICKS = 60;
	private static final String RESUME_NOTE = "Paused\nAny game key: continue\nSneak + Pause: stop";
	/** This board's best games. Saved. */
	private HighScores highScores = new HighScores();
	/** Who is playing the current game (the player whose key started it), for rewards and the high-score table. */
	@Nullable
	private UUID playerId;
	private String playerName = "?";
	/** Set while a game is held (after a reload, or when its area unloaded), waiting for a key to carry on. */
	private boolean resumePending;
	private static final String READY_TEXT = "Ready\n\nPress a game key\nwith the Remote\nto start";

	public GameBaseBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.GAME_BASE, pos, state);
		this.visuals = new BoardVisuals(pos);
	}

	// ------------------------------------------------------------------ ticking

	public static void serverTick(Level level, BlockPos pos, BlockState state, GameBaseBlockEntity base) {
		if (level instanceof ServerLevel serverLevel) {
			base.tickServer(serverLevel);
		}
	}

	private void tickServer(ServerLevel level) {
		if (firstTick) {
			firstTick = false;
			LoadedBases.add(this);
		}
		if (--straySweepTimer <= 0) {
			// Display entities saved with the chunk before a reload; they load a little after the base.
			straySweepTimer = STRAY_SWEEP_INTERVAL;
			visuals.sweepStrays(level);
		}
		tickMarks(level);
		if (!built) {
			return;
		}
		if (!boardLoaded(level)) {
			// Part of the board's area isn't loaded (it spans several chunks). Touch nothing, and hold
			// the game until the player comes back and presses a key.
			if (game != null && !game.isOver() && !resumePending) {
				holdForResume();
			}
			countdown = -1;
			return;
		}
		BoardGeometry geometry = geometry();
		if (--frameCheckTimer <= 0) {
			frameCheckTimer = FRAME_CHECK_INTERVAL;
			drawFrame(level);
		}
		tickCountdown(level);

		if (game == null) {
			if (ending != null && --endingTimer <= 0) {
				ending = null;
			}
			drawBunkers(level, ending);
			visuals.update(level, geometry, ending, false);
			return;
		}

		checkController(level);
		game.tick();
		for (GameEvent event : game.drainEvents()) {
			visuals.onEvent(level, geometry, event);
			handleEvent(level, event);
		}
		if (game.isOver()) {
			ending = game;
			endingTimer = ENDING_TICKS;
			game = null;
			resumePending = false;
			visuals.setNote(null);
		}

		TheyAttackGame shown = game != null ? game : ending;
		drawBunkers(level, shown);
		visuals.update(level, geometry, shown, game != null);
		sendStatus(level);
		// The game changes every tick: make sure the newest state is what gets saved with the chunk.
		setChanged();
	}

	/** The score line on the screens of players holding this board's Remote: on every change, and once a second. */
	private void sendStatus(ServerLevel level) {
		if (game == null) {
			lastStatus = null;
			return;
		}
		StatusPayload status = new StatusPayload((int) Math.min(Integer.MAX_VALUE, game.score()), game.wave(), game.lives());
		if (--statusTimer > 0 && status.equals(lastStatus)) {
			return;
		}
		statusTimer = STATUS_INTERVAL;
		lastStatus = status;
		for (ServerPlayer p : playersNearby(level)) {
			if (RemoteControl.controls(p, this)) {
				Popups.status(p, status);
			}
		}
	}

	/** Keeps sparks on whatever was in the way of a board that didn't fit, for a few seconds. */
	private void tickMarks(ServerLevel level) {
		if (markTimer > 0 && --markTimer % 10 == 0) {
			for (BlockPos p : blockers) {
				BoardVisuals.markBlocker(level, p);
			}
		}
	}

	/** True when every chunk the board and its score text use is loaded, not just the ones at its ends. */
	private boolean boardLoaded(ServerLevel level) {
		return geometry().chunkSamples().stream().allMatch(level::isLoaded);
	}

	/** Pauses the game until the next game key, which starts a countdown and then carries on. */
	private void holdForResume() {
		if (game != null) {
			game.setPaused(true);
			game.releaseAll();
		}
		resumePending = true;
		countdown = -1;
		visuals.setNote(RESUME_NOTE);
		controller = null;
	}

	/**
	 * 3, 2, 1, go: a second each, shown on the score text and the action bar, with a note each second.
	 * Used both to start a new game and to carry on with a held (e.g. reloaded) one.
	 */
	private void tickCountdown(ServerLevel level) {
		if (countdown < 0) {
			return;
		}
		BoardGeometry geometry = geometry();
		if (countdown % 20 == 0 && countdown > 0) {
			String number = String.valueOf(countdown / 20);
			if (game == null) {
				visuals.setIdleText(number);
			} else {
				visuals.setNote(number);
			}
			for (ServerPlayer p : playersNearby(level)) {
				Popups.countdown(p, number, false);
			}
			visuals.countdownSound(level, geometry, false);
		}
		if (countdown == 0) {
			countdown = -1;
			for (ServerPlayer p : playersNearby(level)) {
				Popups.countdown(p, "Go!", true);
			}
			visuals.countdownSound(level, geometry, true);
			if (game != null && resumePending) {
				resumePending = false;
				visuals.setNote(null);
				game.setPaused(false);
			} else if (readyDifficulty != null) {
				Difficulty difficulty = readyDifficulty;
				readyDifficulty = null;
				ending = null;
				game = new TheyAttackGame(difficulty, level.getRandom().nextLong());
				game.start();
				visuals.setGameHeader(playerName);
				// Not to the player: chat would cover the cannon just as they need it.
				for (ServerPlayer p : playersNearby(level)) {
					if (!p.getUUID().equals(playerId)) {
						p.sendSystemMessage(Component.literal(playerName + " started a game of They Attack! on "
								+ BoardSettings.difficultyName(difficulty) + "."));
					}
				}
			}
			return;
		}
		countdown--;
	}

	private void handleEvent(ServerLevel level, GameEvent event) {
		switch (event) {
			case GameEvent.WaveStarted wave -> {
				// The first wave starts under "Go!", and needs no announcing.
				if (wave.wave() > 1) {
					popupNearby(level, "Wave " + wave.wave());
				}
			}
			case GameEvent.WaveCleared cleared -> popupNearby(level, "Wave cleared! +" + cleared.points());
			case GameEvent.BonusDestroyed bonus -> popupNearby(level, "Bonus ship! +" + bonus.points());
			case GameEvent.ExtraLife life -> popupNearby(level, "Extra life!");
			case GameEvent.CannonHit hit when hit.livesLeft() > 0 ->
					popupNearby(level, hit.livesLeft() == 1 ? "Last life!" : hit.livesLeft() + " lives left");
			case GameEvent.GameOver over -> finishGame(level, over);
			default -> {
			}
		}
	}

	/** Messages, high score table and rewards for a game that just ended. */
	private void finishGame(ServerLevel level, GameEvent.GameOver over) {
		String how = switch (over.reason()) {
			case STOPPED -> "Stopped";
			case FLEET_LANDED -> "The fleet landed";
			case OUT_OF_LIVES -> "Game over";
		};
		if (over.reason() != GameEvent.Reason.STOPPED) {
			popupNearby(level, how);
		}
		messageNearby(level, Component.literal("They Attack! " + how + ". " + playerName + " scored " + over.score()
				+ " (wave " + over.wave() + ", " + over.shipsDestroyed() + (over.shipsDestroyed() == 1 ? " ship)." : " ships).")));

		int place = highScores.submit(new HighScores.Entry(playerName, over.score(), over.wave(), game.difficulty()));
		if (place == 1) {
			messageNearby(level, Component.literal("New high score on this They Attack! board: " + playerName + ", " + over.score() + "!"));
			visuals.celebrate(level, geometry());
		} else if (place > 1) {
			messageNearby(level, Component.literal(playerName + " made #" + place + " on this board's high scores."));
		}
		visuals.setIdleText(how + "\n" + playerName + "  " + over.score() + "\nWave " + over.wave() + highScoreText());

		Rewards rewards = game.rewards();
		Player player = playerId == null ? null : level.getPlayerByUUID(playerId);
		if (!rewards.isEmpty() && player instanceof ServerPlayer winner && inRange(winner)) {
			winner.giveExperiencePoints(rewards.experience());
			if (rewards.emeralds() > 0) {
				ItemStack emeralds = new ItemStack(Items.EMERALD, rewards.emeralds());
				if (!winner.getInventory().add(emeralds) && !emeralds.isEmpty()) {
					// Inventory full: drop what's left at the player's feet.
					level.addFreshEntity(new ItemEntity(level, winner.getX(), winner.getY(), winner.getZ(), emeralds));
				}
			}
			winner.sendSystemMessage(Component.literal("They Attack! rewards: " + rewards.experience() + " experience"
					+ (rewards.emeralds() > 0 ? " and " + rewards.emeralds() + (rewards.emeralds() == 1 ? " emerald" : " emeralds") : "")
					+ "."));
		}
		setChanged();
	}

	/** The high-score table as display lines, starting with a blank line; empty if there are none. */
	private String highScoreText() {
		if (highScores.isEmpty()) {
			return "";
		}
		StringBuilder b = new StringBuilder("\n\nHigh scores");
		int i = 1;
		for (HighScores.Entry e : highScores.entries()) {
			b.append("\n").append(i++).append(". ").append(e.player()).append("  ").append(e.score());
		}
		return b.toString();
	}

	public HighScores highScores() {
		return highScores;
	}

	// ------------------------------------------------------------------ controls

	/** True while a frame is standing, with or without a game on it. */
	public boolean hasBoard() {
		return built;
	}

	/** Removes the frame and any bunkers, leaving just the base. */
	public void putAway(ServerLevel level) {
		tearDown(level);
	}

	public boolean isRunning() {
		return game != null && !game.isOver();
	}

	@Nullable
	public TheyAttackGame game() {
		return game;
	}

	public BoardSettings settings() {
		return settings;
	}

	/**
	 * Takes the setup menu's choices. A new frame style or theme shows straight away; a new difficulty
	 * takes effect with the next game.
	 */
	public void applySettings(BoardSettings newSettings) {
		settings = newSettings;
		visuals.setTheme(newSettings.theme());
		frameCheckTimer = 0;
		setChanged();
	}

	/** Builds the board for the saved settings and waits for the first game key. */
	@Nullable
	public Component prepare(ServerLevel level) {
		return start(level, settings.difficulty());
	}

	/** Builds the board if needed and makes it ready. Returns why it couldn't, or null if it did. */
	@Nullable
	public Component start(ServerLevel level, Difficulty difficulty) {
		if (isRunning()) {
			return Component.literal("A game is already running on this board. Use /theyattack stop first.");
		}
		if (countdown >= 0) {
			return Component.literal("The game is about to start.");
		}
		if (settings.difficulty() != difficulty) {
			applySettings(settings.withDifficulty(difficulty));
		}
		if (!built) {
			Component problem = checkClear(level);
			if (problem != null) {
				return problem;
			}
			clearPlants(level);
			built = true;
			setChanged();
			frameCheckTimer = 0;
			drawFrame(level);
		}
		// The board waits for the player to get into position: the first game key starts a countdown.
		ending = null;
		game = null;
		readyDifficulty = difficulty;
		countdown = -1;
		visuals.setIdleText(READY_TEXT + highScoreText());
		controller = null;
		return null;
	}

	/** True while the board is built and waiting for the first game key, or counting down. */
	public boolean isReady() {
		return readyDifficulty != null;
	}

	/** True while a game is held, waiting for a key to carry on (e.g. after a reload). */
	public boolean isWaitingToResume() {
		return game != null && resumePending;
	}

	/** True if this base's board (frame or playfield) uses that position. */
	public boolean owns(BlockPos pos) {
		return built && geometry().contains(pos);
	}

	/**
	 * The first game key: start the 3-2-1 countdown. {@code starter} is who pressed the key; they become
	 * the player of a new game.
	 */
	private void beginCountdown(@Nullable ServerPlayer starter) {
		if (countdown >= 0) {
			return;
		}
		if (readyDifficulty != null) {
			playerId = starter == null ? null : starter.getUUID();
			playerName = starter == null ? "?" : starter.getName().getString();
			countdown = COUNTDOWN_TICKS;
		} else if (game != null && resumePending) {
			if (playerId == null && starter != null) {
				playerId = starter.getUUID();
				playerName = starter.getName().getString();
			}
			countdown = COUNTDOWN_TICKS;
		}
	}

	/** Ends a running game, or cancels a board that is ready or counting down. */
	public void stop() {
		if (game != null) {
			game.stop();
			resumePending = false;
			countdown = -1;
			visuals.setNote(null);
		} else if (readyDifficulty != null) {
			readyDifficulty = null;
			countdown = -1;
			visuals.setIdleText("They Attack!");
		}
	}

	/** Pause holds the game until a key (or resume); resume carries on after the countdown. */
	public void setPaused(boolean paused) {
		if (game == null || game.isOver()) {
			return;
		}
		if (paused) {
			if (!resumePending) {
				holdForResume();
			}
		} else if (resumePending) {
			beginCountdown(null);
		}
	}

	/**
	 * The Remote's Pause key, from wherever the player is: pauses the game; pressed again (or any
	 * game key) it carries on after the 3-2-1 countdown, so there's time to get back into position.
	 */
	public void remotePause(ServerPlayer player) {
		if (game == null || game.isOver()) {
			Popups.info(player, Component.literal(isReady() ? "Press a game key to start." : "No game running."));
			return;
		}
		if (resumePending) {
			beginCountdown(player);
		} else {
			holdForResume();
			Popups.info(player, Component.literal("Paused. Pause or any game key: continue. Sneak + Pause: stop."));
		}
	}

	/** Sneak + the Remote's Pause key: stops a paused game, or cancels a board waiting to start. */
	public void remoteStop(ServerPlayer player) {
		if (game != null && !game.isOver() && !resumePending) {
			Popups.info(player, Component.literal("Pause first, then Sneak + Pause to stop."));
		} else if (game != null || isReady()) {
			stop();
			Popups.info(player, Component.literal("Stopped."));
		}
	}

	/**
	 * A control from a Remote going down or up. Already checked by {@link RemoteControl}: the player
	 * holds a Remote linked to this base and is in range.
	 */
	public void remoteInput(ServerPlayer player, Input input, boolean pressed) {
		if (game == null || resumePending) {
			if (pressed) {
				beginCountdown(player);
			}
			return;
		}
		controller = player.getUUID();
		if (!pressed) {
			game.release(input);
		} else if (!game.isPaused()) {
			game.press(input);
		}
	}

	/**
	 * If the player driving the board put the Remote away, walked out of range or left, let go of
	 * every held key so the cannon doesn't keep moving or firing.
	 */
	private void checkController(ServerLevel level) {
		if (controller == null || --controllerCheckTimer > 0) {
			return;
		}
		controllerCheckTimer = CONTROLLER_CHECK_INTERVAL;
		Player player = level.getPlayerByUUID(controller);
		if (!(player instanceof ServerPlayer serverPlayer) || !RemoteControl.controls(serverPlayer, this)) {
			game.releaseAll();
			controller = null;
		}
	}

	/** A single tap of a control, as the chat commands send it. */
	public void tap(Input input) {
		tap(input, null);
	}

	/** A single tap from a command; {@code player} is who typed it, if anyone. */
	public void tap(Input input, @Nullable ServerPlayer player) {
		if (game == null || resumePending) {
			beginCountdown(player);
			return;
		}
		if (game.isPaused()) {
			return;
		}
		// The game remembers a press until its next tick, so press and release together still count once.
		game.press(input);
		game.release(input);
	}

	// ------------------------------------------------------------------ the world

	private BoardGeometry geometry() {
		return new BoardGeometry(worldPosition, getBlockState().getValue(GameBaseBlock.FACING));
	}

	/** Air, or something like grass or a layer of snow that any block placed there would replace. */
	private static boolean isClear(BlockState state) {
		return state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty();
	}

	/** The board never overwrites the player's blocks: everything it needs must be clear first. */
	@Nullable
	private Component checkClear(ServerLevel level) {
		// Another board's playfield is only air, so it has to be looked for on its own.
		if (LoadedBases.anotherOwns(this, geometry().footprint())) {
			return Component.literal("Another They Attack! board is in the way.");
		}
		List<BlockPos> inTheWay = new ArrayList<>();
		int count = 0;
		for (BlockPos p : geometry().footprint()) {
			if (level.isOutsideBuildHeight(p)) {
				return Component.literal("The board doesn't fit under the height limit here.");
			}
			if (!level.isLoaded(p)) {
				return Component.literal("Part of the board's area isn't loaded. Try again in a moment.");
			}
			if (!isClear(level.getBlockState(p))) {
				count++;
				if (inTheWay.size() < MAX_MARKS) {
					inTheWay.add(p);
				}
			}
		}
		blockers = inTheWay;
		markTimer = inTheWay.isEmpty() ? 0 : MARK_TICKS;
		if (count == 0) {
			return null;
		}
		messageNearby(level, Component.literal("The board needs a clear space " + (BoardGeometry.WIDTH + 2) + " wide and "
				+ (BoardGeometry.HEIGHT + 1) + " tall, just behind the base and level with it. On bumpy ground, put the base"
				+ " a few blocks up. The first one in the way is at " + inTheWay.get(0).toShortString() + "."));
		return Component.literal(count + (count == 1 ? " block is" : " blocks are") + " in the way (sparks mark "
				+ (count == 1 ? "it" : "them") + ")");
	}

	private void clearPlants(ServerLevel level) {
		for (BlockPos p : geometry().footprint()) {
			if (!level.getBlockState(p).isAir()) {
				level.destroyBlock(p, true);
			}
		}
	}

	private void drawFrame(ServerLevel level) {
		if (!built) {
			return;
		}
		FrameStyle style = settings.frame();
		BoardGeometry geometry = geometry();
		int bottomY = geometry.cell(0, -1).getY();
		for (BlockPos p : geometry.frame()) {
			FrameBlock.Look look = style.lookAt(p.getY() == bottomY);
			BlockState frame = look == null ? null : ModBlocks.FRAME.defaultBlockState().setValue(FrameBlock.LOOK, look);
			boolean wanted = frame != null;
			BlockState current = level.getBlockState(p);
			if (wanted && current != frame) {
				if (!current.isAir() && !current.is(ModBlocks.FRAME)) {
					level.destroyBlock(p, true);
				}
				level.setBlock(p, frame, Block.UPDATE_ALL);
			} else if (!wanted && current.is(ModBlocks.FRAME)) {
				level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
		visuals.updateFrameDecor(level, geometry, style);
	}

	/** Sets every bunker block in the world to what the game says; with no game, takes them away. */
	private void drawBunkers(ServerLevel level, @Nullable TheyAttackGame shown) {
		BoardGeometry geometry = geometry();
		for (int b = 0; b < Layout.BUNKER_COUNT; b++) {
			for (int dx = 0; dx < Layout.BUNKER.width(); dx++) {
				for (int dy = 0; dy < Layout.BUNKER.height(); dy++) {
					int x = Layout.bunkerX(b) + dx;
					int y = Layout.BUNKER_Y + dy;
					int strength = shown == null ? 0 : shown.bunkerStrength(x, y);
					setSquare(level, geometry.cell(x, y), strength == 0 ? Blocks.AIR.defaultBlockState()
							: ModBlocks.BUNKER.look(settings.theme().bunker(), strength < TheyAttackGame.BUNKER_STRENGTH),
							geometry.front());
				}
			}
		}
	}

	private static void setSquare(ServerLevel level, BlockPos p, BlockState wanted, Direction front) {
		BlockState current = level.getBlockState(p);
		if (current == wanted) {
			return;
		}
		if (!wanted.isAir()) {
			pushOut(level, p, front);
		}
		if (!current.isAir() && !current.is(ModBlocks.BUNKER)) {
			// Something else got into the playfield. Break it so it drops, rather than deleting it.
			level.destroyBlock(p, true);
		}
		level.setBlock(p, wanted, Block.UPDATE_ALL);
	}

	/**
	 * Moves anyone standing where a bunker block is about to appear to the front of the board (the side the
	 * player faces it from), climbing a block or two if that spot is taken, so nobody gets stuck inside.
	 */
	private static void pushOut(ServerLevel level, BlockPos p, Direction front) {
		for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, new AABB(p))) {
			BlockPos out = p.relative(front);
			for (int up = 0; up < 3 && !level.getBlockState(out).isAir(); up++) {
				out = out.above();
			}
			entity.teleportTo(out.getX() + 0.5, out.getY(), out.getZ() + 0.5);
		}
	}

	/** Removes the frame and bunkers, leaving air, and forgets the board. */
	private void tearDown(ServerLevel level) {
		if (built) {
			for (BlockPos p : geometry().footprint()) {
				BlockState current = level.getBlockState(p);
				if (current.is(ModBlocks.BUNKER) || current.is(ModBlocks.FRAME)) {
					level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
		}
		built = false;
		game = null;
		ending = null;
		resumePending = false;
		readyDifficulty = null;
		countdown = -1;
		visuals.setNote(null);
		visuals.removeAll();
		visuals.sweepStrays(level);
		setChanged();
	}

	// ------------------------------------------------------------------ messages

	private List<ServerPlayer> playersNearby(ServerLevel level) {
		return level.players().stream()
				.filter(this::inRange)
				.toList();
	}

	private boolean inRange(ServerPlayer player) {
		return player.blockPosition().distSqr(worldPosition) <= (double) RANGE * RANGE;
	}

	private void popupNearby(ServerLevel level, String text) {
		for (ServerPlayer p : playersNearby(level)) {
			Popups.popup(p, text);
		}
	}

	private void messageNearby(ServerLevel level, Component text) {
		for (ServerPlayer p : playersNearby(level)) {
			p.sendSystemMessage(text);
		}
	}

	// ------------------------------------------------------------------ lifecycle

	/** Breaking the base takes the whole board with it. */
	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		if (level instanceof ServerLevel serverLevel) {
			tearDown(serverLevel);
		}
		super.preRemoveSideEffects(pos, state);
	}

	@Override
	public void setRemoved() {
		LoadedBases.remove(this);
		// Unloading or removed: take the display entities with us rather than leave them saved in the world.
		visuals.removeAll();
		super.setRemoved();
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		output.putBoolean("built", built);
		settings.save(output);
		if (game != null && !game.isOver()) {
			output.putString("game", game.save());
		}
		output.putBoolean("ready", readyDifficulty != null);
		output.putString("high_scores", highScores.save());
		if (game != null && !game.isOver()) {
			output.putString("player_name", playerName);
			if (playerId != null) {
				output.putString("player_id", playerId.toString());
			}
		}
		super.saveAdditional(output);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		built = input.getBooleanOr("built", false);
		settings = BoardSettings.load(input);
		visuals.setTheme(settings.theme());
		game = null;
		resumePending = false;
		readyDifficulty = null;
		highScores = HighScores.load(input.getStringOr("high_scores", ""));
		playerName = input.getStringOr("player_name", "?");
		try {
			String id = input.getStringOr("player_id", "");
			playerId = id.isEmpty() ? null : UUID.fromString(id);
		} catch (IllegalArgumentException e) {
			playerId = null;
		}
		visuals.setGameHeader(playerName);
		String saved = input.getStringOr("game", "");
		if (!saved.isEmpty() && built) {
			try {
				game = TheyAttackGame.load(saved);
				holdForResume();
			} catch (IllegalArgumentException e) {
				TheyAttack.LOGGER.warn("Couldn't load the They Attack game at {}: {}", worldPosition.toShortString(), e.getMessage());
				game = null;
			}
		} else if (input.getBooleanOr("ready", false) && built) {
			readyDifficulty = settings.difficulty();
			visuals.setIdleText(READY_TEXT + highScoreText());
		} else if (built) {
			visuals.setIdleText("They Attack!" + highScoreText());
		}
	}
}
