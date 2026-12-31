package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import org.spongepowered.api.block.BlockSnapshot;

/** Remembers the parsed blocks of the signs, because parsing them at every check is slow. */
final class SavedSigns {

	private static final class Entry {
		private final String text;
		private final BlockSnapshot block;
		// the last different text that turned out to be the same sign
		private String sameText = null;

		private Entry(final String text, final BlockSnapshot block) {
			this.text = text;
			this.block = block;
		}
	}

	private final Map<WirelessSign.Location, Entry> entries = new HashMap<>();

	/**
	 * Returns the saved block of a sign.
	 *
	 * @throws IOException if it isn't a valid sign
	 */
	BlockSnapshot block(final WirelessSign sign) throws IOException {
		return this.entry(sign).block;
	}

	/** Whether a text returned by WirelessBlocks.saveSign is the same as the saved sign, see WirelessBlocks.isSameSign. */
	boolean isSame(final WirelessSign sign, final String text) throws IOException {
		if (sign.block().equals(text)) {
			return true;
		}
		final Entry entry = this.entry(sign);
		if (text.equals(entry.sameText)) {
			return true;
		}
		if (!WirelessBlocks.isSameSign(entry.block, WirelessBlocks.loadSign(text))) {
			return false;
		}
		entry.sameText = text;
		return true;
	}

	void remove(final WirelessSign.Location location) {
		this.entries.remove(location);
	}

	private Entry entry(final WirelessSign sign) throws IOException {
		Entry entry = this.entries.get(sign.location());
		// the sign may have been replaced since
		if (entry == null || !entry.text.equals(sign.block())) {
			entry = new Entry(sign.block(), WirelessBlocks.loadSign(sign.block()));
			this.entries.put(sign.location(), entry);
		}
		return entry;
	}
}
