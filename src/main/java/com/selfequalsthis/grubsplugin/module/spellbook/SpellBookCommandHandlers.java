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
import com.selfequalsthis.grubsplugin.util.ChestMenu;
import com.selfequalsthis.grubsplugin.util.PlayerResolver;

public class SpellBookCommandHandlers extends AbstractGrubsCommandHandlers {

	private final SpellBookModule module;
	private final Parameter.Value<String> spellParam;
	private final Parameter.Value<Integer> sizeParam;

	SpellBookCommandHandlers(final SpellBookModule module) {
		super(module);
		this.module = module;

		final PlayerResolver completer = new PlayerResolver(module.getGame());
		this.spellParam = Parameter.string()
				.key("spell")
				.completer((context, currentInput) -> completer.completeNames(
						Arrays.stream(Spell.values()).map(Spell::commandName).toList(), currentInput))
				.build();

		this.sizeParam = Parameter.rangedInteger(1, ChestMenu.MAX_BUTTONS)
				.key("icons")
				.optional()
				.build();

		this.addCommand("spellbook", Command.builder()
				.shortDescription(Component.text("Get a spell book. Use it to open the spell menu."))
				.executor(this::giveBook));

		this.addCommand("spells", Command.builder()
				.shortDescription(Component.text("Open the spell menu."))
				.executor(this::openMenu));

		this.addCommand("spellchest", Command.builder()
				.shortDescription(Component.text("Try the spell menu as a chest, with samples up to the given number of icons."))
				.addParameter(this.sizeParam)
				.executor(this::openChest));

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

	private CommandResult openChest(final CommandContext context) throws CommandException {
		this.module.openChest(requirePlayer(context), context.one(this.sizeParam).orElse(0));
		return CommandResult.success();
	}

	private CommandResult cast(final CommandContext context) throws CommandException {
		final ServerPlayer player = requirePlayer(context);
		final String name = context.requireOne(this.spellParam);
		final Spell spell = Spell.byCommandName(name).orElseThrow(() ->
				new CommandException(Component.text("Unknown spell [" + name + "].")));
		if (!this.module.cast(player, spell)) {
			return CommandResult.error(Component.text(SpellBookModule.RECHARGING));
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
