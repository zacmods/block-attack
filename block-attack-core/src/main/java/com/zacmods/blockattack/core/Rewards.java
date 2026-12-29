package com.zacmods.blockattack.core;

/**
 * What a finished game earns in Survival. Rewards grow with skill: a game that destroys nothing earns nothing.
 *
 * @param experience experience points
 * @param emeralds   emeralds
 */
public record Rewards(int experience, int emeralds) {
    /** Ships destroyed for each experience point. */
    public static final int SHIPS_PER_XP = 2;
    public static final int XP_PER_WAVE = 10;
    /** At most one bonus ship crosses in each wave. */
    public static final int EMERALDS_PER_BONUS_SHIP = 1;

    public static final Rewards NONE = new Rewards(0, 0);

    public static Rewards forGame(int shipsDestroyed, int wavesCleared, int bonusShips) {
        return new Rewards(Math.max(0, shipsDestroyed) / SHIPS_PER_XP + Math.max(0, wavesCleared) * XP_PER_WAVE,
                Math.max(0, bonusShips) * EMERALDS_PER_BONUS_SHIP);
    }

    public boolean isEmpty() {
        return experience == 0 && emeralds == 0;
    }
}
