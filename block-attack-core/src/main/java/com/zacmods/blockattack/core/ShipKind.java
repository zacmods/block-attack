package com.zacmods.blockattack.core;

/**
 * The four ships in a fleet, one kind per row, from the bottom row up. Each has two pictures that
 * swap every time the fleet steps. All are Block Attack's own designs, 5 wide and 4 tall.
 */
public enum ShipKind {
    ANVIL(10,
            Sprite.of("#####", ".###.", ".###.", "#...#"),
            Sprite.of("#####", ".###.", ".###.", ".#.#.")),
    GEM(20,
            Sprite.of("..#..", ".###.", ".###.", "..#.."),
            Sprite.of("..#..", ".###.", "#####", "..#..")),
    JAR(30,
            Sprite.of("#####", "#.#.#", "#####", "..#.."),
            Sprite.of("#####", ".#.#.", "#####", "..#..")),
    MOTH(40,
            Sprite.of("#...#", "##.##", ".###.", "..#.."),
            Sprite.of(".....", "#.#.#", "#####", "..#.."));

    public static final int WIDTH = 5;
    public static final int HEIGHT = 4;

    private final int points;
    private final Sprite[] frames;

    ShipKind(int points, Sprite first, Sprite second) {
        this.points = points;
        this.frames = new Sprite[] {first, second};
    }

    public int points() {
        return points;
    }

    /** @param frame 0 or 1 */
    public Sprite sprite(int frame) {
        return frames[frame & 1];
    }
}
