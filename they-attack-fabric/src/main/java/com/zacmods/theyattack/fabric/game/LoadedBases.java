package com.zacmods.theyattack.fabric.game;

import com.zacmods.theyattack.fabric.block.entity.GameBaseBlockEntity;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/**
 * Game Bases currently loaded on the server, so commands can find the one nearest a player.
 * Server thread only. Weak references, so a base that is unloaded without notice is still let go.
 */
public final class LoadedBases {
	private static final Set<GameBaseBlockEntity> BASES = Collections.newSetFromMap(new WeakHashMap<>());

	private LoadedBases() {
	}

	public static void add(GameBaseBlockEntity base) {
		BASES.add(base);
	}

	public static void remove(GameBaseBlockEntity base) {
		BASES.remove(base);
	}

	public static void clear() {
		BASES.clear();
	}

	/** True if some other base's board uses any of these positions. */
	public static boolean anotherOwns(GameBaseBlockEntity base, List<BlockPos> positions) {
		for (GameBaseBlockEntity other : BASES) {
			if (other != base && !other.isRemoved() && other.getLevel() == base.getLevel() && other.hasBoard()
					&& positions.stream().anyMatch(other::owns)) {
				return true;
			}
		}
		return false;
	}

	/** The nearest base in the player's dimension within range. */
	public static Optional<GameBaseBlockEntity> nearest(ServerPlayer player) {
		double maxSq = (double) GameBaseBlockEntity.RANGE * GameBaseBlockEntity.RANGE;
		return BASES.stream()
				.filter(b -> !b.isRemoved() && b.getLevel() == player.level())
				.filter(b -> b.getBlockPos().distSqr(player.blockPosition()) <= maxSq)
				.min(Comparator.comparingDouble(b -> b.getBlockPos().distSqr(player.blockPosition())));
	}
}
