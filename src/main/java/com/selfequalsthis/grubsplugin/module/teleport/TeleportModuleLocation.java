package com.selfequalsthis.grubsplugin.module.teleport;

import org.spongepowered.api.Game;
import org.spongepowered.api.ResourceKey;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.world.server.ServerLocation;
import org.spongepowered.api.world.server.ServerWorld;
import org.spongepowered.math.vector.Vector3d;

public record TeleportModuleLocation(ServerLocation location, Vector3d rotation) {

	public static TeleportModuleLocation ofPlayer(final ServerPlayer player) {
		return new TeleportModuleLocation(player.serverLocation(), player.rotation());
	}

	/**
	 * @throws IllegalArgumentException if the world isn't loaded
	 */
	public static TeleportModuleLocation fromData(final TeleportLocationData data, final Game game) {
		final ServerWorld world = game.server().worldManager().world(ResourceKey.resolve(data.worldKey()))
				.orElseThrow(() -> new IllegalArgumentException("world '" + data.worldKey() + "' is not loaded"));
		return new TeleportModuleLocation(
				ServerLocation.of(world, data.x(), data.y(), data.z()),
				new Vector3d(data.pitch(), data.yaw(), 0.0));
	}

	public TeleportLocationData toData() {
		return new TeleportLocationData(
				this.location.worldKey().asString(),
				this.location.x(),
				this.location.y(),
				this.location.z(),
				this.rotation.x(),
				this.rotation.y()
		);
	}
}
