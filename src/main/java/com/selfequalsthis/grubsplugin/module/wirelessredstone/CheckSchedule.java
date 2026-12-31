package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Spreads the regular checks of the signs evenly over a number of ticks. A sign keeps its tick until it is
 * removed, so the time between two of its checks is always the same.
 */
final class CheckSchedule {

	private final List<Set<WirelessSign.Location>> ticks = new ArrayList<>();
	private final Map<WirelessSign.Location, Set<WirelessSign.Location>> tickOf = new HashMap<>();

	CheckSchedule(final int length) {
		for (int i = 0; i < length; i++) {
			this.ticks.add(new LinkedHashSet<>());
		}
	}

	/** Gives a sign the tick with the fewest signs, unless it already has one. */
	void add(final WirelessSign.Location location) {
		if (this.tickOf.containsKey(location)) {
			return;
		}
		Set<WirelessSign.Location> emptiest = this.ticks.getFirst();
		for (final Set<WirelessSign.Location> tick : this.ticks) {
			if (tick.size() < emptiest.size()) {
				emptiest = tick;
			}
		}
		emptiest.add(location);
		this.tickOf.put(location, emptiest);
	}

	void remove(final WirelessSign.Location location) {
		final Set<WirelessSign.Location> tick = this.tickOf.remove(location);
		if (tick != null) {
			tick.remove(location);
		}
	}

	/** A copy, so that signs can be added and removed while going through it. */
	List<WirelessSign.Location> at(final int tick) {
		return List.copyOf(this.ticks.get(tick));
	}
}
