package com.selfequalsthis.grubsplugin.command;

import java.util.List;

import net.minecraft.gametest.framework.GameTestHelper;
import org.spongepowered.api.Sponge;
import org.spongepowered.api.command.CommandCause;
import org.spongepowered.api.command.manager.CommandMapping;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.event.CauseStackManager;
import org.spongepowered.api.event.EventContextKeys;
import org.spongepowered.api.service.permission.SubjectData;
import org.spongepowered.api.util.Tristate;
import org.spongepowered.common.test.gametest.GameTest;
import org.spongepowered.common.test.gametest.GameTestAssertions;
import org.spongepowered.common.test.gametest.GameTestGroup;

// Regression tests for command permissions being dropped, which let any player use every command.
// These only ask whether a command may run. Nothing is executed, so no plugin data is written.
@GameTestGroup("command_permission")
public final class CommandPermissionGameTests {

	private static final List<String> RESTRICTED = List.of("gpmodule", "fetch", "send", "tpset", "tpdel",
			"wrlist", "wrinfo", "wrmode");
	private static final List<String> UNRESTRICTED = List.of("goto", "tplist", "tpinfo");

	@GameTest
	void restrictedCommandsNeedPermission(final GameTestHelper helper) {
		final ServerPlayer player = mockPlayer(helper);
		for (final String alias : RESTRICTED) {
			GameTestAssertions.assertFalse(helper, canExecute(player, alias),
					"/" + alias + " is allowed without its permission");
		}
		helper.succeed();
	}

	@GameTest
	void permissionAllowsOnlyItsOwnCommand(final GameTestHelper helper) {
		final ServerPlayer player = mockPlayer(helper);
		for (final String granted : RESTRICTED) {
			setPermission(player, granted, Tristate.TRUE);
			for (final String alias : RESTRICTED) {
				final boolean expected = alias.equals(granted);
				GameTestAssertions.assertTrue(helper, canExecute(player, alias) == expected,
						"/" + alias + (expected ? " is denied" : " is allowed") + " with only the " + granted + " permission");
			}
			setPermission(player, granted, Tristate.FALSE);
		}
		helper.succeed();
	}

	// Also fails if the modules never loaded, which would deny every command
	@GameTest
	void unrestrictedCommandsNeedNoPermission(final GameTestHelper helper) {
		final ServerPlayer player = mockPlayer(helper);
		for (final String alias : UNRESTRICTED) {
			GameTestAssertions.assertTrue(helper, canExecute(player, alias), "/" + alias + " is denied");
		}
		helper.succeed();
	}

	// The permissions have to be denied explicitly. The game test server has op level 0, so Sponge
	// treats every player as an op and allows any permission that is not set.
	private static ServerPlayer mockPlayer(final GameTestHelper helper) {
		final ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayerInLevel();
		for (final String alias : RESTRICTED) {
			setPermission(player, alias, Tristate.FALSE);
		}
		return player;
	}

	private static void setPermission(final ServerPlayer player, final String alias, final Tristate value) {
		player.transientSubjectData()
				.setPermission(SubjectData.GLOBAL_CONTEXT, "grubsplugin.command." + alias, value)
				.join();
	}

	private static boolean canExecute(final ServerPlayer player, final String alias) {
		final CommandMapping mapping = Sponge.server().commandManager().commandMapping(alias)
				.orElseThrow(() -> new IllegalStateException("/" + alias + " is not registered"));
		try (CauseStackManager.StackFrame frame = Sponge.server().causeStackManager().pushCauseFrame()) {
			frame.pushCause(player);
			frame.addContext(EventContextKeys.SUBJECT, player);
			return mapping.registrar().canExecute(CommandCause.create(), mapping);
		}
	}
}
