package com.selfequalsthis.grubsplugin.module.teleport;

import java.util.regex.Pattern;

/**
 * A saved teleport location as written in the presets file. Has no Sponge types, so it can be
 * tested without a running server.
 */
public record TeleportLocationData(String worldKey, double x, double y, double z, double pitch, double yaw) {

	// same characters Minecraft allows in a resource key; the namespace is optional
	private static final Pattern WORLD_KEY = Pattern.compile("([a-z0-9_.-]+:)?[a-z0-9_./-]+");

	/**
	 * @throws IllegalArgumentException if the value is not a valid location entry
	 */
	public static TeleportLocationData parse(final String propValue) {
		final String[] parts = propValue.split(",");
		if (parts.length < 6) {
			throw new IllegalArgumentException("expected 6 fields but found " + parts.length);
		}
		if (!WORLD_KEY.matcher(parts[0]).matches()) {
			throw new IllegalArgumentException("invalid world key '" + parts[0] + "'");
		}

		return new TeleportLocationData(
				parts[0],
				parseFinite(parts[1]),
				parseFinite(parts[2]),
				parseFinite(parts[3]),
				parseFinite(parts[4]),
				parseFinite(parts[5])
		);
	}

	private static double parseFinite(final String value) {
		final double number = Double.parseDouble(value);
		if (!Double.isFinite(number)) {
			throw new IllegalArgumentException("number is not finite: '" + value + "'");
		}
		return number;
	}

	public String format() {
		return this.worldKey + "," + this.x + "," + this.y + "," + this.z + "," + this.pitch + "," + this.yaw;
	}
}
