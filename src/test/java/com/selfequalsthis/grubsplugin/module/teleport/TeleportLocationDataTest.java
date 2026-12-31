package com.selfequalsthis.grubsplugin.module.teleport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.hocon.HoconConfigurationLoader;

class TeleportLocationDataTest {

	private static final String[] NUMBERS = {"x", "y", "z", "pitch", "yaw"};

	@Test
	void readsSavedLocation() throws IOException {
		final TeleportLocationData data = TeleportLocationData.read(parse("""
				world="minecraft:overworld"
				x=7.8874302522340916
				y=108
				z=32.1668629517031
				pitch=26.549959182739258
				yaw=170.55001831054688
				"""));

		assertEquals(new TeleportLocationData("minecraft:overworld",
				7.8874302522340916, 108.0, 32.1668629517031, 26.549959182739258, 170.55001831054688), data);
	}

	@Test
	void writesNamedFields() throws IOException {
		final ConfigurationNode node = parse("");
		new TeleportLocationData("minecraft:the_nether", 1.5, 64.0, -3.25, 10.0, -90.0).write(node);

		assertEquals(Set.of("world", "x", "y", "z", "pitch", "yaw"), node.childrenMap().keySet());
		assertEquals("minecraft:the_nether", node.node("world").raw());
		assertEquals(1.5, node.node("x").raw());
		assertEquals(64.0, node.node("y").raw());
		assertEquals(-3.25, node.node("z").raw());
		assertEquals(10.0, node.node("pitch").raw());
		assertEquals(-90.0, node.node("yaw").raw());
	}

	@Test
	void roundTripsNegativeAndVeryLargeOrSmallValues() throws IOException {
		final TeleportLocationData data =
				new TeleportLocationData("grubs:my-world/sub.one", -29999999.5, -64.0, 1.0E-5, -90.0, -179.99993896484375);
		final ConfigurationNode node = parse("");
		data.write(node);
		final StringWriter text = new StringWriter();
		HoconConfigurationLoader.builder().sink(() -> new BufferedWriter(text)).build().save(node);

		assertEquals(data, TeleportLocationData.read(parse(text.toString())));
	}

	@Test
	void acceptsWorldKeyWithoutNamespace() throws IOException {
		assertEquals("overworld", TeleportLocationData.read(location("world", "overworld")).worldKey());
	}

	@ParameterizedTest
	@ValueSource(strings = {"a=5", "a=text", "a=[1,2]", "a {}"})
	void rejectsAnythingButALocationBlock(final String contents) throws IOException {
		assertRejected(parse(contents).node("a"));
	}

	@Test
	void rejectsMissingFields() throws IOException {
		for (final String name : new String[] {"world", "x", "y", "z", "pitch", "yaw"}) {
			final ConfigurationNode node = location("world", "minecraft:overworld");
			node.removeChild(name);
			assertRejected(node);
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"abc", "\"\"", "\"5\"", "true", "null", "[1]", "{ a=1 }", "NaN", "Infinity", "-Infinity", "1e999"})
	void rejectsBadNumberInAnyField(final String bad) throws IOException {
		for (final String name : NUMBERS) {
			// for a repeated name, HOCON uses the last value
			assertRejected(parse("world=overworld, x=1, y=2, z=3, pitch=4, yaw=5, " + name + "=null, " + name + "=" + bad));
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"", ":", "minecraft:", "Minecraft:overworld", "minecraft:over world", "a:b:c", "mine/craft:overworld"})
	void rejectsMalformedWorldKey(final String worldKey) throws IOException {
		assertRejected(location("world", worldKey));
	}

	@Test
	void rejectsWorldKeyThatIsNotText() throws IOException {
		assertRejected(location("world", 5));
	}

	// a valid location, except for the given value
	private static ConfigurationNode location(final String name, final Object value) throws IOException {
		final ConfigurationNode node = parse("world=overworld, x=1, y=2, z=3, pitch=4, yaw=5");
		node.node(name).set(value);
		return node;
	}

	private static ConfigurationNode parse(final String contents) throws IOException {
		return HoconConfigurationLoader.builder()
				.source(() -> new BufferedReader(new StringReader(contents)))
				.build()
				.load();
	}

	private static void assertRejected(final ConfigurationNode node) {
		assertThrows(IllegalArgumentException.class, () -> TeleportLocationData.read(node), () -> "should reject " + node);
	}
}
