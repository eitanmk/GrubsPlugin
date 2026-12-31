package com.selfequalsthis.grubsplugin.module.regionannouncer;

import java.util.ArrayList;
import java.util.List;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import org.spongepowered.api.ResourceKey;
import org.spongepowered.api.Sponge;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.world.DefaultWorldKeys;
import org.spongepowered.api.world.server.ServerLocation;
import org.spongepowered.common.mixin.gametest.ConnectionAccessor_GameTest;
import org.spongepowered.common.mixin.gametest.ServerCommonPacketListenerImplAccessor_GameTest;
import org.spongepowered.common.test.gametest.GameTest;
import org.spongepowered.common.test.gametest.GameTestAssertions;
import org.spongepowered.common.test.gametest.GameTestGroup;
import org.spongepowered.math.vector.Vector3d;

// Regression tests for looking up regions in the old world when a player changes worlds.
// They rely on the region hardcoded in GrubsRegions: grubsregions:spawn, in the overworld, x and z from -32 to 32.
@GameTestGroup("region_announcer")
public final class RegionAnnouncerGameTests {

	private static final Vector3d INSIDE = new Vector3d(12.5, 100, 12.5);
	private static final Vector3d OUTSIDE = new Vector3d(100.5, 100, 100.5);

	private static final String ENTERING = "Entering region: grubsregions:spawn";
	private static final String LEAVING = "Leaving region: grubsregions:spawn";

	@GameTest
	void netherIsNotTheOverworldRegion(final GameTestHelper helper) {
		final ServerPlayer player = playerAt(helper, DefaultWorldKeys.DEFAULT, OUTSIDE);
		assertAnnounced(helper, player, DefaultWorldKeys.THE_NETHER, INSIDE, List.of());
		helper.succeed();
	}

	@GameTest
	void entersRegionFromNether(final GameTestHelper helper) {
		final ServerPlayer player = playerAt(helper, DefaultWorldKeys.THE_NETHER, OUTSIDE);
		assertAnnounced(helper, player, DefaultWorldKeys.DEFAULT, INSIDE, List.of(ENTERING));
		helper.succeed();
	}

	@GameTest
	void leavesRegionToSameCoordinatesInNether(final GameTestHelper helper) {
		final ServerPlayer player = playerAt(helper, DefaultWorldKeys.DEFAULT, OUTSIDE);
		assertAnnounced(helper, player, DefaultWorldKeys.DEFAULT, INSIDE, List.of(ENTERING));
		assertAnnounced(helper, player, DefaultWorldKeys.THE_NETHER, INSIDE, List.of(LEAVING));
		helper.succeed();
	}

	// The player joins inside the region, so go by way of a place outside it to start with nothing announced
	private static ServerPlayer playerAt(final GameTestHelper helper, final ResourceKey world, final Vector3d position) {
		final ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayerInLevel();
		move(helper, player, DefaultWorldKeys.DEFAULT, OUTSIDE.add(5, 0, 5));
		move(helper, player, world, position);
		takeAnnouncements(player);
		return player;
	}

	private static void assertAnnounced(final GameTestHelper helper, final ServerPlayer player,
			final ResourceKey world, final Vector3d position, final List<String> expected) {
		move(helper, player, world, position);
		final List<String> announced = takeAnnouncements(player);
		GameTestAssertions.assertTrue(helper, announced.equals(expected),
				"moving to " + position + " in " + world + ": expected " + expected + " but got " + announced);
	}

	private static void move(final GameTestHelper helper, final ServerPlayer player, final ResourceKey world, final Vector3d position) {
		player.setLocationAndRotation(ServerLocation.of(Sponge.server().worldManager().world(world).orElseThrow(), position), Vector3d.ZERO);
		GameTestAssertions.assertTrue(helper,
				player.world().key().equals(world) && player.position().distance(position) < 1.0E-3,
				"the player did not move to " + position + " in " + world);
	}

	// Returns the region messages sent to the player since the last call
	private static List<String> takeAnnouncements(final ServerPlayer player) {
		final Connection connection = ((ServerCommonPacketListenerImplAccessor_GameTest)
				((net.minecraft.server.level.ServerPlayer) player).connection).gametest$connection();
		connection.flushChannel();
		final EmbeddedChannel channel = (EmbeddedChannel) ((ConnectionAccessor_GameTest) connection).gametest$channel();

		final List<String> messages = new ArrayList<>();
		for (Object packet = channel.readOutbound(); packet != null; packet = channel.readOutbound()) {
			if (packet instanceof final ClientboundSystemChatPacket chat && chat.content().getString().contains("region: ")) {
				messages.add(chat.content().getString());
			}
		}
		return messages;
	}
}
