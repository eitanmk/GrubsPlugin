package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.spongepowered.api.Sponge;
import org.spongepowered.api.data.persistence.DataFormats;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.CauseStackManager;
import org.spongepowered.api.service.permission.SubjectData;
import org.spongepowered.api.util.Tristate;
import org.spongepowered.api.world.server.ServerLocation;
import org.spongepowered.api.world.server.ServerWorld;
import org.spongepowered.common.mixin.gametest.ConnectionAccessor_GameTest;
import org.spongepowered.common.mixin.gametest.ServerCommonPacketListenerImplAccessor_GameTest;
import org.spongepowered.common.test.gametest.GameTest;
import org.spongepowered.common.test.gametest.GameTestAssertions;
import org.spongepowered.common.test.gametest.GameTestGroup;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.hocon.HoconConfigurationLoader;
import org.spongepowered.plugin.PluginContainer;

import com.selfequalsthis.grubsplugin.GrubsPlugin;

// All but the last test use a module and file of their own, so they don't affect each other. Most run its checks
// themselves and finish within one tick. The last one uses the real module.
@GameTestGroup("wireless_redstone")
public final class WirelessRedstoneGameTests {

	// far enough apart that a receiver's torch doesn't power a transmitter
	private static final BlockPos TRANSMITTER = new BlockPos(1, 1, 1);
	private static final BlockPos TRANSMITTER_2 = new BlockPos(1, 1, 5);
	private static final BlockPos RECEIVER = new BlockPos(5, 1, 1);
	private static final BlockPos RECEIVER_2 = new BlockPos(5, 1, 5);

	private static final int FAR_AWAY = 1_000_000;

	// Sponge fires the events for dropped items after the test's code for that tick has run
	private static final int EVENT_DELAY = 3;

	// For tests with dropped items. The default structure is a single block, so others would be too close.
	private static final String EMPTY_AREA = "grubsplugin:empty_8x8x8";

	@GameTest
	void editedSignIsRegisteredAndSaved(final GameTestHelper helper) throws IOException {
		try (TestModule module = new TestModule(helper)) {
			module.edit(RECEIVER, "  [wRR] ", " My Channel ");
			module.tick();
			assertFirstLine(helper, RECEIVER, "[WRr]");
			final ConfigurationNode entry = module.savedEntry(RECEIVER);
			GameTestAssertions.assertValueEqual(helper, "receiver", entry.node("role").getString(), "saved role");
			GameTestAssertions.assertValueEqual(helper, "My Channel", entry.node("channel").getString(), "saved channel");
			GameTestAssertions.assertValueEqual(helper, List.of(), takeMessages(module.player), "messages");

			// moves to another channel
			module.edit(RECEIVER, "[WRt]", "other");
			module.tick();
			GameTestAssertions.assertValueEqual(helper, "transmitter", module.savedEntry(RECEIVER).node("role").getString(), "new role");
			GameTestAssertions.assertValueEqual(helper, 1, module.network().channels().size(), "channels");

			// not a wireless redstone sign anymore
			module.edit(RECEIVER, "hello", "other");
			module.tick();
			GameTestAssertions.assertTrue(helper, module.savedEntry(RECEIVER).virtual(), "still in the file");
			assertFirstLine(helper, RECEIVER, "hello");
		}
		helper.succeed();
	}

	@GameTest
	void refusedSignsAreReportedAndRemoved(final GameTestHelper helper) throws IOException {
		try (TestModule module = new TestModule(helper)) {
			module.edit(RECEIVER, "[wrr]", "channel");
			module.tick();
			assertRegistered(helper, module, RECEIVER, true);

			module.edit(RECEIVER, "[wrr]", "@channel");
			module.tick();
			assertRegistered(helper, module, RECEIVER, false);
			assertFirstLine(helper, RECEIVER, "[wrr]");
			assertToldOnce(helper, module.player, "can't start with @");

			module.edit(RECEIVER, "[wrr]", " ");
			module.tick();
			assertRegistered(helper, module, RECEIVER, false);
			assertToldOnce(helper, module.player, "name of a channel");
		}
		helper.succeed();
	}

	@GameTest
	void receiversFollowBothTransmitters(final GameTestHelper helper) throws IOException {
		try (TestModule module = new TestModule(helper)) {
			module.edit(TRANSMITTER, "[WRt]", "a");
			module.edit(TRANSMITTER_2, "[WRt]", "A");
			module.edit(RECEIVER, "[WRr]", "a");
			module.edit(RECEIVER_2, "[WRri]", "a");
			module.tick();
			assertTorches(helper, false, true, "at the start");
			power(helper, TRANSMITTER, true);
			module.tick();
			assertTorches(helper, true, false, "with one powered");
			power(helper, TRANSMITTER_2, true);
			power(helper, TRANSMITTER, false);
			module.tick();
			assertTorches(helper, true, false, "with the other powered");
			power(helper, TRANSMITTER_2, false);
			module.tick();
			assertTorches(helper, false, true, "with none powered");

			// a broken powered transmitter doesn't keep the channel on
			power(helper, TRANSMITTER, true);
			module.tick();
			assertTorches(helper, true, false, "powered again");
			helper.setBlock(TRANSMITTER, Blocks.AIR);
			module.checkAll();
			assertTorches(helper, false, true, "with the powered one broken");
			helper.setBlock(TRANSMITTER_2, Blocks.AIR);
			module.checkAll();
			assertTorches(helper, false, false, "without transmitters");
		}
		helper.succeed();
	}

	@GameTest
	void turningOffRestoresSigns(final GameTestHelper helper) throws IOException {
		try (TestModule module = new TestModule(helper)) {
			final CompoundTag before = module.torchReceiver();
			module.edit(RECEIVER_2, "[WRr]", "a");
			module.tick();
			assertTorches(helper, true, true, "before");

			module.turnOff();
			assertTorches(helper, false, false, "after turning off");
			GameTestAssertions.assertValueEqual(helper, before, signData(helper, RECEIVER), "restored sign");
			helper.setBlock(RECEIVER_2, Blocks.AIR);

			module.start();
			module.checkAll();
			assertTorches(helper, true, false, "after turning on");
			assertRegistered(helper, module, RECEIVER_2, false);
			GameTestAssertions.assertTrue(helper, module.savedEntry(RECEIVER_2).virtual(), "removed sign is still in the file");
		}
		helper.succeed();
	}

	@GameTest
	void torchesTurnBackIntoSignsAfterRestart(final GameTestHelper helper) throws IOException {
		try (TestModule module = new TestModule(helper)) {
			final CompoundTag before = module.torchReceiver();
			module.edit(RECEIVER_2, "[WRr]", "a");
			module.tick();

			module.stop();
			assertTorches(helper, true, true, "after stopping");
			power(helper, TRANSMITTER, false);
			helper.setBlock(RECEIVER_2, Blocks.AIR);
			module.start();
			module.checkAll();
			assertTorches(helper, false, false, "after the restart");
			GameTestAssertions.assertValueEqual(helper, before, signData(helper, RECEIVER), "restored sign");
			assertRegistered(helper, module, RECEIVER_2, false);
		}
		helper.succeed();
	}

	@GameTest
	void changesToTheSignAreKept(final GameTestHelper helper) throws IOException {
		try (TestModule module = new TestModule(helper)) {
			module.edit(TRANSMITTER, "[WRt]", "a");
			module.edit(RECEIVER, "[WRr]", "a");
			module.checkAll();

			// right before switching
			final SignBlockEntity sign = helper.getBlockEntity(RECEIVER, SignBlockEntity.class);
			sign.setText(sign.getFrontText().setColor(DyeColor.LIME).setHasGlowingText(true), true);
			sign.setText(sign.getBackText().setMessage(2, Component.literal("on the back")), false);
			sign.setWaxed(true);
			final CompoundTag changed = signData(helper, RECEIVER);
			power(helper, TRANSMITTER, true);
			module.tick();
			assertTorches(helper, true, false, "powered");

			// from the file, to see that it was saved
			module.stop();
			power(helper, TRANSMITTER, false);
			module.start();
			module.checkAll();
			GameTestAssertions.assertValueEqual(helper, changed, signData(helper, RECEIVER), "restored sign");

			// without switching, and without saving again if nothing changed
			sign(helper, RECEIVER).setText(sign(helper, RECEIVER).getFrontText().setColor(DyeColor.RED), true);
			final String before = Files.readString(module.file);
			module.checkAll();
			final String after = Files.readString(module.file);
			GameTestAssertions.assertFalse(helper, before.equals(after), "the change was not saved");
			Files.delete(module.file);
			module.checkAll();
			GameTestAssertions.assertFalse(helper, Files.exists(module.file), "saved without a change");
		}
		helper.succeed();
	}

	// Sponge stores with a sign who placed it and who last affected it
	@GameTest
	void playerRecordsAreNotSavedAgain(final GameTestHelper helper) throws IOException {
		try (TestModule module = new TestModule(helper)) {
			module.edit(RECEIVER, "[WRr]", "a");
			module.checkAll();
			final String before = WirelessBlocks.saveSign(location(helper, RECEIVER));
			Files.delete(module.file);
			for (int i = 0; i < 2; i++) {
				setNotifier(sign(helper, RECEIVER), UUID.randomUUID());
				GameTestAssertions.assertFalse(helper, before.equals(WirelessBlocks.saveSign(location(helper, RECEIVER))),
						"the test didn't change the sign's data");
				module.checkAll();
				GameTestAssertions.assertFalse(helper, Files.exists(module.file), "saved the sign again");
			}

			// other changes are still noticed
			sign(helper, RECEIVER).setText(sign(helper, RECEIVER).getFrontText().setColor(DyeColor.RED), true);
			module.checkAll();
			GameTestAssertions.assertTrue(helper, Files.exists(module.file), "the change was not saved");
		}
		helper.succeed();
	}

	@GameTest
	void latestSignIsRestoredEveryTime(final GameTestHelper helper) throws IOException {
		try (TestModule module = new TestModule(helper)) {
			module.torchReceiver();
			for (final DyeColor color : List.of(DyeColor.LIME, DyeColor.RED, DyeColor.BLUE)) {
				power(helper, TRANSMITTER, false);
				module.tick();
				sign(helper, RECEIVER).setText(sign(helper, RECEIVER).getFrontText().setColor(color), true);
				final CompoundTag before = signData(helper, RECEIVER);
				for (int i = 0; i < 2; i++) {
					power(helper, TRANSMITTER, true);
					module.tick();
					assertTorches(helper, true, false, "powered");
					power(helper, TRANSMITTER, false);
					module.tick();
					GameTestAssertions.assertValueEqual(helper, before, signData(helper, RECEIVER), "restored sign");
				}
			}
		}
		helper.succeed();
	}

	@GameTest
	void worldWinsOverFile(final GameTestHelper helper) throws IOException {
		try (TestModule module = new TestModule(helper)) {
			module.torchReceiver();
			module.edit(RECEIVER_2, "[WRr]", "a");
			module.tick();
			module.stop();

			// changed while the module isn't running
			setText(helper, TRANSMITTER, "[wrt]", "b");
			helper.setBlock(RECEIVER, Blocks.REDSTONE_WALL_TORCH); // not the kind the sign turns into
			module.start();
			module.checkAll();
			module.checkAll();
			GameTestAssertions.assertValueEqual(helper, "b", module.savedEntry(TRANSMITTER).node("channel").getString(), "new channel");
			assertFirstLine(helper, TRANSMITTER, "[WRt]");
			assertRegistered(helper, module, RECEIVER, false);
			GameTestAssertions.assertTrue(helper, helper.getBlockState(RECEIVER).is(Blocks.REDSTONE_WALL_TORCH), "touched another torch");
			// its channel has no transmitters anymore
			GameTestAssertions.assertFalse(helper, isTorch(helper, RECEIVER_2), "still a torch without transmitters");
		}
		helper.succeed();
	}

	@GameTest
	void unlitTorchStillCounts(final GameTestHelper helper) throws IOException {
		try (TestModule module = new TestModule(helper)) {
			final CompoundTag before = module.torchReceiver();
			helper.setBlock(RECEIVER, Blocks.REDSTONE_TORCH.defaultBlockState().setValue(BlockStateProperties.LIT, false));
			module.checkAll();
			assertRegistered(helper, module, RECEIVER, true);
			power(helper, TRANSMITTER, false);
			module.tick();
			GameTestAssertions.assertValueEqual(helper, before, signData(helper, RECEIVER), "restored sign");
		}
		helper.succeed();
	}

	// Receivers are allowed anywhere; if the torch is destroyed, they are unregistered
	@GameTest
	void receiverInWaterIsAllowed(final GameTestHelper helper) throws IOException {
		try (TestModule module = new TestModule(helper)) {
			helper.setBlock(RECEIVER.below(), Blocks.STONE);
			final BlockState sign = Blocks.OAK_SIGN.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
			helper.setBlock(RECEIVER, sign);
			module.torchReceiver();
			power(helper, TRANSMITTER, false);
			module.tick();
			GameTestAssertions.assertValueEqual(helper, sign, helper.getBlockState(RECEIVER), "restored block");

			power(helper, TRANSMITTER, true);
			module.tick();
			helper.setBlock(RECEIVER, Blocks.WATER);
			module.checkAll();
			assertRegistered(helper, module, RECEIVER, false);
			GameTestAssertions.assertTrue(helper, module.savedEntry(RECEIVER).virtual(), "still in the file");
			GameTestAssertions.assertTrue(helper, helper.getBlockState(RECEIVER).is(Blocks.WATER), "changed the water");
		}
		helper.succeed();
	}

	@GameTest
	void unloadedChunksAreLeftAlone(final GameTestHelper helper) throws IOException {
		try (TestModule module = new TestModule(helper)) {
			module.torchReceiver();
			module.stop();

			// the only transmitter is now in an unloaded chunk, so the channel is unknown
			final CommentedConfigurationNode root = module.loader().load();
			final ConfigurationNode world = root.node("signs", worldKey(helper));
			world.node(position(helper, TRANSMITTER)).raw(null);
			final ServerLocation far = ServerLocation.of((ServerWorld) helper.getLevel(), FAR_AWAY, 64, FAR_AWAY);
			final String position = FAR_AWAY + ",64," + FAR_AWAY;
			world.node(position, "role").set("transmitter");
			world.node(position, "channel").set("a");
			world.node(position, "block").set(DataFormats.SNBT.get().write(
					WirelessBlocks.loadSign(world.node(position(helper, RECEIVER), "block").getString())
							.withLocation(far).toContainer()));
			module.loader().save(root);

			module.start();
			GameTestAssertions.assertValueEqual(helper, 2, module.network().signs().size(), "loaded signs");
			module.checkAll();
			GameTestAssertions.assertTrue(helper, isTorch(helper, RECEIVER), "receiver changed while its channel is unknown");
			GameTestAssertions.assertValueEqual(helper, 2, module.network().signs().size(), "signs after the check");
			GameTestAssertions.assertFalse(helper, helper.getLevel().hasChunk(FAR_AWAY >> 4, FAR_AWAY >> 4), "loaded the chunk");
			module.turnOff();
			GameTestAssertions.assertFalse(helper, helper.getLevel().hasChunk(FAR_AWAY >> 4, FAR_AWAY >> 4), "loaded the chunk when turned off");
		}
		helper.succeed();
	}

	// Reading the power of a block looks at the blocks around it, which can be in the next chunk
	@GameTest(maxTicks = 200)
	void neighborChunksAreNotLoaded(final GameTestHelper helper) throws IOException {
		final int chunk = -FAR_AWAY >> 4;
		final BlockPos edge = new BlockPos((chunk << 4) + 15, 100, (chunk << 4) + 8);
		helper.getLevel().getChunk(chunk, chunk);
		helper.getLevel().setBlock(edge, Blocks.OAK_SIGN.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		GameTestAssertions.assertTrue(helper, helper.getLevel().hasChunk(chunk, chunk), "the sign's chunk should be loaded");
		GameTestAssertions.assertFalse(helper, helper.getLevel().hasChunk(chunk + 1, chunk), "the next chunk is already loaded");

		final WirelessSign.Location location = new WirelessSign.Location(worldKey(helper), edge.getX(), edge.getY(), edge.getZ());
		GameTestAssertions.assertTrue(helper, WirelessBlocks.ifLoaded(location).isEmpty(), "should count as unloaded");
		GameTestAssertions.assertTrue(helper, WirelessBlocks.ifLoaded(new WirelessSign.Location(
				location.world(), location.x() - 2, location.y(), location.z())).isPresent(), "should count as loaded");
		try (TestModule module = new TestModule(helper)) {
			module.network().put(new WirelessSign(location, new SignLabel(SignRole.TRANSMITTER, "a"), "unused"));
			module.checkAll();
			GameTestAssertions.assertFalse(helper, helper.getLevel().hasChunk(chunk + 1, chunk), "loaded the next chunk");
		}
		helper.succeed();
	}

	@GameTest
	void badEntriesAreKept(final GameTestHelper helper) throws IOException {
		try (TestModule module = new TestModule(helper)) {
			module.edit(TRANSMITTER, "[WRt]", "a");
			module.edit(RECEIVER, "[WRr]", "a");
			module.tick();
			module.stop();

			final CommentedConfigurationNode root = module.loader().load();
			final ConfigurationNode world = root.node("signs", worldKey(helper));
			final ConfigurationNode good = world.node(position(helper, RECEIVER));
			world.node("1,2,3").from(good); // its block belongs to another position
			world.node("4,5,6").from(good).node("block").set("{not a sign");
			world.node("nowhere").from(good);
			root.node("signs", "not a world").set(5);
			module.loader().save(root);
			final ConfigurationNode expected = module.loader().load();

			module.start();
			GameTestAssertions.assertValueEqual(helper, 2, module.network().signs().size(), "loaded signs");
			GameTestAssertions.assertTrue(helper, module.module.saveData(), "saving failed");
			GameTestAssertions.assertValueEqual(helper, expected.raw(), module.loader().load().raw(), "file after saving");
		}
		helper.succeed();
	}

	@GameTest
	void signThatCannotBeSavedIsNotRegistered(final GameTestHelper helper) throws IOException {
		try (TestModule module = new TestModule(helper)) {
			module.edit(RECEIVER, "[WRr]", "old");
			module.tick();

			Files.createDirectory(module.saveBlocker());
			module.edit(RECEIVER, "[wrr]", "new");
			module.edit(RECEIVER_2, "[wrr]", "new");
			module.tick();
			assertRegistered(helper, module, RECEIVER, false);
			assertRegistered(helper, module, RECEIVER_2, false);
			assertFirstLine(helper, RECEIVER, "[wrr]");
			final List<String> messages = takeMessages(module.player);
			GameTestAssertions.assertTrue(helper, messages.size() == 2
					&& messages.stream().allMatch(message -> message.contains("could not be saved")), "messages: " + messages);
			GameTestAssertions.assertValueEqual(helper, "old", module.savedEntry(RECEIVER).node("channel").getString(), "saved channel");

			// as after a crash: the file still has the old entry, and the check finds the new text
			module.crash();
			Files.delete(module.saveBlocker());
			module.start();
			module.checkAll();
			GameTestAssertions.assertValueEqual(helper, "new", module.savedEntry(RECEIVER).node("channel").getString(), "channel after the crash");
			assertRegistered(helper, module, RECEIVER_2, false);
		}
		helper.succeed();
	}

	@GameTest(structure = EMPTY_AREA, maxTicks = 100)
	void receiverBrokenByPlayerDropsBlankSign(final GameTestHelper helper) throws IOException {
		assertBreakingDropsSign(helper, Blocks.OAK_SIGN.defaultBlockState(), "1 minecraft:oak_sign", module ->
				breakAsPlayer(helper, module.player, RECEIVER));
	}

	@GameTest(structure = EMPTY_AREA, maxTicks = 100)
	void wallReceiverDropsSignOfItsWood(final GameTestHelper helper) throws IOException {
		helper.setBlock(RECEIVER.south(), Blocks.STONE);
		assertBreakingDropsSign(helper, Blocks.CHERRY_WALL_SIGN.defaultBlockState(), "1 minecraft:cherry_sign", module ->
				breakAsPlayer(helper, module.player, RECEIVER));
	}

	@GameTest(structure = EMPTY_AREA, maxTicks = 100)
	void receiverWithoutSupportDropsBlankSign(final GameTestHelper helper) throws IOException {
		assertBreakingDropsSign(helper, Blocks.OAK_SIGN.defaultBlockState(), "1 minecraft:oak_sign", module ->
				breakAsPlayer(helper, module.player, RECEIVER.below()));
	}

	@GameTest(structure = EMPTY_AREA, maxTicks = 100)
	void explodedReceiverDropsBlankSign(final GameTestHelper helper) throws IOException {
		// too small to reach anything but the torch and the obsidian
		assertBreakingDropsSign(helper, Blocks.OAK_SIGN.defaultBlockState(), "1 minecraft:oak_sign", module -> {
			helper.setBlock(RECEIVER.below(), Blocks.OBSIDIAN);
			final BlockPos position = helper.absolutePos(RECEIVER);
			// TNT always drops the blocks it breaks
			helper.getLevel().explode(null, position.getX() + 0.5, position.getY() + 0.5, position.getZ() + 0.5,
					0.5F, Level.ExplosionInteraction.TNT);
		});
	}

	// Water and pistons take a few ticks
	@GameTest(structure = EMPTY_AREA, maxTicks = 100)
	void receiverWashedAwayDropsBlankSign(final GameTestHelper helper) throws IOException {
		assertBreaksLater(helper, () -> {
			// so that it only reaches the receiver
			for (final Direction direction : Direction.Plane.HORIZONTAL) {
				helper.setBlock(RECEIVER.relative(direction), Blocks.STONE);
				helper.setBlock(RECEIVER.above().relative(direction), Blocks.STONE);
			}
			helper.setBlock(RECEIVER.above(), Blocks.WATER);
		});
	}

	@GameTest(structure = EMPTY_AREA, maxTicks = 100)
	void receiverHitByPistonDropsBlankSign(final GameTestHelper helper) throws IOException {
		assertBreaksLater(helper, () -> {
			helper.setBlock(RECEIVER.east(), Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.WEST));
			helper.setBlock(RECEIVER.east(2), Blocks.REDSTONE_BLOCK);
		});
	}

	@GameTest(structure = EMPTY_AREA, maxTicks = 100)
	void otherTorchItemsAreLeftAlone(final GameTestHelper helper) throws IOException {
		final TestModule module = new TestModule(helper);
		module.torchReceiver();
		spawnTorchItem(helper, RECEIVER);
		helper.startSequence()
				.thenExecuteAfter(EVENT_DELAY, module.step(() -> {
					assertDropped(helper, "1 minecraft:redstone_torch", "torch thrown at a receiver");
					assertRegistered(helper, module, RECEIVER, true);

					// not a receiver
					helper.setBlock(RECEIVER_2.below(), Blocks.STONE);
					helper.setBlock(RECEIVER_2, Blocks.REDSTONE_TORCH);
					breakAsPlayer(helper, module.player, RECEIVER_2);
				}))
				.thenExecuteAfter(EVENT_DELAY, module.step(() -> {
					assertDropped(helper, "1 minecraft:redstone_torch", "ordinary torch");
					power(helper, TRANSMITTER, false);
				}))
				.thenExecuteAfter(EVENT_DELAY, module.step(() -> {
					GameTestAssertions.assertFalse(helper, isTorch(helper, RECEIVER), "the receiver is still a torch");
					breakAsPlayer(helper, module.player, RECEIVER);
				}))
				.thenExecuteAfter(EVENT_DELAY, module.step(() -> {
					assertDropped(helper, "1 minecraft:oak_sign", "receiver that was a sign");
					module.close();
				}))
				.thenSucceed();
	}

	private static void assertBreakingDropsSign(final GameTestHelper helper, final BlockState sign, final String expected,
			final Consumer<TestModule> breakIt) throws IOException {
		final TestModule module = new TestModule(helper);
		helper.setBlock(RECEIVER.below(), Blocks.STONE);
		helper.setBlock(RECEIVER, sign);
		module.torchReceiver();
		helper.startSequence()
				.thenExecuteAfter(EVENT_DELAY, module.step(() -> breakIt.accept(module)))
				.thenExecuteAfter(EVENT_DELAY, module.step(() -> {
					GameTestAssertions.assertFalse(helper, isTorch(helper, RECEIVER), "the torch is still there");
					assertDropped(helper, expected, "broken receiver");
					assertRegistered(helper, module, RECEIVER, false);
					GameTestAssertions.assertTrue(helper, module.savedEntry(RECEIVER).virtual(), "still in the file");

					// a new torch in the same place has nothing to do with it
					helper.setBlock(RECEIVER.below(), Blocks.STONE);
					helper.setBlock(RECEIVER, Blocks.REDSTONE_TORCH);
					breakAsPlayer(helper, module.player, RECEIVER);
				}))
				.thenExecuteAfter(EVENT_DELAY, module.step(() -> {
					assertDropped(helper, "1 minecraft:redstone_torch", "new torch");
					module.close();
				}))
				.thenSucceed();
	}

	private static void assertBreaksLater(final GameTestHelper helper, final Runnable breakIt) throws IOException {
		final TestModule module = new TestModule(helper);
		module.torchReceiver();
		helper.startSequence()
				.thenExecuteAfter(EVENT_DELAY, module.step(breakIt::run))
				.thenExecuteAfter(30, module.step(() -> {
					GameTestAssertions.assertFalse(helper, isTorch(helper, RECEIVER), "the torch is still there");
					assertDropped(helper, "1 minecraft:oak_sign", "broken receiver");
					assertRegistered(helper, module, RECEIVER, false);
					module.close();
				}))
				.thenSucceed();
	}

	@GameTest(maxTicks = 200)
	void realModuleFollowsRealEdits(final GameTestHelper helper) {
		final ServerPlayer player = mockPlayer(helper);
		final String channel = UUID.randomUUID().toString().substring(0, 8);
		placeSign(helper, TRANSMITTER);
		placeSign(helper, RECEIVER);
		helper.startSequence()
				.thenExecute(() -> {
					editAsPlayer(helper, player, TRANSMITTER, "[wrt]", channel);
					editAsPlayer(helper, player, RECEIVER, "[wrr]", channel);
				})
				.thenExecuteAfter(5, () -> {
					assertFirstLine(helper, TRANSMITTER, "[WRt]");
					assertFirstLine(helper, RECEIVER, "[WRr]");
					power(helper, TRANSMITTER, true);
				})
				.thenExecuteAfter(5, () -> {
					GameTestAssertions.assertTrue(helper, isTorch(helper, RECEIVER), "not a torch when powered");
					run(helper, player, "gpmodule disable wirelessredstone");
					final boolean torch = isTorch(helper, RECEIVER);
					run(helper, player, "gpmodule enable wirelessredstone");
					GameTestAssertions.assertFalse(helper, torch, "still a torch after disabling the module");
				})
				.thenExecuteAfter(5, () -> {
					GameTestAssertions.assertTrue(helper, isTorch(helper, RECEIVER), "not a torch after enabling the module");
					power(helper, TRANSMITTER, false);
				})
				.thenExecuteAfter(5, () -> {
					assertFirstLine(helper, RECEIVER, "[WRr]");
					helper.setBlock(TRANSMITTER, Blocks.AIR);
					helper.setBlock(RECEIVER, Blocks.AIR);
				})
				.thenExecuteAfter(WirelessRedstoneUpdater.CHECK_TICKS + 5, () -> {
					try {
						GameTestAssertions.assertFalse(helper,
								Files.readString(dataFolder().resolve("wireless-redstone.conf")).contains(channel),
								"removed signs are still in the file");
					} catch (final IOException e) {
						throw new IllegalStateException(e);
					}
				})
				.thenSucceed();
	}

	// A module with its own file, which is deleted at the end
	@FunctionalInterface
	private interface Step {
		void run() throws IOException;
	}

	private static final class TestModule implements AutoCloseable {

		private final GameTestHelper helper;
		private final ServerPlayer player;
		private final Path file;
		private WirelessRedstoneModule module;

		private TestModule(final GameTestHelper helper) {
			this.helper = helper;
			this.player = mockPlayer(helper);
			takeMessages(this.player);
			this.file = dataFolder().resolve("wireless-redstone-test-" + UUID.randomUUID() + ".conf");
			this.start();
		}

		// a new instance, as after a restart
		private void start() {
			this.module = new WirelessRedstoneModule((GrubsPlugin) plugin().instance(), Sponge.game(), this.file.getFileName().toString());
			this.module.start();
		}

		private void stop() {
			this.module.stop();
		}

		private void turnOff() {
			this.module.beforeTurnedOff();
			this.module.stop();
		}

		// stops without saving
		private void crash() {
			this.module.disable();
		}

		private ChannelNetwork network() {
			return this.module.network();
		}

		private void tick() {
			this.module.updater().tick();
		}

		private void checkAll() {
			for (int i = 0; i < WirelessRedstoneUpdater.CHECK_TICKS; i++) {
				this.tick();
			}
			this.tick(); // updates the channels of signs that were dropped by the last check
		}

		private void edit(final BlockPos position, final String firstLine, final String secondLine) {
			if (!(this.helper.getLevel().getBlockEntity(this.helper.absolutePos(position)) instanceof SignBlockEntity)) {
				placeSign(this.helper, position);
			}
			setText(this.helper, position, firstLine, secondLine);
			this.module.updater().signEdited(WirelessBlocks.position(location(this.helper, position)), this.player.uniqueId());
		}

		// Registers a powered transmitter and a receiver that is now a torch, and returns the receiver's sign
		private CompoundTag torchReceiver() {
			this.edit(TRANSMITTER, "[WRt]", "a");
			this.edit(RECEIVER, "[WRr]", "a");
			this.tick();
			final CompoundTag sign = signData(this.helper, RECEIVER);
			power(this.helper, TRANSMITTER, true);
			this.tick();
			GameTestAssertions.assertTrue(this.helper, isTorch(this.helper, RECEIVER), "receiver didn't turn into a torch");
			return sign;
		}

		// A step of a test that takes several ticks. Closes the module if the step fails.
		private Runnable step(final Step step) {
			return () -> {
				boolean passed = false;
				try {
					step.run();
					passed = true;
				} catch (final IOException e) {
					throw new IllegalStateException(e);
				} finally {
					if (!passed) {
						try {
							this.close();
						} catch (final IOException e) {
							this.module.getLogger().error("Failed to clean up after a test", e);
						}
					}
				}
			};
		}

		private HoconConfigurationLoader loader() {
			return HoconConfigurationLoader.builder().path(this.file).build();
		}

		private ConfigurationNode savedEntry(final BlockPos position) throws IOException {
			return this.loader().load().node("signs", worldKey(this.helper), position(this.helper, position));
		}

		private Path saveBlocker() {
			return this.file.resolveSibling(this.file.getFileName() + ".tmp");
		}

		@Override
		public void close() throws IOException {
			this.module.updater().stop();
			this.module.cleanUp();
			Files.deleteIfExists(this.saveBlocker());
			Files.deleteIfExists(this.file);
		}
	}

	private static void placeSign(final GameTestHelper helper, final BlockPos position) {
		helper.setBlock(position.below(), Blocks.STONE);
		helper.setBlock(position, Blocks.OAK_SIGN);
	}

	private static SignBlockEntity sign(final GameTestHelper helper, final BlockPos position) {
		return helper.getBlockEntity(position, SignBlockEntity.class);
	}

	private static void setText(final GameTestHelper helper, final BlockPos position, final String firstLine, final String secondLine) {
		final SignBlockEntity sign = sign(helper, position);
		sign.setText(sign.getFrontText()
				.setMessage(0, Component.literal(firstLine))
				.setMessage(1, Component.literal(secondLine)), true);
	}

	// What Sponge does when a player affects a block. Its class isn't available when compiling the tests.
	private static void setNotifier(final SignBlockEntity sign, final UUID playerId) {
		try {
			for (final Method method : sign.getClass().getMethods()) {
				if (method.getName().equals("tracker$setTrackedUUID")) {
					for (final Object type : method.getParameterTypes()[0].getEnumConstants()) {
						if (type.toString().equals("NOTIFIER")) {
							method.invoke(sign, type, playerId);
							return;
						}
					}
				}
			}
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
		throw new IllegalStateException("Sponge's method was not found");
	}

	private static void editAsPlayer(final GameTestHelper helper, final ServerPlayer player, final BlockPos position,
			final String firstLine, final String secondLine) {
		sign(helper, position).setAllowedPlayerEditor(player.uniqueId());
		((net.minecraft.server.level.ServerPlayer) player).connection.handleSignUpdate(
				new ServerboundSignUpdatePacket(helper.absolutePos(position), true, firstLine, secondLine, "", ""));
	}

	private static void power(final GameTestHelper helper, final BlockPos transmitter, final boolean powered) {
		helper.setBlock(transmitter.relative(Direction.UP), powered ? Blocks.REDSTONE_BLOCK : Blocks.AIR);
	}

	private static void breakAsPlayer(final GameTestHelper helper, final ServerPlayer player, final BlockPos position) {
		final net.minecraft.server.level.ServerPlayer vanillaPlayer = (net.minecraft.server.level.ServerPlayer) player;
		vanillaPlayer.setGameMode(GameType.SURVIVAL); // nothing drops in creative mode
		GameTestAssertions.assertTrue(helper, vanillaPlayer.gameMode.destroyBlock(helper.absolutePos(position)), "the player couldn't break the block");
	}

	private static void spawnTorchItem(final GameTestHelper helper, final BlockPos position) {
		final BlockPos absolute = helper.absolutePos(position);
		helper.getLevel().addFreshEntity(new ItemEntity(helper.getLevel(), absolute.getX() + 0.5, absolute.getY() + 0.5,
				absolute.getZ() + 0.5, new ItemStack(Items.REDSTONE_TORCH)));
	}

	private static void assertDropped(final GameTestHelper helper, final String expected, final String from) {
		GameTestAssertions.assertValueEqual(helper, List.of(expected), takeItems(helper), "items dropped by " + from);
	}

	// Removes the signs and torches lying around in this test's area, and returns them as "1 minecraft:oak_sign"
	private static List<String> takeItems(final GameTestHelper helper) {
		final List<String> items = new ArrayList<>();
		for (final ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds())) {
			final String name = item.getItem().toString();
			if (name.endsWith("sign") || name.endsWith("torch")) {
				items.add(name);
			}
			item.discard();
		}
		return items;
	}

	private static boolean isTorch(final GameTestHelper helper, final BlockPos position) {
		return helper.getBlockState(position).is(Blocks.REDSTONE_TORCH) || helper.getBlockState(position).is(Blocks.REDSTONE_WALL_TORCH);
	}

	private static void assertTorches(final GameTestHelper helper, final boolean first, final boolean second, final String when) {
		GameTestAssertions.assertValueEqual(helper, first + " " + second,
				isTorch(helper, RECEIVER) + " " + isTorch(helper, RECEIVER_2), "which receivers are torches " + when);
	}

	private static void assertRegistered(final GameTestHelper helper, final TestModule module, final BlockPos position, final boolean expected) {
		GameTestAssertions.assertValueEqual(helper, expected,
				module.network().sign(WirelessBlocks.position(location(helper, position))).isPresent(), "registered");
	}

	private static void assertFirstLine(final GameTestHelper helper, final BlockPos position, final String expected) {
		GameTestAssertions.assertValueEqual(helper, expected,
				sign(helper, position).getFrontText().getMessage(0, false).getString(), "first line");
	}

	private static void assertToldOnce(final GameTestHelper helper, final ServerPlayer player, final String expected) {
		final List<String> messages = takeMessages(player);
		GameTestAssertions.assertTrue(helper, messages.size() == 1 && messages.getFirst().contains(expected),
				"expected \"" + expected + "\" but got " + messages);
	}

	private static CompoundTag signData(final GameTestHelper helper, final BlockPos position) {
		return sign(helper, position).saveWithFullMetadata(helper.getLevel().registryAccess());
	}

	private static ServerLocation location(final GameTestHelper helper, final BlockPos relative) {
		final BlockPos position = helper.absolutePos(relative);
		return ServerLocation.of((ServerWorld) helper.getLevel(), position.getX(), position.getY(), position.getZ());
	}

	private static String position(final GameTestHelper helper, final BlockPos relative) {
		return WirelessBlocks.position(location(helper, relative)).position();
	}

	private static String worldKey(final GameTestHelper helper) {
		return ((ServerWorld) helper.getLevel()).key().asString();
	}

	private static PluginContainer plugin() {
		return Sponge.pluginManager().plugin("grubsplugin").orElseThrow();
	}

	private static Path dataFolder() {
		return Sponge.configManager().pluginConfig(plugin()).directory();
	}

	private static ServerPlayer mockPlayer(final GameTestHelper helper) {
		final ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayerInLevel();
		player.transientSubjectData()
				.setPermission(SubjectData.GLOBAL_CONTEXT, "grubsplugin.command.gpmodule", Tristate.TRUE)
				.join();
		return player;
	}

	private static void run(final GameTestHelper helper, final ServerPlayer player, final String command) {
		try (CauseStackManager.StackFrame frame = Sponge.server().causeStackManager().pushCauseFrame()) {
			frame.pushCause(player);
			helper.getLevel().getServer().getCommands().performPrefixedCommand(
					((net.minecraft.server.level.ServerPlayer) player).createCommandSourceStack(), command);
		}
	}

	// Returns the chat messages sent to the player since the last call
	private static List<String> takeMessages(final ServerPlayer player) {
		final Connection connection = ((ServerCommonPacketListenerImplAccessor_GameTest)
				((net.minecraft.server.level.ServerPlayer) player).connection).gametest$connection();
		connection.flushChannel();
		final EmbeddedChannel channel = (EmbeddedChannel) ((ConnectionAccessor_GameTest) connection).gametest$channel();

		final List<String> messages = new ArrayList<>();
		for (Object packet = channel.readOutbound(); packet != null; packet = channel.readOutbound()) {
			if (packet instanceof final ClientboundSystemChatPacket chat) {
				messages.add(chat.content().getString());
			}
		}
		return messages;
	}
}
