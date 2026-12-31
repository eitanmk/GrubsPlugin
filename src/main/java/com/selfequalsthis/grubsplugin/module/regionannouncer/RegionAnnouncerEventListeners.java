package com.selfequalsthis.grubsplugin.module.regionannouncer;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.selfequalsthis.grubsplugin.event.AbstractGrubsEventListeners;
import com.selfequalsthis.regionapi.Region;
import com.selfequalsthis.regionapi.RegionService;
import com.selfequalsthis.regionapi.RegionServices;
import net.kyori.adventure.text.Component;
import org.spongepowered.api.ResourceKey;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.Listener;
import org.spongepowered.api.event.entity.ChangeEntityWorldEvent;
import org.spongepowered.api.event.entity.MoveEntityEvent;
import org.spongepowered.api.event.network.ServerSideConnectionEvent;
import org.spongepowered.api.world.server.ServerWorld;
import org.spongepowered.math.vector.Vector3d;

public class RegionAnnouncerEventListeners extends AbstractGrubsEventListeners {

	private final Map<UUID, Set<ResourceKey>> activeRegionsByPlayer = new HashMap<>();

	public void clearTrackedPlayers() {
		this.activeRegionsByPlayer.clear();
	}

	@Listener
	public void onPlayerMove(final MoveEntityEvent event) {
		if (!(event.entity() instanceof final ServerPlayer player)) {
			return;
		}

		// This runs before the player moves, so on a world change player.world() is still the old world
		final ServerWorld toWorld = event instanceof final ChangeEntityWorldEvent worldChange
				? worldChange.destinationWorld()
				: player.world();

		final Vector3d fromPos = event.originalPosition();
		final Vector3d toPos = event.destinationPosition();
		if (toWorld.key().equals(player.world().key()) && fromPos.toInt().equals(toPos.toInt())) {
			return;
		}

		this.announceRegionChanges(player, toWorld.key(), toPos);
	}

	// Without this, players wouldn't see which region they logged in to until they moved to another block
	@Listener
	public void onPlayerJoin(final ServerSideConnectionEvent.Join event) {
		final ServerPlayer player = event.player();
		this.announceRegionChanges(player, player.world().key(), player.position());
	}

	@Listener
	public void onPlayerLeave(final ServerSideConnectionEvent.Leave event) {
		this.activeRegionsByPlayer.remove(event.player().uniqueId());
	}

	private void announceRegionChanges(final ServerPlayer player, final ResourceKey worldKey, final Vector3d position) {
		final Optional<RegionService> optService = RegionServices.get();
		if (optService.isEmpty()) {
			return;
		}

		final Set<ResourceKey> nowInside = new HashSet<>();
		for (final Region region : optService.get().regionsAt(worldKey, position)) {
			nowInside.add(region.key());
		}

		final Set<ResourceKey> previouslyInside =
				this.activeRegionsByPlayer.getOrDefault(player.uniqueId(), Collections.emptySet());

		for (final ResourceKey entered : nowInside) {
			if (!previouslyInside.contains(entered)) {
				player.sendMessage(Component.text("Entering region: " + entered.asString()));
			}
		}

		for (final ResourceKey left : previouslyInside) {
			if (!nowInside.contains(left)) {
				player.sendMessage(Component.text("Leaving region: " + left.asString()));
			}
		}

		this.activeRegionsByPlayer.put(player.uniqueId(), nowInside);
	}
}
