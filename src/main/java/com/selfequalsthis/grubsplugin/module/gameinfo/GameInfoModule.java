package com.selfequalsthis.grubsplugin.module.gameinfo;

import org.spongepowered.api.Game;
import org.spongepowered.api.world.server.ServerLocation;

import com.selfequalsthis.grubsplugin.GrubsPlugin;
import com.selfequalsthis.grubsplugin.module.AbstractGrubsModule;

public class GameInfoModule extends AbstractGrubsModule {

	public GameInfoModule(final GrubsPlugin plugin, final Game game) {
		this.pluginRef = plugin;
		this.container = plugin.getContainer();
		this.game = game;

		this.initLogger(plugin,"GameInfoModule");

		this.commandHandlers = new GameInfoCommandHandlers(this, this.game);
	}

	@Override
	public void enable() {
		this.registerCommands(this.commandHandlers);
	}

	@Override
	public void disable() {
		this.unregisterCommands(this.commandHandlers);
	}

	public String getCoordsStrFromLocation(final ServerLocation loc) {
		return "x: " + loc.blockX() + ", z: " + loc.blockZ() + " Altitude: " + loc.blockY();
	}
}
