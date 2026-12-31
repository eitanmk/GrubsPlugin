package com.selfequalsthis.grubsplugin.module.moduleloader;

import java.util.ArrayList;
import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.spongepowered.api.command.Command;
import org.spongepowered.api.command.CommandExecutor;
import org.spongepowered.api.command.CommandResult;
import org.spongepowered.api.command.parameter.CommandContext;
import org.spongepowered.api.command.parameter.Parameter;
import org.spongepowered.api.service.pagination.PaginationList;

import com.selfequalsthis.grubsplugin.command.AbstractGrubsCommandHandlers;
import com.selfequalsthis.grubsplugin.util.PlayerResolver;

public class ModuleLoaderCommandHandlers extends AbstractGrubsCommandHandlers {

	private final ModuleManager modules;
	private final PlayerResolver completer;
	private final Parameter.Value<String> enableModuleParam;
	private final Parameter.Value<String> disableModuleParam;

	ModuleLoaderCommandHandlers(final ModuleLoaderModule module, final ModuleManager modules) {
		super(module);
		this.modules = modules;
		this.completer = new PlayerResolver(module.getGame());

		this.enableModuleParam = Parameter.string()
				.key("moduleName")
				.completer((context, currentInput) ->
						this.completer.completeNames(this.namesExcept(ModuleManager.State.ENABLED), currentInput))
				.build();

		this.disableModuleParam = Parameter.string()
				.key("moduleName")
				.completer((context, currentInput) ->
						this.completer.completeNames(this.namesExcept(ModuleManager.State.DISABLED), currentInput))
				.build();

		final Command.Parameterized enableCmd = this.buildCommand(Command.builder()
				.shortDescription(Component.text("Enable specified GrubsPlugin module"))
				.addParameter(this.enableModuleParam)
				.executor(new EnableSubcommand()));

		final Command.Parameterized disableCmd = this.buildCommand(Command.builder()
				.shortDescription(Component.text("Disable specified GrubsPlugin module"))
				.addParameter(this.disableModuleParam)
				.executor(new DisableSubcommand()));

		this.addCommand("gpmodule", "grubsplugin.command.gpmodule", Command.builder()
				.shortDescription(Component.text("Manage GrubsPlugin modules"))
				.extendedDescription(Component.text("List, enable/disable GrubsPlugin modules"))
				.addChild(enableCmd, "enable")
				.addChild(disableCmd, "disable")
				.executor(new ListSubcommand()));
	}

	// A failed module can be enabled, to try again, and also disabled
	private List<String> namesExcept(final ModuleManager.State state) {
		return this.modules.names().stream().filter(name -> this.modules.state(name) != state).toList();
	}

	private static CommandResult error(final String message) {
		return CommandResult.error(Component.text(message));
	}

	private static Component action(final String text, final NamedTextColor color, final String commandText) {
		return Component.text(text, color).clickEvent(ClickEvent.runCommand(commandText));
	}

	private class ListSubcommand implements CommandExecutor {

		@Override
		public CommandResult execute(final CommandContext context) {
			final List<Component> contents = new ArrayList<>();
			for (final String key : modules.names()) {
				final String enableCommand = "/gpmodule enable " + key;
				final String disableCommand = "/gpmodule disable " + key;

				final TextComponent.Builder pageItem = Component.text();
				switch (modules.state(key)) {
					case ENABLED -> pageItem
							.append(Component.text("[X] " + key + " | "))
							.append(action("Disable", NamedTextColor.DARK_RED, disableCommand));
					case DISABLED -> pageItem
							.append(Component.text("[ ] " + key + " | "))
							.append(action("Enable", NamedTextColor.GREEN, enableCommand));
					case FAILED -> pageItem
							.append(Component.text("[!] " + key + " (failed) | "))
							.append(action("Retry", NamedTextColor.GREEN, enableCommand))
							.append(Component.text(" | "))
							.append(action("Disable", NamedTextColor.DARK_RED, disableCommand));
				}
				contents.add(pageItem.build());
			}

			PaginationList.builder()
					.title(Component.text("GrubsPlugin Modules"))
					.contents(contents)
					.sendTo(context.cause().audience());

			return CommandResult.success();
		}
	}

	private class EnableSubcommand implements CommandExecutor {

		@Override
		public CommandResult execute(final CommandContext context) {
			final String moduleName = context.requireOne(enableModuleParam);

			if (!modules.names().contains(moduleName)) {
				return error("Unknown module [" + moduleName + "].");
			}

			final ModuleManager.Result result = modules.enable(moduleName);
			if (result.moduleError().isPresent()) {
				return error("Module [" + moduleName + "] failed to start: " + result.moduleError().get()
						+ result.saveError().map(e -> ". It also stays disabled after a restart, because "
								+ "the change could not be saved: " + e).orElse(""));
			}
			if (result.saveError().isPresent()) {
				return error("Module [" + moduleName + "] is enabled now, but will be disabled again after a restart, "
						+ "because the change could not be saved: " + result.saveError().get());
			}
			if (result.alreadyDone() && !result.savedChange()) {
				return error("Module [" + moduleName + "] already enabled.");
			}

			context.sendMessage(Component.text(result.alreadyDone()
					? "Module [" + moduleName + "] was already enabled, and now stays enabled after a restart."
					: "Module [" + moduleName + "] enabled."));
			return CommandResult.success();
		}
	}

	private class DisableSubcommand implements CommandExecutor {

		@Override
		public CommandResult execute(final CommandContext context) {
			final String moduleName = context.requireOne(disableModuleParam);

			if (!modules.names().contains(moduleName)) {
				return error("Unknown module [" + moduleName + "].");
			}

			final ModuleManager.Result result = modules.disable(moduleName);
			if (result.moduleError().isPresent()) {
				return error("Module [" + moduleName + "] is disabled now, but had an error while stopping: "
						+ result.moduleError().get()
						+ result.saveError().map(e -> ". It will also be enabled again after a restart, because "
								+ "the change could not be saved: " + e).orElse(""));
			}
			if (result.saveError().isPresent()) {
				return error("Module [" + moduleName + "] is disabled now, but will be enabled again after a restart, "
						+ "because the change could not be saved: " + result.saveError().get());
			}
			if (result.alreadyDone() && !result.savedChange()) {
				return error("Module [" + moduleName + "] not enabled.");
			}

			context.sendMessage(Component.text(result.alreadyDone()
					? "Module [" + moduleName + "] was already disabled, and now stays disabled after a restart."
					: "Module [" + moduleName + "] disabled."));
			return CommandResult.success();
		}
	}
}
