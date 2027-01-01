package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import org.spongepowered.api.entity.Entity;
import org.spongepowered.api.entity.Item;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.Listener;
import org.spongepowered.api.event.Order;
import org.spongepowered.api.event.block.entity.ChangeSignEvent;
import org.spongepowered.api.event.entity.SpawnEntityEvent;

import com.selfequalsthis.grubsplugin.event.AbstractGrubsEventListeners;

public class WirelessRedstoneEventListeners extends AbstractGrubsEventListeners {

	private final WirelessRedstoneUpdater updater;

	WirelessRedstoneEventListeners(final WirelessRedstoneUpdater updater) {
		this.updater = updater;
	}

	// The text is applied after this event, so the sign can't be read yet
	@Listener(order = Order.POST)
	public void onSignChange(final ChangeSignEvent event) {
		if (event.isFrontSide()) {
			this.updater.signEdited(WirelessBlocks.position(event.sign().serverLocation()),
					event.cause().first(ServerPlayer.class).map(ServerPlayer::uniqueId).orElse(null));
		}
	}

	// Sponge doesn't fire DropItemEvent.Pre for the drops of blocks, and DropItemEvent.Destruct only for some of them
	@Listener
	public void onItemSpawn(final SpawnEntityEvent event) {
		for (final Entity entity : event.entities()) {
			if (entity instanceof final Item item) {
				this.updater.itemSpawned(item);
			}
		}
	}
}
