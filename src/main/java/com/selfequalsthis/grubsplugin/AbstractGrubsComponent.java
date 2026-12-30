package com.selfequalsthis.grubsplugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.spongepowered.api.Game;
import org.spongepowered.api.Sponge;
import org.spongepowered.api.command.Command;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.lifecycle.RegisterCommandEvent;
import org.spongepowered.plugin.PluginContainer;

import com.selfequalsthis.grubsplugin.command.AbstractGrubsCommandHandlers;

public abstract class AbstractGrubsComponent {

	protected Logger logger = null;
	protected GrubsPlugin pluginRef = null;
	protected PluginContainer container = null;
	protected Game game = null;
	protected String logPrefix = "";
	protected String dataFileName = null;
	protected boolean commandsActive = false;

	protected AbstractGrubsCommandHandlers commandHandlers = null;

	public void log(final String msg) {
        this.logger.info(msg);
	}

	public Game getGame() {
		return this.game;
	}

	public boolean areCommandsActive() {
		return this.commandsActive;
	}

	public void bindCommands(final RegisterCommandEvent<Command.Parameterized> event) {
		if (this.commandHandlers == null) {
			return;
		}

		final Map<String, Command.Parameterized> commands = this.commandHandlers.getCommands();
		if (commands.isEmpty()) {
			this.log("No commands to register.");
			return;
		}

		for (final Map.Entry<String, Command.Parameterized> entry : commands.entrySet()) {
			this.log("Binding command '" + entry.getKey() + "'");
			event.register(this.container, entry.getValue(), entry.getKey());
		}
	}

	protected void initLogger(final GrubsPlugin plugin, final String componentName) {
		this.logger = LogManager.getLogger(plugin.getLogger().getName() + "." + componentName);
	}

	protected void registerCommands(final AbstractGrubsCommandHandlers commandHandlers) {
		this.commandHandlers = commandHandlers;
		if (commandHandlers == null || commandHandlers.getCommands().isEmpty()) {
			this.log("No commands to register.");
			return;
		}

		this.commandsActive = true;
		for (final String commandName : commandHandlers.getCommands().keySet()) {
			this.log("Enabling command '" + commandName + "'");
		}
		this.refreshCommandTrees();
	}

	protected void unregisterCommands(final AbstractGrubsCommandHandlers commandHandlers) {
		if (commandHandlers == null || commandHandlers.getCommands().isEmpty()) {
			this.log("No commands to unregister.");
			return;
		}

		this.commandsActive = false;
		for (final String commandName : commandHandlers.getCommands().keySet()) {
			this.log("Disabling command '" + commandName + "'");
		}
		this.refreshCommandTrees();
	}

	private void refreshCommandTrees() {
		if (!Sponge.isServerAvailable()) {
			return;
		}
		for (final ServerPlayer player : Sponge.server().onlinePlayers()) {
			Sponge.server().commandManager().updateCommandTreeForPlayer(player);
		}
	}

	public Path getDataFile() {
		if (this.dataFileName == null) {
			this.log("No file name set!");
			return null;
		}

		final Path dataFolder = this.pluginRef.getDataFolder();
		final Path dataFile = dataFolder.resolve(this.dataFileName);

		if (Files.notExists(dataFile)) {
			this.log("Data file '" + dataFile + "' doesn't exist yet. Creating.");
			try {
				Files.createDirectories(dataFolder);
				Files.createFile(dataFile);
			} catch (final IOException e) {
				this.log("Error creating '" + dataFile + "'!");
				this.logger.error("Failed to create data file {}", dataFile, e);
				return null;
			}
		}

		return dataFile;
	}
}
