package com.selfequalsthis.grubsplugin.module.spellbook;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.spongepowered.api.data.Keys;
import org.spongepowered.api.effect.potion.PotionEffect;
import org.spongepowered.api.effect.potion.PotionEffectType;
import org.spongepowered.api.effect.potion.PotionEffectTypes;
import org.spongepowered.api.entity.Entity;
import org.spongepowered.api.entity.EntityTypes;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.item.FireworkEffect;
import org.spongepowered.api.item.FireworkShapes;
import org.spongepowered.api.util.Color;
import org.spongepowered.api.util.Ticks;

/** The spells. Their lowercase names are what /cast takes. */
enum Spell {

	FIREWORKS("Fireworks", Spell::launchFirework),
	SPEED("Super speed", player -> addEffect(player, PotionEffectTypes.SPEED, 3, 10)),
	JUMP("High jump", player -> {
		addEffect(player, PotionEffectTypes.JUMP_BOOST, 4, 10);
		// lasts longer, so that the last jump ends softly too
		addEffect(player, PotionEffectTypes.SLOW_FALLING, 0, 20);
	});

	/** Marks the fireworks of this spell, so that they can be kept from hurting anyone. */
	static final String FIREWORK_TAG = "grubsplugin.spell";

	private static final List<Color> COLORS = List.of(
			Color.RED, Color.YELLOW, Color.LIME, Color.CYAN, Color.BLUE, Color.MAGENTA);

	private final String label;
	private final Consumer<ServerPlayer> effect;

	Spell(final String label, final Consumer<ServerPlayer> effect) {
		this.label = label;
		this.effect = effect;
	}

	String label() {
		return this.label;
	}

	String commandName() {
		return this.name().toLowerCase(Locale.ROOT);
	}

	void cast(final ServerPlayer player) {
		this.effect.accept(player);
	}

	static Optional<Spell> byCommandName(final String name) {
		return Arrays.stream(values()).filter(spell -> spell.commandName().equalsIgnoreCase(name)).findFirst();
	}

	private static void addEffect(final ServerPlayer player, final Supplier<PotionEffectType> type,
			final int amplifier, final int seconds) {
		player.offerSingle(Keys.POTION_EFFECTS, PotionEffect.of(type, amplifier, Ticks.of(seconds * 20L)));
	}

	private static void launchFirework(final ServerPlayer player) {
		final Entity rocket = player.world().createEntity(EntityTypes.FIREWORK_ROCKET, player.position());
		rocket.offer(Keys.FIREWORK_EFFECTS, List.of(FireworkEffect.builder()
				.shape(FireworkShapes.LARGE_BALL)
				.colors(randomColor(), randomColor())
				.trail(true)
				.flicker(true)
				.build()));
		rocket.offer(Keys.FUSE_DURATION, Ticks.of(25));
		rocket.offer(Keys.SCOREBOARD_TAGS, Set.of(FIREWORK_TAG));
		player.world().spawnEntity(rocket);
	}

	private static Color randomColor() {
		return COLORS.get(ThreadLocalRandom.current().nextInt(COLORS.size()));
	}
}
