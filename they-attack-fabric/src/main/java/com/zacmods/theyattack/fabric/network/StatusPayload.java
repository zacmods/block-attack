package com.zacmods.theyattack.fabric.network;

import com.zacmods.theyattack.fabric.TheyAttack;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server to client: the score line for a player holding a Remote linked to a running game. Sent when it
 * changes and once a second, so the client can drop it when the messages stop.
 */
public record StatusPayload(int score, int wave, int lives) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<StatusPayload> TYPE =
			new CustomPacketPayload.Type<>(TheyAttack.id("status"));

	public static final StreamCodec<RegistryFriendlyByteBuf, StatusPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, StatusPayload::score,
			ByteBufCodecs.VAR_INT, StatusPayload::wave,
			ByteBufCodecs.VAR_INT, StatusPayload::lives,
			StatusPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
