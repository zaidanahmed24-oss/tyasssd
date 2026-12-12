package com.example.wardenrod;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Chest GUI. page == null is the main menu (one button per category);
 * otherwise it's that rod's category page.
 */
public final class RodGui implements InventoryHolder {

    /** Main menu (4 rows): category buttons in RodType order – two rows of three. */
    public static final int MENU_SIZE = 36;
    public static final int[] CATEGORY_SLOTS = {11, 13, 15, 20, 22, 24};
    /** Category page slots. */
    public static final int ROD_SLOT = 13;
    public static final int BACK_SLOT = 22;

    private final RodType page;
    private final Inventory inventory;

    /** Main menu. */
    public RodGui() {
        this.page = null;
        this.inventory = Bukkit.createInventory(this, MENU_SIZE,
                Component.text("Fishing Rods", NamedTextColor.DARK_GRAY));
        fill();

        RodType[] types = RodType.values();
        for (int i = 0; i < types.length && i < CATEGORY_SLOTS.length; i++) {
            RodType t = types[i];
            ItemStack icon = new ItemStack(t.icon);
            ItemMeta m = icon.getItemMeta();
            m.displayName(Component.text(t.displayName, t.color)
                    .decoration(TextDecoration.ITALIC, false).decoration(TextDecoration.BOLD, true));
            List<Component> lore = new ArrayList<>();
            for (String s : t.description) lore.add(RodItem.line(s, NamedTextColor.GRAY));
            lore.add(Component.empty());
            lore.add(RodItem.line("Click to open category", NamedTextColor.YELLOW));
            m.lore(lore);
            m.addItemFlags(ItemFlag.values());
            icon.setItemMeta(m);
            inventory.setItem(CATEGORY_SLOTS[i], icon);
        }
    }

    /** A single rod's category page. */
    public RodGui(RodType type, RodItem rodItem) {
        this.page = type;
        this.inventory = Bukkit.createInventory(this, 27,
                Component.text(type.displayName, type.color));
        fill();

        ItemStack display = rodItem.create(type);
        ItemMeta dm = display.getItemMeta();
        List<Component> lore = dm.lore() == null ? new ArrayList<>() : new ArrayList<>(dm.lore());
        lore.add(Component.empty());
        lore.add(RodItem.line("Click to take one!", NamedTextColor.GREEN));
        dm.lore(lore);
        display.setItemMeta(dm);
        inventory.setItem(ROD_SLOT, display);

        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta bm = back.getItemMeta();
        bm.displayName(RodItem.line("← Back", NamedTextColor.RED));
        back.setItemMeta(bm);
        inventory.setItem(BACK_SLOT, back);
    }

    /** null = main menu. */
    public RodType page() { return page; }

    @Override
    public @NotNull Inventory getInventory() { return inventory; }

    private void fill() {
        ItemStack filler = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta fm = filler.getItemMeta();
        fm.displayName(Component.text(" "));
        fm.setHideTooltip(true);
        filler.setItemMeta(fm);
        for (int i = 0; i < inventory.getSize(); i++) inventory.setItem(i, filler);
    }
}
