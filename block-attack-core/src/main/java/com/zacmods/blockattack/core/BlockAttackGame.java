package com.zacmods.blockattack.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * One game of Block Attack, with no Minecraft code. The server calls {@link #tick()} once per world
 * tick, passes player input through {@link #press} and {@link #release}, and after each tick
 * drains {@link #drainEvents()} to update the world.
 *
 * <p>A fleet drops in from the sky, marches side to side and comes down a little at each edge. The
 * player's cannon shoots it from the ground, sheltering under bunkers that get chewed away.
 *
 * <p>Not thread-safe: use it from the server thread only.
 */
public final class BlockAttackGame {

    public enum Phase {
        /** Created but not started. */
        READY,
        /** A fleet is dropping in from the sky. The cannon can move but not fire. */
        ENTERING,
        PLAYING,
        /** The cannon was hit: everything holds for a moment before the next one. */
        CANNON_HIT,
        /** A short rest between waves. */
        WAVE_CLEARED,
        GAME_OVER
    }

    /** A ship still flying. (x, y) is its bottom-left corner. */
    public record Ship(ShipKind kind, int row, int column, int x, int y) {
    }

    /** A shot or bomb. (x, y) is its lower block; the id stays the same for its whole flight. */
    public record Projectile(int id, int x, int y) {
        Projectile moved(int dy) {
            return new Projectile(id, x, y + dy);
        }

        boolean covers(int cx, int cy) {
            return cx == x && cy >= y && cy < y + Layout.PROJECTILE_LENGTH;
        }
    }

    /** The bonus ship crossing the top of the board. x can be outside the board while it enters or leaves. */
    public record BonusShip(int x, int direction) {
    }

    /** An undamaged bunker block takes this much damage. */
    public static final int BUNKER_STRENGTH = 2;
    private static final int SHOT_DAMAGE = 1;
    private static final int BOMB_DAMAGE = 2;
    private static final int BONUS_TICKS_PER_STEP = 2;
    private static final int BONUS_WAIT_MIN = 200;
    private static final int BONUS_WAIT_RANGE = 300;
    private static final int WAVE_POINTS = 100;
    /** One bomb in this many comes from the ships above the cannon. */
    private static final int AIMED_BOMBS = 3;

    private final Difficulty difficulty;
    private final GameRules rules;
    private final SplitMix64 rng;
    private final List<GameEvent> events = new ArrayList<>();

    private Phase phase = Phase.READY;
    private boolean paused;
    private int timer;

    private int wave = 1;
    private long score;
    private int lives;
    private int shipsDestroyed;
    private int bonusShipsDestroyed;
    private int extraLivesEarned;
    private int wavesCleared;

    private final boolean[][] alive = new boolean[Layout.FLEET_ROWS][Layout.FLEET_COLUMNS]; // [row][column], row 0 lowest
    private int fleetX;
    private int fleetY;
    private int fleetDir = 1;
    private int fleetTimer;
    private int frame;

    private final int[][] bunkers = new int[Layout.BUNKER_COUNT][Layout.BUNKER.width() * Layout.BUNKER.height()];

    private int cannonX = Layout.CANNON_START_X;
    private int fireTimer;
    private boolean leftHeld;
    private boolean rightHeld;
    private boolean fireHeld;
    private boolean pendingFire;  // a press waiting to fire once, so a tap within one tick still counts
    private int heldDir;          // -1 left, +1 right, 0 none: the direction that repeats
    private int pendingShift;     // a fresh press waiting to move once
    private int repeatTimer;

    private final List<Projectile> shots = new ArrayList<>();
    private final List<Projectile> bombs = new ArrayList<>();
    private int nextId = 1;
    private int bombTimer;
    private int bombFallTimer;

    private BonusShip bonus;
    /** Ticks until the bonus ship, or -1 once it has come this wave. */
    private int bonusTimer = -1;
    private int bonusStepTimer;

    public BlockAttackGame(Difficulty difficulty, long seed) {
        this(difficulty, GameRules.of(difficulty), seed);
    }

    /** For tests: custom rules. Saved games always load with their difficulty's standard rules. */
    BlockAttackGame(Difficulty difficulty, GameRules rules, long seed) {
        this.difficulty = difficulty;
        this.rules = rules;
        this.rng = new SplitMix64(seed);
        this.lives = rules.lives();
        rebuildBunkers();
    }

    // ------------------------------------------------------------------ control

    public void start() {
        if (phase != Phase.READY) {
            throw new IllegalStateException("Game already started");
        }
        startWave();
    }

    /** Ends the game now, for example when it is stopped from the menu or the base is broken. */
    public void stop() {
        if (phase != Phase.GAME_OVER) {
            gameOver(GameEvent.Reason.STOPPED);
        }
    }

    /** Paused games ignore ticks. Pause when any of the board's chunks unloads. */
    public void setPaused(boolean paused) {
        this.paused = paused;
        if (paused) {
            releaseAll();
        }
    }

    public void press(Input input) {
        switch (input) {
            case LEFT -> {
                if (!leftHeld) {
                    leftHeld = true;
                    heldDir = -1;
                    pendingShift = -1;
                }
            }
            case RIGHT -> {
                if (!rightHeld) {
                    rightHeld = true;
                    heldDir = 1;
                    pendingShift = 1;
                }
            }
            case FIRE -> {
                fireHeld = true;
                // Only while playing, so an early tap can't fire by surprise when the next wave arrives.
                pendingFire = phase == Phase.PLAYING && !paused;
            }
        }
    }

    public void release(Input input) {
        switch (input) {
            case LEFT -> {
                leftHeld = false;
                if (heldDir == -1) {
                    switchHeldDirection(rightHeld ? 1 : 0);
                }
            }
            case RIGHT -> {
                rightHeld = false;
                if (heldDir == 1) {
                    switchHeldDirection(leftHeld ? -1 : 0);
                }
            }
            case FIRE -> fireHeld = false;
        }
    }

    /** Lets go of every held key. Call when the player puts the Remote away or walks out of range. */
    public void releaseAll() {
        leftHeld = false;
        rightHeld = false;
        fireHeld = false;
        pendingFire = false;
        heldDir = 0;
        pendingShift = 0;
        repeatTimer = 0;
    }

    private void switchHeldDirection(int dir) {
        // pendingShift is left alone: a tap pressed and released within one tick still moves.
        heldDir = dir;
        repeatTimer = rules.repeatDelay();
    }

    // ------------------------------------------------------------------ tick

    public void tick() {
        if (paused) {
            return;
        }
        switch (phase) {
            case ENTERING -> {
                moveCannon();
                if (--timer <= 0) {
                    phase = Phase.PLAYING;
                    events.add(new GameEvent.FleetArrived(wave));
                }
            }
            case PLAYING -> tickPlaying();
            case CANNON_HIT -> {
                if (--timer <= 0) {
                    cannonX = Layout.CANNON_START_X;
                    phase = Phase.PLAYING;
                    events.add(new GameEvent.CannonReady());
                }
            }
            case WAVE_CLEARED -> {
                moveCannon();
                if (--timer <= 0) {
                    wave++;
                    startWave();
                }
            }
            default -> {
                // READY and GAME_OVER do nothing.
            }
        }
    }

    private void tickPlaying() {
        moveCannon();
        fire();
        moveShots();
        tickBonus();
        if (shipsLeft() > 0 && --fleetTimer <= 0) {
            stepFleet();
            if (phase == Phase.GAME_OVER) {
                return;
            }
        }
        if (shipsLeft() == 0) {
            clearWave();
            return;
        }
        dropBombs();
        moveBombs();
    }

    // ------------------------------------------------------------------ the cannon

    private void moveCannon() {
        if (pendingShift != 0) {
            shiftCannon(pendingShift);
            pendingShift = 0;
            repeatTimer = rules.repeatDelay();
        } else if (heldDir != 0 && --repeatTimer <= 0) {
            shiftCannon(heldDir);
            repeatTimer = 1;
        }
    }

    private void shiftCannon(int dx) {
        cannonX = Math.max(0, Math.min(Layout.CANNON_MAX_X, cannonX + dx));
    }

    private void fire() {
        if (fireTimer > 0) {
            fireTimer--;
        }
        if (!fireHeld && !pendingFire) {
            return;
        }
        pendingFire = false;
        if (fireTimer > 0 || shots.size() >= rules.maxShots()) {
            return;
        }
        Projectile shot = new Projectile(nextId++, cannonX + Layout.CANNON.width() / 2, Layout.CANNON.height());
        shots.add(shot);
        fireTimer = rules.fireDelay();
        events.add(new GameEvent.ShotFired(shot.id(), new Pos(shot.x(), shot.y())));
    }

    /** Moves each shot one block at a time, so nothing can be skipped over. */
    private void moveShots() {
        List<Projectile> flying = new ArrayList<>();
        for (Projectile shot : shots) {
            boolean gone = false;
            for (int i = 0; i < rules.shotSpeed() && !gone; i++) {
                shot = shot.moved(1);
                gone = shot.y() >= Layout.HEIGHT || shotHits(shot);
            }
            if (!gone) {
                flying.add(shot);
            }
        }
        shots.clear();
        shots.addAll(flying);
    }

    /** Works out what a shot has hit, if anything. True if the shot is used up. */
    private boolean shotHits(Projectile shot) {
        for (Iterator<Projectile> it = bombs.iterator(); it.hasNext();) {
            Projectile bomb = it.next();
            if (bomb.x() == shot.x() && Math.abs(bomb.y() - shot.y()) < Layout.PROJECTILE_LENGTH) {
                it.remove();
                events.add(new GameEvent.BombShotDown(new Pos(bomb.x(), bomb.y())));
                return true;
            }
        }
        for (int y = shot.y(); y < shot.y() + Layout.PROJECTILE_LENGTH; y++) {
            if (damageBunker(shot.x(), y, SHOT_DAMAGE) || hitShip(shot.x(), y) || hitBonus(shot.x(), y)) {
                return true;
            }
        }
        return false;
    }

    private boolean hitShip(int x, int y) {
        for (Ship ship : ships()) {
            Sprite sprite = ship.kind().sprite(frame);
            if (sprite.solid(x - ship.x(), y - ship.y())) {
                alive[ship.row()][ship.column()] = false;
                shipsDestroyed++;
                events.add(new GameEvent.ShipDestroyed(ship.kind(), ship.row(), ship.column(),
                        sprite.cellsAt(ship.x(), ship.y()), ship.kind().points()));
                addScore(ship.kind().points());
                return true;
            }
        }
        return false;
    }

    private boolean hitBonus(int x, int y) {
        if (bonus == null || !Layout.BONUS.solid(x - bonus.x(), y - Layout.BONUS_Y)) {
            return false;
        }
        int points = 100 * (1 + rng.nextInt(3));
        events.add(new GameEvent.BonusDestroyed(Layout.BONUS.cellsAt(bonus.x(), Layout.BONUS_Y), points));
        bonus = null;
        bonusShipsDestroyed++;
        addScore(points);
        return true;
    }

    private void addScore(int points) {
        score += points;
        while (score / rules.extraLifePoints() > extraLivesEarned) {
            extraLivesEarned++;
            if (lives < rules.maxLives()) {
                lives++;
                events.add(new GameEvent.ExtraLife(lives));
            }
        }
    }

    // ------------------------------------------------------------------ the fleet

    /** One step sideways; at an edge, down and turn around instead. The remaining ships decide where the edge is. */
    private void stepFleet() {
        int left = Integer.MAX_VALUE;
        int right = Integer.MIN_VALUE;
        for (Ship ship : ships()) {
            left = Math.min(left, ship.x());
            right = Math.max(right, ship.x() + ShipKind.WIDTH - 1);
        }
        boolean atEdge = fleetDir > 0 ? right + 1 >= Layout.WIDTH : left - 1 < 0;
        if (atEdge) {
            fleetY -= rules.dropRows();
            fleetDir = -fleetDir;
        } else {
            fleetX += fleetDir;
        }
        frame ^= 1;
        events.add(new GameEvent.FleetStepped(atEdge));

        // A ship may have moved onto a shot.
        shots.removeIf(this::shotHits);
        fleetTimer = rules.fleetTicks(wave, Math.max(1, shipsLeft()));

        for (Ship ship : ships()) {
            if (ship.y() <= Layout.BUNKER_TOP) {
                gameOver(GameEvent.Reason.FLEET_LANDED);
                return;
            }
        }
    }

    private void tickBonus() {
        if (bonus != null) {
            if (--bonusStepTimer > 0) {
                return;
            }
            bonusStepTimer = BONUS_TICKS_PER_STEP;
            bonus = new BonusShip(bonus.x() + bonus.direction(), bonus.direction());
            if (bonus.x() <= -Layout.BONUS.width() || bonus.x() >= Layout.WIDTH) {
                bonus = null;
                events.add(new GameEvent.BonusLeft());
            } else {
                shots.removeIf(this::shotHits);
            }
            return;
        }
        if (bonusTimer > 0) {
            bonusTimer--;
        }
        if (bonusTimer == 0 && bonusHasRoom()) {
            bonusTimer = -1;
            boolean right = rng.nextInt(2) == 0;
            bonus = new BonusShip(right ? -Layout.BONUS.width() + 1 : Layout.WIDTH - 1, right ? 1 : -1);
            bonusStepTimer = BONUS_TICKS_PER_STEP;
            events.add(new GameEvent.BonusAppeared(right));
        }
    }

    private boolean bonusHasRoom() {
        for (Ship ship : ships()) {
            if (ship.y() + ShipKind.HEIGHT > Layout.BONUS_Y) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ bombs

    private void dropBombs() {
        if (bombTimer > 0) {
            bombTimer--;
        }
        if (bombTimer > 0 || bombs.size() >= rules.maxBombs()) {
            return;
        }
        Ship from = chooseBomber();
        Projectile bomb = new Projectile(nextId++, from.x() + ShipKind.WIDTH / 2, from.y() - Layout.PROJECTILE_LENGTH);
        bombs.add(bomb);
        resetBombTimer();
        events.add(new GameEvent.BombDropped(bomb.id(), new Pos(bomb.x(), bomb.y())));
    }

    private void resetBombTimer() {
        int gap = rules.bombGap(wave);
        bombTimer = gap / 2 + rng.nextInt(gap);
    }

    /** The lowest ship of a random column, or sometimes of the column nearest the cannon. */
    private Ship chooseBomber() {
        List<Ship> lowest = new ArrayList<>();
        for (int column = 0; column < Layout.FLEET_COLUMNS; column++) {
            for (int row = 0; row < Layout.FLEET_ROWS; row++) {
                if (alive[row][column]) {
                    lowest.add(shipAt(row, column));
                    break;
                }
            }
        }
        if (rng.nextInt(AIMED_BOMBS) != 0) {
            return lowest.get(rng.nextInt(lowest.size()));
        }
        Ship nearest = lowest.get(0);
        for (Ship ship : lowest) {
            if (Math.abs(ship.x() - cannonX) < Math.abs(nearest.x() - cannonX)) {
                nearest = ship;
            }
        }
        return nearest;
    }

    private void moveBombs() {
        boolean fall = --bombFallTimer <= 0;
        if (fall) {
            bombFallTimer = rules.bombTicksPerRow();
        }
        List<Projectile> falling = new ArrayList<>();
        boolean cannonHit = false;
        for (Projectile bomb : bombs) {
            Projectile now = fall ? bomb.moved(-1) : bomb;
            if (now.y() < 0) {
                events.add(new GameEvent.BombLanded(new Pos(now.x(), 0)));
            } else if (meetsShot(now)) {
                events.add(new GameEvent.BombShotDown(new Pos(now.x(), now.y())));
            } else if (damageBunker(now.x(), now.y(), BOMB_DAMAGE)) {
                // Stopped by a bunker.
            } else if (touchesCannon(now)) {
                // Checked every tick, not only when bombs fall: the cannon may have moved into it.
                cannonHit = true;
            } else {
                falling.add(now);
            }
        }
        bombs.clear();
        bombs.addAll(falling);
        if (cannonHit) {
            loseCannon();
        }
    }

    /** True if a shot is here too; that shot is used up. */
    private boolean meetsShot(Projectile bomb) {
        for (Iterator<Projectile> it = shots.iterator(); it.hasNext();) {
            Projectile shot = it.next();
            if (shot.x() == bomb.x() && Math.abs(bomb.y() - shot.y()) < Layout.PROJECTILE_LENGTH) {
                it.remove();
                return true;
            }
        }
        return false;
    }

    private boolean touchesCannon(Projectile bomb) {
        for (int y = bomb.y(); y < bomb.y() + Layout.PROJECTILE_LENGTH; y++) {
            if (Layout.CANNON.solid(bomb.x() - cannonX, y)) {
                return true;
            }
        }
        return false;
    }

    private void loseCannon() {
        lives--;
        events.add(new GameEvent.CannonHit(Layout.CANNON.cellsAt(cannonX, 0), lives));
        clearSky();
        if (lives <= 0) {
            gameOver(GameEvent.Reason.OUT_OF_LIVES);
        } else {
            phase = Phase.CANNON_HIT;
            timer = rules.hitDelay();
            pendingFire = false;
        }
    }

    // ------------------------------------------------------------------ bunkers

    private void rebuildBunkers() {
        int width = Layout.BUNKER.width();
        for (int[] bunker : bunkers) {
            for (int i = 0; i < bunker.length; i++) {
                bunker[i] = Layout.BUNKER.solid(i % width, i / width) ? BUNKER_STRENGTH : 0;
            }
        }
    }

    /** Which bunker covers (x, y), and which of its blocks: {bunker, block}, or null if none does. */
    private static int[] bunkerIndex(int x, int y) {
        int dy = y - Layout.BUNKER_Y;
        if (dy < 0 || dy >= Layout.BUNKER.height()) {
            return null;
        }
        for (int b = 0; b < Layout.BUNKER_COUNT; b++) {
            int dx = x - Layout.bunkerX(b);
            if (dx >= 0 && dx < Layout.BUNKER.width()) {
                return new int[] {b, dy * Layout.BUNKER.width() + dx};
            }
        }
        return null;
    }

    /** True if there was a bunker block here to hit. */
    private boolean damageBunker(int x, int y, int damage) {
        int[] at = bunkerIndex(x, y);
        if (at == null || bunkers[at[0]][at[1]] == 0) {
            return false;
        }
        int left = Math.max(0, bunkers[at[0]][at[1]] - damage);
        bunkers[at[0]][at[1]] = left;
        events.add(new GameEvent.BunkerHit(new Pos(x, y), left == 0));
        return true;
    }

    // ------------------------------------------------------------------ waves

    private void startWave() {
        for (boolean[] row : alive) {
            Arrays.fill(row, true);
        }
        int fleetWidth = (Layout.FLEET_COLUMNS - 1) * Layout.COLUMN_SPACING + ShipKind.WIDTH;
        fleetDir = rng.nextInt(2) == 0 ? 1 : -1;
        fleetX = fleetDir > 0 ? 1 : Layout.WIDTH - fleetWidth - 1;
        fleetY = rules.fleetStartY(wave);
        frame = 0;
        fleetTimer = rules.fleetTicks(wave, Layout.FLEET_SIZE);
        bombFallTimer = rules.bombTicksPerRow();
        resetBombTimer();
        bonusTimer = BONUS_WAIT_MIN + rng.nextInt(BONUS_WAIT_RANGE);
        rebuildBunkers();
        phase = Phase.ENTERING;
        timer = rules.entryDelay();
        events.add(new GameEvent.WaveStarted(wave));
    }

    private void clearWave() {
        int points = WAVE_POINTS * wave;
        wavesCleared++;
        events.add(new GameEvent.WaveCleared(wave, points));
        addScore(points);
        clearSky();
        bonus = null;
        phase = Phase.WAVE_CLEARED;
        timer = rules.clearDelay();
    }

    private void clearSky() {
        shots.clear();
        bombs.clear();
    }

    private void gameOver(GameEvent.Reason reason) {
        phase = Phase.GAME_OVER;
        clearSky();
        bonus = null;
        releaseAll();
        events.add(new GameEvent.GameOver(reason, score, wave, shipsDestroyed));
    }

    // ------------------------------------------------------------------ saving

    private static final String SAVE_VERSION = "1";

    /**
     * The whole game as one line of text, for saving with the world. Held keys aren't saved: a loaded
     * game starts with every key up.
     */
    public String save() {
        StringBuilder b = new StringBuilder();
        put(b, "v", SAVE_VERSION);
        put(b, "difficulty", difficulty.name());
        put(b, "phase", phase.name());
        put(b, "paused", paused ? 1 : 0);
        put(b, "timer", timer);
        put(b, "wave", wave);
        put(b, "score", score);
        put(b, "lives", lives);
        put(b, "ships", shipsDestroyed);
        put(b, "bonuses", bonusShipsDestroyed);
        put(b, "extra", extraLivesEarned);
        put(b, "cleared", wavesCleared);
        StringBuilder fleet = new StringBuilder();
        for (boolean[] row : alive) {
            for (boolean ship : row) {
                fleet.append(ship ? '1' : '0');
            }
        }
        put(b, "fleet", fleet);
        put(b, "fleetat", fleetX + "," + fleetY + "," + fleetDir + "," + fleetTimer + "," + frame);
        StringBuilder blocks = new StringBuilder();
        for (int[] bunker : bunkers) {
            for (int strength : bunker) {
                blocks.append(strength);
            }
        }
        put(b, "bunkers", blocks);
        put(b, "cannon", cannonX + "," + fireTimer);
        put(b, "shots", join(shots));
        put(b, "bombs", join(bombs));
        put(b, "nextid", nextId);
        put(b, "bombtimers", bombTimer + "," + bombFallTimer);
        put(b, "bonus", bonus == null ? "-" : bonus.x() + "," + bonus.direction());
        put(b, "bonustimers", bonusTimer + "," + bonusStepTimer);
        put(b, "rng", rng.state());
        return b.toString();
    }

    /**
     * Rebuilds a game from {@link #save()}. Throws IllegalArgumentException if the text is damaged or
     * from an unknown version, so the caller can fall back to no game.
     */
    public static BlockAttackGame load(String data) {
        Map<String, String> m = new HashMap<>();
        for (String part : data.split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0) {
                m.put(part.substring(0, eq), part.substring(eq + 1));
            }
        }
        if (!SAVE_VERSION.equals(m.get("v"))) {
            throw new IllegalArgumentException("Unknown save version: " + m.get("v"));
        }
        BlockAttackGame g = new BlockAttackGame(Difficulty.valueOf(valueOf(m, "difficulty")), Long.parseLong(valueOf(m, "rng")));
        g.phase = Phase.valueOf(valueOf(m, "phase"));
        g.paused = intOf(m, "paused") == 1;
        g.timer = intOf(m, "timer");
        g.wave = intOf(m, "wave");
        g.score = Long.parseLong(valueOf(m, "score"));
        g.lives = intOf(m, "lives");
        g.shipsDestroyed = intOf(m, "ships");
        g.bonusShipsDestroyed = intOf(m, "bonuses");
        g.extraLivesEarned = intOf(m, "extra");
        g.wavesCleared = intOf(m, "cleared");

        String fleet = valueOf(m, "fleet");
        check(fleet.length() == Layout.FLEET_SIZE && fleet.matches("[01]+"), "fleet");
        for (int i = 0; i < fleet.length(); i++) {
            g.alive[i / Layout.FLEET_COLUMNS][i % Layout.FLEET_COLUMNS] = fleet.charAt(i) == '1';
        }
        int[] at = intsOf(m, "fleetat", 5);
        g.fleetX = at[0];
        g.fleetY = at[1];
        g.fleetDir = at[2];
        g.fleetTimer = at[3];
        g.frame = at[4];

        String blocks = valueOf(m, "bunkers");
        int each = g.bunkers[0].length;
        check(blocks.length() == Layout.BUNKER_COUNT * each && blocks.matches("[0-" + BUNKER_STRENGTH + "]+"), "bunkers");
        for (int i = 0; i < blocks.length(); i++) {
            g.bunkers[i / each][i % each] = blocks.charAt(i) - '0';
        }

        int[] cannon = intsOf(m, "cannon", 2);
        g.cannonX = cannon[0];
        g.fireTimer = cannon[1];
        g.shots.addAll(projectiles(valueOf(m, "shots")));
        g.bombs.addAll(projectiles(valueOf(m, "bombs")));
        g.nextId = intOf(m, "nextid");
        int[] bombTimers = intsOf(m, "bombtimers", 2);
        g.bombTimer = bombTimers[0];
        g.bombFallTimer = bombTimers[1];
        if (!valueOf(m, "bonus").equals("-")) {
            int[] bonus = intsOf(m, "bonus", 2);
            check(Math.abs(bonus[1]) == 1, "bonus");
            g.bonus = new BonusShip(bonus[0], bonus[1]);
        }
        int[] bonusTimers = intsOf(m, "bonustimers", 2);
        g.bonusTimer = bonusTimers[0];
        g.bonusStepTimer = bonusTimers[1];

        check(g.wave >= 1, "wave");
        check(g.lives >= 0 && g.lives <= g.rules.maxLives() && (g.lives > 0 || g.isOver()), "lives");
        check(Math.abs(g.fleetDir) == 1 && (g.frame == 0 || g.frame == 1), "fleetat");
        check(g.cannonX >= 0 && g.cannonX <= Layout.CANNON_MAX_X, "cannon");
        for (Ship ship : g.ships()) {
            check(ship.x() >= 0 && ship.x() + ShipKind.WIDTH <= Layout.WIDTH
                    && ship.y() >= 0 && ship.y() + ShipKind.HEIGHT <= Layout.HEIGHT, "fleetat");
        }
        return g;
    }

    private static void check(boolean ok, String key) {
        if (!ok) {
            throw new IllegalArgumentException("Damaged save: " + key);
        }
    }

    private static void put(StringBuilder b, String key, Object value) {
        b.append(key).append('=').append(value).append(';');
    }

    private static String valueOf(Map<String, String> m, String key) {
        String v = m.get(key);
        if (v == null) {
            throw new IllegalArgumentException("Missing " + key);
        }
        return v;
    }

    // Integer.parseInt throws NumberFormatException, which is an IllegalArgumentException.
    private static int intOf(Map<String, String> m, String key) {
        return Integer.parseInt(valueOf(m, key));
    }

    private static int[] intsOf(Map<String, String> m, String key, int count) {
        int[] out = ints(valueOf(m, key));
        check(out.length == count, key);
        return out;
    }

    private static int[] ints(String text) {
        return Arrays.stream(text.split(",")).mapToInt(Integer::parseInt).toArray();
    }

    private static String join(List<Projectile> list) {
        StringBuilder b = new StringBuilder();
        for (Projectile p : list) {
            b.append(b.isEmpty() ? "" : "/").append(p.id()).append(',').append(p.x()).append(',').append(p.y());
        }
        return b.isEmpty() ? "-" : b.toString();
    }

    private static List<Projectile> projectiles(String text) {
        List<Projectile> out = new ArrayList<>();
        if (!text.equals("-")) {
            for (String part : text.split("/")) {
                int[] f = ints(part);
                check(f.length == 3, "projectile");
                out.add(new Projectile(f[0], f[1], f[2]));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ queries

    /** Events since the last call, oldest first. */
    public List<GameEvent> drainEvents() {
        List<GameEvent> out = List.copyOf(events);
        events.clear();
        return out;
    }

    private Ship shipAt(int row, int column) {
        return new Ship(ShipKind.values()[row], row, column,
                fleetX + column * Layout.COLUMN_SPACING, fleetY + row * Layout.ROW_SPACING);
    }

    /** Every ship still flying, lowest row first. While {@link Phase#ENTERING}, these are the spots they are dropping to. */
    public List<Ship> ships() {
        List<Ship> out = new ArrayList<>();
        for (int row = 0; row < Layout.FLEET_ROWS; row++) {
            for (int column = 0; column < Layout.FLEET_COLUMNS; column++) {
                if (alive[row][column]) {
                    out.add(shipAt(row, column));
                }
            }
        }
        return out;
    }

    public int shipsLeft() {
        int n = 0;
        for (boolean[] row : alive) {
            for (boolean ship : row) {
                n += ship ? 1 : 0;
            }
        }
        return n;
    }

    /** Which of the two ship pictures to show: 0 or 1. */
    public int frame() {
        return frame;
    }

    /** How far the fleet has dropped in: 0 at the start, 1 once it's in place. */
    public double entryProgress() {
        return phase == Phase.ENTERING ? 1.0 - (double) timer / rules.entryDelay() : 1.0;
    }

    public List<Projectile> shots() {
        return List.copyOf(shots);
    }

    public List<Projectile> bombs() {
        return List.copyOf(bombs);
    }

    public Optional<BonusShip> bonusShip() {
        return Optional.ofNullable(bonus);
    }

    /** Left edge of the cannon. */
    public int cannonX() {
        return cannonX;
    }

    /** False while the cannon is destroyed. */
    public boolean cannonVisible() {
        return phase != Phase.CANNON_HIT && lives > 0;
    }

    /** What's left of the bunker block at a board position: 2 whole, 1 cracked, 0 nothing there. */
    public int bunkerStrength(int x, int y) {
        int[] at = bunkerIndex(x, y);
        return at == null ? 0 : bunkers[at[0]][at[1]];
    }

    public Phase phase() {
        return phase;
    }

    public boolean isPaused() {
        return paused;
    }

    public boolean isOver() {
        return phase == Phase.GAME_OVER;
    }

    public Difficulty difficulty() {
        return difficulty;
    }

    public GameRules rules() {
        return rules;
    }

    public int wave() {
        return wave;
    }

    public long score() {
        return score;
    }

    public int lives() {
        return lives;
    }

    public int shipsDestroyed() {
        return shipsDestroyed;
    }

    public int bonusShipsDestroyed() {
        return bonusShipsDestroyed;
    }

    public int wavesCleared() {
        return wavesCleared;
    }

    /** What this game has earned so far. */
    public Rewards rewards() {
        return Rewards.forGame(shipsDestroyed, wavesCleared, bonusShipsDestroyed);
    }

    /** Text picture of the whole board, top row first. Handy in test failures. */
    @Override
    public String toString() {
        char[][] grid = new char[Layout.HEIGHT][Layout.WIDTH];
        for (int y = 0; y < Layout.HEIGHT; y++) {
            for (int x = 0; x < Layout.WIDTH; x++) {
                grid[y][x] = ".x#".charAt(bunkerStrength(x, y));
            }
        }
        for (Ship ship : ships()) {
            draw(grid, ship.kind().sprite(frame).cellsAt(ship.x(), ship.y()), ship.kind().name().charAt(0));
        }
        if (bonus != null) {
            draw(grid, Layout.BONUS.cellsAt(bonus.x(), Layout.BONUS_Y), 'B');
        }
        if (cannonVisible()) {
            draw(grid, Layout.CANNON.cellsAt(cannonX, 0), 'C');
        }
        for (Projectile p : shots) {
            draw(grid, List.of(new Pos(p.x(), p.y()), new Pos(p.x(), p.y() + 1)), '|');
        }
        for (Projectile p : bombs) {
            draw(grid, List.of(new Pos(p.x(), p.y()), new Pos(p.x(), p.y() + 1)), '*');
        }
        StringBuilder sb = new StringBuilder("Wave " + wave + "  Score " + score + "  Lives " + lives + "  " + phase + "\n");
        for (int y = Layout.HEIGHT - 1; y >= 0; y--) {
            sb.append(grid[y]).append('\n');
        }
        return sb.toString();
    }

    private static void draw(char[][] grid, List<Pos> cells, char c) {
        for (Pos p : cells) {
            if (p.x() >= 0 && p.x() < Layout.WIDTH && p.y() >= 0 && p.y() < Layout.HEIGHT) {
                grid[p.y()][p.x()] = c;
            }
        }
    }
}
