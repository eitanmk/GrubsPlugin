package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import java.io.IOException;

import org.spongepowered.api.Game;
import org.spongepowered.api.block.BlockSnapshot;
import org.spongepowered.configurate.BasicConfigurationNode;
import org.spongepowered.configurate.ConfigurationNode;

import com.selfequalsthis.grubsplugin.GrubsPlugin;
import com.selfequalsthis.grubsplugin.module.AbstractGrubsModule;

public class WirelessRedstoneModule extends AbstractGrubsModule {

	private static final String SIGNS = "signs";

	private ChannelNetwork network = new ChannelNetwork();
	private SavedSigns savedSigns = new SavedSigns();

	// Entries that can't be used. Laid out like the file, and saved with the rest.
	private ConfigurationNode unloadedEntries = BasicConfigurationNode.root();

	private final WirelessRedstoneUpdater updater;
	private final WirelessRedstoneEventListeners eventListeners;

	public WirelessRedstoneModule(final GrubsPlugin plugin, final Game game) {
		this(plugin, game, "wireless-redstone.conf");
	}

	// lets game tests use a file of their own
	WirelessRedstoneModule(final GrubsPlugin plugin, final Game game, final String fileName) {
		this.pluginRef = plugin;
		this.container = plugin.getContainer();
		this.game = game;

		this.initLogger(plugin, "WirelessRedstoneModule");
		this.useDataFile(fileName, 1, SIGNS);

		this.updater = new WirelessRedstoneUpdater(this);
		this.eventListeners = new WirelessRedstoneEventListeners(this.updater);
		this.commandHandlers = new WirelessRedstoneCommandHandlers(this);
	}

	ChannelNetwork network() {
		return this.network;
	}

	SavedSigns savedSigns() {
		return this.savedSigns;
	}

	WirelessRedstoneUpdater updater() {
		return this.updater;
	}

	@Override
	public void enable() {
		this.registerCommands(this.commandHandlers);
		this.registerEventHandlers(this.eventListeners);
		// last, because nothing would stop the updater if something after it failed
		this.updater.start(this.container);
	}

	@Override
	public void disable() {
		this.updater.stop();
		this.unregisterEventHandlers(this.eventListeners);
		this.unregisterCommands(this.commandHandlers);
	}

	// Not when the server stops, or every restart would switch redstone off and on again
	@Override
	public void beforeTurnedOff() {
		this.updater.restoreSigns();
	}

	@Override
	protected void readData(final ConfigurationNode root) {
		this.network = new ChannelNetwork();
		this.savedSigns = new SavedSigns();
		this.unloadedEntries = BasicConfigurationNode.root();

		for (final var world : root.node(SIGNS).childrenMap().entrySet()) {
			final String worldKey = world.getKey().toString();
			if (!world.getValue().isMap()) {
				this.keepUnloaded(world.getValue(), "not a section", SIGNS, worldKey);
				continue;
			}
			for (final var entry : world.getValue().childrenMap().entrySet()) {
				final String position = entry.getKey().toString();
				try {
					final WirelessSign sign = WirelessSign.read(worldKey, position, entry.getValue());
					this.checkBlock(sign);
					this.network.put(sign);
				} catch (final IOException | RuntimeException e) {
					this.keepUnloaded(entry.getValue(), e.getMessage(), SIGNS, worldKey, position);
				}
			}
		}

		this.logger.info("Loaded {} signs.", this.network.signs().size());
	}

	private void checkBlock(final WirelessSign sign) throws IOException {
		final BlockSnapshot block = this.savedSigns.block(sign);
		final WirelessSign.Location location = new WirelessSign.Location(block.world().asString(),
				block.position().x(), block.position().y(), block.position().z());
		// or the sign would be restored somewhere else
		if (!location.equals(sign.location())) {
			throw new IOException("its block belongs at " + location.world() + " " + location.position());
		}
	}

	private void keepUnloaded(final ConfigurationNode node, final String reason, final String... path) {
		this.logger.warn("Can't use '{}', but keeping it in the file: {}", String.join("/", path), reason);
		this.unloadedEntries.node((Object[]) path).from(node);
	}

	@Override
	protected void writeData(final ConfigurationNode root) throws IOException {
		root.mergeFrom(this.unloadedEntries);

		final ConfigurationNode signs = root.node(SIGNS);
		for (final WirelessSign sign : this.network.signs()) {
			// replaces an entry that couldn't be used
			signs.node(sign.location().world(), sign.location().position()).raw(null);
			sign.write(signs);
		}
	}
}
