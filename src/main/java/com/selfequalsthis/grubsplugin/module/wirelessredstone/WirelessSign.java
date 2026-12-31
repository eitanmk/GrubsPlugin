package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

/**
 * A registered sign, as written in wireless-redstone.conf. Has no Sponge types, so it can be tested
 * without a running server.
 *
 * @param block the whole sign as returned by WirelessBlocks.saveSign, to restore it after it was a torch
 */
record WirelessSign(Location location, SignLabel label, String block) {

	/** The position of a block. Its world is a full resource key, such as minecraft:overworld. */
	record Location(String world, int x, int y, int z) {

		// same characters Minecraft allows; the namespace is required, or one world could have two names
		private static final Pattern WORLD_KEY = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
		private static final Pattern POSITION = Pattern.compile("(-?\\d{1,9}),(-?\\d{1,9}),(-?\\d{1,9})");

		private static Location read(final String world, final String position) {
			if (!WORLD_KEY.matcher(world).matches()) {
				throw new IllegalArgumentException("invalid world key: " + world);
			}
			final Matcher matcher = POSITION.matcher(position);
			if (!matcher.matches()) {
				throw new IllegalArgumentException("not a position like 12,64,-5: " + position);
			}
			final Location location = new Location(world, Integer.parseInt(matcher.group(1)),
					Integer.parseInt(matcher.group(2)), Integer.parseInt(matcher.group(3)));
			// otherwise 1,2,3 and 01,2,3 would be two entries for one block
			if (!location.position().equals(position)) {
				throw new IllegalArgumentException("position should be written as " + location.position() + ": " + position);
			}
			return location;
		}

		/** The name of the sign's entry in the file, which is inside a section for the world. */
		String position() {
			return this.x + "," + this.y + "," + this.z;
		}
	}

	ChannelKey channel() {
		return new ChannelKey(this.location.world(), this.label.channel());
	}

	SignRole role() {
		return this.label.role();
	}

	/**
	 * Reads an entry of the signs section. Doesn't check whether the block itself is valid.
	 *
	 * @throws IllegalArgumentException if the entry is not valid
	 */
	static WirelessSign read(final String world, final String position, final ConfigurationNode node) {
		final Location location = Location.read(world, position);
		if (!node.isMap()) {
			throw new IllegalArgumentException("not a sign block");
		}
		final String roleName = readText(node, "role");
		final SignRole role = SignRole.fromSavedName(roleName)
				.orElseThrow(() -> new IllegalArgumentException("unknown role: " + roleName));
		return new WirelessSign(location, new SignLabel(role, readText(node, "channel")), readText(node, "block"));
	}

	/** Adds the sign to the signs section. */
	void write(final ConfigurationNode signs) throws SerializationException {
		final ConfigurationNode node = signs.node(this.location.world(), this.location.position());
		node.node("role").set(this.role().savedName());
		node.node("channel").set(this.label.channel());
		node.node("block").set(this.block);
	}

	// getString() also converts other types, so check the raw value
	private static String readText(final ConfigurationNode node, final String name) {
		if (!(node.node(name).raw() instanceof final String text) || text.isBlank()) {
			throw new IllegalArgumentException("'" + name + "' is missing or not text: " + node.node(name).raw());
		}
		return text;
	}
}
