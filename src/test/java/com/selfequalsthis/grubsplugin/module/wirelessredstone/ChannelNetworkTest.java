package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.selfequalsthis.grubsplugin.module.wirelessredstone.ChannelNetwork.ChannelState;
import com.selfequalsthis.grubsplugin.module.wirelessredstone.ChannelNetwork.ReceiverBlock;

class ChannelNetworkTest {

	private static final String WORLD = "minecraft:overworld";
	private static final ChannelKey DOOR = new ChannelKey(WORLD, "door");
	private static final ChannelKey GATE = new ChannelKey(WORLD, "gate");

	private final ChannelNetwork network = new ChannelNetwork();
	private final WirelessSign receiver = sign(1, SignRole.RECEIVER, "door");
	private final WirelessSign inverted = sign(2, SignRole.INVERTED_RECEIVER, "door");
	private final WirelessSign first = sign(3, SignRole.TRANSMITTER, "door");
	private final WirelessSign second = sign(4, SignRole.TRANSMITTER, "door");

	@Test
	void receiversAreSignsWithoutTransmitters() {
		this.put(this.receiver, this.inverted);
		this.assertDoor(ChannelState.SIGNS, ReceiverBlock.SIGN, ReceiverBlock.SIGN);
	}

	@Test
	void anyPoweredTransmitterTurnsChannelOn() {
		this.put(this.receiver, this.inverted, this.first, this.second);
		this.power(this.first, false);
		this.power(this.second, false);
		this.assertDoor(ChannelState.OFF, ReceiverBlock.SIGN, ReceiverBlock.TORCH);

		this.power(this.second, true);
		this.assertDoor(ChannelState.ON, ReceiverBlock.TORCH, ReceiverBlock.SIGN);
		this.power(this.first, true);
		this.power(this.second, false);
		this.assertDoor(ChannelState.ON, ReceiverBlock.TORCH, ReceiverBlock.SIGN);
		this.power(this.first, false);
		this.assertDoor(ChannelState.OFF, ReceiverBlock.SIGN, ReceiverBlock.TORCH);
	}

	@Test
	void leavesReceiversAloneWhileUnreadTransmittersCouldBeOn() {
		this.put(this.receiver, this.inverted, this.first, this.second);
		this.assertDoor(ChannelState.UNKNOWN, ReceiverBlock.UNCHANGED, ReceiverBlock.UNCHANGED);

		// whichever of the two is read first
		this.power(this.first, false);
		this.assertDoor(ChannelState.UNKNOWN, ReceiverBlock.UNCHANGED, ReceiverBlock.UNCHANGED);
		this.network.remove(this.first.location());
		this.put(this.first);
		this.power(this.second, false);
		this.assertDoor(ChannelState.UNKNOWN, ReceiverBlock.UNCHANGED, ReceiverBlock.UNCHANGED);

		// one that is on settles it, whatever the other one is
		this.power(this.second, true);
		this.assertDoor(ChannelState.ON, ReceiverBlock.TORCH, ReceiverBlock.SIGN);
	}

	@Test
	void removingTheOnlyPoweredTransmitterTurnsChannelOff() {
		this.put(this.receiver, this.inverted, this.first, this.second);
		this.power(this.first, true);
		this.power(this.second, false);

		assertEquals(Optional.of(this.first), this.network.remove(this.first.location()));
		this.assertDoor(ChannelState.OFF, ReceiverBlock.SIGN, ReceiverBlock.TORCH);
		this.network.remove(this.second.location());
		this.assertDoor(ChannelState.SIGNS, ReceiverBlock.SIGN, ReceiverBlock.SIGN);
	}

	@Test
	void modeOverridesTransmitters() {
		this.put(this.receiver, this.inverted, this.first);
		this.power(this.first, true);

		this.network.setMode(DOOR, ChannelMode.OFF);
		this.assertDoor(ChannelState.OFF, ReceiverBlock.SIGN, ReceiverBlock.TORCH);
		this.network.setMode(DOOR, ChannelMode.SIGNS);
		this.assertDoor(ChannelState.SIGNS, ReceiverBlock.SIGN, ReceiverBlock.SIGN);
		this.power(this.first, false);
		this.network.setMode(DOOR, ChannelMode.ON);
		this.assertDoor(ChannelState.ON, ReceiverBlock.TORCH, ReceiverBlock.SIGN);

		// changes made in the meantime are not lost
		this.network.setMode(DOOR, ChannelMode.AUTO);
		this.assertDoor(ChannelState.OFF, ReceiverBlock.SIGN, ReceiverBlock.TORCH);
	}

	@Test
	void modeWorksWithoutTransmittersAndWhileUnknown() {
		this.put(this.receiver, this.inverted);
		this.network.setMode(DOOR, ChannelMode.ON);
		this.assertDoor(ChannelState.ON, ReceiverBlock.TORCH, ReceiverBlock.SIGN);
		this.put(this.first);
		this.network.setMode(DOOR, ChannelMode.SIGNS);
		this.assertDoor(ChannelState.SIGNS, ReceiverBlock.SIGN, ReceiverBlock.SIGN);
	}

	@Test
	void editingSignMovesItToItsNewChannel() {
		this.put(this.receiver, this.first);
		this.power(this.first, true);

		final WirelessSign moved = sign(3, SignRole.TRANSMITTER, "gate");
		this.put(moved);
		assertEquals(List.of(this.receiver), this.network.signs(DOOR));
		assertEquals(List.of(moved), this.network.signs(GATE));
		assertEquals(Set.of(this.receiver, moved), Set.copyOf(this.network.signs()));
		assertEquals(ReceiverBlock.SIGN, this.network.expectedBlock(this.receiver));
	}

	@Test
	void editingSignChangesItsRole() {
		this.put(this.receiver, this.first);
		this.power(this.first, true);

		this.put(sign(3, SignRole.RECEIVER, "door"));
		assertEquals(ChannelState.SIGNS, this.network.state(DOOR));
		assertThrows(IllegalArgumentException.class, () -> this.power(this.first, true));
		// its old power must not come back with it
		this.put(this.first);
		assertEquals(ChannelState.UNKNOWN, this.network.state(DOOR));
	}

	@Test
	void editingTheOnlySignKeepsTheMode() {
		this.put(this.receiver);
		this.network.setMode(DOOR, ChannelMode.SIGNS);
		this.put(sign(1, SignRole.INVERTED_RECEIVER, "DOOR"));
		assertEquals(ChannelMode.SIGNS, this.network.mode(DOOR));
	}

	@Test
	void channelIsGoneWithItsLastSign() {
		this.put(this.receiver, this.first);
		this.network.setMode(DOOR, ChannelMode.ON);
		this.network.remove(this.receiver.location());
		assertEquals(Set.of(DOOR), this.network.channels());
		this.network.remove(this.first.location());
		assertTrue(this.network.channels().isEmpty());
		assertTrue(this.network.signs().isEmpty());
		assertThrows(IllegalArgumentException.class, () -> this.network.setMode(DOOR, ChannelMode.ON));

		this.put(this.receiver, this.first);
		assertEquals(ChannelMode.AUTO, this.network.mode(DOOR));
		assertEquals(ChannelState.UNKNOWN, this.network.state(DOOR));
	}

	@Test
	void channelsAreSharedWhateverTheCaseButNotBetweenWorlds() {
		final WirelessSign shouting = sign(5, SignRole.RECEIVER, "DOOR");
		final WirelessSign nether = new WirelessSign(new WirelessSign.Location("minecraft:the_nether", 1, 64, 0),
				new SignLabel(SignRole.RECEIVER, "door"), "{}");
		this.put(this.receiver, shouting, nether, this.first);
		this.power(this.first, true);

		assertEquals(ReceiverBlock.TORCH, this.network.expectedBlock(this.receiver));
		assertEquals(ReceiverBlock.TORCH, this.network.expectedBlock(shouting));
		assertEquals(ReceiverBlock.SIGN, this.network.expectedBlock(nether));
	}

	@Test
	void findsAndRemovesByLocation() {
		this.put(this.receiver);
		assertEquals(Optional.of(this.receiver), this.network.sign(this.receiver.location()));
		assertEquals(Optional.empty(), this.network.sign(this.first.location()));
		assertEquals(Optional.empty(), this.network.remove(this.first.location()));
	}

	@Test
	void powerIsKnownOnceItWasRead() {
		this.put(this.first);
		assertEquals(Optional.empty(), this.network.power(this.first.location()));
		this.power(this.first, false);
		assertEquals(Optional.of(false), this.network.power(this.first.location()));
		this.power(this.first, true);
		assertEquals(Optional.of(true), this.network.power(this.first.location()));
	}

	@Test
	void rejectsPowerForReceiversAndBlocksForTransmitters() {
		this.put(this.receiver, this.first);
		assertThrows(IllegalArgumentException.class, () -> this.power(this.receiver, true));
		assertThrows(IllegalArgumentException.class, () -> this.network.expectedBlock(this.first));
	}

	private void assertDoor(final ChannelState state, final ReceiverBlock normal, final ReceiverBlock inverted) {
		assertEquals(state, this.network.state(DOOR));
		assertEquals(normal, this.network.expectedBlock(this.receiver));
		assertEquals(inverted, this.network.expectedBlock(this.inverted));
	}

	private void put(final WirelessSign... signs) {
		for (final WirelessSign sign : signs) {
			this.network.put(sign);
		}
	}

	private void power(final WirelessSign transmitter, final boolean powered) {
		this.network.setPowered(transmitter.location(), powered);
	}

	private static WirelessSign sign(final int x, final SignRole role, final String channel) {
		return new WirelessSign(new WirelessSign.Location(WORLD, x, 64, 0), new SignLabel(role, channel), "{}");
	}
}
