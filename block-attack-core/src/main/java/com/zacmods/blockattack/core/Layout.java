package com.zacmods.blockattack.core;

/**
 * Where everything is on the board, in blocks. x is 0 to 55 left to right; y is 0 at the ground and
 * points up, like Minecraft.
 */
public final class Layout {
    public static final int WIDTH = 56;
    public static final int HEIGHT = 44;

    // The player's cannon, on the ground.
    public static final Sprite CANNON = Sprite.of("..#..", "#####", "#####");
    public static final int CANNON_START_X = (WIDTH - CANNON.width()) / 2;
    public static final int CANNON_MAX_X = WIDTH - CANNON.width();

    // Four bunkers between the cannon and the fleet.
    public static final Sprite BUNKER = Sprite.of(".#####.", "#######", "##...##");
    public static final int BUNKER_COUNT = 4;
    public static final int BUNKER_Y = 6;
    /** The highest bunker row. A fleet that gets this low has won. */
    public static final int BUNKER_TOP = BUNKER_Y + BUNKER.height() - 1;
    private static final int BUNKER_FIRST_X = 5;
    private static final int BUNKER_SPACING = 13;

    // The fleet: 6 columns of 4 ships, 2 blocks apart.
    public static final int FLEET_COLUMNS = 6;
    public static final int FLEET_ROWS = ShipKind.values().length;
    public static final int FLEET_SIZE = FLEET_COLUMNS * FLEET_ROWS;
    public static final int COLUMN_SPACING = ShipKind.WIDTH + 2;
    public static final int ROW_SPACING = ShipKind.HEIGHT + 2;
    /** Bottom of the fleet's lowest row at the start of wave 1: the top row is just under the top of the board. */
    public static final int FLEET_START_Y = HEIGHT - 1 - (FLEET_ROWS - 1) * ROW_SPACING - ShipKind.HEIGHT;

    // The bonus ship crosses along the top, once the fleet has come down enough to leave room.
    public static final Sprite BONUS = Sprite.of("..###..", "#######", ".#.#.#.");
    public static final int BONUS_Y = HEIGHT - BONUS.height();

    /** Shots and bombs are this many blocks tall. */
    public static final int PROJECTILE_LENGTH = 2;

    private Layout() {
    }

    /** Left edge of a bunker, 0 to 3. */
    public static int bunkerX(int bunker) {
        return BUNKER_FIRST_X + bunker * BUNKER_SPACING;
    }
}
