package com.selfequalsthis.grubsplugin.util;

import java.util.List;
import java.util.stream.Collectors;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.spongepowered.api.Server;
import org.spongepowered.api.command.CommandResult;
import org.spongepowered.api.command.exception.CommandException;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.world.DefaultWorldKeys;
import org.spongepowered.api.world.gamerule.GameRules;
import org.spongepowered.api.world.server.storage.ServerWorldProperties;

/**
 * A menu of buttons that each run a command as the player. Unlike clickable chat, it also works for
 * Bedrock players, because Geyser turns Minecraft's dialogs into Bedrock forms.
 * Sponge has no API for dialogs, so this goes through the vanilla /dialog command.
 */
public record DialogMenu(String title, String text, List<Button> buttons) {

	/** @param command what to run, with the slash */
	public record Button(String label, String command) {
	}

	public DialogMenu {
		if (buttons.isEmpty()) {
			throw new IllegalArgumentException("Minecraft doesn't accept a menu without buttons");
		}
		buttons = List.copyOf(buttons);
	}

	/** Opens the menu for the player. Has to run on the server thread. */
	public void open(final Server server, final ServerPlayer player) throws CommandException {
		// /dialog needs op permissions, so the server runs it. Without feedback turned off, every op would get
		// a chat message that the dialog was displayed.
		final ServerWorldProperties rules = server.worldManager()
				.world(DefaultWorldKeys.DEFAULT).orElseThrow().properties();
		final boolean feedback = rules.gameRule(GameRules.SEND_COMMAND_FEEDBACK.get());
		final CommandResult result;
		rules.setGameRule(GameRules.SEND_COMMAND_FEEDBACK.get(), false);
		try {
			result = server.commandManager().process(
					server.game().systemSubject(), Audience.empty(),
					"minecraft:dialog show " + quote(player.name()) + " " + this.toSnbt());
		} finally {
			rules.setGameRule(GameRules.SEND_COMMAND_FEEDBACK.get(), feedback);
		}
		if (!result.isSuccess()) {
			throw new CommandException(result.errorMessage()
					.orElse(Component.text("The menu could not be opened.")));
		}
	}

	String toSnbt() {
		final String actions = this.buttons.stream()
				.map(button -> "{label:" + quote(button.label())
						+ ",action:{type:\"minecraft:run_command\",command:" + quote(button.command()) + "}}")
				.collect(Collectors.joining(","));
		return "{type:\"minecraft:multi_action\",title:" + quote(this.title)
				+ ",body:{type:\"minecraft:plain_message\",contents:" + quote(this.text) + "}"
				+ ",columns:1,actions:[" + actions + "],exit_action:{label:\"Close\"}}";
	}

	private static String quote(final String text) {
		return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
	}
}
