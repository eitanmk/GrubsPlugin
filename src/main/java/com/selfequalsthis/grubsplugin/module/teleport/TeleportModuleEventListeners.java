package com.selfequalsthis.grubsplugin.module.teleport;

import com.selfequalsthis.grubsplugin.event.AbstractGrubsEventListeners;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.Listener;
import org.spongepowered.api.event.Order;
import org.spongepowered.api.event.entity.DestructEntityEvent;
import org.spongepowered.api.event.network.ServerSideConnectionEvent;

public class TeleportModuleEventListeners extends AbstractGrubsEventListeners {

    private final TeleportModule tpModule;

    public TeleportModuleEventListeners(final TeleportModule module) {
        this.tpModule = module;
    }

    @Listener(order = Order.POST)
    public void onPlayerDeath(final DestructEntityEvent.Death event) {
        if (event.entity() instanceof final ServerPlayer deadPlayer) {
            this.tpModule.savePlayerSpecialLocation(deadPlayer, "grave");
        }
    }

    @Listener(order = Order.POST)
    public void onPlayerQuit(final ServerSideConnectionEvent.Leave event) {
        this.tpModule.savePlayerSpecialLocation(event.player(), "quit");
    }
}
