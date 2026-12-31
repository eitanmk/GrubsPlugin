package com.selfequalsthis.grubsplugin.module.teleport;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.spongepowered.api.Game;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.configurate.BasicConfigurationNode;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.math.vector.Vector3d;

import com.selfequalsthis.grubsplugin.GrubsPlugin;
import com.selfequalsthis.grubsplugin.module.AbstractGrubsModule;

public class TeleportModule extends AbstractGrubsModule {

	private static final String PRESETS = "presets";
	private static final String PLAYERS = "players";
	private static final String NAME = "name";

	// the types of special locations, with the message for players who don't have one
	public final Map<String, String> playerSpecialLocations = Map.of(
			"last", "No previous location found.",
			"quit", "No previous quit location found.",
			"grave", "No previous death location found.");

	public final Map<String, TeleportModuleLocation> teleportPresets = new HashMap<>();

	// player -> type -> location
	private final Map<UUID, Map<String, TeleportModuleLocation>> playerLocations = new HashMap<>();

	// Only saved to make the file readable, and as of the last time one of the player's locations was saved
	private final Map<UUID, String> playerNames = new HashMap<>();

	// Entries that can't be used, e.g. because their world isn't loaded. Laid out like the file, and saved with the rest.
	private ConfigurationNode unloadedEntries = BasicConfigurationNode.root();

	private final TeleportModuleEventListeners eventListeners;

	public TeleportModule(final GrubsPlugin plugin, final Game game) {
		this.pluginRef = plugin;
		this.container = plugin.getContainer();
		this.game = game;

		this.initLogger(plugin, "TeleportModule");
		this.useDataFile("teleports.conf", 1, PRESETS, PLAYERS);

		this.commandHandlers = new TeleportModuleCommandHandlers(this, this.game);
		this.eventListeners = new TeleportModuleEventListeners(this);
	}

	@Override
	public void enable() {
		this.registerCommands(this.commandHandlers);
		this.registerEventHandlers(this.eventListeners);
	}

	@Override
	public void disable() {
		this.unregisterCommands(this.commandHandlers);
		this.unregisterEventHandlers(this.eventListeners);
	}

	@Override
	protected void readData(final ConfigurationNode root) {
		this.teleportPresets.clear();
		this.playerLocations.clear();
		this.playerNames.clear();
		this.unloadedEntries = BasicConfigurationNode.root();

		for (final var preset : root.node(PRESETS).childrenMap().entrySet()) {
			final String name = preset.getKey().toString();
			try {
				this.teleportPresets.put(name, this.readLocation(preset.getValue()));
			} catch (final IllegalArgumentException e) {
				this.keepUnloaded(preset.getValue(), e.getMessage(), PRESETS, name);
			}
		}

		for (final var player : root.node(PLAYERS).childrenMap().entrySet()) {
			final String key = player.getKey().toString();
			if (!player.getValue().isMap()) {
				this.keepUnloaded(player.getValue(), "not a section", PLAYERS, key);
				continue;
			}
			final UUID playerId;
			try {
				playerId = UUID.fromString(key);
			} catch (final IllegalArgumentException e) {
				this.keepUnloaded(player.getValue(), "not a player UUID", PLAYERS, key);
				continue;
			}
			for (final var location : player.getValue().childrenMap().entrySet()) {
				final String type = location.getKey().toString();
				if (type.equals(NAME) && location.getValue().raw() instanceof final String name) {
					this.playerNames.put(playerId, name);
					continue;
				}
				try {
					if (!this.playerSpecialLocations.containsKey(type)) {
						throw new IllegalArgumentException("unknown location type");
					}
					this.setPlayerLocation(playerId, type, this.readLocation(location.getValue()));
				} catch (final IllegalArgumentException e) {
					this.keepUnloaded(location.getValue(), e.getMessage(), PLAYERS, playerId.toString(), type);
				}
			}
		}

		this.logger.info("Loaded {} presets.", this.teleportPresets.size());
	}

	private TeleportModuleLocation readLocation(final ConfigurationNode node) {
		return TeleportModuleLocation.fromData(TeleportLocationData.read(node), this.game);
	}

	private void keepUnloaded(final ConfigurationNode node, final String reason, final String... path) {
		this.logger.warn("Can't use '{}', but keeping it in the file: {}", String.join("/", path), reason);
		this.unloadedEntries.node((Object[]) path).from(node);
	}

	@Override
	protected void writeData(final ConfigurationNode root) throws IOException {
		root.mergeFrom(this.unloadedEntries);

		for (final var preset : this.teleportPresets.entrySet()) {
			preset.getValue().toData().write(root.node(PRESETS, preset.getKey()));
		}
		for (final var player : this.playerNames.entrySet()) {
			root.node(PLAYERS, player.getKey().toString(), NAME).set(player.getValue());
		}
		for (final var player : this.playerLocations.entrySet()) {
			for (final var location : player.getValue().entrySet()) {
				location.getValue().toData().write(root.node(PLAYERS, player.getKey().toString(), location.getKey()));
			}
		}
	}

	public boolean removeUnloadedPreset(final String name) {
		final ConfigurationNode preset = this.unloadedEntries.node(PRESETS, name);
		final boolean found = !preset.virtual();
		preset.raw(null);
		return found;
	}

	public Set<String> getUnloadedPresetNames() {
		final Set<String> names = new HashSet<>();
		for (final Object name : this.unloadedEntries.node(PRESETS).childrenMap().keySet()) {
			names.add(name.toString());
		}
		return names;
	}

	// If saving fails it is only logged, because the player didn't ask for this
	public void savePlayerSpecialLocation(final ServerPlayer player, final String type) {
		final UUID playerId = player.uniqueId();
		this.unloadedEntries.node(PLAYERS, playerId.toString(), type).raw(null);
		this.unloadedEntries.node(PLAYERS, playerId.toString(), NAME).raw(null);
		this.playerNames.put(playerId, player.name());
		this.setPlayerLocation(playerId, type, TeleportModuleLocation.ofPlayer(player));
		this.saveData();
	}

	private void setPlayerLocation(final UUID playerId, final String type, final TeleportModuleLocation location) {
		this.playerLocations.computeIfAbsent(playerId, id -> new HashMap<>()).put(type, location);
	}

	/** Returns null if the player has no such location. */
	public TeleportModuleLocation getPlayerSpecialLocation(final UUID playerId, final String type) {
		return this.playerLocations.getOrDefault(playerId, Map.of()).get(type);
	}

	public void teleportPlayer(final ServerPlayer player, final TeleportModuleLocation target) {
		this.savePlayerSpecialLocation(player, "last");
		player.setLocationAndRotation(target.location(), target.rotation());
	}
}
