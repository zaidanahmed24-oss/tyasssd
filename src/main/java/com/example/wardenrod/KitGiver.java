package com.example.wardenrod;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.CrossbowMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

/**
 * The kits. Both wipe the player's whole inventory (including armor and
 * offhand) and replace it. Edit the layouts below to change what you get.
 */
public final class KitGiver {

    private KitGiver() {}

    private static void wipe(Player player) {
        PlayerInventory inv = player.getInventory();
        inv.clear();
        inv.setArmorContents(null);
        inv.setItemInOffHand(null);
    }

    // =====================================================================
    // Diamond SMP kit
    // =====================================================================
    public static void applySmp(Player player) {
        wipe(player);
        PlayerInventory inv = player.getInventory();

        // ---- Armor ----
        inv.setHelmet(ench(Material.DIAMOND_HELMET,
                Enchantment.PROTECTION, 4, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1,
                Enchantment.RESPIRATION, 3, Enchantment.AQUA_AFFINITY, 1));
        inv.setChestplate(ench(Material.DIAMOND_CHESTPLATE,
                Enchantment.PROTECTION, 4, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1));
        inv.setLeggings(ench(Material.DIAMOND_LEGGINGS,
                Enchantment.PROTECTION, 4, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1));
        inv.setBoots(ench(Material.DIAMOND_BOOTS,
                Enchantment.PROTECTION, 4, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1,
                Enchantment.FEATHER_FALLING, 4, Enchantment.DEPTH_STRIDER, 3));
        inv.setItemInOffHand(ench(Material.SHIELD, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1));

        // ---- Hotbar (slots 0-8) ----
        inv.setItem(0, ench(Material.DIAMOND_SWORD,
                Enchantment.SHARPNESS, 5, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1,
                Enchantment.SWEEPING_EDGE, 3, Enchantment.LOOTING, 3));
        inv.setItem(1, ench(Material.DIAMOND_AXE,
                Enchantment.SHARPNESS, 5, Enchantment.EFFICIENCY, 5,
                Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1));
        inv.setItem(2, new ItemStack(Material.ENDER_PEARL, 16));
        inv.setItem(3, new ItemStack(Material.GOLDEN_APPLE, 64));
        inv.setItem(4, potion(PotionType.STRONG_HEALING));
        inv.setItem(5, potion(PotionType.STRONG_HEALING));
        inv.setItem(6, new ItemStack(Material.WATER_BUCKET));
        inv.setItem(7, new ItemStack(Material.COBWEB, 64));
        inv.setItem(8, new ItemStack(Material.EXPERIENCE_BOTTLE, 64));

        // ---- Main inventory (slots 9-35) ----
        inv.setItem(9, ench(Material.DIAMOND_PICKAXE,
                Enchantment.EFFICIENCY, 5, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1));
        inv.setItem(10, ench(Material.BOW,
                Enchantment.POWER, 5, Enchantment.PUNCH, 2, Enchantment.FLAME, 1,
                Enchantment.INFINITY, 1, Enchantment.UNBREAKING, 3));
        inv.setItem(11, new ItemStack(Material.ARROW, 1));
        inv.setItem(12, new ItemStack(Material.ENDER_PEARL, 16));
        inv.setItem(13, new ItemStack(Material.OAK_PLANKS, 64));
        inv.setItem(14, new ItemStack(Material.WATER_BUCKET));
        inv.setItem(15, new ItemStack(Material.COOKED_BEEF, 64));

        // Pots: speed, strength, fire res, rest instant health II
        inv.setItem(16, potion(PotionType.STRONG_SWIFTNESS));
        inv.setItem(17, potion(PotionType.STRONG_SWIFTNESS));
        inv.setItem(18, potion(PotionType.STRONG_STRENGTH));
        inv.setItem(19, potion(PotionType.STRONG_STRENGTH));
        inv.setItem(20, potion(PotionType.LONG_FIRE_RESISTANCE));
        for (int slot = 21; slot <= 35; slot++) inv.setItem(slot, potion(PotionType.STRONG_HEALING));

        player.updateInventory();
    }

    // =====================================================================
    // High-tier cart (TNT minecart) kit
    // =====================================================================
    public static void applyCart(Player player) {
        wipe(player);
        PlayerInventory inv = player.getInventory();

        // ---- Armor: netherite, Blast Protection leggings (standard for cart PvP) ----
        inv.setHelmet(ench(Material.NETHERITE_HELMET,
                Enchantment.PROTECTION, 4, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1,
                Enchantment.RESPIRATION, 3, Enchantment.AQUA_AFFINITY, 1));
        inv.setChestplate(ench(Material.NETHERITE_CHESTPLATE,
                Enchantment.PROTECTION, 4, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1));
        inv.setLeggings(ench(Material.NETHERITE_LEGGINGS,
                Enchantment.BLAST_PROTECTION, 4, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1,
                Enchantment.SWIFT_SNEAK, 3));
        inv.setBoots(ench(Material.NETHERITE_BOOTS,
                Enchantment.PROTECTION, 4, Enchantment.FEATHER_FALLING, 4, Enchantment.DEPTH_STRIDER, 3,
                Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1));
        inv.setItemInOffHand(new ItemStack(Material.TOTEM_OF_UNDYING));

        // ---- Hotbar (slots 0-8) ----
        inv.setItem(0, ench(Material.NETHERITE_SWORD,
                Enchantment.SHARPNESS, 5, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1,
                Enchantment.SWEEPING_EDGE, 3));
        inv.setItem(1, ench(Material.BOW,              // flame arrows instantly detonate TNT carts
                Enchantment.POWER, 5, Enchantment.FLAME, 1, Enchantment.INFINITY, 1, Enchantment.UNBREAKING, 3));
        inv.setItem(2, new ItemStack(Material.RAIL, 64));
        inv.setItem(3, new ItemStack(Material.TNT_MINECART));
        inv.setItem(4, new ItemStack(Material.TNT_MINECART));
        inv.setItem(5, new ItemStack(Material.ENDER_PEARL, 16));
        inv.setItem(6, new ItemStack(Material.GOLDEN_APPLE, 64));
        inv.setItem(7, new ItemStack(Material.TOTEM_OF_UNDYING));
        inv.setItem(8, ench(Material.NETHERITE_AXE,
                Enchantment.SHARPNESS, 5, Enchantment.EFFICIENCY, 5, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1));

        // ---- Main inventory (slots 9-35) ----
        inv.setItem(9, new ItemStack(Material.ARROW, 64));
        inv.setItem(10, new ItemStack(Material.RAIL, 64));
        inv.setItem(11, loadedCrossbow());
        inv.setItem(12, new ItemStack(Material.ENDER_PEARL, 16));
        inv.setItem(13, new ItemStack(Material.EXPERIENCE_BOTTLE, 64));
        inv.setItem(14, new ItemStack(Material.COBWEB, 64));
        inv.setItem(15, new ItemStack(Material.WATER_BUCKET));
        for (int slot = 16; slot <= 21; slot++) inv.setItem(slot, new ItemStack(Material.TOTEM_OF_UNDYING));
        for (int slot = 22; slot <= 35; slot++) inv.setItem(slot, new ItemStack(Material.TNT_MINECART));
        // Totals: 16 TNT minecarts, 128 rails, 8 totems (incl. offhand).

        player.updateInventory();
    }

    private static ItemStack loadedCrossbow() {
        ItemStack crossbow = ench(Material.CROSSBOW,
                Enchantment.QUICK_CHARGE, 3, Enchantment.MULTISHOT, 1, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1);
        CrossbowMeta meta = (CrossbowMeta) crossbow.getItemMeta();
        meta.addChargedProjectile(new ItemStack(Material.ARROW));
        crossbow.setItemMeta(meta);
        return crossbow;
    }

    private static ItemStack potion(PotionType type) {
        ItemStack pot = new ItemStack(Material.SPLASH_POTION);
        PotionMeta meta = (PotionMeta) pot.getItemMeta();
        meta.setBasePotionType(type);
        pot.setItemMeta(meta);
        return pot;
    }

    /** ench(material, enchant, level, enchant, level, ...) */
    static ItemStack ench(Material mat, Object... pairs) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            meta.addEnchant((Enchantment) pairs[i], (Integer) pairs[i + 1], true);
        }
        item.setItemMeta(meta);
        return item;
    }
}
