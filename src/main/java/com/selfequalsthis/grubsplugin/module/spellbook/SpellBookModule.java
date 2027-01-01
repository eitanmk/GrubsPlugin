package com.selfequalsthis.grubsplugin.module.spellbook;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.spongepowered.api.Game;
import org.spongepowered.api.command.exception.CommandException;
import org.spongepowered.api.data.Keys;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.item.ItemType;
import org.spongepowered.api.item.ItemTypes;
import org.spongepowered.api.item.inventory.ItemStack;
import org.spongepowered.api.item.inventory.ItemStackSnapshot;

import com.selfequalsthis.grubsplugin.GrubsPlugin;
import com.selfequalsthis.grubsplugin.module.AbstractGrubsModule;
import com.selfequalsthis.grubsplugin.util.ChestMenu;
import com.selfequalsthis.grubsplugin.util.DialogMenu;

/** A book that opens a menu of harmless spells. Also a test of dialogs for Java and Bedrock players. */
public class SpellBookModule extends AbstractGrubsModule {

	private static final String BOOK_NAME = "Spell Book";
	private static final long COOLDOWN_NANOS = TimeUnit.SECONDS.toNanos(3);
	static final String RECHARGING = "Your magic is recharging. Try again in a moment.";

	private static final List<Supplier<ItemType>> SAMPLE_ICONS = List.of(ItemTypes.DIAMOND, ItemTypes.ENDER_PEARL,
			ItemTypes.OAK_SAPLING, ItemTypes.LANTERN, ItemTypes.APPLE, ItemTypes.COMPASS, ItemTypes.BLAZE_POWDER);

	private static final DialogMenu MENU = new DialogMenu(BOOK_NAME, "Which spell do you want to cast?",
			Arrays.stream(Spell.values())
					.map(spell -> new DialogMenu.Button(spell.label(), "/cast " + spell.commandName()))
					.toList());

	private final SpellBookEventListeners eventListeners;
	private final Map<UUID, Long> lastCasts = new HashMap<>();

	public SpellBookModule(final GrubsPlugin plugin, final Game game) {
		this.pluginRef = plugin;
		this.container = plugin.getContainer();
		this.game = game;
		this.initLogger(plugin, "SpellBookModule");

		this.commandHandlers = new SpellBookCommandHandlers(this);
		this.eventListeners = new SpellBookEventListeners(this);
	}

	@Override
	public void enable() {
		this.registerCommands(this.commandHandlers);
		this.registerEventHandlers(this.eventListeners);
	}

	@Override
	public void disable() {
		this.unregisterEventHandlers(this.eventListeners);
		this.unregisterCommands(this.commandHandlers);
		this.lastCasts.clear();
	}

	void openMenu(final ServerPlayer player) throws CommandException {
		MENU.open(this.game.server(), player);
	}

	/**
	 * Opens the menu as a chest, a prototype to compare with the dialog.
	 *
	 * @param size how many buttons to show. Samples that do nothing fill up the rest, to see a full menu.
	 */
	void openChest(final ServerPlayer player, final int size) throws CommandException {
		final List<ChestMenu.Button> buttons = new ArrayList<>();
		for (final Spell spell : Spell.values()) {
			buttons.add(new ChestMenu.Button(spell.label(), "Cast this spell", spell.icon(), caster -> {
				// the module can be disabled while the menu is open
				if (this.areCommandsActive() && !this.cast(caster, spell)) {
					caster.sendMessage(Component.text(RECHARGING, NamedTextColor.RED));
				}
			}));
		}
		while (buttons.size() < size) {
			final String label = "Sample " + (buttons.size() + 1);
			buttons.add(new ChestMenu.Button(label, "Does nothing", SAMPLE_ICONS.get(buttons.size() % SAMPLE_ICONS.size()),
					chooser -> chooser.sendMessage(Component.text("You chose " + label + "."))));
		}
		new ChestMenu(BOOK_NAME, buttons).open(this.container, player);
	}

	/** Casts the spell, unless the player has just cast one. Returns whether it was cast. */
	boolean cast(final ServerPlayer player, final Spell spell) {
		final long now = System.nanoTime();
		final Long last = this.lastCasts.get(player.uniqueId());
		if (last != null && now - last < COOLDOWN_NANOS) {
			return false;
		}
		spell.cast(player);
		this.lastCasts.put(player.uniqueId(), now);
		return true;
	}

	void forget(final ServerPlayer player) {
		this.lastCasts.remove(player.uniqueId());
	}

	static ItemStack createBook() {
		final ItemStack book = ItemStack.of(ItemTypes.BOOK);
		book.offer(Keys.CUSTOM_NAME, Component.text(BOOK_NAME));
		book.offer(Keys.ENCHANTMENT_GLINT_OVERRIDE, true);
		return book;
	}

	/** Only the name counts, so a book renamed in an anvil works too. */
	static boolean isBook(final ItemStackSnapshot item) {
		return item.type().equals(ItemTypes.BOOK.get())
				&& item.get(Keys.CUSTOM_NAME)
						.map(name -> PlainTextComponentSerializer.plainText().serialize(name).trim())
						.filter(BOOK_NAME::equalsIgnoreCase)
						.isPresent();
	}
}
