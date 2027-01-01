package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import static com.selfequalsthis.grubsplugin.module.wirelessredstone.WirelessRedstoneGameTests.EMPTY_AREA;
import static com.selfequalsthis.grubsplugin.module.wirelessredstone.WirelessRedstoneGameTests.RECEIVER;
import static com.selfequalsthis.grubsplugin.module.wirelessredstone.WirelessRedstoneGameTests.TRANSMITTER;
import static com.selfequalsthis.grubsplugin.module.wirelessredstone.WirelessRedstoneGameTests.editAsPlayer;
import static com.selfequalsthis.grubsplugin.module.wirelessredstone.WirelessRedstoneGameTests.isTorch;
import static com.selfequalsthis.grubsplugin.module.wirelessredstone.WirelessRedstoneGameTests.location;
import static com.selfequalsthis.grubsplugin.module.wirelessredstone.WirelessRedstoneGameTests.mockPlayer;
import static com.selfequalsthis.grubsplugin.module.wirelessredstone.WirelessRedstoneGameTests.placeSign;
import static com.selfequalsthis.grubsplugin.module.wirelessredstone.WirelessRedstoneGameTests.position;
import static com.selfequalsthis.grubsplugin.module.wirelessredstone.WirelessRedstoneGameTests.power;
import static com.selfequalsthis.grubsplugin.module.wirelessredstone.WirelessRedstoneGameTests.run;
import static com.selfequalsthis.grubsplugin.module.wirelessredstone.WirelessRedstoneGameTests.takeMessages;
import static com.selfequalsthis.grubsplugin.module.wirelessredstone.WirelessRedstoneGameTests.worldKey;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Blocks;
import org.spongepowered.api.Sponge;
import org.spongepowered.api.command.CommandCompletion;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.world.server.ServerWorld;
import org.spongepowered.common.test.gametest.GameTest;
import org.spongepowered.common.test.gametest.GameTestAssertions;
import org.spongepowered.common.test.gametest.GameTestEnvironment;
import org.spongepowered.common.test.gametest.GameTestGroup;
import org.spongepowered.math.vector.Vector3d;

// Uses the real module, because the commands belong to it. Tests with their own environment don't run at the same
// time as others. Otherwise one that restarts the module would reset the modes, and the modules of other tests
// would register these signs too.
@GameTestGroup(value = "wireless_redstone_commands", environment = WirelessRedstoneCommandGameTests.Alone.class)
public final class WirelessRedstoneCommandGameTests {

	public static final class Alone implements GameTestEnvironment {
		@Override
		public void setup(final ServerWorld world) {
		}
	}

	@GameTest(structure = EMPTY_AREA, maxTicks = 200)
	void commandsShowAndChangeChannels(final GameTestHelper helper) {
		final ServerPlayer player = mockPlayer(helper);
		final String channel = "My " + UUID.randomUUID().toString().substring(0, 8);
		final String argument = '"' + channel.toUpperCase(Locale.ROOT) + '"';
		final String world = worldKey(helper);
		final String transmitter = "Transmitter at " + position(helper, TRANSMITTER) + ": ";
		final String receiver = "Receiver at " + position(helper, RECEIVER) + ": ";
		placeSign(helper, TRANSMITTER);
		placeSign(helper, RECEIVER);
		helper.startSequence()
				.thenExecute(() -> {
					editAsPlayer(helper, player, TRANSMITTER, "[wrt]", channel);
					editAsPlayer(helper, player, RECEIVER, "[wrr]", channel);
				})
				.thenExecuteAfter(5, () -> {
					assertReply(helper, player, "wrlist", channel + " (" + world + "): off, 1 transmitter, 1 receiver, mode auto");
					assertReply(helper, player, "wrinfo " + argument, "Channel " + channel, "State: off, mode auto",
							transmitter + "not powered", receiver + "sign");
					assertReply(helper, player, "wrinfo " + argument + " " + world, receiver + "sign");
					assertReply(helper, player, "wrinfo " + argument + " minecraft:the_nether", "No channel");
					assertReply(helper, player, "wrmode \"no such channel\" on", "No channel 'no such channel' in " + world);
					GameTestAssertions.assertValueEqual(helper, List.of('"' + channel + '"'),
							Sponge.server().commandManager().complete(player, "wrinfo \"" + channel.toLowerCase(Locale.ROOT)).stream()
									.map(CommandCompletion::completion).toList(), "suggestions");

					lookAtReceiver(helper, player);
					assertReply(helper, player, "wrinfo", receiver + "sign");
					assertReply(helper, player, "wrmode " + argument + " on", "stays on");
				})
				.thenExecuteAfter(3, () -> {
					GameTestAssertions.assertTrue(helper, isTorch(helper, RECEIVER), "not a torch with mode on");
					lookAtReceiver(helper, player);
					assertReply(helper, player, "wrinfo", "State: on, mode on", transmitter + "not powered", receiver + "torch");

					// water doesn't block the view, but stone does
					helper.setBlock(RECEIVER.west().above(), Blocks.WATER);
					helper.setBlock(RECEIVER.west(), Blocks.WATER);
					assertReply(helper, player, "wrinfo", receiver + "torch");
					helper.setBlock(RECEIVER.west().above(), Blocks.STONE);
					helper.setBlock(RECEIVER.west(), Blocks.STONE);
					assertReply(helper, player, "wrinfo", "Look at a wireless redstone sign");
					helper.setBlock(RECEIVER.west().above(), Blocks.AIR);
					helper.setBlock(RECEIVER.west(), Blocks.AIR);

					power(helper, TRANSMITTER, true);
					assertReply(helper, player, "wrmode " + argument + " signs", "as signs");
				})
				.thenExecuteAfter(3, () -> {
					GameTestAssertions.assertFalse(helper, isTorch(helper, RECEIVER), "still a torch with mode signs");
					assertReply(helper, player, "wrinfo " + argument, "State: all signs, mode signs", transmitter + "powered");
					assertReply(helper, player, "wrmode " + argument + " auto", "follows its transmitters");
				})
				.thenExecuteAfter(3, () -> {
					GameTestAssertions.assertTrue(helper, isTorch(helper, RECEIVER), "not a torch with mode auto");

					// the console has to name the world
					runAsConsole(helper, "wrmode " + argument + " off");
					assertReply(helper, player, "wrinfo " + argument, "State: on, mode auto");
					runAsConsole(helper, "wrmode " + argument + " off " + world);
					assertReply(helper, player, "wrinfo " + argument, "State: off, mode off");
				})
				.thenExecuteAfter(3, () -> {
					GameTestAssertions.assertFalse(helper, isTorch(helper, RECEIVER), "still a torch with mode off");
					helper.setBlock(TRANSMITTER, Blocks.AIR);
					helper.setBlock(RECEIVER, Blocks.AIR);
				})
				.thenExecuteAfter(WirelessRedstoneUpdater.CHECK_TICKS + 5, () ->
						assertReply(helper, player, "wrinfo " + argument, "No channel"))
				.thenSucceed();
	}

	private static void lookAtReceiver(final GameTestHelper helper, final ServerPlayer player) {
		final Vector3d receiver = location(helper, RECEIVER).position().add(0.5, 0.5, 0.5);
		player.setPosition(receiver.add(-2, -0.5, 0));
		player.lookAt(receiver);
	}

	// Checks that the player gets a message with each of the texts
	private static void assertReply(final GameTestHelper helper, final ServerPlayer player, final String command, final String... expected) {
		takeMessages(player);
		run(helper, player, command);
		final List<String> messages = takeMessages(player);
		for (final String text : expected) {
			GameTestAssertions.assertTrue(helper, messages.stream().anyMatch(message -> message.contains(text)),
					"/" + command + ": expected \"" + text + "\" but got " + messages);
		}
	}

	private static void runAsConsole(final GameTestHelper helper, final String command) {
		final MinecraftServer server = helper.getLevel().getServer();
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
	}
}
