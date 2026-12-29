package com.zacmods.blockattack.fabric;

import com.zacmods.blockattack.fabric.block.ModBlocks;
import com.zacmods.blockattack.fabric.block.entity.ModBlockEntities;
import com.zacmods.blockattack.fabric.command.BlockAttackCommands;
import com.zacmods.blockattack.fabric.game.LoadedBases;
import com.zacmods.blockattack.fabric.item.ModItems;
import com.zacmods.blockattack.fabric.network.Popups;
import com.zacmods.blockattack.fabric.network.RemoteControl;
import com.zacmods.blockattack.fabric.network.SetupNetworking;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Runs on both the client and the server when the mod loads. */
public class BlockAttack implements ModInitializer {
	public static final String MOD_ID = "blockattack";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		ModBlocks.initialize();
		ModItems.initialize();
		ModBlockEntities.initialize();
		RemoteControl.initialize();
		SetupNetworking.initialize();
		Popups.initialize();
		BlockAttackCommands.register();
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LoadedBases.clear());
		SmokeTest.registerIfEnabled();
		LOGGER.info("Block Attack loaded");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
