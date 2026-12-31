package com.selfequalsthis.grubsplugin.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import org.spongepowered.api.Game;
import org.spongepowered.api.command.CommandCompletion;
import org.spongepowered.api.command.exception.CommandException;
import org.spongepowered.api.command.parameter.CommandContext;
import org.spongepowered.api.command.parameter.Parameter;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.profile.GameProfile;

public class PlayerResolver {

    private final Game game;

    public PlayerResolver(final Game game) {
        this.game = game;
    }

    public List<String> onlinePlayerNames() {
        final List<String> names = new ArrayList<>();
        for (final ServerPlayer player : this.game.server().onlinePlayers()) {
            names.add(player.name());
        }
        return names;
    }

    public Set<String> knownPlayerNames() {
        final Set<String> names = new LinkedHashSet<>(this.onlinePlayerNames());
        for (final GameProfile profile : this.game.server().gameProfileManager().cache().all()) {
            profile.name().ifPresent(names::add);
        }
        return names;
    }

    /** Finds an offline player the server remembers. Only looks at saved names, so it never waits for the network. */
    public Optional<UUID> cachedPlayerId(final String name) {
        return this.game.server().gameProfileManager().cache().findByName(name).map(GameProfile::uniqueId);
    }

    public List<ServerPlayer> matchOnlinePlayers(final String prefix) {
        final String lower = prefix.toLowerCase(Locale.ROOT);
        final List<ServerPlayer> matches = new ArrayList<>();
        for (final ServerPlayer player : this.game.server().onlinePlayers()) {
            if (player.name().toLowerCase(Locale.ROOT).startsWith(lower)) {
                matches.add(player);
            }
        }
        return matches;
    }

    /**
     * @throws CommandException with a message for the player, unless exactly one online player matches
     */
    public ServerPlayer resolveOnlinePlayer(
            final CommandContext context,
            final Parameter.Value<String> param
    ) throws CommandException {
        final String query = context.requireOne(param);
        final List<ServerPlayer> matches = this.matchOnlinePlayers(query);

        if (matches.isEmpty()) {
            throw new CommandException(Component.text("No players matching '" + query + "'."));
        }

        if (matches.size() > 1) {
            final List<String> names = new ArrayList<>(matches.size());
            for (final ServerPlayer player : matches) {
                names.add(player.name());
            }
            throw new CommandException(Component.text("Multiple matches: " + String.join(" ", names)));
        }

        return matches.getFirst();
    }

    public List<CommandCompletion> completeNames(
            final Collection<String> candidates,
            final String currentInput
    ) {
        final String lowerInput = currentInput.toLowerCase(Locale.ROOT);
        final List<CommandCompletion> completions = new ArrayList<>();
        for (final String candidate : candidates) {
            if (candidate.toLowerCase(Locale.ROOT).startsWith(lowerInput)) {
                completions.add(CommandCompletion.of(candidate));
            }
        }
        return completions;
    }
}
