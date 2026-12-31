package com.selfequalsthis.grubsplugin.module.moduleloader;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.minecraft.gametest.framework.GameTestHelper;
import org.apache.logging.log4j.LogManager;
import org.spongepowered.api.Sponge;
import org.spongepowered.api.command.Command;
import org.spongepowered.api.command.CommandCause;
import org.spongepowered.api.command.CommandResult;
import org.spongepowered.api.command.manager.CommandMapping;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.CauseStackManager;
import org.spongepowered.api.event.EventContextKeys;
import org.spongepowered.api.event.Listener;
import org.spongepowered.api.event.command.ExecuteCommandEvent;
import org.spongepowered.api.service.permission.SubjectData;
import org.spongepowered.api.util.Tristate;
import org.spongepowered.common.test.gametest.GameTest;
import org.spongepowered.common.test.gametest.GameTestAssertions;
import org.spongepowered.common.test.gametest.GameTestGroup;
import org.spongepowered.plugin.PluginContainer;

import com.selfequalsthis.grubsplugin.AbstractGrubsComponent;
import com.selfequalsthis.grubsplugin.GrubsPlugin;
import com.selfequalsthis.grubsplugin.command.AbstractGrubsCommandHandlers;
import com.selfequalsthis.grubsplugin.event.AbstractGrubsEventListeners;
import com.selfequalsthis.grubsplugin.module.AbstractGrubsModule;

// Each test finishes within one tick, so the others never see a disabled module
@GameTestGroup("module_loader")
public final class ModuleLoaderGameTests {

	private static final List<String> TELEPORT_COMMANDS =
			List.of("goto", "fetch", "send", "tpset", "tpdel", "tplist", "tpinfo");

	@GameTest
	void moduleCanBeDisabledAndEnabledAgain(final GameTestHelper helper) throws IOException {
		final ServerPlayer player = mockPlayer(helper);
		final String preset = "gametest-" + UUID.randomUUID();
		final String addedToFile = preset + "-added";
		try {
			run(helper, player, "tpset " + preset);
			run(helper, player, "gpmodule disable teleport");
			for (final String alias : TELEPORT_COMMANDS) {
				GameTestAssertions.assertFalse(helper, canExecute(player, alias), "/" + alias + " works while disabled");
			}
			GameTestAssertions.assertTrue(helper, savedAsDisabled().contains("teleport"), "not saved as disabled");

			// a preset that is only in the file shows that enabling the module reads it again
			final Properties presets = readPresets();
			GameTestAssertions.assertTrue(helper, presets.containsKey(preset), "preset is not in the file");
			presets.setProperty(addedToFile, presets.getProperty(preset));
			try (OutputStream out = Files.newOutputStream(dataFile("teleports.dat"))) {
				presets.store(out, null);
			}

			run(helper, player, "gpmodule enable teleport");
			for (final String alias : TELEPORT_COMMANDS) {
				GameTestAssertions.assertTrue(helper, canExecute(player, alias), "/" + alias + " is still disabled");
			}
			GameTestAssertions.assertFalse(helper, savedAsDisabled().contains("teleport"), "still saved as disabled");

			// saves every preset the module has loaded
			run(helper, player, "tpdel " + preset);
			GameTestAssertions.assertTrue(helper, readPresets().containsKey(addedToFile), "presets were not loaded again");
		} finally {
			run(helper, player, "gpmodule enable teleport"); // only an error if it is already enabled
			run(helper, player, "tpdel " + preset);
			run(helper, player, "tpdel " + addedToFile);
		}
		GameTestAssertions.assertFalse(helper, readPresets().containsKey(addedToFile), "cleanup left a preset");
		helper.succeed();
	}

	@GameTest
	void modulesThatThrowAreCleanedUp(final GameTestHelper helper) throws IOException {
		final ServerPlayer player = mockPlayer(helper);
		final Path folder = Files.createTempDirectory("module-loader-test");
		final Path file = folder.resolve("modules.dat");
		final ThrowingModule module = new ThrowingModule();
		final ModuleManager manager = new ModuleManager(
				Map.of("throwing", module), file, LogManager.getLogger("module-loader-test"));
		try {
			module.throwOnEnable = true;
			manager.enableAll();
			GameTestAssertions.assertTrue(helper, manager.state("throwing") == ModuleManager.State.FAILED, "should have failed");
			assertRegistered(helper, player, module, false, "after failing to start");

			// also shows that the checks can tell when something is registered
			module.throwOnEnable = false;
			manager.enable("throwing");
			assertRegistered(helper, player, module, true, "after trying again");

			manager.disable("throwing"); // throws before unregistering anything
			assertRegistered(helper, player, module, false, "after failing to stop");
		} finally {
			module.cleanUp();
			Files.deleteIfExists(file);
			Files.delete(folder);
		}
		helper.succeed();
	}

	private static void assertRegistered(final GameTestHelper helper, final ServerPlayer player,
			final ThrowingModule module, final boolean expected, final String when) {
		module.listeners.events = 0;
		run(helper, player, "tplist");
		GameTestAssertions.assertValueEqual(helper, module.listeners.events, expected ? 1 : 0, "events received " + when);
		GameTestAssertions.assertTrue(helper, module.areCommandsActive() == expected, "wrong command state " + when);
	}

	private static ServerPlayer mockPlayer(final GameTestHelper helper) {
		final ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayerInLevel();
		for (final String command : List.of("gpmodule", "fetch", "send", "tpset", "tpdel")) {
			player.transientSubjectData()
					.setPermission(SubjectData.GLOBAL_CONTEXT, "grubsplugin.command." + command, Tristate.TRUE)
					.join();
		}
		return player;
	}

	private static void run(final GameTestHelper helper, final ServerPlayer player, final String command) {
		try (CauseStackManager.StackFrame frame = Sponge.server().causeStackManager().pushCauseFrame()) {
			frame.pushCause(player);
			helper.getLevel().getServer().getCommands().performPrefixedCommand(
					((net.minecraft.server.level.ServerPlayer) player).createCommandSourceStack(), command);
		}
	}

	private static boolean canExecute(final ServerPlayer player, final String alias) {
		final CommandMapping mapping = Sponge.server().commandManager().commandMapping(alias).orElseThrow();
		try (CauseStackManager.StackFrame frame = Sponge.server().causeStackManager().pushCauseFrame()) {
			frame.pushCause(player);
			frame.addContext(EventContextKeys.SUBJECT, player);
			return mapping.registrar().canExecute(CommandCause.create(), mapping);
		}
	}

	private static PluginContainer plugin() {
		return Sponge.pluginManager().plugin("grubsplugin").orElseThrow();
	}

	private static Path dataFile(final String name) {
		return Sponge.configManager().pluginConfig(plugin()).directory().resolve(name);
	}

	private static Set<String> savedAsDisabled() throws IOException {
		return new ModuleSettings(dataFile("modules.dat")).readDisabled();
	}

	private static Properties readPresets() throws IOException {
		final Properties presets = new Properties();
		try (InputStream in = Files.newInputStream(dataFile("teleports.dat"))) {
			presets.load(in);
		}
		return presets;
	}

	// Registers a listener and a command. Can throw right after that, and always throws in disable().
	private static final class ThrowingModule extends AbstractGrubsModule {

		private final CountingListeners listeners = new CountingListeners();
		private boolean throwOnEnable;

		private ThrowingModule() {
			this.pluginRef = (GrubsPlugin) plugin().instance();
			this.container = plugin();
			this.game = Sponge.game();
			this.initLogger(this.pluginRef, "ThrowingModule");
			this.commandHandlers = new TestCommandHandlers(this);
		}

		@Override
		public void enable() {
			this.registerCommands(this.commandHandlers);
			this.registerEventHandlers(this.listeners);
			if (this.throwOnEnable) {
				throw new IllegalStateException("thrown by the test in enable()");
			}
		}

		@Override
		public void disable() {
			throw new IllegalStateException("thrown by the test in disable()");
		}
	}

	private static final class TestCommandHandlers extends AbstractGrubsCommandHandlers {

		private TestCommandHandlers(final AbstractGrubsComponent owner) {
			super(owner);
			this.addCommand("throwing-module-test", Command.builder()
					.shortDescription(Component.text("Never registered with Sponge"))
					.executor(context -> CommandResult.success()));
		}
	}

	public static final class CountingListeners extends AbstractGrubsEventListeners {

		private int events;

		@Listener
		public void onCommand(final ExecuteCommandEvent.Pre event) {
			this.events++;
		}
	}
}
