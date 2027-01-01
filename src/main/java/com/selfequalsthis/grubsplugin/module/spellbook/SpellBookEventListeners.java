package com.selfequalsthis.grubsplugin.module.spellbook;

import java.util.Set;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.spongepowered.api.command.exception.CommandException;
import org.spongepowered.api.data.Keys;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.Listener;
import org.spongepowered.api.event.cause.entity.damage.source.DamageSource;
import org.spongepowered.api.event.entity.DamageEntityEvent;
import org.spongepowered.api.event.filter.cause.First;
import org.spongepowered.api.event.filter.cause.Root;
import org.spongepowered.api.event.item.inventory.InteractItemEvent;
import org.spongepowered.api.event.network.ServerSideConnectionEvent;

import com.selfequalsthis.grubsplugin.event.AbstractGrubsEventListeners;

public class SpellBookEventListeners extends AbstractGrubsEventListeners {

	private final SpellBookModule module;

	SpellBookEventListeners(final SpellBookModule module) {
		this.module = module;
	}

	@Listener
	public void onUseItem(final InteractItemEvent.Secondary.Pre event, @Root final ServerPlayer player) {
		if (!SpellBookModule.isBook(event.itemStack())) {
			return;
		}
		try {
			this.module.openMenu(player);
		} catch (final CommandException e) {
			this.module.getLogger().error("Failed to open the spell book for {}", player.name(), e);
			player.sendMessage(Component.text("The spell book could not be opened.", NamedTextColor.RED));
		}
	}

	// Fireworks hurt whoever is near when they explode, e.g. under a low ceiling
	@Listener
	public void onDamage(final DamageEntityEvent event, @First final DamageSource source) {
		if (source.source().flatMap(entity -> entity.get(Keys.SCOREBOARD_TAGS)).orElse(Set.of())
				.contains(Spell.FIREWORK_TAG)) {
			event.setCancelled(true);
		}
	}

	@Listener
	public void onPlayerLeave(final ServerSideConnectionEvent.Leave event) {
		this.module.forget(event.player());
	}
}
