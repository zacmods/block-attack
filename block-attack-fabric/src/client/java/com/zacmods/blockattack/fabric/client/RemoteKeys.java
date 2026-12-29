package com.zacmods.blockattack.fabric.client;

import com.zacmods.blockattack.core.Input;
import com.zacmods.blockattack.fabric.BlockAttack;
import com.zacmods.blockattack.fabric.block.ModBlocks;
import com.zacmods.blockattack.fabric.item.ModItems;
import com.zacmods.blockattack.fabric.network.RemoteActionPayload;
import com.zacmods.blockattack.fabric.network.RemoteInputPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * The Remote's controls on the client. They only act while a Remote is in the main hand and no
 * menu is open; otherwise every key does what it normally does.
 *
 * <p>The client only reports keys going down and up. Holding a key repeats on the server, so the game
 * plays the same for everyone and can't be sped up from the client.
 *
 * <p>The Fire key, left click and right click all fire, held or tapped. Right click does nothing in the
 * game when aiming at a Game Base, where it links the Remote. Clicks are read here, before vanilla
 * handles them, so they never break, hit or use anything ({@code RemoteControl} blocks the rest).
 */
public final class RemoteKeys {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(BlockAttack.id("controls"));

	// Every key uses InputConstants: 26.4 reads input through SDL, so raw key numbers aren't safe.
	private static final KeyMapping LEFT = key("left", InputConstants.KEY_LEFT);
	private static final KeyMapping RIGHT = key("right", InputConstants.KEY_RIGHT);
	private static final KeyMapping FIRE = key("fire", InputConstants.KEY_UP);
	/** Pause or carry on from anywhere in range; with Sneak, stop a paused game. */
	private static final KeyMapping PAUSE = key("pause", InputConstants.KEY_BACKSPACE);

	private static final KeyMapping[] ALL_KEYS = {LEFT, RIGHT, FIRE, PAUSE};
	private static final boolean[] sentDown = new boolean[Input.values().length];

	private RemoteKeys() {
	}

	private static KeyMapping key(String name, int keyCode) {
		return KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.blockattack." + name, InputConstants.Type.KEYBOARD, keyCode, CATEGORY));
	}

	public static void initialize() {
		// Start of the tick: before vanilla reads attack and use, so the Remote gets the clicks first.
		ClientTickEvents.START_CLIENT_TICK.register(RemoteKeys::onTick);
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, BlockAttack.id("remote_hint"), RemoteKeys::extractHint);
	}

	/**
	 * A small, always-there reminder in the top-right corner, clear of the cannon, while a Remote is in hand: how to pause
	 * and stop, using whatever keys the player has bound. An unlinked Remote says how to link it.
	 */
	private static void extractHint(GuiGraphicsExtractor graphics) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || !player.getMainHandItem().is(ModItems.REMOTE)) {
			return;
		}
		String pauseKey = PAUSE.getTranslatedKeyMessage().getString();
		String[] lines = player.getMainHandItem().get(ModItems.REMOTE_LINK) == null
				? new String[] {"Right-click a Block Attack Base to link this Remote"}
				: new String[] {"Pause / continue: " + pauseKey, "Stop: Sneak + " + pauseKey + " (while paused)"};
		Font font = mc.font;
		int width = 0;
		for (String line : lines) {
			width = Math.max(width, font.width(line));
		}
		int pad = 4;
		int lineHeight = font.lineHeight + 2;
		int right = graphics.guiWidth() - 6;
		int top = 30; // below the score line
		int bottom = top + lines.length * lineHeight + pad;
		int left = right - width - pad * 2;
		graphics.fill(left, top, right, bottom, 0x80000000);
		for (int i = 0; i < lines.length; i++) {
			graphics.text(font, lines[i], left + pad, top + pad / 2 + 1 + i * lineHeight, 0xFFE0E0E0, false);
		}
	}

	private static void onTick(Minecraft mc) {
		LocalPlayer player = mc.player;
		boolean active = player != null
				&& mc.mouseHandler.isMouseGrabbed()
				&& player.getMainHandItem().is(ModItems.REMOTE)
				&& ClientPlayNetworking.canSend(RemoteInputPayload.TYPE);

		if (!active) {
			releaseHeld();
			// Throw away presses made while the Remote wasn't active, so they don't fire later.
			for (KeyMapping k : ALL_KEYS) {
				while (k.consumeClick()) {
					// discard
				}
			}
			return;
		}

		report(Input.LEFT, clicked(LEFT), LEFT.isDown());
		report(Input.RIGHT, clicked(RIGHT), RIGHT.isDown());
		boolean fireClicked = clicked(FIRE) | clicked(mc.options.keyAttack);
		boolean fireDown = FIRE.isDown() || mc.options.keyAttack.isDown();
		if (!aimingAtGameBase(mc)) {
			fireClicked |= clicked(mc.options.keyUse);
			fireDown |= mc.options.keyUse.isDown();
		}
		report(Input.FIRE, fireClicked, fireDown);

		while (PAUSE.consumeClick()) {
			ClientPlayNetworking.send(new RemoteActionPayload(
					player.isShiftKeyDown() ? RemoteActionPayload.STOP : RemoteActionPayload.PAUSE));
		}
	}

	/** Uses up a key's presses since the last tick; true if there were any. */
	private static boolean clicked(KeyMapping key) {
		boolean any = false;
		while (key.consumeClick()) {
			any = true;
		}
		return any;
	}

	/** Tells the server when a control goes down or up. A tap shorter than a tick sends both, and still counts once. */
	private static void report(Input input, boolean clicked, boolean down) {
		int i = input.ordinal();
		if ((clicked || down) && !sentDown[i]) {
			send(input, true);
			sentDown[i] = true;
		}
		if (!down && sentDown[i]) {
			send(input, false);
			sentDown[i] = false;
		}
	}

	private static boolean aimingAtGameBase(Minecraft mc) {
		return mc.level != null
				&& mc.hitResult instanceof BlockHitResult hit
				&& hit.getType() == HitResult.Type.BLOCK
				&& mc.level.getBlockState(hit.getBlockPos()).is(ModBlocks.GAME_BASE);
	}

	private static void releaseHeld() {
		for (Input input : Input.values()) {
			if (sentDown[input.ordinal()]) {
				if (ClientPlayNetworking.canSend(RemoteInputPayload.TYPE)) {
					send(input, false);
				}
				sentDown[input.ordinal()] = false;
			}
		}
	}

	private static void send(Input input, boolean pressed) {
		ClientPlayNetworking.send(new RemoteInputPayload(input.ordinal(), pressed));
	}
}
