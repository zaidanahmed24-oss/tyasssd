package com.example.wardenrod;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/** Builds and recognises the special rods. */
public final class RodItem {

    private final NamespacedKey typeKey;
    private final NamespacedKey legacyWardenKey;

    public RodItem(NamespacedKey typeKey, NamespacedKey legacyWardenKey) {
        this.typeKey = typeKey;
        this.legacyWardenKey = legacyWardenKey;
    }

    public ItemStack create(RodType type) {
        ItemStack rod = new ItemStack(Material.FISHING_ROD);
        ItemMeta meta = rod.getItemMeta();

        meta.displayName(Component.text(type.displayName, type.color)
                .decoration(TextDecoration.ITALIC, false)
                .decoration(TextDecoration.BOLD, true));

        List<Component> lore = new ArrayList<>();
        for (String line : type.description) lore.add(line(line, NamedTextColor.GRAY));
        lore.add(Component.empty());
        lore.add(line("Only 1 durability – single use!", NamedTextColor.RED));
        meta.lore(lore);

        // Leave exactly 1 durability point.
        if (meta instanceof Damageable dmg) {
            dmg.setDamage(Material.FISHING_ROD.getMaxDurability() - 1);
        }

        meta.getPersistentDataContainer().set(typeKey, PersistentDataType.STRING, type.name());
        rod.setItemMeta(meta);
        return rod;
    }

    /** @return the rod's type, or null if this isn't one of our rods. */
    public RodType typeOf(ItemStack item) {
        if (item == null || item.getType() != Material.FISHING_ROD || !item.hasItemMeta()) return null;
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String s = pdc.get(typeKey, PersistentDataType.STRING);
        if (s != null) return RodType.fromString(s);
        // Rods handed out by version 1.0 of the plugin.
        if (pdc.has(legacyWardenKey, PersistentDataType.BYTE)) return RodType.WARDEN;
        return null;
    }

    static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }
}
