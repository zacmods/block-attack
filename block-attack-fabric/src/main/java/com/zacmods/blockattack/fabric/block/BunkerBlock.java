package com.zacmods.blockattack.fabric.block;

import com.zacmods.blockattack.fabric.game.BoardOwnership;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * One block of a bunker, whole or cracked, looking like vanilla bricks. Only the game places and removes
 * these: no item, no drops, bedrock-tough. If its Game Base is gone, it removes itself on a random tick.
 */
public class BunkerBlock extends Block {
	/** Bricks that have a cracked version in vanilla. */
	public enum Material implements StringRepresentable {
		STONE(Blocks.STONE_BRICKS),
		DEEPSLATE(Blocks.DEEPSLATE_BRICKS),
		NETHER(Blocks.NETHER_BRICKS);

		private final Block look;

		Material(Block look) {
			this.look = look;
		}

		/** For debris. */
		public BlockState vanillaLook() {
			return look.defaultBlockState();
		}

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	public static final EnumProperty<Material> MATERIAL = EnumProperty.create("material", Material.class);
	public static final BooleanProperty CRACKED = BooleanProperty.create("cracked");

	public BunkerBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(MATERIAL, Material.STONE).setValue(CRACKED, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(MATERIAL, CRACKED);
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		BoardOwnership.removeIfOrphan(level, pos);
	}

	public BlockState look(Material material, boolean cracked) {
		return defaultBlockState().setValue(MATERIAL, material).setValue(CRACKED, cracked);
	}
}
