package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import java.util.Optional;

/**
 * The first two lines of a wireless redstone sign.
 *
 * @param channel the channel name as typed, without spaces around it
 */
record SignLabel(SignRole role, String channel) {

	/** @throws IllegalArgumentException if the channel name isn't allowed; the message is meant for players */
	SignLabel {
		channel = channel.strip();
		if (channel.isEmpty()) {
			throw new IllegalArgumentException("The second line has to be the name of a channel.");
		}
		// kept free to mark channels that work across worlds, if those are added
		if (channel.startsWith("@")) {
			throw new IllegalArgumentException("Channel names can't start with @.");
		}
	}

	/**
	 * Reads the lines of any sign. Empty if it has nothing to do with wireless redstone.
	 *
	 * @throws IllegalArgumentException if it does, but the channel name isn't allowed; the message is meant for players
	 */
	static Optional<SignLabel> read(final String firstLine, final String secondLine) {
		return SignRole.fromLabel(firstLine).map(role -> new SignLabel(role, secondLine));
	}
}
