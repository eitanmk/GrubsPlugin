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
		final TeleportLocationData data;
		try {
			data = TeleportLocationData.parse(propValue);
		} catch (final IllegalArgumentException ex) {
			this.moduleRef.getLogger().warn("Malformed location entry '{}': {}", propValue, ex.getMessage());
			return false;
		}

		final ResourceKey worldKey = ResourceKey.resolve(data.worldKey());
		final Optional<ServerWorld> optWorld = this.game.server().worldManager().world(worldKey);
		if (optWorld.isEmpty()) {
			this.moduleRef.getLogger().warn("Unable to find location in world: '{}'", data.worldKey());
			return false;
		}

		this.world = optWorld.get();
		this.location = ServerLocation.of(this.world, data.x(), data.y(), data.z());
		this.rotation = new Vector3d(data.pitch(), data.yaw(), 0.0);
		return true;
	}

	public String toPropValue() {
		return new TeleportLocationData(
				this.world.key().asString(),
				this.location.x(),
				this.location.y(),
				this.location.z(),
				this.rotation.x(),
				this.rotation.y()
		).format();
	}
}
