package com.zacmods.blockattack.fabric.network;

import com.zacmods.blockattack.fabric.BlockAttack;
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
			new CustomPacketPayload.Type<>(BlockAttack.id("status"));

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
