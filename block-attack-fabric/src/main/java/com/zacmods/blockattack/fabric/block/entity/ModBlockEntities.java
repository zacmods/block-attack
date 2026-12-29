package com.zacmods.blockattack.fabric.block.entity;

import com.zacmods.blockattack.fabric.BlockAttack;
import com.zacmods.blockattack.fabric.block.ModBlocks;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ModBlockEntities {
	public static final BlockEntityType<GameBaseBlockEntity> GAME_BASE = Registry.register(
			BuiltInRegistries.BLOCK_ENTITY_TYPE,
			BlockAttack.id("game_base"),
			FabricBlockEntityTypeBuilder.<GameBaseBlockEntity>create(GameBaseBlockEntity::new, ModBlocks.GAME_BASE).build()
	);

	private ModBlockEntities() {
	}

	/** Called from the mod initializer, which forces the field above to register. */
	public static void initialize() {
	}
}
