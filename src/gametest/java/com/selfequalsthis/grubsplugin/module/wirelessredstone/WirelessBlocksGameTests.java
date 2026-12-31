package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.spongepowered.api.world.server.ServerLocation;
import org.spongepowered.api.world.server.ServerWorld;
import org.spongepowered.common.test.gametest.GameTest;
import org.spongepowered.common.test.gametest.GameTestAssertions;
import org.spongepowered.common.test.gametest.GameTestGroup;

import com.selfequalsthis.grubsplugin.util.DataFile;

// Tests that a sign survives being saved to a file, turned into a torch and restored from the file,
// and that the redstone around it notices.
@GameTestGroup("wireless_blocks")
public final class WirelessBlocksGameTests {

	private static final BlockPos RECEIVER = new BlockPos(1, 1, 1);

	// long enough for a lamp to turn off, which takes 4 ticks
	private static final int REDSTONE_DELAY = 8;

	@GameTest
	void wallSignsSurviveRoundTrip(final GameTestHelper helper) throws IOException {
		final List<BlockState> signs = dryStates(Blocks.OAK_WALL_SIGN);
		GameTestAssertions.assertValueEqual(helper, 4, signs.size(), "number of directions");
		assertSurviveRoundTrip(helper, signs);
		helper.succeed();
	}

	@GameTest
	void standingSignsSurviveRoundTrip(final GameTestHelper helper) throws IOException {
		final List<BlockState> signs = dryStates(Blocks.OAK_SIGN);
		GameTestAssertions.assertValueEqual(helper, 16, signs.size(), "number of rotations");
		assertSurviveRoundTrip(helper, signs);
		helper.succeed();
	}

	@GameTest
	void signsOfEveryWoodSurviveRoundTrip(final GameTestHelper helper) throws IOException {
		final List<BlockState> signs = new ArrayList<>();
		for (final Block block : BuiltInRegistries.BLOCK) {
			if (block instanceof StandingSignBlock || block instanceof WallSignBlock) {
				signs.add(block.defaultBlockState());
			}
		}
		GameTestAssertions.assertTrue(helper, signs.size() >= 24, "only found " + signs.size() + " kinds of signs");
		assertSurviveRoundTrip(helper, signs);
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	void redstoneReactsToWallReceiverFacingNorth(final GameTestHelper helper) {
		assertRedstoneReacts(helper, wallSign(Direction.NORTH), Direction.NORTH);
	}

	@GameTest(maxTicks = 100)
	void redstoneReactsToWallReceiverFacingEast(final GameTestHelper helper) {
		assertRedstoneReacts(helper, wallSign(Direction.EAST), Direction.EAST);
	}

	@GameTest(maxTicks = 100)
	void redstoneReactsToWallReceiverFacingSouth(final GameTestHelper helper) {
		assertRedstoneReacts(helper, wallSign(Direction.SOUTH), Direction.SOUTH);
	}

	@GameTest(maxTicks = 100)
	void redstoneReactsToWallReceiverFacingWest(final GameTestHelper helper) {
		assertRedstoneReacts(helper, wallSign(Direction.WEST), Direction.WEST);
	}

	@GameTest(maxTicks = 100)
	void redstoneReactsToStandingReceiver(final GameTestHelper helper) {
		assertRedstoneReacts(helper, Blocks.OAK_SIGN.defaultBlockState(), Direction.NORTH);
	}

	// All within one tick, one sign after the other in the same place
	private static void assertSurviveRoundTrip(final GameTestHelper helper, final List<BlockState> signs) throws IOException {
		helper.setBlock(RECEIVER.below(), Blocks.STONE);
		for (final Direction direction : Direction.Plane.HORIZONTAL) {
			helper.setBlock(RECEIVER.relative(direction), Blocks.STONE);
		}

		for (int i = 0; i < signs.size(); i++) {
			final BlockState state = signs.get(i);
			placeSign(helper, state, i % 2 == 0);
			final CompoundTag before = signData(helper);

			final String saved = throughFile(WirelessBlocks.saveSign(location(helper)));
			WirelessBlocks.showTorch(location(helper));
			assertTorchFor(helper, state);
			GameTestAssertions.assertTrue(helper, helper.getLevel().getBlockEntity(helper.absolutePos(RECEIVER)) == null,
					"the sign's data is still there after turning into a torch");

			WirelessBlocks.showSign(WirelessBlocks.loadSign(saved));
			GameTestAssertions.assertValueEqual(helper, state, helper.getBlockState(RECEIVER), "restored block");
			GameTestAssertions.assertValueEqual(helper, before, signData(helper), "restored data of " + state);
		}
		assertNothingDropped(helper);
	}

	// Two lamps and a note block: one lamp and the note block next to the receiver, and the other lamp on top of
	// the stone above it, which only a torch powers. Switches twice, to see that it also works after a restore.
	private static void assertRedstoneReacts(final GameTestHelper helper, final BlockState sign, final Direction front) {
		final boolean onWall = sign.getBlock() instanceof WallSignBlock;
		helper.setBlock(onWall ? RECEIVER.relative(front.getOpposite()) : RECEIVER.below(), Blocks.STONE);
		helper.setBlock(RECEIVER.above(), Blocks.STONE);
		helper.setBlock(RECEIVER.above(2), Blocks.REDSTONE_LAMP);
		helper.setBlock(RECEIVER.relative(front), Blocks.REDSTONE_LAMP);
		helper.setBlock(RECEIVER.relative(front.getClockWise()), Blocks.NOTE_BLOCK);
		placeSign(helper, sign, false);
		final CompoundTag before = signData(helper);
		final String saved;
		try {
			saved = WirelessBlocks.saveSign(location(helper));
		} catch (final IOException e) {
			throw new IllegalStateException(e);
		}

		helper.startSequence()
				.thenExecuteAfter(REDSTONE_DELAY, () -> assertPowered(helper, front, false, "at the start"))
				.thenExecute(() -> WirelessBlocks.showTorch(location(helper)))
				.thenExecuteAfter(REDSTONE_DELAY, () -> {
					assertTorchFor(helper, sign);
					assertPowered(helper, front, true, "after turning into a torch");
				})
				.thenExecute(() -> showSign(saved))
				.thenExecuteAfter(REDSTONE_DELAY, () -> assertPowered(helper, front, false, "after turning back into a sign"))
				.thenExecute(() -> WirelessBlocks.showTorch(location(helper)))
				.thenExecuteAfter(REDSTONE_DELAY, () -> assertPowered(helper, front, true, "after the second torch"))
				.thenExecute(() -> showSign(saved))
				.thenExecuteAfter(REDSTONE_DELAY, () -> {
					assertPowered(helper, front, false, "after the second sign");
					GameTestAssertions.assertValueEqual(helper, sign, helper.getBlockState(RECEIVER), "restored block");
					GameTestAssertions.assertValueEqual(helper, before, signData(helper), "restored data");
					assertNothingDropped(helper);
				})
				.thenSucceed();
	}

	private static void showSign(final String saved) {
		try {
			WirelessBlocks.showSign(WirelessBlocks.loadSign(saved));
		} catch (final IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void assertPowered(final GameTestHelper helper, final Direction front, final boolean expected, final String when) {
		// report all three at once, because which ones react says what went wrong
		final String actual = "lamp=" + helper.getBlockState(RECEIVER.relative(front)).getValue(BlockStateProperties.LIT)
				+ " note block=" + helper.getBlockState(RECEIVER.relative(front.getClockWise())).getValue(BlockStateProperties.POWERED)
				+ " lamp above=" + helper.getBlockState(RECEIVER.above(2)).getValue(BlockStateProperties.LIT);
		GameTestAssertions.assertValueEqual(helper,
				"lamp=" + expected + " note block=" + expected + " lamp above=" + expected, actual, "power " + when);
	}

	private static void assertTorchFor(final GameTestHelper helper, final BlockState sign) {
		final BlockState expected = sign.getBlock() instanceof WallSignBlock
				? Blocks.REDSTONE_WALL_TORCH.defaultBlockState()
						.setValue(BlockStateProperties.HORIZONTAL_FACING, sign.getValue(BlockStateProperties.HORIZONTAL_FACING))
				: Blocks.REDSTONE_TORCH.defaultBlockState();
		GameTestAssertions.assertValueEqual(helper, expected, helper.getBlockState(RECEIVER), "torch for " + sign);
	}

	private static void assertNothingDropped(final GameTestHelper helper) {
		GameTestAssertions.assertValueEqual(helper, 0, helper.getEntities(EntityType.ITEM, RECEIVER, 3).size(), "dropped items");
	}

	// Different text, dye and glow on each side, with formatting and characters that need escaping
	private static void placeSign(final GameTestHelper helper, final BlockState state, final boolean waxed) {
		helper.setBlock(RECEIVER, state);
		final SignBlockEntity sign = helper.getBlockEntity(RECEIVER, SignBlockEntity.class);
		sign.setText(new SignText()
				.setMessage(0, Component.literal("[WRr]"))
				.setMessage(1, Component.literal("a \"b\" 'c' \\ ${d} # é ☃"))
				.setMessage(2, Component.literal("bold").withStyle(ChatFormatting.BOLD, ChatFormatting.GOLD)
						.append(Component.literal(" plain").withStyle(ChatFormatting.RESET)))
				.setColor(DyeColor.LIME)
				.setHasGlowingText(true), true);
		sign.setText(new SignText()
				.setMessage(0, Component.literal("back"))
				.setMessage(3, Component.translatable("block.minecraft.stone"))
				.setColor(DyeColor.PURPLE), false);
		sign.setWaxed(waxed);
	}

	private static CompoundTag signData(final GameTestHelper helper) {
		return helper.getBlockEntity(RECEIVER, SignBlockEntity.class).saveWithFullMetadata(helper.getLevel().registryAccess());
	}

	private static String throughFile(final String saved) throws IOException {
		final Path folder = Files.createTempDirectory("wireless-blocks");
		final Path file = folder.resolve("signs.conf");
		try {
			final DataFile out = new DataFile(file, 1, "signs");
			out.load(root -> { });
			out.save(root -> root.node("signs", "test").set(saved));

			final String[] loaded = new String[1];
			new DataFile(file, 1, "signs").load(root -> loaded[0] = root.node("signs", "test").getString());
			return loaded[0];
		} finally {
			Files.deleteIfExists(file);
			Files.deleteIfExists(folder);
		}
	}

	private static List<BlockState> dryStates(final Block block) {
		return block.getStateDefinition().getPossibleStates().stream()
				.filter(state -> !state.getValue(BlockStateProperties.WATERLOGGED))
				.toList();
	}

	private static BlockState wallSign(final Direction front) {
		return Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, front);
	}

	private static ServerLocation location(final GameTestHelper helper) {
		final BlockPos position = helper.absolutePos(RECEIVER);
		return ServerLocation.of((ServerWorld) helper.getLevel(), position.getX(), position.getY(), position.getZ());
	}
}
