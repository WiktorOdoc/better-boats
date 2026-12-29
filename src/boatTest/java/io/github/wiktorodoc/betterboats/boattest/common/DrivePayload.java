package io.github.wiktorodoc.betterboats.boattest.common;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/**
 * From the server to each client.
 *
 * @param run changes whenever the pattern should begin again
 * @param speed in blocks per second, already limited to what the ice allows
 * @param start where the receiver's boat starts
 * @param followPlayer whether the riders' cameras follow you
 * @param autopilot whether your game also drives the pattern
 * @param started false while the boats have to wait for the start lights
 * @param friction of the ice the track is made of
 */
public record DrivePayload(int run, String pattern, int speed, Vec3 start, boolean followPlayer,
		boolean autopilot, boolean started, double friction) implements CustomPacketPayload {
	public static final Type<DrivePayload> TYPE = new Type<>(BoatTest.id("drive"));
	public static final StreamCodec<RegistryFriendlyByteBuf, DrivePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, DrivePayload::run,
			ByteBufCodecs.STRING_UTF8, DrivePayload::pattern,
			ByteBufCodecs.VAR_INT, DrivePayload::speed,
			Vec3.STREAM_CODEC, DrivePayload::start,
			ByteBufCodecs.BOOL, DrivePayload::followPlayer,
			ByteBufCodecs.BOOL, DrivePayload::autopilot,
			ByteBufCodecs.BOOL, DrivePayload::started,
			ByteBufCodecs.DOUBLE, DrivePayload::friction,
			DrivePayload::new);

	@Override
	public Type<DrivePayload> type() {
		return TYPE;
	}
}
