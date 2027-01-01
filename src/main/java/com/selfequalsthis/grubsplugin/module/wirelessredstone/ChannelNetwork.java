package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * All registered signs and the state of their channels. Decides what every receiver should be, but doesn't
 * look at or change any blocks. A channel exists as long as it has signs.
 */
final class ChannelNetwork {

	enum ChannelState {
		ON,
		OFF,
		/** All receivers are signs, because of the mode or because there are no transmitters. */
		SIGNS,
		/** No transmitter is known to be on, but some haven't been read yet. */
		UNKNOWN
	}

	enum ReceiverBlock {
		SIGN,
		TORCH,
		/** Leave it as it is until the state of the channel is known. */
		UNCHANGED
	}

	private static final class Channel {
		private final Map<WirelessSign.Location, WirelessSign> signs = new LinkedHashMap<>();
		private ChannelMode mode = ChannelMode.AUTO;
	}

	private final Map<WirelessSign.Location, WirelessSign> signs = new LinkedHashMap<>();
	private final Map<ChannelKey, Channel> channels = new LinkedHashMap<>();
	// the last known power of each transmitter; it has no entry until it is read for the first time
	private final Map<WirelessSign.Location, Boolean> power = new HashMap<>();
	private final CheckSchedule checks = new CheckSchedule(WirelessRedstoneUpdater.CHECK_TICKS);

	/** Adds a sign, replacing the one that was at its location. */
	void put(final WirelessSign sign) {
		final WirelessSign old = this.signs.put(sign.location(), sign);
		this.checks.add(sign.location());
		if (old != null && !old.channel().equals(sign.channel())) {
			this.removeFromChannel(old);
		}
		if (sign.role() != SignRole.TRANSMITTER) {
			this.power.remove(sign.location());
		}
		this.channels.computeIfAbsent(sign.channel(), key -> new Channel()).signs.put(sign.location(), sign);
	}

	/** Removes the sign at a location, if there is one, and returns it. */
	Optional<WirelessSign> remove(final WirelessSign.Location location) {
		final WirelessSign sign = this.signs.remove(location);
		if (sign != null) {
			this.power.remove(location);
			this.checks.remove(location);
			this.removeFromChannel(sign);
		}
		return Optional.ofNullable(sign);
	}

	// Without its last sign, the channel is gone, and so is its mode
	private void removeFromChannel(final WirelessSign sign) {
		final Channel channel = this.channels.get(sign.channel());
		channel.signs.remove(sign.location());
		if (channel.signs.isEmpty()) {
			this.channels.remove(sign.channel());
		}
	}

	Optional<WirelessSign> sign(final WirelessSign.Location location) {
		return Optional.ofNullable(this.signs.get(location));
	}

	Collection<WirelessSign> signs() {
		return Collections.unmodifiableCollection(this.signs.values());
	}

	/** The signs to compare with the world in this tick, from 0 to CHECK_TICKS - 1. */
	List<WirelessSign.Location> signsToCheck(final int tick) {
		return this.checks.at(tick);
	}

	Set<ChannelKey> channels() {
		return Collections.unmodifiableSet(this.channels.keySet());
	}

	/** The signs on a channel, which are none if it doesn't exist. */
	List<WirelessSign> signs(final ChannelKey key) {
		final Channel channel = this.channels.get(key);
		return channel == null ? List.of() : List.copyOf(channel.signs.values());
	}

	/** @throws IllegalArgumentException if there is no transmitter at the location */
	void setPowered(final WirelessSign.Location transmitter, final boolean powered) {
		final WirelessSign sign = this.signs.get(transmitter);
		if (sign == null || sign.role() != SignRole.TRANSMITTER) {
			throw new IllegalArgumentException("No transmitter at " + transmitter);
		}
		this.power.put(transmitter, powered);
	}

	/** The last known power of a transmitter. Empty if it hasn't been read yet. */
	Optional<Boolean> power(final WirelessSign.Location transmitter) {
		return Optional.ofNullable(this.power.get(transmitter));
	}

	/** AUTO if the channel doesn't exist. */
	ChannelMode mode(final ChannelKey key) {
		final Channel channel = this.channels.get(key);
		return channel == null ? ChannelMode.AUTO : channel.mode;
	}

	/** @throws IllegalArgumentException if the channel doesn't exist */
	void setMode(final ChannelKey key, final ChannelMode mode) {
		final Channel channel = this.channels.get(key);
		if (channel == null) {
			throw new IllegalArgumentException("No channel " + key);
		}
		channel.mode = mode;
	}

	ChannelState state(final ChannelKey key) {
		return switch (this.mode(key)) {
			case ON -> ChannelState.ON;
			case OFF -> ChannelState.OFF;
			case SIGNS -> ChannelState.SIGNS;
			case AUTO -> this.transmittedState(key);
		};
	}

	private ChannelState transmittedState(final ChannelKey key) {
		final Channel channel = this.channels.get(key);
		ChannelState state = ChannelState.SIGNS;
		if (channel != null) {
			for (final WirelessSign sign : channel.signs.values()) {
				if (sign.role() != SignRole.TRANSMITTER) {
					continue;
				}
				final Boolean powered = this.power.get(sign.location());
				if (Boolean.TRUE.equals(powered)) {
					return ChannelState.ON;
				}
				if (powered == null) {
					state = ChannelState.UNKNOWN;
				} else if (state == ChannelState.SIGNS) {
					state = ChannelState.OFF;
				}
			}
		}
		return state;
	}

	/**
	 * What a receiver should be now.
	 *
	 * @throws IllegalArgumentException if the sign is a transmitter
	 */
	ReceiverBlock expectedBlock(final WirelessSign receiver) {
		if (!receiver.role().isReceiver()) {
			throw new IllegalArgumentException("Not a receiver: " + receiver.location());
		}
		final boolean inverted = receiver.role() == SignRole.INVERTED_RECEIVER;
		return switch (this.state(receiver.channel())) {
			case ON -> inverted ? ReceiverBlock.SIGN : ReceiverBlock.TORCH;
			case OFF -> inverted ? ReceiverBlock.TORCH : ReceiverBlock.SIGN;
			case SIGNS -> ReceiverBlock.SIGN;
			case UNKNOWN -> ReceiverBlock.UNCHANGED;
		};
	}
}
