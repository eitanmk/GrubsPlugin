package com.selfequalsthis.grubsplugin.module.teleport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TeleportLocationDataTest {

	@Test
	void parsesSavedEntry() {
		final TeleportLocationData data = TeleportLocationData.parse(
				"minecraft:overworld,7.8874302522340916,108.0,32.1668629517031,26.549959182739258,170.55001831054688");

		assertEquals(new TeleportLocationData("minecraft:overworld",
				7.8874302522340916, 108.0, 32.1668629517031, 26.549959182739258, 170.55001831054688), data);
	}

	@Test
	void formatsFieldsInFileOrder() {
		assertEquals("minecraft:the_nether,1.5,64.0,-3.25,10.0,-90.0",
				new TeleportLocationData("minecraft:the_nether", 1.5, 64.0, -3.25, 10.0, -90.0).format());
	}

	@Test
	void roundTripsNegativeAndVeryLargeOrSmallValues() {
		final TeleportLocationData data =
				new TeleportLocationData("grubs:my-world/sub.one", -29999999.5, -64.0, 1.0E-5, -90.0, -179.99993896484375);

		assertEquals(data, TeleportLocationData.parse(data.format()));
	}

	@Test
	void acceptsWorldKeyWithoutNamespace() {
		assertEquals("overworld", TeleportLocationData.parse("overworld,1,2,3,4,5").worldKey());
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "minecraft:overworld", "minecraft:overworld,1,2,3,4"})
	void rejectsTooFewFields(final String value) {
		assertRejected(value);
	}

	@ParameterizedTest
	@ValueSource(strings = {"abc", "", "NaN", "Infinity", "-Infinity", "1e999"})
	void rejectsBadNumberInAnyPosition(final String bad) {
		for (int i = 1; i <= 5; i++) {
			final String[] parts = {"minecraft:overworld", "1", "2", "3", "4", "5"};
			parts[i] = bad;
			assertRejected(String.join(",", parts));
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"", ":", "minecraft:", "Minecraft:overworld", "minecraft:over world", "a:b:c", "mine/craft:overworld"})
	void rejectsMalformedWorldKey(final String worldKey) {
		assertRejected(worldKey + ",1,2,3,4,5");
	}

	private static void assertRejected(final String value) {
		assertThrows(IllegalArgumentException.class, () -> TeleportLocationData.parse(value),
				() -> "should reject '" + value + "'");
	}
}
