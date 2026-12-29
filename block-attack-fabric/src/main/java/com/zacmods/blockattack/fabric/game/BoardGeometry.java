package com.zacmods.blockattack.fabric.game;

import com.zacmods.blockattack.core.Layout;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Where a board stands in the world.
 *
 * <p>The board stands upright one block beyond the Game Base, in the direction the player was
 * facing when placing it, with the base below its middle. Board x runs to the player's right
 * ({@code facing.getClockWise()}), board y runs up. The frame has a bottom row, level with the base,
 * and two side columns; the top is open so the fleet can drop in.
 */
public record BoardGeometry(BlockPos base, Direction facing) {
	public static final int WIDTH = Layout.WIDTH;
	public static final int HEIGHT = Layout.HEIGHT;
	/** How far the board, its score text and passing bonus ships reach beyond the playfield, sideways. */
	public static final int SIDE_ROOM = 13;

	public Direction right() {
		return facing.getClockWise();
	}

	/** Toward the player. */
	public Direction front() {
		return facing.getOpposite();
	}

	/** World position of board square (x, y). x = -1 and x = WIDTH are the side frame columns, y = -1 the bottom row. */
	public BlockPos cell(int x, int y) {
		return base.relative(facing, 1).relative(right(), x - WIDTH / 2).above(1 + y);
	}

	/** True if the frame or playfield uses this position. */
	public boolean contains(BlockPos pos) {
		int dx = pos.getX() - base.getX();
		int dz = pos.getZ() - base.getZ();
		int depth = dx * facing.getStepX() + dz * facing.getStepZ();
		int x = dx * right().getStepX() + dz * right().getStepZ() + WIDTH / 2;
		int y = pos.getY() - base.getY() - 1;
		return depth == 1 && x >= -1 && x <= WIDTH && y >= -1 && y < HEIGHT;
	}

	/** Every frame block: bottom row (with corners) and the two side columns. */
	public List<BlockPos> frame() {
		List<BlockPos> out = new ArrayList<>();
		for (int x = -1; x <= WIDTH; x++) {
			out.add(cell(x, -1));
		}
		for (int y = 0; y < HEIGHT; y++) {
			out.add(cell(-1, y));
			out.add(cell(WIDTH, y));
		}
		return out;
	}

	/** Frame plus playfield: the space that must be clear before building. */
	public List<BlockPos> footprint() {
		List<BlockPos> out = new ArrayList<>();
		for (int y = -1; y < HEIGHT; y++) {
			for (int x = -1; x <= WIDTH; x++) {
				out.add(cell(x, y));
			}
		}
		return out;
	}

	/** One position in every chunk the board uses: it spans up to five or six, so checking its ends isn't enough. */
	public List<BlockPos> chunkSamples() {
		List<BlockPos> out = new ArrayList<>();
		for (int x = -SIDE_ROOM; x < WIDTH + SIDE_ROOM; x += 16) {
			out.add(cell(x, -1));
		}
		out.add(cell(WIDTH + SIDE_ROOM, -1));
		return out;
	}
}
