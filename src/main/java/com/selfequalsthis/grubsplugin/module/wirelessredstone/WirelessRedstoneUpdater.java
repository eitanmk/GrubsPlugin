package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.apache.logging.log4j.Logger;
import org.spongepowered.api.block.BlockState;
import org.spongepowered.api.entity.Item;
import org.spongepowered.api.registry.RegistryTypes;
import org.spongepowered.api.scheduler.ScheduledTask;
import org.spongepowered.api.scheduler.Task;
import org.spongepowered.api.util.Ticks;
import org.spongepowered.api.world.server.ServerLocation;
import org.spongepowered.plugin.PluginContainer;

import com.selfequalsthis.grubsplugin.module.wirelessredstone.ChannelNetwork.ChannelState;
import com.selfequalsthis.grubsplugin.module.wirelessredstone.ChannelNetwork.ReceiverBlock;

/**
 * Keeps the signs in the world and the channel network in step. Every tick, registers edited signs, reads
 * the transmitters and updates the channels that changed. Also checks every sign once a second, spread
 * over the ticks. When the network and the world disagree about a sign, the world wins.
 */
final class WirelessRedstoneUpdater {

	/** How many ticks it takes to check every sign once. */
	static final int CHECK_TICKS = 20;

	/** Does something with a sign that can fail without affecting the others. */
	@FunctionalInterface
	private interface SignAction {
		void run() throws IOException;
	}

	private record Failure(WirelessSign.Location location, String action) {
	}

	private final WirelessRedstoneModule module;
	private final Logger logger;

	private ScheduledTask task = null;
	private int tick = 0;

	// signs to register at the next check, with the player who edited them
	private final Map<WirelessSign.Location, Optional<UUID>> editedSigns = new LinkedHashMap<>();
	// receivers that dropped their torch, to check in the next tick
	private final Set<WirelessSign.Location> brokenTorches = new HashSet<>();
	private final Map<ChannelKey, ChannelState> lastStates = new HashMap<>();
	// whether each sign was a torch when it was last seen, to log what happened to it; has no entry until then
	private final Map<WirelessSign.Location, Boolean> lastSeenAsTorch = new HashMap<>();
	// errors that were already logged, so that they aren't repeated every time
	private final Set<Failure> failing = new HashSet<>();
	private boolean needsSaving = false;

	WirelessRedstoneUpdater(final WirelessRedstoneModule module) {
		this.module = module;
		this.logger = module.getLogger();
	}

	void start(final PluginContainer plugin) {
		this.editedSigns.clear();
		this.brokenTorches.clear();
		this.lastStates.clear();
		this.lastSeenAsTorch.clear();
		this.failing.clear();
		this.needsSaving = false;
		this.task = this.module.getGame().server().scheduler().submit(Task.builder()
				.plugin(plugin)
				.interval(Ticks.of(1))
				.execute(this::tick)
				.build());
	}

	void stop() {
		if (this.task != null) {
			this.task.cancel();
			this.task = null;
		}
	}

	/** Notes that the front of a sign is being edited. The player can be null. */
	void signEdited(final WirelessSign.Location location, final UUID playerId) {
		this.editedSigns.put(location, Optional.ofNullable(playerId));
	}

	/** Whether a receiver was a torch when it was last seen. Empty if it hasn't been seen since the module started. */
	Optional<Boolean> lastSeenAsTorch(final WirelessSign.Location location) {
		return Optional.ofNullable(this.lastSeenAsTorch.get(location));
	}

	/** Turns the item into a blank sign if it is the torch of a receiver that was just broken. */
	void itemSpawned(final Item item) {
		if (!WirelessBlocks.isTorchItem(item)) {
			return;
		}
		// blocks drop their items inside the space they were in
		final WirelessSign.Location location = WirelessBlocks.position(item.serverLocation());
		final Optional<WirelessSign> sign = this.network().sign(location);
		if (sign.isEmpty() || !sign.get().role().isReceiver() || Boolean.FALSE.equals(this.lastSeenAsTorch.get(location))) {
			return;
		}
		this.attempt("change the item dropped by", location, () -> {
			final BlockState block = this.module.savedSigns().block(sign.get()).state();
			// otherwise it was thrown there, or dropped by something else
			if (!WirelessBlocks.isTorchOf(item.serverLocation().block(), block)) {
				WirelessBlocks.turnIntoBlankSign(item, block);
				this.brokenTorches.add(location); // so that another torch there doesn't become a sign too
			}
		});
	}

	void tick() {
		this.registerEditedSigns();

		// All transmitters before any receiver, because receivers can power transmitters
		for (final WirelessSign sign : List.copyOf(this.network().signs())) {
			if (sign.role() == SignRole.TRANSMITTER) {
				this.attempt("read", sign.location(), () -> WirelessBlocks.ifLoaded(sign.location()).ifPresent(location ->
						this.network().setPowered(sign.location(), WirelessBlocks.isPowered(location))));
			}
		}

		this.updateChangedChannels();

		for (final WirelessSign.Location location : List.copyOf(this.brokenTorches)) {
			this.attempt("check", location, () -> this.check(location));
		}
		this.brokenTorches.clear();

		for (final WirelessSign.Location location : this.network().signsToCheck(this.tick)) {
			this.attempt("check", location, () -> this.check(location));
		}
		this.tick = (this.tick + 1) % CHECK_TICKS;

		if (this.needsSaving) {
			// if this fails, the changes are saved with the next ones, or when the module stops
			this.needsSaving = false;
			this.module.saveData();
		}
	}

	/**
	 * Turns every loaded receiver back into a sign, without changing the network.
	 *
	 * @throws IllegalStateException if that failed for some of them
	 */
	void restoreSigns() {
		int failed = 0;
		for (final WirelessSign sign : this.network().signs()) {
			if (!sign.role().isReceiver()) {
				continue;
			}
			try {
				final Optional<ServerLocation> location = WirelessBlocks.ifLoaded(sign.location());
				if (location.isPresent() && this.isTorchOf(location.get().block(), sign)) {
					this.showSign(sign);
				}
			} catch (final IOException | RuntimeException e) {
				failed++;
				this.logger.error("Failed to turn {} back into a sign.", describe(sign), e);
			}
		}
		if (failed > 0) {
			throw new IllegalStateException(failed + " receivers could not be turned back into signs");
		}
	}

	private ChannelNetwork network() {
		return this.module.network();
	}

	private void attempt(final String name, final WirelessSign.Location location, final SignAction action) {
		final Failure failure = new Failure(location, name);
		try {
			action.run();
			this.failing.remove(failure);
		} catch (final IOException | RuntimeException e) {
			if (this.failing.add(failure)) {
				this.logger.error("Failed to {} the sign at {}. Not logging this again until it works.",
						name, describe(location), e);
			}
		}
	}

	private void registerEditedSigns() {
		for (final var edited : List.copyOf(this.editedSigns.entrySet())) {
			final WirelessSign.Location location = edited.getKey();
			final Optional<ServerLocation> block = WirelessBlocks.ifLoaded(location);
			if (block.isEmpty()) {
				continue; // try again once it's loaded
			}
			this.editedSigns.remove(location);
			try {
				this.register(location, block.get(), edited.getValue());
			} catch (final IOException | RuntimeException e) {
				this.logger.error("Failed to register the sign at {}.", describe(location), e);
				this.unregister(location, "it could not be registered again after an edit");
				this.tell(edited.getValue(), "This wireless redstone sign doesn't work because of an error.");
			}
		}
	}

	private void register(final WirelessSign.Location location, final ServerLocation block,
			final Optional<UUID> playerId) throws IOException {
		if (!WirelessBlocks.isSign(block.block())) {
			return; // hanging signs, or it's gone already; the check handles it if it was registered
		}

		final Optional<SignLabel> label;
		try {
			label = WirelessBlocks.readLabel(block);
		} catch (final IllegalArgumentException e) {
			this.logger.info("Refused the sign at {}, edited by {}: {}", describe(location),
					playerId.flatMap(id -> this.module.getGame().server().player(id))
							.map(player -> player.name()).orElse("an unknown player"), e.getMessage());
			this.unregister(location, "its new text isn't allowed");
			this.tell(playerId, "This wireless redstone sign doesn't work: " + e.getMessage());
			return;
		}
		if (label.isEmpty()) {
			this.unregister(location, "its new text has nothing to do with wireless redstone");
			return;
		}

		final Component typedLine = WirelessBlocks.firstLine(block);
		WirelessBlocks.setFirstLine(block, Component.text(label.get().role().label()));
		final WirelessSign sign = new WirelessSign(location, label.get(), WirelessBlocks.saveSign(block));
		this.network().put(sign);
		this.lastSeenAsTorch.put(location, false);
		if (!this.module.saveData()) {
			// A crash could lose the sign while it's a torch. Don't put back an entry it replaced, which has the old
			// text. That one is still in the file, so after a restart the check finds the new text.
			this.unregister(location, "it could not be saved");
			this.needsSaving = false; // it just failed, so don't try again right away
			WirelessBlocks.setFirstLine(block, typedLine);
			this.tell(playerId, "This wireless redstone sign doesn't work, because it could not be saved.");
			return;
		}
		this.needsSaving = false;
		this.logger.info("Registered {}.", describe(sign));
		// a new receiver on an existing channel would otherwise wait for its turn
		this.lastStates.remove(sign.channel());
	}

	private void updateChangedChannels() {
		final List<ChannelKey> changed = new ArrayList<>();
		this.lastStates.keySet().retainAll(this.network().channels());
		for (final ChannelKey channel : this.network().channels()) {
			final ChannelState state = this.network().state(channel);
			if (this.lastStates.put(channel, state) != state) {
				changed.add(channel);
			}
		}
		for (final ChannelKey channel : changed) {
			for (final WirelessSign sign : this.network().signs(channel)) {
				if (sign.role().isReceiver()) {
					this.attempt("check", sign.location(), () -> this.check(sign.location()));
				}
			}
		}
	}

	// Compares a sign with the world, and makes a receiver match its channel
	private void check(final WirelessSign.Location location) throws IOException {
		final Optional<ServerLocation> loaded = WirelessBlocks.ifLoaded(location);
		final Optional<WirelessSign> registered = this.network().sign(location);
		if (loaded.isEmpty() || registered.isEmpty()) {
			return;
		}
		final ServerLocation block = loaded.get();

		if (WirelessBlocks.isSign(block.block())) {
			this.lastSeenAsTorch.put(location, false);
			final Optional<WirelessSign> sign = this.refresh(registered.get(), block);
			if (sign.isPresent() && sign.get().role().isReceiver()
					&& this.network().expectedBlock(sign.get()) == ReceiverBlock.TORCH) {
				this.lastSeenAsTorch.put(location, true); // first, in case the torch falls off at once
				if (!WirelessBlocks.showTorch(block)) {
					throw new IOException("The sign could not be replaced with a torch");
				}
			}
		} else if (registered.get().role().isReceiver() && this.isTorchOf(block.block(), registered.get())) {
			this.lastSeenAsTorch.put(location, true);
			if (this.network().expectedBlock(registered.get()) == ReceiverBlock.SIGN) {
				this.showSign(registered.get());
				this.lastSeenAsTorch.put(location, false);
			}
		} else {
			this.unregister(location, "found " + block.block().type().key(RegistryTypes.BLOCK_TYPE).asString() + " there instead");
		}
	}

	// Takes over changes that were made without editing the text, such as dye, or while the module was off.
	// Empty if it isn't a wireless redstone sign anymore.
	private Optional<WirelessSign> refresh(final WirelessSign sign, final ServerLocation block) throws IOException {
		Optional<SignLabel> label;
		try {
			label = WirelessBlocks.readLabel(block);
		} catch (final IllegalArgumentException e) {
			label = Optional.empty();
		}
		if (label.isEmpty()) {
			this.unregister(sign.location(), "its text was changed");
			return Optional.empty();
		}

		WirelessBlocks.setFirstLine(block, Component.text(label.get().role().label()));
		final String saved = WirelessBlocks.saveSign(block);
		if (label.get().equals(sign.label()) && this.module.savedSigns().isSame(sign, saved)) {
			return Optional.of(sign);
		}
		final WirelessSign changed = new WirelessSign(sign.location(), label.get(), saved);
		this.network().put(changed);
		this.needsSaving = true;
		this.logger.debug("Updated {}.", describe(changed));
		return Optional.of(changed);
	}

	private void unregister(final WirelessSign.Location location, final String reason) {
		final Optional<WirelessSign> sign = this.network().remove(location);
		final Boolean wasTorch = this.lastSeenAsTorch.remove(location);
		this.module.savedSigns().remove(location);
		this.failing.removeIf(failure -> failure.location().equals(location));
		if (sign.isEmpty()) {
			return;
		}
		this.needsSaving = true;
		if (wasTorch == null) {
			this.logger.warn("Unregistered {}, which had not been seen since the module started: {}.",
					describe(sign.get()), reason);
		} else if (wasTorch) {
			this.logger.warn("Unregistered {}, which was last a torch, so its sign is lost: {}.",
					describe(sign.get()), reason);
		} else {
			this.logger.info("Unregistered {}, which was last a sign: {}.", describe(sign.get()), reason);
		}
	}

	private void tell(final Optional<UUID> playerId, final String message) {
		playerId.flatMap(id -> this.module.getGame().server().player(id))
				.ifPresent(player -> player.sendMessage(Component.text(message, NamedTextColor.RED)));
	}

	private boolean isTorchOf(final BlockState block, final WirelessSign sign) throws IOException {
		return WirelessBlocks.isTorchOf(block, this.module.savedSigns().block(sign).state());
	}

	private void showSign(final WirelessSign sign) throws IOException {
		if (!WirelessBlocks.showSign(this.module.savedSigns().block(sign))) {
			throw new IOException("The torch could not be replaced with the sign");
		}
	}

	private static String describe(final WirelessSign sign) {
		return sign.role().savedName() + " on channel '" + sign.label().channel() + "' at " + describe(sign.location());
	}

	private static String describe(final WirelessSign.Location location) {
		return location.world() + " " + location.position();
	}
}
