package com.example.wardenrod;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

/** Makes the GUI read-only and handles category navigation / taking rods. */
public final class RodGuiListener implements Listener {

    private final RodItem rodItem;

    public RodGuiListener(RodItem rodItem) {
        this.rodItem = rodItem;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof RodGui gui)) return;

        // Block every interaction (including shift-clicks from the player inventory).
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() != event.getView().getTopInventory()) return;
        int slot = event.getRawSlot();

        if (gui.page() == null) {
            // Main menu → open a category
            RodType[] types = RodType.values();
            for (int i = 0; i < types.length && i < RodGui.CATEGORY_SLOTS.length; i++) {
                if (RodGui.CATEGORY_SLOTS[i] == slot) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1f);
                    player.openInventory(new RodGui(types[i], rodItem).getInventory());
                    return;
                }
            }
            return;
        }

        // Category page
        if (slot == RodGui.BACK_SLOT) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1f);
            player.openInventory(new RodGui().getInventory());
            return;
        }
        if (slot == RodGui.ROD_SLOT) {
            RodType type = gui.page();
            var leftover = player.getInventory().addItem(rodItem.create(type));
            leftover.values().forEach(i -> player.getWorld().dropItemNaturally(player.getLocation(), i));
            player.sendMessage(Component.text("You received a " + type.displayName + ".", type.color));
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1f, 1f);
            player.closeInventory();
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof RodGui) event.setCancelled(true);
    }
}
