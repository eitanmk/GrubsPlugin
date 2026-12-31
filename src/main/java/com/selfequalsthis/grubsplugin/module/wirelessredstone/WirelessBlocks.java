package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import java.io.IOException;

import org.spongepowered.api.block.BlockSnapshot;
import org.spongepowered.api.block.BlockState;
import org.spongepowered.api.block.BlockTypes;
import org.spongepowered.api.data.persistence.DataFormats;
import org.spongepowered.api.data.persistence.InvalidDataException;
import org.spongepowered.api.state.EnumStateProperties;
import org.spongepowered.api.state.StateProperty;
import org.spongepowered.api.tag.BlockTypeTags;
import org.spongepowered.api.world.BlockChangeFlags;
import org.spongepowered.api.world.server.ServerLocation;

/** Reads and changes the blocks of wireless redstone. Nothing else in the module touches blocks. */
final class WirelessBlocks {

	private WirelessBlocks() {
	}

	/** Whether this is a standing or wall sign. Hanging signs don't count. */
	static boolean isSign(final BlockState state) {
		return isStandingSign(state) || isWallSign(state);
	}

	/** Whether this is a torch that a receiver can turn into. It's unlit if the block it is attached to is powered. */
	static boolean isTorch(final BlockState state) {
		return state.type().equals(BlockTypes.REDSTONE_TORCH.get())
				|| state.type().equals(BlockTypes.REDSTONE_WALL_TORCH.get());
	}

	/** Returns the whole sign, including its text and location, as SNBT. */
	static String saveSign(final ServerLocation location) throws IOException {
		if (!isSign(location.block())) {
			throw new IllegalArgumentException("Not a sign: " + location.block().asString());
		}
		return DataFormats.SNBT.get().write(location.createSnapshot().toContainer());
	}

	/**
	 * Reads a sign returned by saveSign. Doesn't change the world.
	 *
	 * @throws IOException if it isn't a valid sign
	 */
	static BlockSnapshot loadSign(final String saved) throws IOException {
		final BlockSnapshot sign;
		try {
			sign = BlockSnapshot.builder().build(DataFormats.SNBT.get().read(saved))
					.orElseThrow(() -> new IOException("Incomplete sign"));
		} catch (final InvalidDataException e) {
			throw new IOException("Malformed sign", e);
		}
		if (!isSign(sign.state())) {
			throw new IOException("Not a sign: " + sign.state().asString());
		}
		return sign;
	}

	/** Replaces a sign with a redstone torch that is attached to the same block. The sign is lost unless it was saved. */
	static boolean showTorch(final ServerLocation location) {
		final BlockState sign = location.block();
		final BlockState torch;
		if (isWallSign(sign)) {
			// Sponge doesn't support Keys.DIRECTION on redstone wall torches
			torch = copyProperty(EnumStateProperties.property_HORIZONTAL_FACING(), sign,
					BlockTypes.REDSTONE_WALL_TORCH.get().defaultState());
		} else if (isStandingSign(sign)) {
			torch = BlockTypes.REDSTONE_TORCH.get().defaultState();
		} else {
			throw new IllegalArgumentException("Not a sign: " + sign.asString());
		}
		return location.setBlock(torch, BlockChangeFlags.DEFAULT_PLACEMENT);
	}

	/** Puts a sign back at its location, whatever block is there now. */
	static boolean showSign(final BlockSnapshot sign) {
		return sign.restore(true, BlockChangeFlags.DEFAULT_PLACEMENT);
	}

	private static <T extends Comparable<T>> BlockState copyProperty(final StateProperty<T> property,
			final BlockState from, final BlockState to) {
		return to.withStateProperty(property, from.stateProperty(property).orElseThrow()).orElseThrow();
	}

	private static boolean isStandingSign(final BlockState state) {
		return state.type().is(BlockTypeTags.STANDING_SIGNS);
	}

	private static boolean isWallSign(final BlockState state) {
		return state.type().is(BlockTypeTags.WALL_SIGNS);
	}
}
