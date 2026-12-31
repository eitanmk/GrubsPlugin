package com.selfequalsthis.grubsplugin.module.teleport;

import java.util.regex.Pattern;

import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

/**
 * A saved teleport location as written in teleports.conf. Has no Sponge types, so it can be
 * tested without a running server.
 */
public record TeleportLocationData(String worldKey, double x, double y, double z, double pitch, double yaw) {

	// same characters Minecraft allows in a resource key; the namespace is optional
	private static final Pattern WORLD_KEY = Pattern.compile("([a-z0-9_.-]+:)?[a-z0-9_./-]+");

	/**
	 * @throws IllegalArgumentException if the node is not a valid location
	 */
	public static TeleportLocationData read(final ConfigurationNode node) {
		if (!node.isMap()) {
			throw new IllegalArgumentException("not a location block");
		}
		if (!(node.node("world").raw() instanceof final String worldKey) || !WORLD_KEY.matcher(worldKey).matches()) {
			throw new IllegalArgumentException("missing or invalid world key: " + node.node("world").raw());
		}

		return new TeleportLocationData(
				worldKey,
				readNumber(node, "x"),
				readNumber(node, "y"),
				readNumber(node, "z"),
				readNumber(node, "pitch"),
				readNumber(node, "yaw")
		);
	}

	// getDouble() returns 0 for a missing value or text, so check the raw value
	private static double readNumber(final ConfigurationNode node, final String name) {
		final Object value = node.node(name).raw();
		if (!(value instanceof final Number number) || !Double.isFinite(number.doubleValue())) {
			throw new IllegalArgumentException("'" + name + "' is missing or not a finite number: " + value);
		}
		return number.doubleValue();
	}

	public void write(final ConfigurationNode node) throws SerializationException {
		node.node("world").set(this.worldKey);
		node.node("x").set(this.x);
		node.node("y").set(this.y);
		node.node("z").set(this.z);
		node.node("pitch").set(this.pitch);
		node.node("yaw").set(this.yaw);
	}
}
