package com.selfequalsthis.grubsplugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.apache.logging.log4j.Logger;
import org.spongepowered.api.Game;
import org.spongepowered.api.Server;
import org.spongepowered.api.command.Command;
import org.spongepowered.api.command.manager.CommandMapping;
import org.spongepowered.api.config.ConfigDir;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.Listener;
import org.spongepowered.api.event.Order;
import org.spongepowered.api.event.command.ExecuteCommandEvent;
import org.spongepowered.api.event.filter.IsCancelled;
import org.spongepowered.api.event.lifecycle.RegisterCommandEvent;
import org.spongepowered.api.event.lifecycle.StartedEngineEvent;
import org.spongepowered.api.event.lifecycle.StoppingEngineEvent;
import org.spongepowered.api.scheduler.Task;
import org.spongepowered.api.util.Tristate;
import org.spongepowered.plugin.PluginContainer;
import org.spongepowered.plugin.builtin.jvm.Plugin;

import com.google.inject.Inject;
import com.selfequalsthis.grubsplugin.module.AbstractGrubsModule;
import com.selfequalsthis.grubsplugin.module.moduleloader.ModuleLoaderModule;

@Plugin("grubsplugin")
public class GrubsPlugin {
	private final PluginContainer container;
	private final Logger logger;
	private final Path dataFolder;
	private final Game game;

	private volatile AbstractGrubsModule moduleLoader;

	// commands that were started, but whose result isn't known yet
	private final List<CommandAttempt> pendingCommands = new ArrayList<>();

	@Inject
	public GrubsPlugin(
			final PluginContainer container,
			final Logger logger,
			@ConfigDir(sharedRoot = false) final Path dataFolder,
			final Game game
	) {
		this.container = container;
		this.logger = logger;
		this.dataFolder = dataFolder;
		this.game = game;
	}

	public PluginContainer getContainer() {
		return this.container;
	}

	public Logger getLogger() {
		return this.logger;
	}

	public Path getDataFolder() {
		return this.dataFolder;
	}


	@Listener
	public void onRegisterCommands(final RegisterCommandEvent<Command.Parameterized> event) {
		this.ensureInitialized();
		this.moduleLoader.bindCommands(event);
	}

	@Listener
	public void onServerStarted(final StartedEngineEvent<Server> event) {
		this.logger.info("Enabling plugin...");
		this.ensureInitialized();
		this.moduleLoader.enable();
		this.logger.info("Plugin is enabled.");
	}

	@Listener
	public void onServerStopping(final StoppingEngineEvent<Server> event) {
		this.logger.info("Disabling plugin...");

		if (this.moduleLoader != null) {
			this.logger.info("Disabling module loader...");
			this.moduleLoader.disable();
		}

		this.logger.info("Plugin is disabled.");
	}

	// Runs last and also for cancelled events, to see whether another plugin stopped the command.
	@Listener(order = Order.POST)
	@IsCancelled(Tristate.UNDEFINED)
	public void onCommandStart(final ExecuteCommandEvent.Pre event) {
		if (!(event.commandCause().root() instanceof final ServerPlayer player)) {
			return;
		}

		final CommandMapping mapping = this.game.server().commandManager()
				.commandMapping(event.originalCommand()).orElse(null);
		if (mapping == null || mapping.plugin().filter(this.container::equals).isEmpty()) {
			return;
		}

		final CommandAttempt attempt = new CommandAttempt(player, event);
		// a cancelled command still gets a Post event, which would look like a success
		if (event.isCancelled()) {
			this.logCommand(attempt, "cancelled");
			return;
		}
		// the primary alias has the plugin ID in front, as in grubsplugin:goto
		final String alias = mapping.primaryAlias().substring(mapping.primaryAlias().indexOf(':') + 1);
		if (this.moduleLoader.isCommandDisabled(alias)) {
			this.logCommand(attempt, "disabled");
			return;
		}
		if (!mapping.registrar().canExecute(event.commandCause(), mapping)) {
			this.logCommand(attempt, "denied");
			return;
		}

		// Post only fires if the command succeeds. If it hasn't by the time the task runs, log how far the command got.
		this.pendingCommands.add(attempt);
		this.game.server().scheduler().submit(Task.builder()
				.plugin(this.container)
				.execute(() -> {
					if (this.pendingCommands.remove(attempt)) {
						this.logCommand(attempt, attempt.unsuccessfulResult);
					}
				})
				.build());
	}

	@Listener
	public void onCommandSuccess(final ExecuteCommandEvent.Post event) {
		// unlike in Pre, the root here is the player's command source and not the player
		final ServerPlayer player = event.commandCause().first(ServerPlayer.class).orElse(null);
		if (player == null) {
			return;
		}

		final String command = CommandAttempt.commandText(event);
		for (final CommandAttempt attempt : this.pendingCommands.reversed()) {
			if (attempt.playerId.equals(player.uniqueId()) && attempt.command.equals(command)) {
				this.pendingCommands.remove(attempt);
				this.logCommand(attempt, "success");
				return;
			}
		}
	}

	// Called by the command handlers when a command starts and when it throws an unexpected exception
	public void setUnsuccessfulResult(final ServerPlayer player, final String result) {
		// handlers run right after Pre, so it's the player's latest command
		for (final CommandAttempt attempt : this.pendingCommands.reversed()) {
			if (attempt.playerId.equals(player.uniqueId())) {
				attempt.unsuccessfulResult = result;
				return;
			}
		}
	}

	private void logCommand(final CommandAttempt attempt, final String result) {
		this.logger.info("{} invoked command: {}; Result: {}", attempt.playerName, attempt.command, result);
	}

	private synchronized void ensureInitialized() {
		if (Files.notExists(this.dataFolder)) {
			this.logger.info("Creating plugin data directory: {}", this.dataFolder);
			try {
				Files.createDirectories(this.dataFolder);
			} catch (final IOException e) {
				this.logger.error("Failed to create data directory {}", this.dataFolder, e);
			}
		}

		if (this.moduleLoader == null) {
			this.logger.info("Initializing module loader...");
			this.moduleLoader = new ModuleLoaderModule(this, this.game);
		}
	}

	private static final class CommandAttempt {

		private final UUID playerId;
		private final String playerName;
		private final String command;

		// what to log if the command doesn't succeed; stays "invalid" if it never reaches its handler
		private String unsuccessfulResult = "invalid";

		private CommandAttempt(final ServerPlayer player, final ExecuteCommandEvent event) {
			this.playerId = player.uniqueId();
			this.playerName = player.name();
			this.command = commandText(event);
		}

		private static String commandText(final ExecuteCommandEvent event) {
			return (event.originalCommand() + " " + event.originalArguments()).trim();
		}
	}
}
