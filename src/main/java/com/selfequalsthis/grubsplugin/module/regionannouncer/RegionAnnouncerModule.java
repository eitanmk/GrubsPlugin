package com.selfequalsthis.grubsplugin.module.regionannouncer;

import com.selfequalsthis.grubsplugin.GrubsPlugin;
import com.selfequalsthis.grubsplugin.module.AbstractGrubsModule;
import org.spongepowered.api.Game;

public class RegionAnnouncerModule extends AbstractGrubsModule {

	private final RegionAnnouncerEventListeners eventListeners;

	public RegionAnnouncerModule(final GrubsPlugin plugin, final Game game) {
		this.pluginRef = plugin;
		this.container = plugin.getContainer();
		this.game = game;
		this.initLogger(plugin, "RegionAnnouncerModule");

		this.eventListeners = new RegionAnnouncerEventListeners();
	}

	@Override
	public void enable() {
		this.eventListeners.clearTrackedPlayers();
		this.registerEventHandlers(this.eventListeners);
	}

	@Override
	public void disable() {
		this.unregisterEventHandlers(this.eventListeners);
		this.eventListeners.clearTrackedPlayers();
	}
}
