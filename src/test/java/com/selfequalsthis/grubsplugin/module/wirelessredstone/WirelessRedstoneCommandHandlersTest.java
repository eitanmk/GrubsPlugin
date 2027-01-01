package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;

import org.junit.jupiter.api.Test;

class WirelessRedstoneCommandHandlersTest {

	@Test
	void namesAreQuotedOnlyIfNeeded() {
		assertEquals("door-1_a.b+c", WirelessRedstoneCommandHandlers.asArgument("door-1_a.b+c"));
		assertEquals("\"front door\"", WirelessRedstoneCommandHandlers.asArgument("front door"));
		assertEquals("\"tür\"", WirelessRedstoneCommandHandlers.asArgument("tür"));
		assertEquals("\"a\\\"b\\\\c\"", WirelessRedstoneCommandHandlers.asArgument("a\"b\\c"));
	}

	@Test
	void suggestionsMatchWithAndWithoutQuotes() {
		assertEquals(Optional.of("Door"), WirelessRedstoneCommandHandlers.completion("Door", "dO"));
		assertEquals(Optional.of("\"Door\""), WirelessRedstoneCommandHandlers.completion("Door", "\"do"));
		assertEquals(Optional.of("\"Front door\""), WirelessRedstoneCommandHandlers.completion("Front door", ""));
		assertEquals(Optional.of("\"Front door\""), WirelessRedstoneCommandHandlers.completion("Front door", "\"front d"));
		assertEquals(Optional.empty(), WirelessRedstoneCommandHandlers.completion("Door", "gate"));
	}
}
