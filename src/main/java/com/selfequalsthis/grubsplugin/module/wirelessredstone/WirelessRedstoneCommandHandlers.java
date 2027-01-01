package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.spongepowered.api.command.Command;
import org.spongepowered.api.command.CommandCompletion;
import org.spongepowered.api.command.CommandExecutor;
import org.spongepowered.api.command.CommandResult;
import org.spongepowered.api.command.exception.CommandException;
import org.spongepowered.api.command.parameter.CommandContext;
import org.spongepowered.api.command.parameter.Parameter;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.service.pagination.PaginationList;
import org.spongepowered.api.world.server.ServerWorld;

import com.selfequalsthis.grubsplugin.command.AbstractGrubsCommandHandlers;

public class WirelessRedstoneCommandHandlers extends AbstractGrubsCommandHandlers {

	private final WirelessRedstoneModule module;

	private final Parameter.Value<String> channelParam;
	private final Parameter.Value<String> optionalChannelParam;
	private final Parameter.Value<ChannelMode> modeParam;
	private final Parameter.Value<ServerWorld> worldParam;

	WirelessRedstoneCommandHandlers(final WirelessRedstoneModule module) {
		super(module);
		this.module = module;

		this.channelParam = Parameter.string()
				.key("channel")
				.completer(this::completeChannels)
				.build();

		this.optionalChannelParam = Parameter.string()
				.key("channel")
				.completer(this::completeChannels)
				.optional()
				.build();

		final Map<String, ChannelMode> modes = new LinkedHashMap<>();
		for (final ChannelMode mode : ChannelMode.values()) {
			modes.put(nameOf(mode), mode);
		}
		this.modeParam = Parameter.choices(ChannelMode.class, modes)
				.key("mode")
				.build();

		this.worldParam = Parameter.world()
				.key("world")
				.optional()
				.build();

		this.addCommand("wrlist", "grubsplugin.command.wrlist", Command.builder()
				.shortDescription(Component.text("List the wireless redstone channels."))
				.executor(new WrlistCommand()));

		this.addCommand("wrinfo", "grubsplugin.command.wrinfo", Command.builder()
				.shortDescription(Component.text("Show the signs on a wireless redstone channel, or on the channel of the sign or torch you are looking at."))
				.addParameter(this.optionalChannelParam)
				.addParameter(this.worldParam)
				.executor(new WrinfoCommand()));

		this.addCommand("wrmode", "grubsplugin.command.wrmode", Command.builder()
				.shortDescription(Component.text("Make a wireless redstone channel follow its transmitters, or turn it on, off or into signs."))
				.addParameter(this.channelParam)
				.addParameter(this.modeParam)
				.addParameter(this.worldParam)
				.executor(new WrmodeCommand()));
	}

	private List<CommandCompletion> completeChannels(final CommandContext context, final String currentInput) {
		final String world = context.cause().first(ServerPlayer.class)
				.map(player -> player.world().key().asString()).orElse(null);
		return this.module.network().channels().stream()
				.filter(channel -> world == null || channel.world().equals(world))
				.map(this::displayName)
				.sorted(String.CASE_INSENSITIVE_ORDER)
				.flatMap(name -> completion(name, currentInput).stream())
				.distinct()
				.map(CommandCompletion::of)
				.toList();
	}

	/** What to suggest for a channel, if it starts with the input. That can have an opening quote. */
	static Optional<String> completion(final String channel, final String currentInput) {
		final boolean quoted = currentInput.startsWith("\"");
		final String typed = quoted ? currentInput.substring(1) : currentInput;
		if (!channel.toLowerCase(Locale.ROOT).startsWith(typed.toLowerCase(Locale.ROOT))) {
			return Optional.empty();
		}
		return Optional.of(quoted ? quote(channel) : asArgument(channel));
	}

	/** The channel name as it has to be typed in a command. */
	static String asArgument(final String channel) {
		// the only characters Minecraft accepts without quotes
		return channel.matches("[0-9A-Za-z_.+-]+") ? channel : quote(channel);
	}

	private static String quote(final String text) {
		return '"' + text.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
	}

	// As typed on its oldest sign, because keys are in lower case
	private String displayName(final ChannelKey channel) {
		return this.module.network().signs(channel).getFirst().label().channel();
	}

	private static String nameOf(final ChannelMode mode) {
		return mode.name().toLowerCase(Locale.ROOT);
	}

	private String describeState(final ChannelKey channel) {
		return switch (this.module.network().state(channel)) {
			case ON -> "on";
			case OFF -> "off";
			case SIGNS -> this.module.network().mode(channel) == ChannelMode.SIGNS ? "all signs" : "no transmitters";
			case UNKNOWN -> "unknown until its transmitters are loaded";
		};
	}

	private String describeSign(final WirelessSign sign) {
		final String role = switch (sign.role()) {
			case TRANSMITTER -> "Transmitter";
			case RECEIVER -> "Receiver";
			case INVERTED_RECEIVER -> "Inverted receiver";
		};
		// blocks in unloaded chunks don't change, so what was seen last is still true
		final String state = sign.role().isReceiver()
				? this.module.updater().lastSeenAsTorch(sign.location()).map(torch -> torch ? "torch" : "sign").orElse("not loaded yet")
				: this.module.network().power(sign.location()).map(powered -> powered ? "powered" : "not powered").orElse("not loaded yet");
		return role + " at " + sign.location().position() + ": " + state;
	}

	private static String count(final long number, final String name) {
		return number + " " + name + (number == 1 ? "" : "s");
	}

	/** @throws CommandException with a message for the player, unless the channel exists */
	private ChannelKey findChannel(final CommandContext context, final String name) throws CommandException {
		final String world;
		final Optional<ServerWorld> namedWorld = context.one(this.worldParam);
		if (namedWorld.isPresent()) {
			world = namedWorld.get().key().asString();
		} else if (context.cause().root() instanceof final ServerPlayer player) {
			world = player.world().key().asString();
		} else {
			throw new CommandException(Component.text("Only players can leave out the world. Add it at the end, such as minecraft:overworld."));
		}

		final ChannelKey channel = new ChannelKey(world, name);
		if (!this.module.network().channels().contains(channel)) {
			throw new CommandException(Component.text("No channel '" + name + "' in " + world + "."));
		}
		return channel;
	}

	/** @throws CommandException with a message for the player, if they aren't looking at a registered sign */
	private ChannelKey findChannelLookedAt(final CommandContext context) throws CommandException {
		if (!(context.cause().root() instanceof final ServerPlayer player)) {
			throw new CommandException(Component.text("Only players can leave out the channel."));
		}
		return WirelessBlocks.lookedAt(player, location -> this.module.network().sign(location).isPresent())
				.flatMap(location -> this.module.network().sign(location))
				.map(WirelessSign::channel)
				.orElseThrow(() -> new CommandException(Component.text(
						"Look at a wireless redstone sign or its torch, or name a channel.")));
	}

	private class WrlistCommand implements CommandExecutor {
		@Override
		public CommandResult execute(final CommandContext context) {
			final List<ChannelKey> channels = new ArrayList<>(module.network().channels());
			if (channels.isEmpty()) {
				return CommandResult.error(Component.text("There are no wireless redstone channels."));
			}
			channels.sort(Comparator.comparing(ChannelKey::world).thenComparing(ChannelKey::name));

			final List<Component> contents = new ArrayList<>();
			for (final ChannelKey channel : channels) {
				final List<WirelessSign> signs = module.network().signs(channel);
				final long receivers = signs.stream().filter(sign -> sign.role().isReceiver()).count();
				final String name = displayName(channel);
				contents.add(Component.text(name + " (" + channel.world() + "): " + describeState(channel)
								+ ", " + count(signs.size() - receivers, "transmitter")
								+ ", " + count(receivers, "receiver")
								+ ", mode " + nameOf(module.network().mode(channel)))
						.clickEvent(ClickEvent.runCommand("/wrinfo " + asArgument(name) + " " + channel.world())));
			}

			PaginationList.builder()
					.title(Component.text("Wireless Redstone Channels"))
					.contents(contents)
					.sendTo(context.cause().audience());
			return CommandResult.success();
		}
	}

	private class WrinfoCommand implements CommandExecutor {
		@Override
		public CommandResult execute(final CommandContext context) throws CommandException {
			final Optional<String> name = context.one(optionalChannelParam);
			final ChannelKey channel = name.isPresent() ? findChannel(context, name.get()) : findChannelLookedAt(context);

			final List<Component> contents = new ArrayList<>();
			contents.add(Component.text("World: " + channel.world()));
			contents.add(Component.text("State: " + describeState(channel) + ", mode " + nameOf(module.network().mode(channel))));
			module.network().signs(channel).stream()
					.sorted(Comparator.comparing(WirelessSign::role))
					.forEach(sign -> contents.add(Component.text(describeSign(sign))));

			PaginationList.builder()
					.title(Component.text("Channel " + displayName(channel)))
					.contents(contents)
					.sendTo(context.cause().audience());
			return CommandResult.success();
		}
	}

	private class WrmodeCommand implements CommandExecutor {
		@Override
		public CommandResult execute(final CommandContext context) throws CommandException {
			final ChannelKey channel = findChannel(context, context.requireOne(channelParam));
			final ChannelMode mode = context.requireOne(modeParam);

			// the updater changes the receivers in the next tick
			module.network().setMode(channel, mode);

			final String until = " until you change its mode or the server restarts.";
			context.sendMessage(Component.text("Channel '" + displayName(channel) + "' " + switch (mode) {
				case AUTO -> "follows its transmitters.";
				case ON -> "stays on" + until;
				case OFF -> "stays off" + until;
				case SIGNS -> "shows all its receivers as signs" + until;
			}));
			return CommandResult.success();
		}
	}
}
