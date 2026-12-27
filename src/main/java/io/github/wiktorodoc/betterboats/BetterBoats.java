package io.github.wiktorodoc.betterboats;

import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class BetterBoats {
	public static final String MOD_ID = "betterboats";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private BetterBoats() {
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	/**
	 * The only boats this mod may affect: driven by a player, and not riding in another vehicle.
	 * Everything else keeps vanilla behavior, so that contraptions using boats aren't affected.
	 */
	public static boolean isPlayerDrivenBoat(Entity entity) {
		return entity instanceof AbstractBoat boat && boat.isClientAuthoritative() && !boat.isPassenger();
	}
}
