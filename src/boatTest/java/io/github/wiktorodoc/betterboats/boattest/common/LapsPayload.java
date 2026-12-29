package io.github.wiktorodoc.betterboats.boattest.common;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** The speedway's lap times and top speeds, from the server to all clients whenever they change. */
public record LapsPayload(List<Laps> drivers) implements CustomPacketPayload {
	public static final Type<LapsPayload> TYPE = new Type<>(BoatTest.id("laps"));
	public static final StreamCodec<RegistryFriendlyByteBuf, LapsPayload> CODEC = StreamCodec.composite(
			Laps.CODEC.apply(ByteBufCodecs.list()), LapsPayload::drivers,
			LapsPayload::new);

	@Override
	public Type<LapsPayload> type() {
		return TYPE;
	}

	/**
	 * @param lastMs the last completed lap, 0 if there is none
	 * @param bestMs the best lap since the server started, 0 if there is none
	 * @param lastTopSpeed in the last completed lap, in blocks per second, 0 if there is none
	 * @param bestTopSpeed in all completed laps since the server started
	 */
	public record Laps(String driver, int lastMs, int bestMs, float lastTopSpeed, float bestTopSpeed) {
		private static final StreamCodec<RegistryFriendlyByteBuf, Laps> CODEC = StreamCodec.composite(
				ByteBufCodecs.STRING_UTF8, Laps::driver,
				ByteBufCodecs.VAR_INT, Laps::lastMs,
				ByteBufCodecs.VAR_INT, Laps::bestMs,
				ByteBufCodecs.FLOAT, Laps::lastTopSpeed,
				ByteBufCodecs.FLOAT, Laps::bestTopSpeed,
				Laps::new);
	}
}
