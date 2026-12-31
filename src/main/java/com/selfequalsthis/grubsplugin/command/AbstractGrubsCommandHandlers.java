package com.selfequalsthis.grubsplugin.command;

import java.util.HashMap;
import java.util.Map;

import org.spongepowered.api.command.Command;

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
		final Command.Parameterized built = builder
				.executionRequirements(cause -> this.owner.areCommandsActive()
						&& (permission == null || cause.hasPermission(permission)))
				.build();
		this.commands.put(alias, built);
	}

	public Map<String, Command.Parameterized> getCommands() {
		return this.commands;
	}
}
