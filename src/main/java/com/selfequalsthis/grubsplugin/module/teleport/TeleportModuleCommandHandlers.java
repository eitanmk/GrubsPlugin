package com.selfequalsthis.grubsplugin.module.teleport;

import java.util.*;
import java.util.stream.Collectors;

import com.selfequalsthis.grubsplugin.util.PlayerResolver;
import net.kyori.adventure.text.Component;
import org.spongepowered.api.Game;
import org.spongepowered.api.command.Command;
import org.spongepowered.api.command.CommandExecutor;
import org.spongepowered.api.command.CommandResult;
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
						this.playerResolver.completeNames(this.getPublicPresetNames(), currentInput))
				.build();

		this.gotoTargetParam = Parameter.string()
				.key("target")
				.completer((context, currentInput) -> {
					final Set<String> candidates = new LinkedHashSet<>();
					candidates.addAll(this.moduleRef.playerSpecialLocations.keySet());
					candidates.addAll(this.getPublicPresetNames());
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
					candidates.addAll(this.getPublicPresetNames());
					candidates.addAll(this.playerResolver.onlinePlayerNames());
					return this.playerResolver.completeNames(candidates, currentInput);
				})
				.build();

		this.deletablePresetNameParam = Parameter.string()
				.key("name")
				.completer((context, currentInput) -> {
					final Set<String> candidates = new LinkedHashSet<>(this.getPublicPresetNames());
					candidates.addAll(this.getUnloadedPublicPresetNames());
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
				.shortDescription(Component.text("Teleport named player to another user or a saved preset."))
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


	private List<String> getPublicPresetNames() {
		final List<String> names = new ArrayList<>();
		for (final String key : this.moduleRef.teleportPresets.keySet()) {
			if (!key.contains(TeleportModule.SEPARATOR)) {
				names.add(key);
			}
		}
		return names;
	}

	private List<String> getUnloadedPublicPresetNames() {
		final List<String> names = new ArrayList<>();
		for (final String key : this.moduleRef.getUnloadedPresetKeys()) {
			if (!key.contains(TeleportModule.SEPARATOR)) {
				names.add(key);
			}
		}
		return names;
	}

	private static String joinSorted(final List<String> names) {
		return names.stream().sorted(String.CASE_INSENSITIVE_ORDER).collect(Collectors.joining(", "));
	}

	private TeleportModuleLocation locationOfPlayer(final ServerPlayer player) {
		final TeleportModuleLocation loc = new TeleportModuleLocation(this.moduleRef, this.game);
		loc.fromPlayer(player);
		return loc;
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
				final TeleportModuleLocation targetLoc = moduleRef.getPlayerSpecialLocation(executingPlayer.name(), argName);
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
				context.sendMessage(Component.text("Multiple matches: " + String.join(" ", matchedNames)));
				return CommandResult.success();
			}

			final String targetName = matchedNames.getFirst();
			final ServerPlayer onlineTarget = game.server().player(targetName).orElse(null);
			if (onlineTarget != null) {
				moduleRef.teleportPlayer(executingPlayer, locationOfPlayer(onlineTarget));
				return CommandResult.success();
			}

			final TeleportModuleLocation quitLoc = moduleRef.getPlayerSpecialLocation(targetName, "quit");
			if (quitLoc != null) {
				moduleRef.teleportPlayer(executingPlayer, quitLoc);
				return CommandResult.success();
			}

			return CommandResult.error(Component.text(moduleRef.playerSpecialLocations.get("quit")));
		}
	}

	private class FetchCommand implements CommandExecutor {
		@Override
		public CommandResult execute(final CommandContext context) {
			if (!(context.cause().root() instanceof final ServerPlayer executingPlayer)) {
				return CommandResult.error(Component.text("Only players can use /fetch."));
			}
			final Optional<ServerPlayer> optTarget = playerResolver.resolveOnlinePlayer(context, onlinePlayerParam);
			if (optTarget.isEmpty()) {
				return CommandResult.success();
			}
			moduleRef.teleportPlayer(optTarget.get(), locationOfPlayer(executingPlayer));
			return CommandResult.success();
		}
	}

	private class SendCommand implements CommandExecutor {
		@Override
		public CommandResult execute(final CommandContext context) {
			final Optional<ServerPlayer> optTarget = playerResolver.resolveOnlinePlayer(context, onlinePlayerParam);
			if (optTarget.isEmpty()) {
				return CommandResult.success();
			}
			final ServerPlayer target = optTarget.get();

			final String destQuery = context.requireOne(sendDestParam);
			if (moduleRef.teleportPresets.containsKey(destQuery)) {
				moduleRef.teleportPlayer(target, moduleRef.teleportPresets.get(destQuery));
				return CommandResult.success();
			}

			final Optional<ServerPlayer> optDest = playerResolver.resolveOnlinePlayer(context, sendDestParam);
			if (optDest.isEmpty()) {
				return CommandResult.success();
			}
			moduleRef.teleportPlayer(target, locationOfPlayer(optDest.get()));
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
			moduleRef.teleportPresets.put(argName, locationOfPlayer(executingPlayer));
			context.sendMessage(Component.text("Preset '" + argName + "' saved."));
			moduleRef.saveTeleportPresets();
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
				context.sendMessage(Component.text("Preset '" + argName + "' deleted."));
				moduleRef.saveTeleportPresets();
				return CommandResult.success();
			}

			return CommandResult.error(Component.text("Preset '" + argName + "' not found."));
		}
	}

	private class TplistCommand implements CommandExecutor {
		@Override
		public CommandResult execute(final CommandContext context) {
			final String msgIdentifier = "[Teleport] ";
			final List<String> loadedList = getPublicPresetNames();
			// unloaded presets can only be deleted, so only show them to players who can do that
			final List<String> unloadedList = context.cause().hasPermission(TPDEL_PERMISSION)
					? getUnloadedPublicPresetNames()
					: List.of();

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
								+ ": x=" + Math.floor(infoLoc.getLocation().x())
								+ ", z=" + Math.floor(infoLoc.getLocation().z())
								+ ", y=" + Math.floor(infoLoc.getLocation().y())
				));
				return CommandResult.success();
			}
			return CommandResult.error(Component.text("Preset '" + argName + "' not found."));
		}
	}
}
