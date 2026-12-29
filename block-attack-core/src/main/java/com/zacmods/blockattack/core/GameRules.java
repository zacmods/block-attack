package com.zacmods.blockattack.core;

/**
 * Timing and rule numbers. All times are in Minecraft ticks (20 per second).
 *
 * @param lives              cannons at the start
 * @param maxShots           the player's shots in the air at once
 * @param shotSpeed          blocks a shot climbs per tick
 * @param fireDelay          least ticks between shots
 * @param repeatDelay        ticks a held left/right waits after the first block before it keeps moving, so a tap moves one block
 * @param fleetTicks         ticks per fleet step with every ship alive in wave 1; fewer ships and later waves are faster
 * @param minFleetTicks      the fastest the fleet can step
 * @param dropRows           rows the fleet comes down at each edge
 * @param maxBombs           bombs in the air at once
 * @param bombGap            average ticks between bombs in wave 1
 * @param bombTicksPerRow    how slowly bombs fall
 * @param entryDelay         ticks the fleet takes to drop in from the sky
 * @param hitDelay           ticks everything holds after the cannon is hit
 * @param clearDelay         ticks between clearing a wave and the next one entering
 * @param extraLifePoints    points for each extra life
 * @param maxLives           extra lives stop here
 */
public record GameRules(
        int lives,
        int maxShots,
        int shotSpeed,
        int fireDelay,
        int repeatDelay,
        int fleetTicks,
        int minFleetTicks,
        int dropRows,
        int maxBombs,
        int bombGap,
        int bombTicksPerRow,
        int entryDelay,
        int hitDelay,
        int clearDelay,
        int extraLifePoints,
        int maxLives) {

    /** Each wave starts one row lower than the last, up to this many. */
    private static final int MAX_EXTRA_START_ROWS = 5;

    public GameRules {
        if (lives < 1 || maxShots < 1 || shotSpeed < 1 || fireDelay < 1 || repeatDelay < 1 || minFleetTicks < 1
                || fleetTicks < minFleetTicks || dropRows < 1 || maxBombs < 0 || bombGap < 2 || bombTicksPerRow < 1
                || entryDelay < 1 || hitDelay < 1 || clearDelay < 1 || extraLifePoints < 1 || maxLives < lives) {
            throw new IllegalArgumentException("Invalid game rules");
        }
    }

    public static GameRules of(Difficulty difficulty) {
        return switch (difficulty) {
            case EASY -> new GameRules(5, 3, 2, 5, 3, 14, 3, 2, 2, 40, 3, 30, 30, 40, 3000, 6);
            case NORMAL -> new GameRules(3, 2, 2, 5, 3, 12, 2, 2, 3, 28, 2, 30, 30, 40, 3000, 6);
            case HARD -> new GameRules(3, 1, 2, 5, 3, 10, 2, 2, 5, 18, 2, 30, 30, 40, 3000, 6);
        };
    }

    /** Ticks per fleet step: quicker in later waves, and quicker as ships are destroyed. */
    public int fleetTicks(int wave, int shipsLeft) {
        int full = Math.max(fleetTicks / 2, fleetTicks - (wave - 1));
        int scaled = (full * shipsLeft + Layout.FLEET_SIZE - 1) / Layout.FLEET_SIZE;
        return Math.max(minFleetTicks, scaled);
    }

    /** Average ticks between bombs: 2 fewer each wave, down to half. */
    public int bombGap(int wave) {
        return Math.max(2, Math.max(bombGap / 2, bombGap - 2 * (wave - 1)));
    }

    /** Bottom of the fleet's lowest row when a wave starts. */
    public int fleetStartY(int wave) {
        return Layout.FLEET_START_Y - Math.min(MAX_EXTRA_START_ROWS, wave - 1);
    }
}
