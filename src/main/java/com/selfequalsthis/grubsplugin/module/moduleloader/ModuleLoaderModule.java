package com.selfequalsthis.grubsplugin.module.moduleloader;

import java.util.HashMap;
import java.util.Map;

import com.selfequalsthis.grubsplugin.GrubsPlugin;
import com.selfequalsthis.grubsplugin.module.AbstractGrubsModule;
import com.selfequalsthis.grubsplugin.module.gameinfo.GameInfoModule;
import com.selfequalsthis.grubsplugin.module.regionannouncer.RegionAnnouncerModule;
import com.selfequalsthis.grubsplugin.module.spellbook.SpellBookModule;
import com.selfequalsthis.grubsplugin.module.teleport.TeleportModule;
import com.selfequalsthis.grubsplugin.module.wirelessredstone.WirelessRedstoneModule;
import org.spongepowered.api.Game;
import org.spongepowered.api.command.Command;
import org.spongepowered.api.event.lifecycle.RegisterCommandEvent;



public class ModuleLoaderModule extends AbstractGrubsModule {

	private final Map<String, AbstractGrubsModule> allModules = new HashMap<>();
	private final ModuleManager moduleManager;

	public ModuleLoaderModule(final GrubsPlugin plugin, final Game game) {
		this.pluginRef = plugin;
		this.container = plugin.getContainer();
		this.game = game;

		this.initLogger(plugin, "ModuleLoaderModule");

		// all new modules need to be listed here
		this.allModules.put("gameinfo", new GameInfoModule(plugin, game));
		this.allModules.put("regionannouncer", new RegionAnnouncerModule(plugin, game));
		this.allModules.put("spellbook", new SpellBookModule(plugin, game));
		this.allModules.put("teleport", new TeleportModule(plugin, game));
		this.allModules.put("wirelessredstone", new WirelessRedstoneModule(plugin, game));

		this.moduleManager = new ModuleManager(
				this.allModules, plugin.getDataFolder().resolve("disabled-modules"), this.logger);
		this.commandHandlers = new ModuleLoaderCommandHandlers(this, this.moduleManager);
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
		this.moduleManager.enableAll();
	}

	@Override
	public void disable() {
		this.moduleManager.disableAll();
		this.unregisterCommands(this.commandHandlers);
	}
}
