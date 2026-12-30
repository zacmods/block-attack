package com.zacmods.theyattack.fabric;

import com.zacmods.theyattack.fabric.block.ModBlocks;
import com.zacmods.theyattack.fabric.block.entity.ModBlockEntities;
import com.zacmods.theyattack.fabric.command.TheyAttackCommands;
import com.zacmods.theyattack.fabric.game.LoadedBases;
import com.zacmods.theyattack.fabric.item.ModItems;
import com.zacmods.theyattack.fabric.network.Popups;
import com.zacmods.theyattack.fabric.network.RemoteControl;
import com.zacmods.theyattack.fabric.network.SetupNetworking;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Runs on both the client and the server when the mod loads. */
public class TheyAttack implements ModInitializer {
	public static final String MOD_ID = "theyattack";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		ModBlocks.initialize();
		ModItems.initialize();
		ModBlockEntities.initialize();
		RemoteControl.initialize();
		SetupNetworking.initialize();
		Popups.initialize();
		TheyAttackCommands.register();
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LoadedBases.clear());
		SmokeTest.registerIfEnabled();
		LOGGER.info("They Attack loaded");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
