package com.selfequalsthis.grubsplugin.module.spellbook;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.HashedStack;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import org.spongepowered.api.Sponge;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.CauseStackManager;
import org.spongepowered.api.service.permission.SubjectData;
import org.spongepowered.api.util.Tristate;
import org.spongepowered.common.mixin.gametest.ConnectionAccessor_GameTest;
import org.spongepowered.common.mixin.gametest.ServerCommonPacketListenerImplAccessor_GameTest;
import org.spongepowered.common.test.gametest.GameTest;
import org.spongepowered.common.test.gametest.GameTestAssertions;
import org.spongepowered.common.test.gametest.GameTestGroup;

// The dialogs are checked up to the packet sent to the player. Only a real client shows whether the buttons work.
@GameTestGroup("spell_book")
public final class SpellBookGameTests {

	private static final List<String> BUTTONS = List.of("/cast fireworks", "/cast speed", "/cast jump");

	@GameTest
	void commandOpensMenu(final GameTestHelper helper) {
		final net.minecraft.server.level.ServerPlayer player = newPlayer(helper);
		// the game test server treats everyone as an op, but the menu has to open for other players too
		((ServerPlayer) player).transientSubjectData()
				.setPermission(SubjectData.GLOBAL_CONTEXT, "minecraft.command", Tristate.FALSE).join();
		takePackets(player);
		run(helper, player, "dialog show @s minecraft:server_links");
		GameTestAssertions.assertFalse(helper, takePackets(player).stream().anyMatch(ClientboundShowDialogPacket.class::isInstance),
				"the player can use /dialog, so this doesn't test that the menu opens without it");
		takePackets(player);
		run(helper, player, "spells");
		assertMenuOpened(helper, player);
		helper.succeed();
	}

	@GameTest
	void bookFromCommandOpensMenu(final GameTestHelper helper) {
		final net.minecraft.server.level.ServerPlayer player = newPlayer(helper);
		run(helper, player, "spellbook");
		final ItemStack book = player.getInventory().getItem(0);
		GameTestAssertions.assertTrue(helper, book.is(Items.BOOK), "no book in the first slot, but " + book);

		takePackets(player);
		player.gameMode.useItem(player, helper.getLevel(), book, InteractionHand.MAIN_HAND);
		assertMenuOpened(helper, player);
		helper.succeed();
	}

	@GameTest
	void ordinaryBookDoesNothing(final GameTestHelper helper) {
		final net.minecraft.server.level.ServerPlayer player = newPlayer(helper);
		final ItemStack book = new ItemStack(Items.BOOK);
		player.getInventory().setItem(0, book);
		takePackets(player);
		player.gameMode.useItem(player, helper.getLevel(), book, InteractionHand.MAIN_HAND);
		GameTestAssertions.assertValueEqual(helper, List.of(), menus(takePackets(player)), "menus");
		helper.succeed();
	}

	@GameTest
	void castsSpeed(final GameTestHelper helper) {
		final net.minecraft.server.level.ServerPlayer player = newPlayer(helper);
		run(helper, player, "cast speed");
		GameTestAssertions.assertTrue(helper, player.hasEffect(MobEffects.SPEED), "no speed effect");
		helper.succeed();
	}

	@GameTest
	void castsJumpWithSoftLanding(final GameTestHelper helper) {
		final net.minecraft.server.level.ServerPlayer player = newPlayer(helper);
		run(helper, player, "cast jump");
		GameTestAssertions.assertTrue(helper, player.hasEffect(MobEffects.JUMP_BOOST), "no jump boost");
		GameTestAssertions.assertTrue(helper, player.hasEffect(MobEffects.SLOW_FALLING), "no slow falling");
		helper.succeed();
	}

	@GameTest
	void fireworksHurtNobody(final GameTestHelper helper) {
		final net.minecraft.server.level.ServerPlayer player = newPlayer(helper);
		run(helper, player, "cast fireworks");
		final List<FireworkRocketEntity> rockets = helper.getLevel().getEntitiesOfClass(FireworkRocketEntity.class,
				new AABB(player.blockPosition()).inflate(1.5));
		GameTestAssertions.assertValueEqual(helper, 1, rockets.size(), "number of rockets");

		final FireworkRocketEntity rocket = rockets.getFirst();
		final float health = player.getHealth();
		player.hurtServer(helper.getLevel(), helper.getLevel().damageSources().fireworks(rocket, null), 4);
		GameTestAssertions.assertValueEqual(helper, health, player.getHealth(), "health after the spell's rocket");

		// shows that the player could have been hurt
		rocket.removeTag("grubsplugin.spell");
		player.hurtServer(helper.getLevel(), helper.getLevel().damageSources().fireworks(rocket, null), 4);
		GameTestAssertions.assertTrue(helper, player.getHealth() < health, "an ordinary rocket did no damage");
		rocket.discard();
		helper.succeed();
	}

	@GameTest
	void refusesSecondSpellRightAway(final GameTestHelper helper) {
		final net.minecraft.server.level.ServerPlayer player = newPlayer(helper);
		run(helper, player, "cast nothing"); // must not start the cooldown
		run(helper, player, "cast speed");
		takePackets(player);
		run(helper, player, "cast jump");
		GameTestAssertions.assertTrue(helper, player.hasEffect(MobEffects.SPEED), "the first spell was refused");
		GameTestAssertions.assertFalse(helper, player.hasEffect(MobEffects.JUMP_BOOST), "the second spell was cast");
		GameTestAssertions.assertTrue(helper, takePackets(player).stream().anyMatch(packet ->
				packet instanceof final ClientboundSystemChatPacket chat
						&& chat.content().getString().contains("recharging")), "no message about the cooldown");
		helper.succeed();
	}

	@GameTest
	void chestCastsSpell(final GameTestHelper helper) {
		final net.minecraft.server.level.ServerPlayer player = newPlayer(helper);
		run(helper, player, "spellchest 54");
		assertChestOpened(helper, player, 54);
		click(player, 1, ClickType.PICKUP);
		click(player, 2, ClickType.PICKUP); // a second click before the menu closes doesn't count
		helper.runAfterDelay(2, () -> {
			GameTestAssertions.assertTrue(helper, player.hasEffect(MobEffects.SPEED), "no speed effect");
			GameTestAssertions.assertFalse(helper, player.hasEffect(MobEffects.JUMP_BOOST), "the second click also cast a spell");
			GameTestAssertions.assertTrue(helper, player.containerMenu == player.inventoryMenu, "the chest is still open");
			GameTestAssertions.assertTrue(helper, player.getInventory().isEmpty(), "the player got an item from the menu");
			helper.succeed();
		});
	}

	@GameTest
	void chestKeepsItemsApart(final GameTestHelper helper) {
		for (final ClickType type : List.of(ClickType.QUICK_MOVE, ClickType.SWAP, ClickType.THROW, ClickType.PICKUP)) {
			final net.minecraft.server.level.ServerPlayer player = newPlayer(helper);
			player.getInventory().setItem(0, new ItemStack(Items.DIRT));
			run(helper, player, "spellchest");
			assertChestOpened(helper, player, 3);
			final AbstractContainerMenu chest = player.containerMenu;
			click(player, 27 + 27, type); // the dirt, in the first hotbar slot
			click(player, 0, type);
			GameTestAssertions.assertTrue(helper, chest.getSlot(0).getItem().is(Items.FIREWORK_ROCKET), type + " changed the menu");
			GameTestAssertions.assertTrue(helper, chest.getCarried().isEmpty(), type + " picked up " + chest.getCarried());
			GameTestAssertions.assertTrue(helper, chest.getSlot(3).getItem().isEmpty(), type + " put an item into the menu");
			GameTestAssertions.assertTrue(helper, player.getInventory().getItem(0).is(Items.DIRT), type + " moved the player's item");
			GameTestAssertions.assertValueEqual(helper, 1, player.getInventory().countItem(Items.DIRT), "dirt after " + type);
			GameTestAssertions.assertValueEqual(helper, 0, player.getInventory().countItem(Items.FIREWORK_ROCKET), "rockets after " + type);
		}
		helper.succeed();
	}

	private static void assertChestOpened(final GameTestHelper helper, final net.minecraft.server.level.ServerPlayer player, final int icons) {
		GameTestAssertions.assertFalse(helper, player.containerMenu == player.inventoryMenu, "no chest opened");
		final long shown = player.containerMenu.slots.stream().filter(slot -> slot.container != player.getInventory())
				.filter(net.minecraft.world.inventory.Slot::hasItem).count();
		GameTestAssertions.assertValueEqual(helper, (long) icons, shown, "icons in the chest");
	}

	// As sent by a client
	private static void click(final net.minecraft.server.level.ServerPlayer player, final int slot, final ClickType type) {
		final AbstractContainerMenu menu = player.containerMenu;
		player.connection.handleContainerClick(new ServerboundContainerClickPacket(menu.containerId, menu.getStateId(),
				(short) slot, (byte) 0, type, new Int2ObjectOpenHashMap<>(), HashedStack.EMPTY));
	}

	private static void assertMenuOpened(final GameTestHelper helper, final net.minecraft.server.level.ServerPlayer player) {
		final List<Object> packets = takePackets(player);
		GameTestAssertions.assertValueEqual(helper, List.of(BUTTONS), menus(packets), "menus");
		GameTestAssertions.assertFalse(helper, packets.stream().anyMatch(ClientboundSystemChatPacket.class::isInstance),
				"opening the menu also sent a chat message");
	}

	// The commands on the buttons of each menu
	private static List<List<String>> menus(final List<Object> packets) {
		final List<List<String>> menus = new ArrayList<>();
		for (final Object packet : packets) {
			if (packet instanceof final ClientboundShowDialogPacket show) {
				menus.add(((MultiActionDialog) show.dialog().value()).actions().stream()
						.map(button -> ((StaticAction) button.action().orElseThrow()).value())
						.map(click -> ((ClickEvent.RunCommand) click).command())
						.toList());
			}
		}
		return menus;
	}

	private static List<Object> takePackets(final net.minecraft.server.level.ServerPlayer player) {
		final Connection connection = ((ServerCommonPacketListenerImplAccessor_GameTest) player.connection).gametest$connection();
		connection.flushChannel();
		final EmbeddedChannel channel = (EmbeddedChannel) ((ConnectionAccessor_GameTest) connection).gametest$channel();
		final List<Object> packets = new ArrayList<>();
		for (Object packet = channel.readOutbound(); packet != null; packet = channel.readOutbound()) {
			packets.add(packet);
		}
		return packets;
	}

	// The menu is opened by player name, and the normal mock players all have the same one
	private static net.minecraft.server.level.ServerPlayer newPlayer(final GameTestHelper helper) {
		final UUID id = UUID.randomUUID();
		final CommonListenerCookie cookie = CommonListenerCookie.createInitial(
				new GameProfile(id, ".spell-" + id.toString().substring(0, 8)), false); // Bedrock names start with a dot
		final MinecraftServer server = helper.getLevel().getServer();
		final net.minecraft.server.level.ServerPlayer player = new net.minecraft.server.level.ServerPlayer(
				server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
		final Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection); // connects it
		server.getPlayerList().placeNewPlayer(connection, player, cookie);
		final BlockPos origin = helper.absolutePos(BlockPos.ZERO);
		player.teleportTo(helper.getLevel(), origin.getX() + 0.5, origin.getY() + 1, origin.getZ() + 0.5, Set.of(), 0, 0, true);
		player.setGameMode(GameType.SURVIVAL);
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket()); // can't be hurt before this
		return player;
	}

	private static void run(final GameTestHelper helper, final net.minecraft.server.level.ServerPlayer player, final String command) {
		try (CauseStackManager.StackFrame frame = Sponge.server().causeStackManager().pushCauseFrame()) {
			frame.pushCause((ServerPlayer) player);
			helper.getLevel().getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), command);
		}
	}
}
