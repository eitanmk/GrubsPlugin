package com.selfequalsthis.grubsplugin.module.teleport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.CommonListenerCookie;
import org.spongepowered.api.Sponge;
import org.spongepowered.api.command.CommandCause;
import org.spongepowered.api.command.manager.CommandMapping;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.CauseStackManager;
import org.spongepowered.api.event.EventContextKeys;
import org.spongepowered.api.event.EventListener;
import org.spongepowered.api.event.EventListenerRegistration;
import org.spongepowered.api.event.Order;
import org.spongepowered.api.event.command.ExecuteCommandEvent;
import org.spongepowered.api.service.permission.SubjectData;
import org.spongepowered.api.util.Tristate;
import org.spongepowered.api.world.server.ServerLocation;
import org.spongepowered.common.mixin.gametest.ConnectionAccessor_GameTest;
import org.spongepowered.common.mixin.gametest.ServerCommonPacketListenerImplAccessor_GameTest;
import org.spongepowered.common.test.gametest.GameTest;
import org.spongepowered.common.test.gametest.GameTestAssertions;
import org.spongepowered.common.test.gametest.GameTestGroup;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.hocon.HoconConfigurationLoader;
import org.spongepowered.math.vector.Vector3d;
import org.spongepowered.plugin.PluginContainer;

// These execute commands and write teleports.conf, which is kept between runs, so each test puts the file back.
// Everything happens within one tick, so other tests can't interfere.
@GameTestGroup("teleport")
public final class TeleportGameTests {

	private static final double TOLERANCE = 1.0E-3;
	private static final String OTHER_PLAYER = "8c2f0f5e-3a41-4d0b-9a55-0c1d2e3f4a5b";

	@FunctionalInterface
	private interface TestBody {
		void run(ServerPlayer player) throws IOException;
	}

	@GameTest
	void presetRoundTrip(final GameTestHelper helper) throws IOException {
		withOriginalFileRestored(helper, player -> {
			final BlockPos origin = helper.absolutePos(BlockPos.ZERO);
			final Vector3d start = new Vector3d(origin.getX() + 0.25, origin.getY() + 1.5, origin.getZ() + 0.75);
			final Vector3d startRotation = new Vector3d(12.5, 97.25, 0);
			final Vector3d away = start.add(5, 3, -4);
			final Vector3d awayRotation = new Vector3d(-30, -45, 0);
			final String preset = newPresetName();

			move(player, start, startRotation);
			assertAt(helper, player, start, startRotation, "before /tpset");
			assertSucceeds(helper, player, "tpset " + preset, "Preset '" + preset + "' saved.");

			final TeleportLocationData data = TeleportLocationData.read(savedFile().node("presets", preset));
			GameTestAssertions.assertValueEqual(helper, data.worldKey(), player.world().key().asString(), "saved world");
			assertClose(helper, new Vector3d(data.x(), data.y(), data.z()), start, "saved position");
			assertClose(helper, new Vector3d(data.pitch(), data.yaw(), 0), startRotation, "saved rotation");

			// make sure the player really moved, or a /goto that does nothing would pass
			move(player, away, awayRotation);
			assertAt(helper, player, away, awayRotation, "after moving away");

			run(helper, player, "goto " + preset);
			GameTestAssertions.assertValueEqual(helper, player.world().key().asString(), data.worldKey(), "world after /goto");
			assertAt(helper, player, start, startRotation, "after /goto");
			final TeleportLocationData last = TeleportLocationData.read(savedFile().node("players", player.uniqueId().toString(), "last"));
			assertClose(helper, new Vector3d(last.x(), last.y(), last.z()), away, "saved last position");

			// load it from the file again
			run(helper, player, "gpmodule disable teleport");
			run(helper, player, "gpmodule enable teleport");
			run(helper, player, "goto last");
			assertAt(helper, player, away, awayRotation, "after /goto last");

			assertSucceeds(helper, player, "tpdel " + preset, "Preset '" + preset + "' deleted.");
			GameTestAssertions.assertTrue(helper, savedFile().node("presets", preset).virtual(), "/tpdel left the preset in the file");

			run(helper, player, "goto " + preset);
			assertAt(helper, player, away, awayRotation, "after /goto to a deleted preset");
		});
		helper.succeed();
	}

	@GameTest
	void unreadableFileLeavesModuleFailedAndFileUnchanged(final GameTestHelper helper) throws IOException {
		withOriginalFileRestored(helper, player -> {
			final String preset = newPresetName();
			run(helper, player, "tpset " + preset);
			run(helper, player, "gpmodule disable teleport");
			final String valid = Files.readString(file());
			final String broken = valid.substring(0, valid.lastIndexOf('}'));
			Files.writeString(file(), broken);

			assertFails(helper, player, "gpmodule enable teleport", "Module [teleport] failed to start: ");
			GameTestAssertions.assertFalse(helper, canExecute(player, "goto"), "/goto works although the module failed");
			GameTestAssertions.assertFalse(helper, canExecute(player, "tpset"), "/tpset works although the module failed");
			run(helper, player, "tpset " + newPresetName());
			assertFileIs(helper, broken, "after failing to load");
			run(helper, player, "gpmodule disable teleport");
			assertFileIs(helper, broken, "after disabling the failed module");

			Files.writeString(file(), valid);
			assertSucceeds(helper, player, "gpmodule enable teleport", "Module [teleport] enabled.");
			assertSucceeds(helper, player, "tpinfo " + preset, preset + ": x=");
		});
		helper.succeed();
	}

	@GameTest
	void failedSaveIsReportedAndKeptForTheNextSave(final GameTestHelper helper) throws IOException {
		withOriginalFileRestored(helper, player -> {
			final String deleted = newPresetName();
			final String added = newPresetName();
			run(helper, player, "tpset " + deleted);
			final Vector3d start = player.position();
			final String before = Files.readString(file());
			Files.createDirectory(blocker());

			assertFails(helper, player, "tpset " + added, "could not be saved");
			assertFails(helper, player, "tpdel " + deleted, "could not be saved");

			// the changes still work, and so does /goto, even though it can't save the last location
			assertFails(helper, player, "tpinfo " + deleted, "not found");
			move(player, start.add(5, 3, -4), Vector3d.ZERO);
			run(helper, player, "goto " + added);
			assertClose(helper, player.position(), start, "position after /goto");
			assertFileIs(helper, before, "after failed saves");

			// saves everything that failed before
			Files.delete(blocker());
			final String next = newPresetName();
			assertSucceeds(helper, player, "tpset " + next, "saved.");
			final ConfigurationNode saved = savedFile();
			GameTestAssertions.assertFalse(helper, saved.node("presets", next).virtual(), "the new preset was not saved");
			GameTestAssertions.assertFalse(helper, saved.node("presets", added).virtual(), "the earlier preset was not saved");
			GameTestAssertions.assertTrue(helper, saved.node("presets", deleted).virtual(), "the deleted preset is still in the file");
			GameTestAssertions.assertFalse(helper, saved.node("players", player.uniqueId().toString(), "last").virtual(), "the last location was not saved");
		});
		helper.succeed();
	}

	@GameTest
	void unusableEntriesAreKeptUntilReplacedOrDeleted(final GameTestHelper helper) throws IOException {
		withOriginalFileRestored(helper, player -> {
			run(helper, player, "gpmodule disable teleport");
			final String location = "x=1, y=2.5, z=3, pitch=4, yaw=5 }\n";
			Files.writeString(file(), "version=1\n"
					+ "presets {\n"
					+ "good { world=\"minecraft:overworld\", " + location
					+ "\"other world\" { world=\"grubs:not-loaded\", " + location
					+ "typo { wrld=\"minecraft:overworld\", " + location
					+ "number=5\n"
					+ "list=[1, two]\n"
					+ "}\n"
					+ "players {\n"
					+ "Steve { last { world=\"minecraft:overworld\", " + location + "}\n"
					+ "\"" + OTHER_PLAYER + "\" { name=Steve, last { world=\"grubs:not-loaded\", " + location
					+ "quit { world=\"minecraft:overworld\", " + location
					+ "lst { world=\"minecraft:overworld\", " + location + "}\n"
					+ "Alex=text\n"
					+ "\"" + player.uniqueId() + "\" { name=OldName, last=broken }\n"
					+ "}\n");
			final ConfigurationNode before = savedFile();
			assertSucceeds(helper, player, "gpmodule enable teleport", "enabled.");
			assertSucceeds(helper, player, "tpinfo good", "good: x=1.0, z=3.0, y=2.0");
			assertFails(helper, player, "tpinfo typo", "not found");

			final String added = newPresetName();
			run(helper, player, "tpset " + added);
			ConfigurationNode after = savedFile();
			after.node("presets").removeChild(added);
			assertSameValues(helper, after, before, "after saving");

			// replaces the player's broken location, and one of the presets
			run(helper, player, "goto good");
			run(helper, player, "tpset number");
			assertSucceeds(helper, player, "tpdel typo", "deleted.");
			after = savedFile();
			TeleportLocationData.read(after.node("players", player.uniqueId().toString(), "last"));
			GameTestAssertions.assertValueEqual(helper, after.node("players", player.uniqueId().toString(), "name").getString(), player.name(), "saved name");
			TeleportLocationData.read(after.node("presets", "number"));
			GameTestAssertions.assertTrue(helper, after.node("presets", "typo").virtual(), "/tpdel left the preset in the file");
			assertSameValues(helper, after.node("presets", "other world"), before.node("presets", "other world"), "unloaded world");
			assertSameValues(helper, after.node("presets", "list"), before.node("presets", "list"), "list");
			assertSameValues(helper, after.node("players", OTHER_PLAYER), before.node("players", OTHER_PLAYER), "other player");
			assertSameValues(helper, after.node("players", "Steve"), before.node("players", "Steve"), "player that isn't a UUID");
			assertSameValues(helper, after.node("players", "Alex"), before.node("players", "Alex"), "player that isn't a section");
		});
		helper.succeed();
	}

	@GameTest
	void unloadedPresetsAreOnlyListedForPlayersWhoCanDeleteThem(final GameTestHelper helper) throws IOException {
		withOriginalFileRestored(helper, player -> {
			final String location = "x=1, y=2, z=3, pitch=4, yaw=5 }\n";
			final String unloaded = "gone { world=\"grubs:not-loaded\", " + location
					+ "Broken { world=\"grubs:not-loaded\", " + location;
			loadPresets(helper, player, unloaded
					+ "village { world=\"minecraft:overworld\", " + location
					+ "Home { world=\"minecraft:overworld\", " + location);
			assertMessages(helper, player, "tplist", "[Teleport] Presets: Home, village", "[Teleport] Unloaded: Broken, gone");
			setPermission(player, "tpdel", Tristate.FALSE);
			assertMessages(helper, player, "tplist", "[Teleport] Presets: Home, village");

			// nothing gives away that there are only unloaded presets
			loadPresets(helper, player, unloaded);
			assertFails(helper, player, "tplist", "[Teleport] No presets in list.");
			setPermission(player, "tpdel", Tristate.TRUE);
			assertMessages(helper, player, "tplist", "[Teleport] Unloaded: Broken, gone");
		});
		helper.succeed();
	}

	@GameTest
	void sendUsesTheLocationsOfThePlayerBeingSent(final GameTestHelper helper) throws IOException {
		withOriginalFileRestored(helper, sender -> {
			setPermission(sender, "send", Tristate.TRUE);
			final ServerPlayer target = newPlayerWithUniqueName(helper);
			final BlockPos origin = helper.absolutePos(BlockPos.ZERO);
			final Vector3d start = new Vector3d(origin.getX() + 0.5, origin.getY() + 1, origin.getZ() + 0.5);
			final Vector3d grave = start.add(3, 2, 4);
			move(sender, start, Vector3d.ZERO);
			move(target, start.add(1, 0, 1), Vector3d.ZERO);

			// the sender's locations and the preset must not be used
			run(helper, sender, "gpmodule disable teleport");
			final String elsewhere = " { world=\"" + sender.world().key().asString() + "\", x=1, y=100, z=1, pitch=0, yaw=0 }\n";
			Files.writeString(file(), "version=1\n"
					+ "presets { grave" + elsewhere + "}\n"
					+ "players {\n"
					+ "\"" + sender.uniqueId() + "\" { grave" + elsewhere + "quit" + elsewhere + "}\n"
					+ "\"" + target.uniqueId() + "\" { grave { world=\"" + target.world().key().asString() + "\""
					+ ", x=" + grave.x() + ", y=" + grave.y() + ", z=" + grave.z() + ", pitch=10, yaw=20 } }\n"
					+ "}\n");
			assertSucceeds(helper, sender, "gpmodule enable teleport", "enabled.");

			assertFails(helper, sender, "send " + target.name() + " quit", target.name() + ": No previous quit location found.");
			assertClose(helper, target.position(), start.add(1, 0, 1), "position after a failed /send");

			run(helper, sender, "send " + target.name() + " grave");
			assertAt(helper, target, grave, new Vector3d(10, 20, 0), "after /send grave");
			assertClose(helper, sender.position(), start, "position of the sender");

			// the first /send saved where the player was
			run(helper, sender, "send " + target.name() + " last");
			assertClose(helper, target.position(), start.add(1, 0, 1), "position after /send last");
		});
		helper.succeed();
	}

	// Like makeMockServerPlayerInLevel(), but those players all have the same name, so /send can't tell them apart
	private static ServerPlayer newPlayerWithUniqueName(final GameTestHelper helper) {
		final UUID id = UUID.randomUUID();
		final CommonListenerCookie cookie = CommonListenerCookie.createInitial(
				new GameProfile(id, "sent-" + id.toString().substring(0, 8)), false);
		final MinecraftServer server = helper.getLevel().getServer();
		final net.minecraft.server.level.ServerPlayer player = new net.minecraft.server.level.ServerPlayer(
				server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
		final Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection); // connects it
		server.getPlayerList().placeNewPlayer(connection, player, cookie);
		return (ServerPlayer) player;
	}

	private static void loadPresets(final GameTestHelper helper, final ServerPlayer player, final String presets) throws IOException {
		run(helper, player, "gpmodule disable teleport");
		Files.writeString(file(), "version=1\npresets {\n" + presets + "}\n");
		assertSucceeds(helper, player, "gpmodule enable teleport", "enabled.");
	}

	private static void setPermission(final ServerPlayer player, final String command, final Tristate value) {
		player.transientSubjectData()
				.setPermission(SubjectData.GLOBAL_CONTEXT, "grubsplugin.command." + command, value)
				.join();
	}

	// Checks everything the command sends to the player
	private static void assertMessages(final GameTestHelper helper, final ServerPlayer player,
			final String command, final String... expected) {
		takeMessages(player);
		run(helper, player, command);
		GameTestAssertions.assertValueEqual(helper, takeMessages(player), List.of(expected), "messages from /" + command);
	}

	// Runs the test with a new player, then restores the file and loads it again
	private static void withOriginalFileRestored(final GameTestHelper helper, final TestBody body) throws IOException {
		final ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayerInLevel();
		for (final String command : List.of("gpmodule", "tpset", "tpdel")) {
			setPermission(player, command, Tristate.TRUE);
		}

		final byte[] original = Files.exists(file()) ? Files.readAllBytes(file()) : null;
		try {
			body.run(player);
		} finally {
			Files.deleteIfExists(blocker());
			run(helper, player, "gpmodule disable teleport"); // only an error if it is already disabled
			if (original == null) {
				Files.deleteIfExists(file());
			} else {
				Files.write(file(), original);
			}
			run(helper, player, "gpmodule enable teleport");
		}
		GameTestAssertions.assertTrue(helper, canExecute(player, "goto"), "the module does not work after restoring the file");
	}

	private static String newPresetName() {
		return "gametest-" + UUID.randomUUID();
	}

	private static PluginContainer plugin() {
		return Sponge.pluginManager().plugin("grubsplugin").orElseThrow();
	}

	private static Path file() {
		return Sponge.configManager().pluginConfig(plugin()).directory().resolve("teleports.conf");
	}

	// Saving fails while there is a folder with the name of the temporary file
	private static Path blocker() {
		return file().resolveSibling("teleports.conf.tmp");
	}

	private static ConfigurationNode savedFile() throws IOException {
		return HoconConfigurationLoader.builder().path(file()).build().load();
	}

	private static boolean canExecute(final ServerPlayer player, final String alias) {
		final CommandMapping mapping = Sponge.server().commandManager().commandMapping(alias).orElseThrow();
		try (CauseStackManager.StackFrame frame = Sponge.server().causeStackManager().pushCauseFrame()) {
			frame.pushCause(player);
			frame.addContext(EventContextKeys.SUBJECT, player);
			return mapping.registrar().canExecute(CommandCause.create(), mapping);
		}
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

	private static void assertSucceeds(final GameTestHelper helper, final ServerPlayer player, final String command, final String message) {
		assertResult(helper, player, command, true, message);
	}

	private static void assertFails(final GameTestHelper helper, final ServerPlayer player, final String command, final String message) {
		assertResult(helper, player, command, false, message);
	}

	// The Post event only fires for commands that succeed
	private static void assertResult(final GameTestHelper helper, final ServerPlayer player,
			final String command, final boolean expected, final String message) {
		final List<String> succeeded = new ArrayList<>();
		final EventListener<ExecuteCommandEvent.Post> listener = event -> succeeded.add(event.originalCommand());
		Sponge.eventManager().registerListener(EventListenerRegistration.builder(ExecuteCommandEvent.Post.class)
				.plugin(plugin())
				.order(Order.DEFAULT)
				.listener(listener)
				.build());
		takeMessages(player);
		try {
			run(helper, player, command);
		} finally {
			Sponge.eventManager().unregisterListeners(listener);
		}

		final List<String> messages = takeMessages(player);
		GameTestAssertions.assertTrue(helper, succeeded.isEmpty() != expected,
				"/" + command + (expected ? " failed: " : " succeeded: ") + messages);
		GameTestAssertions.assertTrue(helper, messages.stream().anyMatch(text -> text.contains(message)),
				"/" + command + ": expected a message with \"" + message + "\" but got " + messages);
	}

	// Returns the chat messages sent to the player since the last call
	private static List<String> takeMessages(final ServerPlayer player) {
		final Connection connection = ((ServerCommonPacketListenerImplAccessor_GameTest)
				((net.minecraft.server.level.ServerPlayer) player).connection).gametest$connection();
		connection.flushChannel();
		final EmbeddedChannel channel = (EmbeddedChannel) ((ConnectionAccessor_GameTest) connection).gametest$channel();

		final List<String> messages = new ArrayList<>();
		for (Object packet = channel.readOutbound(); packet != null; packet = channel.readOutbound()) {
			if (packet instanceof final ClientboundSystemChatPacket chat) {
				messages.add(chat.content().getString());
			}
		}
		return messages;
	}

	private static void move(final ServerPlayer player, final Vector3d position, final Vector3d rotation) {
		player.setLocationAndRotation(ServerLocation.of(player.world(), position), rotation);
	}

	private static void assertFileIs(final GameTestHelper helper, final String expected, final String when) throws IOException {
		GameTestAssertions.assertValueEqual(helper, Files.readString(file()), expected, "file " + when);
	}

	private static void assertSameValues(final GameTestHelper helper,
			final ConfigurationNode actual, final ConfigurationNode expected, final String name) {
		GameTestAssertions.assertFalse(helper, expected.virtual(), name + ": nothing to compare with");
		GameTestAssertions.assertValueEqual(helper, comparable(actual.raw()), comparable(expected.raw()), name);
	}

	// whole numbers can come back as another type, such as 1.0 for 1
	private static Object comparable(final Object value) {
		if (value instanceof final Number number) {
			return number.doubleValue();
		}
		if (value instanceof final Map<?, ?> map) {
			final Map<Object, Object> converted = new HashMap<>();
			map.forEach((key, child) -> converted.put(key, comparable(child)));
			return converted;
		}
		if (value instanceof final List<?> list) {
			return list.stream().map(TeleportGameTests::comparable).toList();
		}
		return value;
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
