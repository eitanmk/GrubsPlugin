package com.selfequalsthis.grubsplugin.module.moduleloader;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Properties;

import com.selfequalsthis.grubsplugin.GrubsPlugin;
import com.selfequalsthis.grubsplugin.module.AbstractGrubsModule;
import com.selfequalsthis.grubsplugin.module.gameinfo.GameInfoModule;
import com.selfequalsthis.grubsplugin.module.regionannouncer.RegionAnnouncerModule;
import com.selfequalsthis.grubsplugin.module.teleport.TeleportModule;
import org.spongepowered.api.Game;
import org.spongepowered.api.command.Command;
import org.spongepowered.api.event.lifecycle.RegisterCommandEvent;



public class ModuleLoaderModule extends AbstractGrubsModule {

	private final String moduleSettingKey = "modules";

	public HashMap<String, AbstractGrubsModule> allModules = new HashMap<>();
	public HashMap<String, AbstractGrubsModule> activeModules = new HashMap<>();

	public ModuleLoaderModule(final GrubsPlugin plugin, final Game game) {
		this.pluginRef = plugin;
		this.container = plugin.getContainer();
		this.game = game;
		this.dataFileName = "active-modules.dat";

		this.initLogger(plugin, "ModuleLoaderModule");

		this.commandHandlers = new ModuleLoaderCommandHandlers(this);

		// all new modules need to be listed here
		this.allModules.put("gameinfo", new GameInfoModule(plugin, game));
		this.allModules.put("regionannouncer", new RegionAnnouncerModule(plugin, game));
		this.allModules.put("teleport", new TeleportModule(plugin, game));
	}

	@Override
	public void bindCommands(final RegisterCommandEvent<Command.Parameterized> event) {
		super.bindCommands(event);
		for (final AbstractGrubsModule module : this.allModules.values()) {
			module.bindCommands(event);
		}
	}

	@Override
	public boolean isCommandDisabled(final String alias) {
		return super.isCommandDisabled(alias)
				|| this.allModules.values().stream().anyMatch(module -> module.isCommandDisabled(alias));
	}

	@Override
	public void enable() {
		this.registerCommands(this.commandHandlers);

		final ArrayList<String> modulesToLoad = this.getModulesToLoad();
		for (final String moduleKey : modulesToLoad) {
			final AbstractGrubsModule gm = this.allModules.get(moduleKey);
			if (gm != null) {
				this.logger.info("Enabling module [{}].", moduleKey);
				this.activeModules.put(moduleKey, gm);
				gm.enable();
			}
		}
	}

	@Override
	public void disable() {
		this.logger.debug("Saving loaded modules list.");
		this.saveActiveModules();

		this.logger.debug("Uninitializing modules.");
		for (final String moduleKey : this.activeModules.keySet()) {
			final AbstractGrubsModule gm = this.activeModules.get(moduleKey);
			this.logger.info("Disabling module [{}].", moduleKey);
			gm.disable();
		}
		this.activeModules.clear();

		this.unregisterCommands(this.commandHandlers);
	}

	private ArrayList<String> getModulesToLoad() {
		final ArrayList<String> ret = new ArrayList<>(this.allModules.keySet());
		final String allModulesList = String.join(",", ret);

		final Path dataFile = this.getDataFile();
		if (dataFile != null) {
			try (InputStream in = Files.newInputStream(dataFile)) {
				final Properties modulesToLoad = new Properties();
				modulesToLoad.load(in);

				final String moduleSettingsStr = modulesToLoad.getProperty(this.moduleSettingKey);
				if (moduleSettingsStr != null) {
					if (moduleSettingsStr.isBlank()) {
						this.logger.info("Modules to load: (none)");
						return new ArrayList<>();
					}
					this.logger.info("Modules to load: {}", moduleSettingsStr);
					return new ArrayList<>(Arrays.asList(moduleSettingsStr.split(",")));
				}
			} catch (final Exception e) {
				this.logger.error("Failed to read modules file {}", dataFile, e);
			}
		}

		this.logger.info("Loading all modules: {}", allModulesList);
		return ret;
	}


	void saveActiveModules() {
		final Path dataFile = this.getDataFile();
		if (dataFile == null) {
			this.logger.error("Error with data file. Nothing will be saved!");
			return;
		}

		final String moduleKeySettingsStr = String.join(",", this.activeModules.keySet());
		final Properties moduleSettings = new Properties();
		moduleSettings.setProperty(this.moduleSettingKey, moduleKeySettingsStr);
		this.logger.debug("Saving loaded modules: {}", moduleKeySettingsStr);

		try (OutputStream out = Files.newOutputStream(dataFile)) {
			moduleSettings.store(out, "List of modules to load on startup");
		} catch (final Exception e) {
			this.logger.error("Failed to write modules file {}", dataFile, e);
		}
	}
}
