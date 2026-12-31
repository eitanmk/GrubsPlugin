package com.selfequalsthis.grubsplugin.module.wirelessredstone;

/** How a channel decides what its receivers are. */
enum ChannelMode {
	/** Follows the transmitters. */
	AUTO,
	/** On, whatever the transmitters say. */
	ON,
	/** Off, whatever the transmitters say. */
	OFF,
	/** Every receiver is a sign, so it can be read, edited or broken. */
	SIGNS
}
