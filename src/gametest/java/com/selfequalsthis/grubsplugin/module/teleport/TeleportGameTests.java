package com.selfequalsthis.grubsplugin.module.teleport;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import org.spongepowered.api.Sponge;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.CauseStackManager;
import org.spongepowered.api.service.permission.SubjectData;
import org.spongepowered.api.util.Tristate;
import org.spongepowered.api.world.server.ServerLocation;
import org.spongepowered.common.test.gametest.GameTest;
import org.spongepowered.common.test.gametest.GameTestAssertions;
import org.spongepowered.common.test.gametest.GameTestGroup;
import org.spongepowered.math.vector.Vector3d;

// These execute commands and write teleports.dat, which is kept between runs, so they have to clean up.
// Everything happens within one tick, so other tests can't interfere.
@GameTestGroup("teleport")
public final class TeleportGameTests {

	private static final double TOLERANCE = 1.0E-3;

	@GameTest
	void presetRoundTrip(final GameTestHelper helper) throws IOException {
		final ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayerInLevel();
		allow(player, "tpset");
		allow(player, "tpdel");

		final BlockPos origin = helper.absolutePos(BlockPos.ZERO);
		final Vector3d start = new Vector3d(origin.getX() + 0.25, origin.getY() + 1.5, origin.getZ() + 0.75);
		final Vector3d startRotation = new Vector3d(12.5, 97.25, 0);
		final Vector3d away = start.add(5, 3, -4);
		final Vector3d awayRotation = new Vector3d(-30, -45, 0);

		final String preset = "gametest-" + UUID.randomUUID();
		final String lastKey = player.name() + TeleportModule.SEPARATOR + "last";
		try {
			move(player, start, startRotation);
			assertAt(helper, player, start, startRotation, "before /tpset");
			run(helper, player, "tpset " + preset);

			final String saved = savedPresets().getProperty(preset);
			GameTestAssertions.assertTrue(helper, saved != null, "/tpset did not save the preset");
			final TeleportLocationData data = TeleportLocationData.parse(saved);
			GameTestAssertions.assertValueEqual(helper, data.worldKey(), player.world().key().asString(), "saved world");
			assertClose(helper, new Vector3d(data.x(), data.y(), data.z()), start, "saved position");
			assertClose(helper, new Vector3d(data.pitch(), data.yaw(), 0), startRotation, "saved rotation");

			// make sure the player really moved, or a /goto that does nothing would pass
			move(player, away, awayRotation);
			assertAt(helper, player, away, awayRotation, "after moving away");

			run(helper, player, "goto " + preset);
			GameTestAssertions.assertValueEqual(helper, player.world().key().asString(), data.worldKey(), "world after /goto");
			assertAt(helper, player, start, startRotation, "after /goto");

			run(helper, player, "tpdel " + preset);
			GameTestAssertions.assertFalse(helper, savedPresets().containsKey(preset), "/tpdel left the preset in the file");

			move(player, away, awayRotation);
			run(helper, player, "goto " + preset);
			assertAt(helper, player, away, awayRotation, "after /goto to a deleted preset");
		} finally {
			deleteIfSaved(helper, player, preset);
			deleteIfSaved(helper, player, lastKey); // written by /goto
		}
		GameTestAssertions.assertFalse(helper, savedPresets().containsKey(lastKey), "cleanup left " + lastKey);
		helper.succeed();
	}

	private static void allow(final ServerPlayer player, final String command) {
		player.transientSubjectData()
				.setPermission(SubjectData.GLOBAL_CONTEXT, "grubsplugin.command." + command, Tristate.TRUE)
				.join();
	}

	// Runs the command the way vanilla does. CommandManager.process() makes the console the root cause,
	// and the commands need the player there. Command errors only go to the player, so check the outcome.
	private static void run(final GameTestHelper helper, final ServerPlayer player, final String command) {
		try (CauseStackManager.StackFrame frame = Sponge.server().causeStackManager().pushCauseFrame()) {
			frame.pushCause(player);
			helper.getLevel().getServer().getCommands().performPrefixedCommand(
					((net.minecraft.server.level.ServerPlayer) player).createCommandSourceStack(), command);
		}
	}

	private static void deleteIfSaved(final GameTestHelper helper, final ServerPlayer player, final String key) throws IOException {
		if (savedPresets().containsKey(key)) {
			run(helper, player, "tpdel \"" + key + "\"");
		}
	}

	private static Properties savedPresets() throws IOException {
		final Path file = Sponge.configManager()
				.pluginConfig(Sponge.pluginManager().plugin("grubsplugin").orElseThrow())
				.directory()
				.resolve("teleports.dat");
		final Properties presets = new Properties();
		try (InputStream in = Files.newInputStream(file)) {
			presets.load(in);
		}
		return presets;
	}

	private static void move(final ServerPlayer player, final Vector3d position, final Vector3d rotation) {
		player.setLocationAndRotation(ServerLocation.of(player.world(), position), rotation);
	}

	private static void assertAt(final GameTestHelper helper, final ServerPlayer player,
			final Vector3d position, final Vector3d rotation, final String when) {
		assertClose(helper, player.position(), position, "position " + when);
		assertClose(helper, player.rotation(), rotation, "rotation " + when);
	}

	private static void assertClose(final GameTestHelper helper, final Vector3d actual, final Vector3d expected, final String name) {
		GameTestAssertions.assertTrue(helper, actual.distance(expected) < TOLERANCE,
				name + ": expected " + expected + " but was " + actual);
	}
}
