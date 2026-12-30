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
		final Command.Parameterized built = builder
				.executionRequirements(cause -> this.owner.areCommandsActive())
				.build();
		this.commands.put(alias, built);
	}

	public Map<String, Command.Parameterized> getCommands() {
		return this.commands;
	}
}
