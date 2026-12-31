package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.spongepowered.configurate.BasicConfigurationNode;
import org.spongepowered.configurate.ConfigurationNode;

import com.selfequalsthis.grubsplugin.util.DataFile;

class WirelessSignTest {

	private static final String WORLD = "minecraft:overworld";

	@Test
	void writesNamedFields() throws IOException {
		final ConfigurationNode signs = BasicConfigurationNode.root();
		sign(SignRole.INVERTED_RECEIVER, "Front Door", "{a:1b}").write(signs);

		final ConfigurationNode node = signs.node(WORLD, "12,64,-5");
		assertEquals(Set.of("role", "channel", "block"), node.childrenMap().keySet());
		assertEquals("inverted-receiver", node.node("role").raw());
		assertEquals("Front Door", node.node("channel").raw());
		assertEquals("{a:1b}", node.node("block").raw());
	}

	@ParameterizedTest
	@EnumSource(SignRole.class)
	void survivesFile(final SignRole role, @TempDir final Path folder) throws IOException {
		final List<WirelessSign> signs = List.of(
				sign(role, "a.b \"c\" $\\ é", "{text:\"it's \\\"quoted\\\" \\\\ ${x} # é\"}"),
				new WirelessSign(new WirelessSign.Location("grubs:my-world/sub.one", -30000000, -64, 30000000),
						new SignLabel(role, "5"), "{}"));
		final Path file = folder.resolve("signs.conf");
		final DataFile out = new DataFile(file, 1, "signs");
		out.load(root -> { });
		out.save(root -> {
			for (final WirelessSign sign : signs) {
				sign.write(root.node("signs"));
			}
		});

		final List<WirelessSign> loaded = new ArrayList<>();
		new DataFile(file, 1, "signs").load(root -> root.node("signs").childrenMap().forEach((world, entries) ->
				entries.childrenMap().forEach((position, node) ->
						loaded.add(WirelessSign.read(world.toString(), position.toString(), node)))));
		assertEquals(Set.copyOf(signs), Set.copyOf(loaded));
		assertEquals(signs.size(), loaded.size());
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "1,2", "1,2,3,4", "1, 2, 3", "1.5,2,3", "a,2,3", "01,2,3", "-0,2,3", "+1,2,3", "9999999999,2,3"})
	void rejectsBadPosition(final String position) throws IOException {
		final ConfigurationNode node = validEntry();
		assertThrows(IllegalArgumentException.class, () -> WirelessSign.read(WORLD, position, node));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "overworld", "Minecraft:Overworld", "a b:c"})
	void rejectsBadWorld(final String world) throws IOException {
		final ConfigurationNode node = validEntry();
		assertThrows(IllegalArgumentException.class, () -> WirelessSign.read(world, "1,2,3", node));
	}

	@Test
	void rejectsBadFields() throws IOException {
		for (final String name : List.of("role", "channel", "block")) {
			for (final Object bad : List.of("", " ", 5, true, List.of("a"), Map.of("a", "b"))) {
				final ConfigurationNode node = validEntry();
				node.node(name).set(bad);
				assertThrows(IllegalArgumentException.class, () -> WirelessSign.read(WORLD, "1,2,3", node), name + "=" + bad);
			}
			final ConfigurationNode node = validEntry();
			node.removeChild(name);
			assertThrows(IllegalArgumentException.class, () -> WirelessSign.read(WORLD, "1,2,3", node), "no " + name);
		}
	}

	@Test
	void rejectsUnknownRoleReservedChannelAndOtherValues() throws IOException {
		final ConfigurationNode role = validEntry();
		role.node("role").set("repeater");
		assertThrows(IllegalArgumentException.class, () -> WirelessSign.read(WORLD, "1,2,3", role));

		final ConfigurationNode channel = validEntry();
		channel.node("channel").set("@door");
		assertThrows(IllegalArgumentException.class, () -> WirelessSign.read(WORLD, "1,2,3", channel));

		final ConfigurationNode text = BasicConfigurationNode.root().set("text");
		assertThrows(IllegalArgumentException.class, () -> WirelessSign.read(WORLD, "1,2,3", text));
	}

	private static ConfigurationNode validEntry() throws IOException {
		final ConfigurationNode signs = BasicConfigurationNode.root();
		sign(SignRole.RECEIVER, "door", "{}").write(signs);
		return signs.node(WORLD, "12,64,-5");
	}

	private static WirelessSign sign(final SignRole role, final String channel, final String block) {
		return new WirelessSign(new WirelessSign.Location(WORLD, 12, 64, -5), new SignLabel(role, channel), block);
	}
}
