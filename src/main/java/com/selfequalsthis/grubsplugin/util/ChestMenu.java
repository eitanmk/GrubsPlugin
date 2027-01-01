package com.selfequalsthis.grubsplugin.util;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.spongepowered.api.command.exception.CommandException;
import org.spongepowered.api.data.Keys;
import org.spongepowered.api.entity.living.player.server.ServerPlayer;
import org.spongepowered.api.item.ItemType;
import org.spongepowered.api.item.inventory.ContainerType;
import org.spongepowered.api.item.inventory.ContainerTypes;
import org.spongepowered.api.item.inventory.ItemStack;
import org.spongepowered.api.item.inventory.menu.InventoryMenu;
import org.spongepowered.api.item.inventory.type.ViewableInventory;
import org.spongepowered.api.scheduler.Task;
import org.spongepowered.plugin.PluginContainer;

/**
 * A menu that looks like a chest, with an item for each button. Shows many more buttons at once than a
 * {@link DialogMenu}, especially for Bedrock players, who get dialogs as a single column.
 */
public record ChestMenu(String title, List<Button> buttons) {

	public static final int MAX_BUTTONS = 54;

	/** @param action runs on the server thread, after the menu has closed */
	public record Button(String label, String hint, Supplier<? extends ItemType> icon, Consumer<ServerPlayer> action) {
	}

	public ChestMenu {
		if (buttons.isEmpty() || buttons.size() > MAX_BUTTONS) {
			throw new IllegalArgumentException("A chest menu needs 1 to " + MAX_BUTTONS + " buttons, not " + buttons.size());
		}
		buttons = List.copyOf(buttons);
	}

	/** Opens the menu for the player. Has to run on the server thread. */
	public void open(final PluginContainer plugin, final ServerPlayer player) throws CommandException {
		final ViewableInventory inventory = ViewableInventory.builder()
				.type(this.containerType())
				.completeStructure()
				.plugin(plugin)
				.build();
		for (int i = 0; i < this.buttons.size(); i++) {
			inventory.set(i, icon(this.buttons.get(i)));
		}

		final InventoryMenu menu = inventory.asMenu(); // read-only unless told otherwise
		menu.setTitle(Component.text(this.title));
		final AtomicBoolean chosen = new AtomicBoolean();
		menu.registerSlotClick((cause, container, slot, slotIndex, clickType) -> {
			// the player's own slots come after those of the chest
			if (slotIndex >= 0 && slotIndex < this.buttons.size() && chosen.compareAndSet(false, true)) {
				final Button button = this.buttons.get(slotIndex);
				// an inventory can't be closed while its click is still being handled
				player.world().engine().scheduler().submit(Task.builder()
						.plugin(plugin)
						.execute(() -> {
							if (player.isOnline()) {
								player.closeInventory();
								button.action().accept(player);
							}
						})
						.build());
			}
			return false;
		});
		// number keys and the offhand key don't reach the click handler, and could take icons out of the menu
		menu.registerKeySwap((cause, container, slot, slotIndex, clickType, slot2) -> false);
		if (menu.open(player).isEmpty()) {
			throw new CommandException(Component.text("The menu could not be opened."));
		}
	}

	private ContainerType containerType() {
		// at least three rows, like an ordinary chest
		return switch ((this.buttons.size() + 8) / 9) {
			case 1, 2, 3 -> ContainerTypes.GENERIC_9X3.get();
			case 4 -> ContainerTypes.GENERIC_9X4.get();
			case 5 -> ContainerTypes.GENERIC_9X5.get();
			default -> ContainerTypes.GENERIC_9X6.get();
		};
	}

	private static ItemStack icon(final Button button) {
		final ItemStack icon = ItemStack.of(button.icon().get());
		// Minecraft shows custom names and lore in italics unless told otherwise
		icon.offer(Keys.CUSTOM_NAME, Component.text(button.label(), NamedTextColor.YELLOW)
				.decoration(TextDecoration.ITALIC, false));
		icon.offer(Keys.LORE, List.of(Component.text(button.hint(), NamedTextColor.GRAY)
				.decoration(TextDecoration.ITALIC, false)));
		return icon;
	}
}
