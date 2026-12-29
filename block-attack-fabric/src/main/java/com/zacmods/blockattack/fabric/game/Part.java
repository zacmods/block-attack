package com.zacmods.blockattack.fabric.game;

import com.zacmods.blockattack.core.Layout;
import com.zacmods.blockattack.core.ShipKind;
import com.zacmods.blockattack.core.Sprite;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/**
 * Everything on the board that moves. Each is one block model made from the game's own {@link Sprite}
 * (the build writes the models, see {@code ModelWriter}), shown by a single block display scaled up so
 * that each square of the sprite is one full block. So a whole ship is one entity, not a dozen.
 */
public enum Part implements StringRepresentable {
	ANVIL_0(ShipKind.ANVIL.sprite(0)),
	ANVIL_1(ShipKind.ANVIL.sprite(1)),
	GEM_0(ShipKind.GEM.sprite(0)),
	GEM_1(ShipKind.GEM.sprite(1)),
	JAR_0(ShipKind.JAR.sprite(0)),
	JAR_1(ShipKind.JAR.sprite(1)),
	MOTH_0(ShipKind.MOTH.sprite(0)),
	MOTH_1(ShipKind.MOTH.sprite(1)),
	BONUS(Layout.BONUS),
	CANNON(Layout.CANNON),
	SHOT(Sprite.of("#", "#")),
	BOMB(Sprite.of("#", "#"));

	private final Sprite sprite;

	Part(Sprite sprite) {
		this.sprite = sprite;
	}

	public static Part ship(ShipKind kind, int frame) {
		return switch (kind) {
			case ANVIL -> frame == 0 ? ANVIL_0 : ANVIL_1;
			case GEM -> frame == 0 ? GEM_0 : GEM_1;
			case JAR -> frame == 0 ? JAR_0 : JAR_1;
			case MOTH -> frame == 0 ? MOTH_0 : MOTH_1;
		};
	}

	public Sprite sprite() {
		return sprite;
	}

	/** How much the model is scaled up: it is drawn to fit one block, however many squares across it is. */
	public int scale() {
		return Math.max(sprite.width(), sprite.height());
	}

	@Override
	public String getSerializedName() {
		return name().toLowerCase(Locale.ROOT);
	}
}
