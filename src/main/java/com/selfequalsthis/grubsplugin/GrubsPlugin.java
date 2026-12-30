package com.selfequalsthis.grubsplugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.logging.log4j.Logger;
import org.spongepowered.api.Game;
import org.spongepowered.api.Server;
import org.spongepowered.api.command.Command;
import org.spongepowered.api.config.ConfigDir;
import org.spongepowered.api.event.Listener;
import org.spongepowered.api.event.lifecycle.RegisterCommandEvent;
import org.spongepowered.api.event.lifecycle.StartedEngineEvent;
import org.spongepowered.api.event.lifecycle.StoppingEngineEvent;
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
}
