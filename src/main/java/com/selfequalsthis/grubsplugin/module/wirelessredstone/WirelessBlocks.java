package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.spongepowered.api.ResourceKey;
import org.spongepowered.api.Sponge;
import org.spongepowered.api.block.BlockSnapshot;
import org.spongepowered.api.block.BlockState;
import org.spongepowered.api.block.BlockTypes;
import org.spongepowered.api.data.Keys;
import org.spongepowered.api.data.persistence.DataContainer;
import org.spongepowered.api.data.persistence.DataFormats;
import org.spongepowered.api.data.persistence.DataQuery;
import org.spongepowered.api.data.persistence.InvalidDataException;
import org.spongepowered.api.entity.Item;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.item.ItemTypes;
import org.spongepowered.api.item.inventory.ItemStack;
import org.spongepowered.api.item.inventory.ItemStackSnapshot;
import org.spongepowered.api.state.EnumStateProperties;
import org.spongepowered.api.state.StateProperty;
import org.spongepowered.api.tag.BlockTypeTags;
import org.spongepowered.api.util.blockray.RayTrace;
import org.spongepowered.api.world.BlockChangeFlags;
import org.spongepowered.api.world.server.ServerLocation;
import org.spongepowered.api.world.server.ServerWorld;

/** Reads and changes the blocks of wireless redstone. Nothing else in the module touches blocks. */
final class WirelessBlocks {

	// How far away reading the power of a block looks at others. Reading one in an unloaded chunk would load it.
	private static final int POWER_DISTANCE = 2;

	private static final int LOOK_DISTANCE = 10;

	private static final DataQuery SPONGE_DATA = DataQuery.of("UnsafeData", "sponge-data");

	private WirelessBlocks() {
	}

	static WirelessSign.Location position(final ServerLocation location) {
		return new WirelessSign.Location(location.worldKey().asString(),
				location.blockX(), location.blockY(), location.blockZ());
	}

	/** Finds the block if it and the blocks that can power it are in loaded chunks. Never loads a chunk. */
	static Optional<ServerLocation> ifLoaded(final WirelessSign.Location location) {
		final ServerWorld world = Sponge.server().worldManager()
				.world(ResourceKey.resolve(location.world())).orElse(null);
		if (world == null) {
			return Optional.empty();
		}
		// a chunk is wider than this, so checking the corners is enough
		for (final int x : new int[] {location.x() - POWER_DISTANCE, location.x() + POWER_DISTANCE}) {
			for (final int z : new int[] {location.z() - POWER_DISTANCE, location.z() + POWER_DISTANCE}) {
				if (!world.isChunkLoadedAtBlock(x, location.y(), z, false)) {
					return Optional.empty();
				}
			}
		}
		return Optional.of(ServerLocation.of(world, location.x(), location.y(), location.z()));
	}

	/**
	 * Finds the sign or the registered block a player is looking at. The line of sight passes through other
	 * blocks that don't block movement, such as water and redstone. Sponge treats every block as a full cube here,
	 * and counts pressure plates as blocking movement.
	 */
	static Optional<WirelessSign.Location> lookedAt(final ServerPlayer player, final Predicate<WirelessSign.Location> registered) {
		return RayTrace.block()
				.sourceEyePosition(player)
				.direction(player)
				.limit(LOOK_DISTANCE)
				.select(block -> isSign(block.blockState()) || registered.test(position(block.serverLocation())))
				.continueWhileBlock(block -> block.blockState().get(Keys.IS_PASSABLE).orElse(false))
				.execute()
				.map(hit -> position(hit.selectedObject().serverLocation()));
	}

	/** Whether the block or one of its neighbors is powered, as for a lamp. */
	static boolean isPowered(final ServerLocation location) {
		return location.get(Keys.IS_INDIRECTLY_POWERED).orElse(false);
	}

	/**
	 * Reads the front of a sign. Empty if it has nothing to do with wireless redstone.
	 *
	 * @throws IllegalArgumentException if it does, but the channel name isn't allowed; the message is meant for players
	 */
	static Optional<SignLabel> readLabel(final ServerLocation sign) {
		final List<Component> lines = frontLines(sign);
		return SignLabel.read(plainText(lines.get(0)), plainText(lines.get(1)));
	}

	static Component firstLine(final ServerLocation sign) {
		return frontLines(sign).get(0);
	}

	/** Changes the first line on the front of a sign, and nothing else. */
	static void setFirstLine(final ServerLocation sign, final Component line) {
		final List<Component> lines = new ArrayList<>(frontLines(sign));
		if (!lines.get(0).equals(line)) {
			lines.set(0, line);
			sign.blockEntity().orElseThrow().offer(Keys.SIGN_LINES, lines);
		}
	}

	private static List<Component> frontLines(final ServerLocation sign) {
		return sign.blockEntity().orElseThrow().require(Keys.SIGN_LINES);
	}

	private static String plainText(final Component line) {
		return PlainTextComponentSerializer.plainText().serialize(line);
	}

	/** Whether this is a standing or wall sign. Hanging signs don't count. */
	static boolean isSign(final BlockState state) {
		return isStandingSign(state) || isWallSign(state);
	}

	/** Whether this is the torch that a sign turns into. It's unlit if the block it is attached to is powered. */
	static boolean isTorchOf(final BlockState state, final BlockState sign) {
		final BlockState torch = torchFor(sign);
		return state.type().equals(torch.type())
				&& state.stateProperty(EnumStateProperties.property_HORIZONTAL_FACING())
						.equals(torch.stateProperty(EnumStateProperties.property_HORIZONTAL_FACING()));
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

	/**
	 * Whether two signs returned by loadSign are the same. It doesn't matter which players Sponge says
	 * placed or last affected the sign.
	 */
	static boolean isSameSign(final BlockSnapshot sign, final BlockSnapshot other) {
		return withoutPlayers(sign).equals(withoutPlayers(other));
	}

	private static DataContainer withoutPlayers(final BlockSnapshot sign) {
		final DataContainer data = sign.toContainer();
		data.remove(SPONGE_DATA.then("sponge").then("creator_tracked"));
		// without players, Sponge doesn't write these at all
		for (final DataQuery parent : List.of(SPONGE_DATA.then("sponge"), SPONGE_DATA)) {
			if (data.getView(parent).filter(view -> view.keys(false).isEmpty()).isPresent()) {
				data.remove(parent);
			}
		}
		return data;
	}

	/** Replaces a sign with a redstone torch that is attached to the same block. The sign is lost unless it was saved. */
	static boolean showTorch(final ServerLocation location) {
		return location.setBlock(torchFor(location.block()), BlockChangeFlags.DEFAULT_PLACEMENT);
	}

	private static BlockState torchFor(final BlockState sign) {
		if (isWallSign(sign)) {
			// Sponge doesn't support Keys.DIRECTION on redstone wall torches
			return copyProperty(EnumStateProperties.property_HORIZONTAL_FACING(), sign,
					BlockTypes.REDSTONE_WALL_TORCH.get().defaultState());
		}
		if (isStandingSign(sign)) {
			return BlockTypes.REDSTONE_TORCH.get().defaultState();
		}
		throw new IllegalArgumentException("Not a sign: " + sign.asString());
	}

	static boolean isTorchItem(final Item item) {
		return item.item().get().type().equals(ItemTypes.REDSTONE_TORCH.get());
	}

	/** Turns a dropped item into blank signs of the same wood. */
	static void turnIntoBlankSign(final Item item, final BlockState sign) {
		final ItemStackSnapshot blank = ItemStack.of(sign.type().item().orElseThrow(), item.item().get().quantity()).asImmutable();
		if (!item.offer(Keys.ITEM_STACK_SNAPSHOT, blank).isSuccessful()) {
			throw new IllegalStateException("The dropped item could not be changed");
		}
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
