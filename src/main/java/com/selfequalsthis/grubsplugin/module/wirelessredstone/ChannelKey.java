package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import java.util.Locale;

/**
 * Identifies a channel. Every sign with an equal key is on the same channel, so this alone decides that
 * channels stay within one world and that upper and lower case don't matter.
 */
record ChannelKey(String world, String name) {

	ChannelKey {
		name = name.strip().toLowerCase(Locale.ROOT);
	}
}
