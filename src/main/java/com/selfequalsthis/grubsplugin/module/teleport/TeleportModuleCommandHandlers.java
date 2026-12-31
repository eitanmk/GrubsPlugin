package com.selfequalsthis.grubsplugin.module.teleport;

import java.util.*;
import java.util.stream.Collectors;

import com.selfequalsthis.grubsplugin.util.PlayerResolver;
import net.kyori.adventure.text.Component;
import org.spongepowered.api.Game;
import org.spongepowered.api.command.Command;
import org.spongepowered.api.command.CommandExecutor;
import org.spongepowered.api.command.CommandResult;
import org.spongepowered.api.command.exception.CommandException;
import org.spongepowered.api.command.parameter.CommandContext;
import org.spongepowered.api.command.parameter.Parameter;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;

import com.selfequalsthis.grubsplugin.command.AbstractGrubsCommandHandlers;

public class TeleportModuleCommandHandlers extends AbstractGrubsCommandHandlers {

	private static final String TPDEL_PERMISSION = "grubsplugin.command.tpdel";

	private final TeleportModule moduleRef;
	private final Game game;
	private final PlayerResolver playerResolver;

	private final Parameter.Value<String> newPresetNameParam;
	private final Parameter.Value<String> existingPresetNameParam;
	private final Parameter.Value<String> gotoTargetParam;
	private final Parameter.Value<String> onlinePlayerParam;
	private final Parameter.Value<String> sendDestParam;
	private final Parameter.Value<String> deletablePresetNameParam;

	public TeleportModuleCommandHandlers(final TeleportModule module, final Game game) {
		super(module);
		this.moduleRef = module;
		this.game = game;
		this.playerResolver = new PlayerResolver(game);

		this.newPresetNameParam = Parameter.string()
				.key("name")
				.build();

		this.existingPresetNameParam = Parameter.string()
				.key("name")
				.completer((context, currentInput) ->
						this.playerResolver.completeNames(this.moduleRef.teleportPresets.keySet(), currentInput))
				.build();

		this.gotoTargetParam = Parameter.string()
				.key("target")
				.completer((context, currentInput) -> {
					final Set<String> candidates = new LinkedHashSet<>();
					candidates.addAll(this.moduleRef.playerSpecialLocations.keySet());
					candidates.addAll(this.moduleRef.teleportPresets.keySet());
					candidates.addAll(this.playerResolver.knownPlayerNames());
					return this.playerResolver.completeNames(candidates, currentInput);
				})
				.build();

		this.onlinePlayerParam = Parameter.string()
				.key("player")
				.completer((context, currentInput) ->
						this.playerResolver.completeNames(this.playerResolver.onlinePlayerNames(), currentInput))
				.build();

		this.sendDestParam = Parameter.string()
				.key("destination")
				.completer((context, currentInput) -> {
					final Set<String> candidates = new LinkedHashSet<>();
					candidates.addAll(this.moduleRef.playerSpecialLocations.keySet());
					candidates.addAll(this.moduleRef.teleportPresets.keySet());
					candidates.addAll(this.playerResolver.onlinePlayerNames());
					return this.playerResolver.completeNames(candidates, currentInput);
				})
				.build();

		this.deletablePresetNameParam = Parameter.string()
				.key("name")
				.completer((context, currentInput) -> {
					final Set<String> candidates = new LinkedHashSet<>(this.moduleRef.teleportPresets.keySet());
					candidates.addAll(this.moduleRef.getUnloadedPresetNames());
					return this.playerResolver.completeNames(candidates, currentInput);
				})
				.build();

		this.addCommand("goto", Command.builder()
				.shortDescription(Component.text("Teleport to the named preset location or player."))
				.addParameter(this.gotoTargetParam)
				.executor(new GotoCommand()));

		this.addCommand("fetch", "grubsplugin.command.fetch", Command.builder()
				.shortDescription(Component.text("Teleports a named player to the current position."))
				.addParameter(this.onlinePlayerParam)
				.executor(new FetchCommand()));

		this.addCommand("send", "grubsplugin.command.send", Command.builder()
				.shortDescription(Component.text("Teleport named player to another user, a saved preset, or their own last, quit or grave location."))
				.addParameter(this.onlinePlayerParam)
				.addParameter(this.sendDestParam)
				.executor(new SendCommand()));

		this.addCommand("tpset", "grubsplugin.command.tpset", Command.builder()
				.shortDescription(Component.text("Create a new preset with the given name for the current position."))
				.addParameter(this.newPresetNameParam)
				.executor(new TpsetCommand()));

		this.addCommand("tpdel", TPDEL_PERMISSION, Command.builder()
				.shortDescription(Component.text("Delete a saved preset teleport location."))
				.addParameter(this.deletablePresetNameParam)
				.executor(new TpdelCommand()));

		this.addCommand("tplist", Command.builder()
				.shortDescription(Component.text("List saved teleport preset names."))
				.executor(new TplistCommand()));

		this.addCommand("tpinfo", Command.builder()
				.shortDescription(Component.text("Get the coordinates of a preset teleport location."))
				.addParameter(this.existingPresetNameParam)
				.executor(new TpinfoCommand()));
	}


	private static String joinSorted(final Collection<String> names) {
		return names.stream().sorted(String.CASE_INSENSITIVE_ORDER).collect(Collectors.joining(", "));
	}

	private class GotoCommand implements CommandExecutor {
		@Override
		public CommandResult execute(final CommandContext context) {
			if (!(context.cause().root() instanceof final ServerPlayer executingPlayer)) {
				return CommandResult.error(Component.text("Only players can use /goto."));
			}

			final String argName = context.requireOne(gotoTargetParam);

			// 1. Special player locations: last, quit, grave
			if (moduleRef.playerSpecialLocations.containsKey(argName)) {
				final TeleportModuleLocation targetLoc = moduleRef.getPlayerSpecialLocation(executingPlayer.uniqueId(), argName);
				if (targetLoc != null) {
					moduleRef.teleportPlayer(executingPlayer, targetLoc);
					return CommandResult.success();
				}
				return CommandResult.error(Component.text(moduleRef.playerSpecialLocations.get(argName)));
			}

			// 2. Named preset locations
			if (moduleRef.teleportPresets.containsKey(argName)) {
				moduleRef.teleportPlayer(executingPlayer, moduleRef.teleportPresets.get(argName));
				return CommandResult.success();
			}

			// 3. Online and cached offline players by prefix
			final String lowerArg = argName.toLowerCase(Locale.ROOT);
			final List<String> matchedNames = new ArrayList<>();
			for (final String knownName : playerResolver.knownPlayerNames()) {
				if (knownName.toLowerCase(Locale.ROOT).startsWith(lowerArg)) {
					matchedNames.add(knownName);
				}
			}

			if (matchedNames.isEmpty()) {
				return CommandResult.error(Component.text("No presets or players matching '" + argName + "'."));
			}

			if (matchedNames.size() > 1) {
				return CommandResult.error(Component.text("Multiple matches: " + String.join(" ", matchedNames)));
			}

			final String targetName = matchedNames.getFirst();
			final ServerPlayer onlineTarget = game.server().player(targetName).orElse(null);
			if (onlineTarget != null) {
				moduleRef.teleportPlayer(executingPlayer, TeleportModuleLocation.ofPlayer(onlineTarget));
				return CommandResult.success();
			}

			final TeleportModuleLocation quitLoc = playerResolver.cachedPlayerId(targetName)
					.map(playerId -> moduleRef.getPlayerSpecialLocation(playerId, "quit"))
					.orElse(null);
			if (quitLoc != null) {
				moduleRef.teleportPlayer(executingPlayer, quitLoc);
				return CommandResult.success();
			}

			return CommandResult.error(Component.text(moduleRef.playerSpecialLocations.get("quit")));
		}
	}

	private class FetchCommand implements CommandExecutor {
		@Override
		public CommandResult execute(final CommandContext context) throws CommandException {
			if (!(context.cause().root() instanceof final ServerPlayer executingPlayer)) {
				return CommandResult.error(Component.text("Only players can use /fetch."));
			}
			final ServerPlayer target = playerResolver.resolveOnlinePlayer(context, onlinePlayerParam);
			moduleRef.teleportPlayer(target, TeleportModuleLocation.ofPlayer(executingPlayer));
			return CommandResult.success();
		}
	}

	private class SendCommand implements CommandExecutor {
		@Override
		public CommandResult execute(final CommandContext context) throws CommandException {
			final ServerPlayer target = playerResolver.resolveOnlinePlayer(context, onlinePlayerParam);

			final String destQuery = context.requireOne(sendDestParam);
			// the locations of the player being sent, not of the one running the command
			if (moduleRef.playerSpecialLocations.containsKey(destQuery)) {
				final TeleportModuleLocation targetLoc = moduleRef.getPlayerSpecialLocation(target.uniqueId(), destQuery);
				if (targetLoc != null) {
					moduleRef.teleportPlayer(target, targetLoc);
					return CommandResult.success();
				}
				return CommandResult.error(Component.text(
						target.name() + ": " + moduleRef.playerSpecialLocations.get(destQuery)));
			}

			if (moduleRef.teleportPresets.containsKey(destQuery)) {
				moduleRef.teleportPlayer(target, moduleRef.teleportPresets.get(destQuery));
				return CommandResult.success();
			}

			final ServerPlayer dest = playerResolver.resolveOnlinePlayer(context, sendDestParam);
			moduleRef.teleportPlayer(target, TeleportModuleLocation.ofPlayer(dest));
			return CommandResult.success();
		}
	}

	private class TpsetCommand implements CommandExecutor {
		@Override
		public CommandResult execute(final CommandContext context) {
			if (!(context.cause().root() instanceof final ServerPlayer executingPlayer)) {
				return CommandResult.error(Component.text("Only players can use /tpset."));
			}

			final String argName = context.requireOne(newPresetNameParam);
			if (moduleRef.teleportPresets.containsKey(argName)) {
				return CommandResult.error(Component.text("Preset '" + argName + "' already exists."));
			}

			moduleRef.removeUnloadedPreset(argName);
			moduleRef.teleportPresets.put(argName, TeleportModuleLocation.ofPlayer(executingPlayer));
			if (!moduleRef.saveData()) {
				return CommandResult.error(Component.text("Preset '" + argName + "' can be used for now, but could not be saved."
						+ " It will be lost in a restart unless a later save works."));
			}
			context.sendMessage(Component.text("Preset '" + argName + "' saved."));
			return CommandResult.success();
		}
	}

	private class TpdelCommand implements CommandExecutor {
		@Override
		public CommandResult execute(final CommandContext context) {
			final String argName = context.requireOne(deletablePresetNameParam);
			final boolean removedLoaded = moduleRef.teleportPresets.remove(argName) != null;
			final boolean removedUnloaded = moduleRef.removeUnloadedPreset(argName);

			if (removedLoaded || removedUnloaded) {
				if (!moduleRef.saveData()) {
					return CommandResult.error(Component.text("Preset '" + argName + "' is gone for now, but the change could not be saved."
							+ " It will be back after a restart unless a later save works."));
				}
				context.sendMessage(Component.text("Preset '" + argName + "' deleted."));
				return CommandResult.success();
			}

			return CommandResult.error(Component.text("Preset '" + argName + "' not found."));
		}
	}

	private class TplistCommand implements CommandExecutor {
		@Override
		public CommandResult execute(final CommandContext context) {
			final String msgIdentifier = "[Teleport] ";
			final Set<String> loadedList = moduleRef.teleportPresets.keySet();
			// unloaded presets can only be deleted, so only show them to players who can do that
			final Set<String> unloadedList = context.cause().hasPermission(TPDEL_PERMISSION)
					? moduleRef.getUnloadedPresetNames()
					: Set.of();

			if (loadedList.isEmpty() && unloadedList.isEmpty()) {
				return CommandResult.error(Component.text(msgIdentifier + "No presets in list."));
			}
			if (!loadedList.isEmpty()) {
				context.sendMessage(Component.text(msgIdentifier + "Presets: " + joinSorted(loadedList)));
			}
			if (!unloadedList.isEmpty()) {
				context.sendMessage(Component.text(msgIdentifier + "Unloaded: " + joinSorted(unloadedList)));
			}
			return CommandResult.success();
		}
	}

	private class TpinfoCommand implements CommandExecutor {
		@Override
		public CommandResult execute(final CommandContext context) {
			final String argName = context.requireOne(existingPresetNameParam);
			if (moduleRef.teleportPresets.containsKey(argName)) {
				final TeleportModuleLocation infoLoc = moduleRef.teleportPresets.get(argName);
				context.sendMessage(Component.text(
						argName
								+ ": x=" + Math.floor(infoLoc.location().x())
								+ ", z=" + Math.floor(infoLoc.location().z())
								+ ", y=" + Math.floor(infoLoc.location().y())
				));
				return CommandResult.success();
			}
			return CommandResult.error(Component.text("Preset '" + argName + "' not found."));
		}
	}
}
