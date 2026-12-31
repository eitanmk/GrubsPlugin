package com.selfequalsthis.grubsplugin.module.moduleloader;

import java.util.ArrayList;
import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.spongepowered.api.command.Command;
import org.spongepowered.api.command.CommandExecutor;
import org.spongepowered.api.command.CommandResult;
import org.spongepowered.api.command.parameter.CommandContext;
import org.spongepowered.api.command.parameter.Parameter;
import org.spongepowered.api.service.pagination.PaginationList;

import com.selfequalsthis.grubsplugin.command.AbstractGrubsCommandHandlers;
import com.selfequalsthis.grubsplugin.module.AbstractGrubsModule;
import com.selfequalsthis.grubsplugin.util.PlayerResolver;

public class ModuleLoaderCommandHandlers extends AbstractGrubsCommandHandlers {

	private final ModuleLoaderModule moduleRef;
	private final PlayerResolver completer;
	private final Parameter.Value<String> enableModuleParam;
	private final Parameter.Value<String> disableModuleParam;

	public ModuleLoaderCommandHandlers(final ModuleLoaderModule module) {
		super(module);
		this.moduleRef = module;
		this.completer = new PlayerResolver(module.getGame());

		this.enableModuleParam = Parameter.string()
				.key("moduleName")
				.completer((context, currentInput) -> {
					final List<String> disabled = new ArrayList<>();
					for (final String key : this.moduleRef.allModules.keySet()) {
						if (!this.moduleRef.activeModules.containsKey(key)) {
							disabled.add(key);
						}
					}
					return this.completer.completeNames(disabled, currentInput);
				})
				.build();

		this.disableModuleParam = Parameter.string()
				.key("moduleName")
				.completer((context, currentInput) ->
						this.completer.completeNames(this.moduleRef.activeModules.keySet(), currentInput))
				.build();

		final Command.Parameterized enableCmd = Command.builder()
				.shortDescription(Component.text("Enable specified GrubsPlugin module"))
				.addParameter(this.enableModuleParam)
				.executor(new EnableSubcommand())
				.build();

		final Command.Parameterized disableCmd = Command.builder()
				.shortDescription(Component.text("Disable specified GrubsPlugin module"))
				.addParameter(this.disableModuleParam)
				.executor(new DisableSubcommand())
				.build();

		this.addCommand("gpmodule", "grubsplugin.command.gpmodule", Command.builder()
				.shortDescription(Component.text("Manage GrubsPlugin modules"))
				.extendedDescription(Component.text("List, enable/disable GrubsPlugin modules"))
				.addChild(enableCmd, "enable")
				.addChild(disableCmd, "disable")
				.executor(new ListSubcommand()));
	}

	private class ListSubcommand implements CommandExecutor {

		@Override
		public CommandResult execute(final CommandContext context) {
			final List<Component> contents = new ArrayList<>();
			for (final String key : moduleRef.allModules.keySet()) {
				final boolean enabled = moduleRef.activeModules.containsKey(key);
				final String statusText = enabled ? "[X]" : "[ ]";
				final String actionText = enabled ? "Disable" : "Enable";
				final String commandText = "/gpmodule " + (enabled ? "disable" : "enable") + " " + key;

				final Component pageItem = Component.text()
						.append(Component.text(statusText + " " + key + " | "))
						.append(
								Component.text(actionText, enabled ? NamedTextColor.DARK_RED : NamedTextColor.GREEN)
										.clickEvent(ClickEvent.runCommand(commandText))
						)
						.build();
				contents.add(pageItem);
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

			if (!moduleRef.allModules.containsKey(moduleName)) {
				context.sendMessage(Component.text("Unknown module [" + moduleName + "]."));
				return CommandResult.success();
			}

			if (moduleRef.activeModules.containsKey(moduleName)) {
				context.sendMessage(Component.text("Module [" + moduleName + "] already enabled."));
				return CommandResult.success();
			}

			final AbstractGrubsModule gm = moduleRef.allModules.get(moduleName);
			moduleRef.activeModules.put(moduleName, gm);
			moduleRef.getLogger().info("Enabling module [{}].", moduleName);
			gm.enable();
			moduleRef.saveActiveModules();
			context.sendMessage(Component.text("Module [" + moduleName + "] enabled."));
			return CommandResult.success();
		}
	}

	private class DisableSubcommand implements CommandExecutor {

		@Override
		public CommandResult execute(final CommandContext context) {
			final String moduleName = context.requireOne(disableModuleParam);

			if (!moduleRef.allModules.containsKey(moduleName)) {
				context.sendMessage(Component.text("Unknown module [" + moduleName + "]."));
				return CommandResult.success();
			}

			if (!moduleRef.activeModules.containsKey(moduleName)) {
				context.sendMessage(Component.text("Module [" + moduleName + "] not enabled."));
				return CommandResult.success();
			}

			final AbstractGrubsModule gm = moduleRef.allModules.get(moduleName);
			moduleRef.activeModules.remove(moduleName);
			moduleRef.getLogger().info("Disabling module [{}].", moduleName);
			gm.disable();
			moduleRef.saveActiveModules();
			context.sendMessage(Component.text("Module [" + moduleName + "] disabled."));
			return CommandResult.success();
		}
	}
}
