package com.selfequalsthis.grubsplugin.module.gameinfo;

import java.util.Optional;

import net.kyori.adventure.text.Component;
import org.spongepowered.api.Game;
import org.spongepowered.api.ResourceKey;
import org.spongepowered.api.block.BlockType;
import org.spongepowered.api.block.BlockTypes;
import org.spongepowered.api.command.Command;
import org.spongepowered.api.command.CommandExecutor;
import org.spongepowered.api.command.CommandResult;
import org.spongepowered.api.command.parameter.CommandContext;
import org.spongepowered.api.command.parameter.Parameter;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.registry.RegistryTypes;
import org.spongepowered.api.util.blockray.RayTrace;
import org.spongepowered.api.util.blockray.RayTraceResult;
import org.spongepowered.api.world.LocatableBlock;
import org.spongepowered.api.world.server.ServerWorld;

import com.selfequalsthis.grubsplugin.command.AbstractGrubsCommandHandlers;
import com.selfequalsthis.grubsplugin.util.PlayerResolver;

public class GameInfoCommandHandlers extends AbstractGrubsCommandHandlers {

	private static final int MAX_INSPECT_DISTANCE = 256;

	private final GameInfoModule gameInfoModule;
	private final Game game;
	private final PlayerResolver playerResolver;

	private final Parameter.Value<String> optionalPlayerParam;
	private final Parameter.Value<String> targetPlayerParam;

	public GameInfoCommandHandlers(final GameInfoModule module, final Game game) {
		super(module);
		this.gameInfoModule = module;
		this.game = game;
		this.playerResolver = new PlayerResolver(game);

		this.optionalPlayerParam = Parameter.string()
				.key("player")
				.optional()
				.completer((context, currentInput) ->
						this.playerResolver.completeNames(this.playerResolver.onlinePlayerNames(), currentInput))
				.build();

		this.targetPlayerParam = Parameter.string()
				.key("player")
				.completer((context, currentInput) ->
						this.playerResolver.completeNames(this.playerResolver.onlinePlayerNames(), currentInput))
				.build();

		this.addCommand("gettime", Command.builder()
				.shortDescription(Component.text("Get the current game time."))
				.executor(new GetTimeCommand()));

		this.addCommand("getcoords", Command.builder()
				.shortDescription(Component.text("Get own position, or provided player's position."))
				.addParameter(this.optionalPlayerParam)
				.executor(new GetCoordsCommand()));

		this.addCommand("sendcoords", Command.builder()
				.shortDescription(Component.text("Send current position to another player."))
				.addParameter(this.targetPlayerParam)
				.executor(new SendCoordsCommand()));

		this.addCommand("blockinfo", Command.builder()
				.shortDescription(Component.text("Inspect the targeted block's namespaced key and position."))
				.executor(new BlockInfoCommand()));
	}

	private class GetTimeCommand implements CommandExecutor {
		@Override
		public CommandResult execute(final CommandContext context) {
			final Optional<ServerWorld> optWorld;
			if (context.cause().root() instanceof final ServerPlayer executingPlayer) {
				optWorld = Optional.of(executingPlayer.world());
			} else {
				optWorld = game.server().worldManager().world(ResourceKey.minecraft("overworld"));
			}

			if (optWorld.isEmpty()) {
				return CommandResult.error(Component.text("Unable to determine target world."));
			}

			final long totalTicks = optWorld.get().properties().dayTime().asTicks().ticks();
			final long day = Math.floorDiv(totalTicks, 24000L);
			final long timeOfDay = Math.floorMod(totalTicks, 24000L);
			final long shiftedTicks = (timeOfDay + 6000L) % 24000L;
			final long hour = shiftedTicks / 1000L;
			final long minute = (shiftedTicks % 1000L) * 60L / 1000L;

			final String clock = String.format("%02d:%02d", hour, minute);
			context.sendMessage(Component.text("Current time is: " + clock + " (Day " + day + ")"));
			return CommandResult.success();
		}
	}

	private class GetCoordsCommand implements CommandExecutor {
		@Override
		public CommandResult execute(final CommandContext context) {
			if (context.hasAny(optionalPlayerParam)) {
				final Optional<ServerPlayer> optTarget =
						playerResolver.resolveOnlinePlayer(context, optionalPlayerParam);
				if (optTarget.isEmpty()) {
					return CommandResult.success();
				}

				final ServerPlayer target = optTarget.get();
				context.sendMessage(Component.text(
						target.name() + ": " + gameInfoModule.getCoordsStrFromLocation(target.serverLocation())
				));
				return CommandResult.success();
			}

			if (context.cause().root() instanceof final ServerPlayer executingPlayer) {
				context.sendMessage(Component.text(
						executingPlayer.name() + ": "
								+ gameInfoModule.getCoordsStrFromLocation(executingPlayer.serverLocation())
				));
				return CommandResult.success();
			}

			return CommandResult.error(Component.text("Please specify a player name from console."));
		}
	}

	private class SendCoordsCommand implements CommandExecutor {
		@Override
		public CommandResult execute(final CommandContext context) {
			if (!(context.cause().root() instanceof final ServerPlayer executingPlayer)) {
				return CommandResult.error(Component.text("Only players can use /sendcoords."));
			}

			final Optional<ServerPlayer> optTarget =
					playerResolver.resolveOnlinePlayer(context, targetPlayerParam);
			if (optTarget.isEmpty()) {
				return CommandResult.success();
			}

			final ServerPlayer target = optTarget.get();
			final String coords = gameInfoModule.getCoordsStrFromLocation(executingPlayer.serverLocation());
			target.sendMessage(Component.text(executingPlayer.name() + ": " + coords));
			context.sendMessage(Component.text("Coordinates sent to " + target.name()));
			return CommandResult.success();
		}
	}

	private class BlockInfoCommand implements CommandExecutor {
		@Override
		public CommandResult execute(final CommandContext context) {
			if (!(context.cause().root() instanceof final ServerPlayer executingPlayer)) {
				return CommandResult.error(Component.text("Only players can inspect targeted blocks."));
			}

			final Optional<RayTraceResult<LocatableBlock>> optHit = RayTrace.block()
					.sourceEyePosition(executingPlayer)
					.direction(executingPlayer.direction())
					.limit(MAX_INSPECT_DISTANCE)
					.continueWhileBlock(GameInfoCommandHandlers::isAir)
					.select(block -> !isAir(block))
					.execute();

			if (optHit.isEmpty()) {
				return CommandResult.error(Component.text(
						"No block found within " + MAX_INSPECT_DISTANCE + " blocks."
				));
			}

			final LocatableBlock hitBlock = optHit.get().selectedObject();
			final String blockKey = RegistryTypes.BLOCK_TYPE.get()
					.valueKey(hitBlock.blockState().type())
					.asString();
			final String coords = gameInfoModule.getCoordsStrFromLocation(hitBlock.serverLocation());
			context.sendMessage(Component.text(blockKey + " (" + coords + ")"));
			return CommandResult.success();
		}
	}

	private static boolean isAir(final LocatableBlock block) {
		final BlockType type = block.blockState().type();
		return type.equals(BlockTypes.AIR.get())
				|| type.equals(BlockTypes.CAVE_AIR.get())
				|| type.equals(BlockTypes.VOID_AIR.get());
	}

}