package com.zacmods.blockattack.fabric.block;

import com.zacmods.blockattack.fabric.game.BlockTheme;
import com.zacmods.blockattack.fabric.game.Part;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * Never placed in the world: it exists so block displays can show the ships, the cannon, shots and
 * bombs. Each state has its own model.
 */
public class PartBlock extends Block {
	public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
	public static final EnumProperty<BlockTheme> THEME = EnumProperty.create("theme", BlockTheme.class);

	public PartBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(PART, Part.ANVIL_0).setValue(THEME, BlockTheme.CONCRETE));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(PART, THEME);
	}

	public BlockState look(Part part, BlockTheme theme) {
		return defaultBlockState().setValue(PART, part).setValue(THEME, theme);
	}
}
