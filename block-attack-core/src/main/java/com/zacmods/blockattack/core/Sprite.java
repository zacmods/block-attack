package com.zacmods.blockattack.core;

import java.util.ArrayList;
import java.util.List;

/**
 * A small picture made of blocks, used both to draw things and to decide what gets hit, so a shot
 * through a gap in a ship really does miss. Positions count from the bottom-left, like the board.
 */
public final class Sprite {
    private final int width;
    private final int height;
    private final String[] rows; // top row first, '#' is a block

    private Sprite(String[] rows) {
        this.rows = rows;
        this.height = rows.length;
        this.width = rows[0].length();
        for (String row : rows) {
            if (row.length() != width) {
                throw new IllegalArgumentException("Every row must be " + width + " wide");
            }
        }
    }

    /** Rows from the top down; {@code #} is a block, anything else is a gap. */
    public static Sprite of(String... rows) {
        return new Sprite(rows.clone());
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    /** True if there is a block here. Outside the picture is always false. */
    public boolean solid(int x, int y) {
        return x >= 0 && x < width && y >= 0 && y < height && rows[height - 1 - y].charAt(x) == '#';
    }

    /** Board positions of every block when the picture's bottom-left corner is at (x, y). */
    public List<Pos> cellsAt(int x, int y) {
        List<Pos> out = new ArrayList<>();
        for (int dy = 0; dy < height; dy++) {
            for (int dx = 0; dx < width; dx++) {
                if (solid(dx, dy)) {
                    out.add(new Pos(x + dx, y + dy));
                }
            }
        }
        return out;
    }
}
