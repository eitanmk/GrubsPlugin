package com.selfequalsthis.grubsplugin.module.teleport;

import java.util.Optional;

import org.spongepowered.api.Game;
import org.spongepowered.api.ResourceKey;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.world.server.ServerLocation;
import org.spongepowered.api.world.server.ServerWorld;
import org.spongepowered.math.vector.Vector3d;

public class TeleportModuleLocation {

	private final TeleportModule moduleRef;
	private final Game game;

	private ServerWorld world;
	private ServerLocation location;
	private Vector3d rotation;

	public TeleportModuleLocation(final TeleportModule module, final Game game) {
		this.moduleRef = module;
		this.game = game;
	}

	public ServerLocation getLocation() {
		return this.location;
	}

	public Vector3d getRotation() {
		return this.rotation;
	}

	public void fromPlayer(final ServerPlayer player) {
		this.world = player.world();
		this.location = player.serverLocation();
		this.rotation = player.rotation();
	}

	public boolean fromPropValue(final String propValue) {
		final String[] parts = propValue.split(",");
		if (parts.length < 6) {
			this.moduleRef.log("Malformed location entry: '" + propValue + "'");
			return false;
		}

		final ResourceKey worldKey = ResourceKey.resolve(parts[0]);
		final Optional<ServerWorld> optWorld = this.game.server().worldManager().world(worldKey);
		if (optWorld.isEmpty()) {
			this.moduleRef.log("Unable to find location in world: '" + parts[0] + "'");
			return false;
		}

		this.world = optWorld.get();
		try {
			this.location = ServerLocation.of(
					this.world,
					Double.parseDouble(parts[1]),
					Double.parseDouble(parts[2]),
					Double.parseDouble(parts[3])
			);
			this.rotation = new Vector3d(
					Double.parseDouble(parts[4]),
					Double.parseDouble(parts[5]),
					0.0
			);
		} catch (final NumberFormatException ex) {
			this.moduleRef.log("Invalid numeric value in location entry: '" + propValue + "'");
			return false;
		}

		return true;
	}

	public String toPropValue() {
		return this.world.key().asString() + ","
				+ this.location.x() + ","
				+ this.location.y() + ","
				+ this.location.z() + ","
				+ this.rotation.x() + ","
				+ this.rotation.y();
	}
}
