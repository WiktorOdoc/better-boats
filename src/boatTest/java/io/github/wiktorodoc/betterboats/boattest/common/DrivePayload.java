package io.github.wiktorodoc.betterboats.boattest.common;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/**
 * From the server to both clients.
 *
 * @param run changes whenever the pattern should begin again
 * @param speed in blocks per second
 * @param followPlayer whether the rider's camera follows you
 */
public record DrivePayload(int run, String pattern, int speed, Vec3 start, boolean followPlayer) implements CustomPacketPayload {
	public static final Type<DrivePayload> TYPE = new Type<>(BoatTest.id("drive"));
	public static final StreamCodec<RegistryFriendlyByteBuf, DrivePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, DrivePayload::run,
			ByteBufCodecs.STRING_UTF8, DrivePayload::pattern,
			ByteBufCodecs.VAR_INT, DrivePayload::speed,
			Vec3.STREAM_CODEC, DrivePayload::start,
			ByteBufCodecs.BOOL, DrivePayload::followPlayer,
			DrivePayload::new);

	@Override
	public Type<DrivePayload> type() {
		return TYPE;
	}
}
