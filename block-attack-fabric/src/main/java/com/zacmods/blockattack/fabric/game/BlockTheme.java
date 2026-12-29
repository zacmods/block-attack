package com.zacmods.blockattack.fabric.game;

import com.zacmods.blockattack.core.ShipKind;
import com.zacmods.blockattack.fabric.block.BunkerBlock;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Which vanilla blocks everything looks like it's made of. To change a theme, swap the names below; to
 * add one, add a line. Pick full blocks that look the same on every side, whose texture has the same name
 * as the block (pink_wool, gold_block...). Bright ones work best: Minecraft darkens moving blocks by up to
 * half, depending on which way the board faces. The build writes the models from this list.
 */
public enum BlockTheme implements StringRepresentable {
	//         label          anvil                gem                   jar                moth                bonus ship       cannon             bunkers
	CONCRETE("Concrete", "magenta_concrete", "lime_concrete", "yellow_concrete", "pink_concrete", "red_concrete", "white_concrete",
			BunkerBlock.Material.STONE),
	BUILDER("Builder", "purpur_block", "prismarine_bricks", "honeycomb_block", "bricks", "gold_block", "iron_block",
			BunkerBlock.Material.DEEPSLATE),
	WOOL("Wool", "light_blue_wool", "lime_wool", "yellow_wool", "pink_wool", "red_wool", "white_wool",
			BunkerBlock.Material.STONE),
	ORES("Ore blocks", "lapis_block", "emerald_block", "gold_block", "redstone_block", "diamond_block", "iron_block",
			BunkerBlock.Material.NETHER);

	/** The same in every theme, so what to shoot and what to dodge is always clear. Both glow. */
	private static final String SHOT = "sea_lantern";
	private static final String BOMB = "shroomlight";

	private final String label;
	private final String anvil;
	private final String gem;
	private final String jar;
	private final String moth;
	private final String bonus;
	private final String cannon;
	private final BunkerBlock.Material bunker;

	BlockTheme(String label, String anvil, String gem, String jar, String moth, String bonus, String cannon,
			BunkerBlock.Material bunker) {
		this.label = label;
		this.anvil = anvil;
		this.gem = gem;
		this.jar = jar;
		this.moth = moth;
		this.bonus = bonus;
		this.cannon = cannon;
		this.bunker = bunker;
	}

	public String label() {
		return label;
	}

	public BunkerBlock.Material bunker() {
		return bunker;
	}

	/** The vanilla block (and texture) name a part is made of. */
	public String blockName(Part part) {
		return switch (part) {
			case ANVIL_0, ANVIL_1 -> anvil;
			case GEM_0, GEM_1 -> gem;
			case JAR_0, JAR_1 -> jar;
			case MOTH_0, MOTH_1 -> moth;
			case BONUS -> bonus;
			case CANNON -> cannon;
			case SHOT -> SHOT;
			case BOMB -> BOMB;
		};
	}

	/** The vanilla block itself, for debris. */
	public BlockState vanillaLook(Part part) {
		return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(blockName(part))).defaultBlockState();
	}

	public BlockState vanillaLook(ShipKind kind) {
		return vanillaLook(Part.ship(kind, 0));
	}

	@Override
	public String getSerializedName() {
		return name().toLowerCase(Locale.ROOT);
	}
}
