package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class CheckScheduleTest {

	private final CheckSchedule schedule = new CheckSchedule(20);

	@Test
	void signsInAGridAreSpreadEvenly() {
		final Set<WirelessSign.Location> found = new HashSet<>();
		for (int i = 0; i < 1000; i++) {
			this.schedule.add(location(i));
		}
		for (int tick = 0; tick < 20; tick++) {
			assertEquals(50, this.schedule.at(tick).size());
			found.addAll(this.schedule.at(tick));
		}
		assertEquals(1000, found.size());
	}

	@Test
	void signKeepsItsTickWhenOthersChange() {
		for (int i = 0; i < 30; i++) {
			this.schedule.add(location(i));
		}
		final List<WirelessSign.Location> before = this.schedule.at(5);
		assertEquals(2, before.size());
		this.schedule.remove(location(0));
		this.schedule.add(before.getFirst());
		assertEquals(before, this.schedule.at(5));
	}

	@Test
	void newSignsFillGaps() {
		for (int i = 0; i < 40; i++) {
			this.schedule.add(location(i));
		}
		final List<WirelessSign.Location> removed = this.schedule.at(7);
		removed.forEach(this.schedule::remove);
		this.schedule.remove(location(1000)); // not in the schedule
		assertEquals(List.of(), this.schedule.at(7));

		this.schedule.add(location(100));
		this.schedule.add(location(101));
		assertEquals(List.of(location(100), location(101)), this.schedule.at(7));
	}

	private static WirelessSign.Location location(final int i) {
		return new WirelessSign.Location("minecraft:overworld", i % 32 * 4, 64, i / 32 * 4);
	}
}
