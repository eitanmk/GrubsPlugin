package com.selfequalsthis.grubsplugin.module.spellbook;

import java.util.Arrays;

import net.kyori.adventure.text.Component;
import org.spongepowered.api.command.Command;
import org.spongepowered.api.command.CommandResult;
import org.spongepowered.api.command.exception.CommandException;
import org.spongepowered.api.command.parameter.CommandContext;
import org.spongepowered.api.command.parameter.Parameter;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;

import com.selfequalsthis.grubsplugin.command.AbstractGrubsCommandHandlers;
import com.selfequalsthis.grubsplugin.util.PlayerResolver;

public class SpellBookCommandHandlers extends AbstractGrubsCommandHandlers {

	private final SpellBookModule module;
	private final Parameter.Value<String> spellParam;

	SpellBookCommandHandlers(final SpellBookModule module) {
		super(module);
		this.module = module;

		final PlayerResolver completer = new PlayerResolver(module.getGame());
		this.spellParam = Parameter.string()
				.key("spell")
				.completer((context, currentInput) -> completer.completeNames(
						Arrays.stream(Spell.values()).map(Spell::commandName).toList(), currentInput))
				.build();

		this.addCommand("spellbook", Command.builder()
				.shortDescription(Component.text("Get a spell book. Use it to open the spell menu."))
				.executor(this::giveBook));

		this.addCommand("spells", Command.builder()
				.shortDescription(Component.text("Open the spell menu."))
				.executor(this::openMenu));

		this.addCommand("cast", Command.builder()
				.shortDescription(Component.text("Cast a spell."))
				.addParameter(this.spellParam)
				.executor(this::cast));
	}

	private CommandResult giveBook(final CommandContext context) throws CommandException {
		final ServerPlayer player = requirePlayer(context);
		if (!player.inventory().offer(SpellBookModule.createBook()).rejectedItems().isEmpty()) {
			return CommandResult.error(Component.text("Your inventory is full."));
		}
		context.sendMessage(Component.text("Here is your spell book. Hold it and use it to cast a spell."));
		return CommandResult.success();
	}

	private CommandResult openMenu(final CommandContext context) throws CommandException {
		this.module.openMenu(requirePlayer(context));
		return CommandResult.success();
	}

	private CommandResult cast(final CommandContext context) throws CommandException {
		final ServerPlayer player = requirePlayer(context);
		final String name = context.requireOne(this.spellParam);
		final Spell spell = Spell.byCommandName(name).orElseThrow(() ->
				new CommandException(Component.text("Unknown spell [" + name + "].")));
		if (!this.module.cast(player, spell)) {
			return CommandResult.error(Component.text("Your magic is recharging. Try again in a moment."));
		}
		return CommandResult.success();
	}

	private static ServerPlayer requirePlayer(final CommandContext context) throws CommandException {
		if (context.cause().root() instanceof final ServerPlayer player) {
			return player;
		}
		throw new CommandException(Component.text("Only players can use spells."));
	}
}
