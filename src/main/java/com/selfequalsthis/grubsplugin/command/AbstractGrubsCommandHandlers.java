package com.selfequalsthis.grubsplugin.command;

import java.util.HashMap;
import java.util.Map;

import org.spongepowered.api.command.Command;
import org.spongepowered.api.command.CommandExecutor;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;

import com.selfequalsthis.grubsplugin.AbstractGrubsComponent;

public abstract class AbstractGrubsCommandHandlers {

	protected final AbstractGrubsComponent owner;
	protected Map<String, Command.Parameterized> commands = new HashMap<>();

	protected AbstractGrubsCommandHandlers(final AbstractGrubsComponent owner) {
		this.owner = owner;
	}

	protected void addCommand(final String alias, final Command.Builder builder) {
		this.addCommand(alias, null, builder);
	}

	// The permission has to be checked here. Setting it with Command.Builder.permission()
	// doesn't work, because executionRequirements() overwrites it.
	protected void addCommand(final String alias, final String permission, final Command.Builder builder) {
		final Command.Parameterized built = this.buildCommand(builder
				.executionRequirements(cause -> this.owner.areCommandsActive()
						&& (permission == null || cause.hasPermission(permission))));
		this.commands.put(alias, built);
	}

	// Subcommands have to be built with this too, or command logging reports their errors as invalid commands.
	protected Command.Parameterized buildCommand(final Command.Builder builder) {
		final CommandExecutor executor = builder.build().executor().orElseThrow();
		return builder.executor(this.tracked(executor)).build();
	}

	// Tells command logging that the handler was reached, and whether it threw an unexpected exception
	private CommandExecutor tracked(final CommandExecutor executor) {
		return context -> {
			final ServerPlayer player = context.cause().first(ServerPlayer.class).orElse(null);
			if (player == null) {
				return executor.execute(context);
			}

			this.owner.getPlugin().setUnsuccessfulResult(player, "error");
			try {
				return executor.execute(context);
			} catch (final RuntimeException | Error e) {
				this.owner.getPlugin().setUnsuccessfulResult(player, "failed");
				throw e;
			}
		};
	}

	public Map<String, Command.Parameterized> getCommands() {
		return this.commands;
	}
}
