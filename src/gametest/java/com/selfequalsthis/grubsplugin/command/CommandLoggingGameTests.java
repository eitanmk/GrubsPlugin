package com.selfequalsthis.grubsplugin.command;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import net.minecraft.gametest.framework.GameTestHelper;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.spongepowered.api.Sponge;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.CauseStackManager;
import org.spongepowered.api.event.EventListener;
import org.spongepowered.api.event.EventListenerRegistration;
import org.spongepowered.api.event.Order;
import org.spongepowered.api.event.command.ExecuteCommandEvent;
import org.spongepowered.api.service.permission.SubjectData;
import org.spongepowered.api.util.Tristate;
import org.spongepowered.common.test.gametest.GameTest;
import org.spongepowered.common.test.gametest.GameTestAssertions;
import org.spongepowered.common.test.gametest.GameTestGroup;
import org.spongepowered.plugin.PluginContainer;

import com.selfequalsthis.grubsplugin.GrubsPlugin;

// Only the test for disabled modules writes plugin data, and it puts it back.
// Unsuccessful results are logged up to a tick late, so the log is checked after a delay.
// Every mock player has the same name, so each test uses arguments or commands that the others don't.
@GameTestGroup("command_logging")
public final class CommandLoggingGameTests {

	private static final int DELAY = 5;

	@GameTest
	void logsSuccess(final GameTestHelper helper) {
		final ServerPlayer player = mockPlayer(helper);
		allow(player, "gpmodule", Tristate.TRUE);
		expect(helper, player, List.of("gpmodule", "grubsplugin:gpmodule"), "success");
	}

	@GameTest
	void logsHandlerError(final GameTestHelper helper) {
		expect(helper, mockPlayer(helper), List.of("tpinfo no-such-preset"), "error");
	}

	@GameTest
	void logsSubcommandError(final GameTestHelper helper) {
		final ServerPlayer player = mockPlayer(helper);
		allow(player, "gpmodule", Tristate.TRUE);
		expect(helper, player, List.of("gpmodule enable no-such-module"), "error");
	}

	// Sponge's profile manager throws a ClassCastException on the game test server when /goto looks up player names
	@GameTest
	void logsUnexpectedException(final GameTestHelper helper) {
		expect(helper, mockPlayer(helper), List.of("goto no-such-player"), "failed");
	}

	// Everything until the module is enabled again happens within one tick, so other tests can't interfere
	@GameTest
	void logsDisabledModule(final GameTestHelper helper) {
		final ServerPlayer player = mockPlayer(helper);
		allow(player, "gpmodule", Tristate.TRUE);
		run(helper, player, "gpmodule disable gameinfo");
		try {
			expect(helper, player, List.of("gettime", "grubsplugin:gettime"), "disabled");
		} finally {
			run(helper, player, "gpmodule enable gameinfo");
		}
	}

	@GameTest
	void logsMistypedCommand(final GameTestHelper helper) {
		expect(helper, mockPlayer(helper), List.of("tpinfo", "tpinfo too many arguments"), "invalid");
	}

	@GameTest
	void logsDenied(final GameTestHelper helper) {
		final ServerPlayer player = mockPlayer(helper);
		allow(player, "tpset", Tristate.FALSE);
		expect(helper, player, List.of("tpset denied-preset"), "denied");
	}

	@GameTest
	void logsCommandCancelledByAnotherPlugin(final GameTestHelper helper) {
		final String command = "tpinfo cancelled-by-test";
		final EventListener<ExecuteCommandEvent.Pre> canceller = event -> {
			if (event.originalArguments().equals("cancelled-by-test")) {
				event.setCancelled(true);
			}
		};
		Sponge.eventManager().registerListener(EventListenerRegistration.builder(ExecuteCommandEvent.Pre.class)
				.plugin(plugin())
				.order(Order.DEFAULT)
				.listener(canceller)
				.build());
		try {
			expect(helper, mockPlayer(helper), List.of(command), "cancelled");
		} finally {
			Sponge.eventManager().unregisterListeners(canceller);
		}
	}

	@GameTest
	void ignoresOtherCommandsAndTheConsole(final GameTestHelper helper) {
		final ServerPlayer player = mockPlayer(helper);
		final LogCapture log = LogCapture.attach();
		run(helper, player, "list uuids");
		helper.getLevel().getServer().getCommands().performPrefixedCommand(
				helper.getLevel().getServer().createCommandSourceStack(), "tpinfo from-console");
		helper.runAfterDelay(DELAY, () -> {
			log.detach();
			GameTestAssertions.assertTrue(helper,
					log.lines.stream().noneMatch(line -> line.contains("list uuids") || line.contains("from-console")),
					"logged a command it should ignore: " + log.lines);
			helper.succeed();
		});
	}

	// Runs the commands, then checks that each was logged exactly once, with the expected result
	private static void expect(final GameTestHelper helper, final ServerPlayer player,
			final List<String> commands, final String result) {
		final LogCapture log = LogCapture.attach();
		for (final String command : commands) {
			run(helper, player, command);
		}
		helper.runAfterDelay(DELAY, () -> {
			log.detach();
			for (final String command : commands) {
				final String prefix = player.name() + " invoked command: " + command + "; ";
				GameTestAssertions.assertValueEqual(helper,
						log.lines.stream().filter(line -> line.startsWith(prefix)).toList(),
						List.of(prefix + "Result: " + result), "log lines for /" + command);
			}
			helper.succeed();
		});
	}

	private static PluginContainer plugin() {
		return Sponge.pluginManager().plugin("grubsplugin").orElseThrow();
	}

	private static ServerPlayer mockPlayer(final GameTestHelper helper) {
		return (ServerPlayer) helper.makeMockServerPlayerInLevel();
	}

	private static void allow(final ServerPlayer player, final String command, final Tristate value) {
		player.transientSubjectData()
				.setPermission(SubjectData.GLOBAL_CONTEXT, "grubsplugin.command." + command, value)
				.join();
	}

	private static void run(final GameTestHelper helper, final ServerPlayer player, final String command) {
		try (CauseStackManager.StackFrame frame = Sponge.server().causeStackManager().pushCauseFrame()) {
			frame.pushCause(player);
			helper.getLevel().getServer().getCommands().performPrefixedCommand(
					((net.minecraft.server.level.ServerPlayer) player).createCommandSourceStack(), command);
		}
	}

	private static final class LogCapture extends AbstractAppender {

		private final List<String> lines = new CopyOnWriteArrayList<>();

		private LogCapture() {
			super("command-logging-test-" + System.nanoTime(), null, null, true, Property.EMPTY_ARRAY);
		}

		static LogCapture attach() {
			final LogCapture capture = new LogCapture();
			capture.start();
			logger().addAppender(capture);
			logger().setAdditive(true); // adding an appender can turn this off, which keeps the lines out of the log files
			return capture;
		}

		void detach() {
			logger().removeAppender(this);
			this.stop();
		}

		@Override
		public void append(final LogEvent event) {
			if (event.getLevel() == Level.INFO) {
				this.lines.add(event.getMessage().getFormattedMessage());
			}
		}

		private static Logger logger() {
			return (Logger) ((GrubsPlugin) plugin().instance()).getLogger();
		}
	}
}
