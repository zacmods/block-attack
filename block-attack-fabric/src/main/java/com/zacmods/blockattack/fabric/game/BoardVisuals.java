package com.zacmods.blockattack.fabric.game;

import com.mojang.math.Transformation;
import com.zacmods.blockattack.core.BlockAttackGame;
import com.zacmods.blockattack.core.GameEvent;
import com.zacmods.blockattack.core.Layout;
import com.zacmods.blockattack.core.Pos;
import com.zacmods.blockattack.fabric.block.ModBlocks;
import com.zacmods.blockattack.fabric.mixin.BlockDisplayAccessor;
import com.zacmods.blockattack.fabric.mixin.DisplayAccessor;
import com.zacmods.blockattack.fabric.mixin.TextDisplayAccessor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Brightness;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Everything on a board that isn't a Bunker or Frame block: the ships, cannon, shots and bombs (one
 * block display each, showing a {@link Part}), debris, the Light beams, effects and sounds, and the
 * score text.
 *
 * <p>All of it is vanilla entities, particles and sounds sent from the server. Every entity is tagged
 * with this board's position (and its kind), so leftovers from before a reload can be found and removed.
 *
 * <p>Players stand 35 blocks or more away, so particles are sent with the long-distance flag (they
 * normally stop at 32 blocks) and sounds are loud enough to reach the Remote's full range.
 */
public final class BoardVisuals {
	/** Tag on every Block Attack display entity. */
	public static final String TAG = "blockattack";
	/** Extra tags by kind, so each kind can be counted on its own. */
	public static final String SHIP_TAG = "blockattack_ship";
	public static final String CANNON_TAG = "blockattack_cannon";
	public static final String PROJECTILE_TAG = "blockattack_projectile";
	public static final String BONUS_TAG = "blockattack_bonus";
	public static final String DEBRIS_TAG = "blockattack_debris";
	public static final String DECOR_TAG = "blockattack_decor";

	/** How far above its place a new fleet starts. */
	private static final double ENTRY_LIFT = 40;
	private static final float VIEW_RANGE = 4.0f;
	/** Ticks each kind of display takes to glide to a new position. */
	private static final int SHIP_GLIDE = 3;
	private static final int CANNON_GLIDE = 2;
	private static final int PROJECTILE_GLIDE = 1;
	/** Sounds carry this many blocks. */
	private static final float SOUND_REACH = 96f;
	private static final float TEXT_SCALE = 6f;

	/** Width of the Light beams' glass sheath and their bright core, in blocks. */
	private static final float BEAM = 0.84f;
	private static final float BEAM_CORE = 0.34f;

	private static final int MAX_DEBRIS = 90;
	private static final int DEBRIS_TICKS = 40;
	private static final double GRAVITY = 0.07;

	/** One moving thing: its display and the block state it shows. */
	private static final class Piece {
		final Display.BlockDisplay display;
		BlockState look;

		Piece(Display.BlockDisplay display, BlockState look) {
			this.display = display;
			this.look = look;
		}
	}

	/** A loose block thrown off by something destroyed. */
	private static final class Debris {
		final Display.BlockDisplay display;
		double vx;
		double vy;
		double vz;
		int ticksLeft = DEBRIS_TICKS;

		Debris(Display.BlockDisplay display) {
			this.display = display;
		}
	}

	private final String boardTag;
	/** Ships by row and column, shots and bombs by id. */
	private final Map<Integer, Piece> ships = new HashMap<>();
	private final Map<Integer, Piece> projectiles = new HashMap<>();
	private Piece cannon;
	private Piece bonus;
	private final List<Debris> debris = new ArrayList<>();
	private final List<Display.BlockDisplay> frameDecor = new ArrayList<>();
	private String frameDecorKey = "";
	private Display.TextDisplay scoreText;
	private String shownText = "";
	private String idleText = "Block Attack";
	/** First line while a game runs: who is playing. */
	private String gameHeader;
	/** Extra lines under the score, e.g. how to carry on when paused, or a countdown number. */
	private String note;
	private BlockTheme theme = BlockTheme.CONCRETE;
	private boolean lowStep;

	public BoardVisuals(BlockPos basePos) {
		this.boardTag = "blockattack_" + basePos.getX() + "_" + basePos.getY() + "_" + basePos.getZ();
	}

	public void setTheme(BlockTheme theme) {
		this.theme = theme;
	}

	public void setGameHeader(String header) {
		this.gameHeader = header;
	}

	public void setNote(String note) {
		this.note = note;
	}

	/** The text shown on a board with no game, e.g. after building it. */
	public void setIdleText(String text) {
		idleText = text;
	}

	// ------------------------------------------------------------------ frame decorations

	/**
	 * Light beams: in each side column a bright white core inside a light-blue glass sheath, both always
	 * fully lit; the Frame blocks inside give off real light. Rebuilt only when the style or board
	 * changes, or a part went missing.
	 */
	public void updateFrameDecor(ServerLevel level, BoardGeometry geometry, FrameStyle style) {
		String key = style + "/" + geometry.facing() + "/" + geometry.base();
		if (key.equals(frameDecorKey) && frameDecor.stream().noneMatch(Entity::isRemoved)) {
			return;
		}
		frameDecor.forEach(Entity::discard);
		frameDecor.clear();
		if (style == FrameStyle.BEAMS) {
			for (int x : new int[] {-1, BoardGeometry.WIDTH}) {
				frameDecor.add(beam(level, Blocks.CONCRETE.white().defaultBlockState(), geometry.cell(x, 0), BEAM_CORE));
				frameDecor.add(beam(level, Blocks.STAINED_GLASS.lightBlue().defaultBlockState(), geometry.cell(x, 0), BEAM));
			}
		}
		frameDecorKey = key;
	}

	private Display.BlockDisplay beam(ServerLevel level, BlockState look, BlockPos at, float width) {
		float pad = (1 - width) / 2;
		return spawn(level, look, at.getX(), at.getY(), at.getZ(), DECOR_TAG, 0, new Transformation(
				new Vector3f(pad, 0, pad), new Quaternionf(), new Vector3f(width, BoardGeometry.HEIGHT, width), new Quaternionf()));
	}

	// ------------------------------------------------------------------ events

	public void onEvent(ServerLevel level, BoardGeometry geometry, GameEvent event) {
		switch (event) {
			case GameEvent.WaveStarted wave -> play(level, middle(geometry), SoundEvents.FIREWORK_ROCKET_LAUNCH, 0.5f);
			case GameEvent.FleetStepped step -> {
				lowStep = !lowStep;
				play(level, middle(geometry), SoundEvents.NOTE_BLOCK_BASS, step.dropped() ? 0.5f : lowStep ? 0.6f : 0.75f);
			}
			case GameEvent.ShotFired shot -> play(level, geometry.cell(shot.at().x(), shot.at().y()), SoundEvents.BLAZE_SHOOT, 1.8f);
			case GameEvent.ShipDestroyed ship ->
					blowUp(level, geometry, ship.cells(), theme.vanillaLook(ship.kind()), SoundEvents.GENERIC_EXPLODE.value(), 1.4f);
			case GameEvent.BonusAppeared bonusShip -> play(level, geometry.cell(BoardGeometry.WIDTH / 2, Layout.BONUS_Y),
					SoundEvents.BEACON_ACTIVATE, 1.8f);
			case GameEvent.BonusDestroyed bonusShip -> {
				blowUp(level, geometry, bonusShip.cells(), theme.vanillaLook(Part.BONUS), SoundEvents.GENERIC_EXPLODE.value(), 1.0f);
				play(level, middle(geometry), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.4f);
			}
			case GameEvent.CannonHit hit ->
					blowUp(level, geometry, hit.cells(), theme.vanillaLook(Part.CANNON), SoundEvents.GENERIC_EXPLODE.value(), 0.6f);
			case GameEvent.CannonReady ready -> play(level, middle(geometry), SoundEvents.NOTE_BLOCK_PLING, 1.5f);
			case GameEvent.BunkerHit hit -> {
				BlockPos at = geometry.cell(hit.at().x(), hit.at().y());
				play(level, at, SoundEvents.STONE.breakSound().orElseThrow(), hit.destroyed() ? 0.7f : 1.2f);
				if (hit.destroyed()) {
					throwDebris(level, geometry, at, theme.bunker().vanillaLook());
				}
			}
			case GameEvent.BombShotDown down -> {
				BlockPos at = geometry.cell(down.at().x(), down.at().y());
				particles(level, ParticleTypes.EXPLOSION, at, 1, 0, 0);
				play(level, at, SoundEvents.FIREWORK_ROCKET_BLAST, 1.5f);
			}
			case GameEvent.BombLanded landed ->
					particles(level, ParticleTypes.LARGE_SMOKE, geometry.cell(landed.at().x(), 0), 8, 0.4, 0.05);
			case GameEvent.ExtraLife life -> play(level, middle(geometry), SoundEvents.PLAYER_LEVELUP, 1.0f);
			case GameEvent.WaveCleared cleared -> {
				play(level, middle(geometry), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f);
				particles(level, ParticleTypes.FIREWORK, middle(geometry), 120, 8, 0.2);
			}
			case GameEvent.GameOver over -> play(level, middle(geometry),
					over.reason() == GameEvent.Reason.STOPPED ? SoundEvents.BEACON_DEACTIVATE : SoundEvents.ANVIL_LAND, 0.6f);
			case GameEvent.FleetArrived arrived -> {
			}
			case GameEvent.BombDropped dropped -> {
			}
			case GameEvent.BonusLeft left -> {
			}
		}
	}

	// ------------------------------------------------------------------ every tick

	/**
	 * Moves everything to where the game says it is. {@code game} is the one to show (it may have just
	 * ended), or null for an empty board; {@code live} is false once it has ended.
	 */
	public void update(ServerLevel level, BoardGeometry geometry, BlockAttackGame game, boolean live) {
		moveDebris(geometry);
		if (game == null) {
			discardPieces();
			updateText(level, geometry, idleText);
			return;
		}

		double left = 1 - game.entryProgress();
		double lift = ENTRY_LIFT * left * left; // slows down as it arrives
		Set<Integer> seen = new HashSet<>();
		for (BlockAttackGame.Ship ship : game.ships()) {
			int key = ship.row() * Layout.FLEET_COLUMNS + ship.column();
			seen.add(key);
			ships.put(key, show(level, geometry, ships.get(key), Part.ship(ship.kind(), game.frame()),
					ship.x(), ship.y() + lift, SHIP_TAG, SHIP_GLIDE));
		}
		discardUnseen(ships, seen);

		seen.clear();
		for (BlockAttackGame.Projectile shot : game.shots()) {
			seen.add(shot.id());
			projectiles.put(shot.id(), show(level, geometry, projectiles.get(shot.id()), Part.SHOT, shot.x(), shot.y(),
					PROJECTILE_TAG, PROJECTILE_GLIDE));
		}
		for (BlockAttackGame.Projectile bomb : game.bombs()) {
			seen.add(bomb.id());
			projectiles.put(bomb.id(), show(level, geometry, projectiles.get(bomb.id()), Part.BOMB, bomb.x(), bomb.y(),
					PROJECTILE_TAG, PROJECTILE_GLIDE));
		}
		discardUnseen(projectiles, seen);

		if (game.cannonVisible()) {
			cannon = show(level, geometry, cannon, Part.CANNON, game.cannonX(), 0, CANNON_TAG, CANNON_GLIDE);
		} else {
			cannon = discard(cannon);
		}
		if (game.bonusShip().isPresent()) {
			bonus = show(level, geometry, bonus, Part.BONUS, game.bonusShip().get().x(), Layout.BONUS_Y, BONUS_TAG, CANNON_GLIDE);
		} else {
			bonus = discard(bonus);
		}

		if (!live) {
			updateText(level, geometry, idleText);
			return;
		}
		updateText(level, geometry, (gameHeader != null && !gameHeader.equals("?") ? gameHeader + "\n" : "")
				+ "Score " + game.score() + "\nWave " + game.wave() + "\nLives " + game.lives()
				+ (note != null ? "\n\n" + note : ""));
	}

	/** A new high score: a burst of totem sparkles and fireworks over the board, and a fanfare. */
	public void celebrate(ServerLevel level, BoardGeometry geometry) {
		particles(level, ParticleTypes.TOTEM_OF_UNDYING, middle(geometry), 250, 8, 0.6);
		particles(level, ParticleTypes.FIREWORK, geometry.cell(BoardGeometry.WIDTH / 2, BoardGeometry.HEIGHT), 150, 8, 0.2);
		play(level, middle(geometry), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f);
	}

	/** A note for each countdown number, and a higher one for "go". */
	public void countdownSound(ServerLevel level, BoardGeometry geometry, boolean go) {
		play(level, middle(geometry), SoundEvents.NOTE_BLOCK_PLING, go ? 2.0f : 1.0f);
	}

	/** Sparks on blocks that are where the board needs to go. */
	public static void markBlocker(ServerLevel level, BlockPos pos) {
		particles(level, ParticleTypes.END_ROD, pos, 6, 0.45, 0.01);
	}

	// ------------------------------------------------------------------ debris

	private void blowUp(ServerLevel level, BoardGeometry geometry, List<Pos> cells, BlockState look, SoundEvent sound, float pitch) {
		for (Pos cell : cells) {
			throwDebris(level, geometry, geometry.cell(cell.x(), cell.y()), look);
		}
		Pos mid = cells.get(cells.size() / 2);
		BlockPos at = geometry.cell(mid.x(), mid.y());
		particles(level, ParticleTypes.EXPLOSION, at, 5, 1.5, 0);
		play(level, at, sound, pitch);
	}

	private void throwDebris(ServerLevel level, BoardGeometry geometry, BlockPos at, BlockState look) {
		if (debris.size() >= MAX_DEBRIS) {
			return;
		}
		RandomSource random = level.getRandom();
		Debris d = new Debris(spawn(level, look, at.getX(), at.getY(), at.getZ(), DEBRIS_TAG, 1, new Transformation(
				new Vector3f(0.15f, 0.15f, 0.15f), new Quaternionf(), new Vector3f(0.7f, 0.7f, 0.7f), new Quaternionf())));
		double along = (random.nextDouble() - 0.5) * 0.5;
		double out = random.nextDouble() * 0.3; // toward the player, clear of the board
		d.vx = along * geometry.right().getStepX() + out * geometry.front().getStepX();
		d.vz = along * geometry.right().getStepZ() + out * geometry.front().getStepZ();
		d.vy = random.nextDouble() * 0.45;
		debris.add(d);
	}

	private void moveDebris(BoardGeometry geometry) {
		for (Iterator<Debris> it = debris.iterator(); it.hasNext();) {
			Debris d = it.next();
			Entity e = d.display;
			if (--d.ticksLeft <= 0 || e.isRemoved() || e.getY() < geometry.base().getY()) {
				e.discard();
				it.remove();
				continue;
			}
			d.vy -= GRAVITY;
			e.setPos(e.getX() + d.vx, e.getY() + d.vy, e.getZ() + d.vz);
		}
	}

	// ------------------------------------------------------------------ cleanup

	private void discardPieces() {
		discardUnseen(ships, Set.of());
		discardUnseen(projectiles, Set.of());
		cannon = discard(cannon);
		bonus = discard(bonus);
	}

	private static Piece discard(Piece piece) {
		if (piece != null) {
			piece.display.discard();
		}
		return null;
	}

	private static void discardUnseen(Map<Integer, Piece> pieces, Set<Integer> seen) {
		pieces.entrySet().removeIf(entry -> {
			if (seen.contains(entry.getKey())) {
				return false;
			}
			entry.getValue().display.discard();
			return true;
		});
	}

	/** Removes every entity this board made. */
	public void removeAll() {
		discardPieces();
		debris.forEach(d -> d.display.discard());
		debris.clear();
		frameDecor.forEach(Entity::discard);
		frameDecor.clear();
		frameDecorKey = "";
		if (scoreText != null) {
			scoreText.discard();
			scoreText = null;
		}
		shownText = "";
	}

	/** Removes Block Attack entities for this board that this object doesn't own, e.g. left over from a reload. */
	public void sweepStrays(ServerLevel level) {
		// If the score text went missing from the world without being removed, forget it so it's remade.
		if (scoreText != null && level.getEntity(scoreText.getUUID()) == null) {
			scoreText = null;
			shownText = "";
		}
		Set<Entity> owned = new HashSet<>(frameDecor);
		ships.values().forEach(p -> owned.add(p.display));
		projectiles.values().forEach(p -> owned.add(p.display));
		debris.forEach(d -> owned.add(d.display));
		if (cannon != null) {
			owned.add(cannon.display);
		}
		if (bonus != null) {
			owned.add(bonus.display);
		}
		if (scoreText != null) {
			owned.add(scoreText);
		}
		List<Entity> strays = new ArrayList<>();
		level.getEntities(EntityTypes.BLOCK_DISPLAY, e -> e.entityTags().contains(boardTag) && !owned.contains(e), strays);
		level.getEntities(EntityTypes.TEXT_DISPLAY, e -> e.entityTags().contains(boardTag) && !owned.contains(e), strays);
		for (Entity e : strays) {
			e.discard();
		}
	}

	// ------------------------------------------------------------------ helpers

	private static BlockPos middle(BoardGeometry geometry) {
		return geometry.cell(BoardGeometry.WIDTH / 2, BoardGeometry.HEIGHT / 2);
	}

	/** Moves a part to board position (x, y) of its bottom-left square, making its display if needed. */
	private Piece show(ServerLevel level, BoardGeometry geometry, Piece piece, Part part, int x, double y, String tag, int glide) {
		BlockState look = ModBlocks.PART.look(part, theme);
		BlockPos corner = geometry.cell(x, 0);
		double wy = corner.getY() + y;
		if (piece == null || piece.display.isRemoved()) {
			return new Piece(spawn(level, look, corner.getX(), wy, corner.getZ(), tag, glide, partTransform(geometry, part)), look);
		}
		if (piece.look != look) {
			((BlockDisplayAccessor) piece.display).blockattack$setBlockState(look);
			piece.look = look;
		}
		Display.BlockDisplay d = piece.display;
		if (d.getX() != corner.getX() || d.getY() != wy || d.getZ() != corner.getZ()) {
			d.setPos(corner.getX(), wy, corner.getZ());
		}
		return piece;
	}

	/**
	 * Scales a part's model up to full-size blocks and turns it to face the player. Models run left to
	 * right along +x with their face toward +z, which is right for a board facing north. For the others
	 * the model turns about the middle of its bottom-left block, so that block stays where it is.
	 */
	private static Transformation partTransform(BoardGeometry geometry, Part part) {
		// A hair toward the player, so the bonus ship doesn't flicker as it passes through the side frame.
		float forward = 0.02f;
		float angle = (float) Math.toRadians(switch (geometry.facing()) {
			case EAST -> -90;
			case SOUTH -> 180;
			case WEST -> 90;
			default -> 0;
		});
		Quaternionf turn = new Quaternionf().rotationY(angle);
		Vector3f middle = new Vector3f(0.5f, 0, 0.5f);
		Vector3f offset = new Vector3f(middle).sub(turn.transform(new Vector3f(middle)))
				.add(forward * geometry.front().getStepX(), 0, forward * geometry.front().getStepZ());
		float scale = part.scale();
		return new Transformation(offset, turn, new Vector3f(scale, scale, scale), new Quaternionf());
	}

	/** Every display is always fully lit, so the fleet stands out at night. */
	private Display.BlockDisplay spawn(ServerLevel level, BlockState look, double x, double y, double z, String kindTag,
			int glide, Transformation transformation) {
		Display.BlockDisplay d = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
		((BlockDisplayAccessor) d).blockattack$setBlockState(look);
		DisplayAccessor display = (DisplayAccessor) d;
		display.blockattack$setTransformation(transformation);
		display.blockattack$setPosRotInterpolationDuration(glide);
		display.blockattack$setBrightnessOverride(Brightness.FULL_BRIGHT);
		display.blockattack$setViewRange(VIEW_RANGE);
		d.setPos(x, y, z);
		d.addTag(TAG);
		d.addTag(kindTag);
		d.addTag(boardTag);
		level.addFreshEntity(d);
		return d;
	}

	/** Score text beside the frame, on the player's right, always turned to face the viewer. */
	private void updateText(ServerLevel level, BoardGeometry geometry, String text) {
		if (scoreText == null || scoreText.isRemoved()) {
			BlockPos p = geometry.cell(BoardGeometry.WIDTH + BoardGeometry.SIDE_ROOM - 1, BoardGeometry.HEIGHT / 2);
			Display.TextDisplay d = new Display.TextDisplay(EntityTypes.TEXT_DISPLAY, level);
			DisplayAccessor display = (DisplayAccessor) d;
			display.blockattack$setBillboardConstraints(Display.BillboardConstraints.CENTER);
			display.blockattack$setViewRange(VIEW_RANGE);
			display.blockattack$setBrightnessOverride(Brightness.FULL_BRIGHT);
			display.blockattack$setTransformation(new Transformation(
					new Vector3f(), new Quaternionf(), new Vector3f(TEXT_SCALE, TEXT_SCALE, TEXT_SCALE), new Quaternionf()));
			((TextDisplayAccessor) d).blockattack$setLineWidth(200);
			((TextDisplayAccessor) d).blockattack$setBackgroundColor(0x80000000);
			d.setPos(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
			d.addTag(TAG);
			d.addTag(boardTag);
			level.addFreshEntity(d);
			scoreText = d;
			shownText = "";
		}
		if (!text.equals(shownText)) {
			((TextDisplayAccessor) scoreText).blockattack$setText(Component.literal(text));
			shownText = text;
		}
	}

	/** Particles that can be seen from as far away as the board can be played. */
	private static void particles(ServerLevel level, ParticleOptions type, BlockPos at, int count, double spread, double speed) {
		level.sendParticles(type, true, false, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, count, spread, spread, spread, speed);
	}

	/** Volume above 1 doesn't make a sound louder, it makes it carry further: 16 blocks for each 1. */
	private static void play(ServerLevel level, BlockPos pos, SoundEvent sound, float pitch) {
		level.playSound(null, pos, sound, SoundSource.BLOCKS, SOUND_REACH / 16f, pitch);
	}

	/** Some vanilla SoundEvents fields are holders. */
	private static void play(ServerLevel level, BlockPos pos, Holder<SoundEvent> sound, float pitch) {
		play(level, pos, sound.value(), pitch);
	}
}
