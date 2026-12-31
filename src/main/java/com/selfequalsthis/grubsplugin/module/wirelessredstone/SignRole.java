package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import java.util.Optional;

/** What a wireless redstone sign does on its channel. */
enum SignRole {
	TRANSMITTER("[WRt]", "transmitter"),
	RECEIVER("[WRr]", "receiver"),
	INVERTED_RECEIVER("[WRri]", "inverted-receiver");

	private final String label;
	private final String savedName;

	SignRole(final String label, final String savedName) {
		this.label = label;
		this.savedName = savedName;
	}

	/** The first line of the sign, in its standard form. */
	String label() {
		return this.label;
	}

	/** The name in the save file. */
	String savedName() {
		return this.savedName;
	}

	boolean isReceiver() {
		return this != TRANSMITTER;
	}

	static Optional<SignRole> fromLabel(final String line) {
		for (final SignRole role : values()) {
			if (role.label.equalsIgnoreCase(line.strip())) {
				return Optional.of(role);
			}
		}
		return Optional.empty();
	}

	static Optional<SignRole> fromSavedName(final String name) {
		for (final SignRole role : values()) {
			if (role.savedName.equals(name)) {
				return Optional.of(role);
			}
		}
		return Optional.empty();
	}
}
