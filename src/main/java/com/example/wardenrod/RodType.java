package com.example.wardenrod;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;

import java.util.List;

/**
 * Every special fishing rod, with how it looks in the GUI.
 * The order here is the order of the categories in the /rods menu.
 */
public enum RodType {

    KIT("SMP Kit Rod", NamedTextColor.AQUA, Material.DIAMOND_CHESTPLATE,
            List.of("Reel in to receive a full",
                    "diamond SMP PvP kit.",
                    "",
                    "WARNING: wipes your whole inventory,",
                    "armor and offhand first!")),

    CART("Cart Kit Rod", NamedTextColor.RED, Material.TNT_MINECART,
            List.of("Reel in to receive a high-tier",
                    "cart PvP kit: netherite, TNT carts,",
                    "rails, flame bow and 8 totems.",
                    "",
                    "WARNING: wipes your whole inventory,",
                    "armor and offhand first!")),

    WIND("Wind Rod", NamedTextColor.WHITE, Material.WIND_CHARGE,
            List.of("Reel in to detonate " + WindLauncher.CHARGES + " wind charges",
                    "at your feet and rocket into the sky.",
                    "",
                    "No fall damage when you land.")),

    WARDEN("Warden Rod", NamedTextColor.DARK_AQUA, Material.SCULK_SHRIEKER,
            List.of("Reel in to summon a buffed Warden",
                    "at the bobber.",
                    "",
                    "Strength II · Speed II")),

    ARMY("Army Rod", NamedTextColor.GOLD, Material.GOLDEN_AXE,
            List.of("Reel in to call " + ArmySpawner.BRUTE_COUNT + " Piglin Brutes",
                    "and " + ArmySpawner.ZOMBIE_COUNT + " maxed netherite Zombies.",
                    "",
                    "Strength II · Speed II",
                    "They will never hit you.")),

    NAZDRAGON("Nazdragon Rod", NamedTextColor.LIGHT_PURPLE, Material.DRAGON_HEAD,
            List.of("Reel in to summon a rideable",
                    "Ender Dragon that never hurts you.",
                    "",
                    "Look to steer · W fly · Ctrl boost",
                    "Space climb · S brake · A/D strafe",
                    "F dragon ball · Shift dismount",
                    "Smashes through terrain."));

    public final String displayName;
    public final NamedTextColor color;
    public final Material icon;
    public final List<String> description;

    RodType(String displayName, NamedTextColor color, Material icon, List<String> description) {
        this.displayName = displayName;
        this.color = color;
        this.icon = icon;
        this.description = description;
    }

    public static RodType fromString(String s) {
        for (RodType t : values()) if (t.name().equalsIgnoreCase(s)) return t;
        return null;
    }
}
