package com.example.wardenrod.boss;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/** /wardenboss settings – scale the Tyrant's health and damage. Values are saved to config.yml. */
public final class BossSettingsGui implements InventoryHolder {

    private static final int HP_MINUS_BIG = 10, HP_MINUS = 11, HP_SHOW = 13, HP_PLUS = 15, HP_PLUS_BIG = 16;
    private static final int DMG_MINUS_BIG = 19, DMG_MINUS = 20, DMG_SHOW = 22, DMG_PLUS = 24, DMG_PLUS_BIG = 25;
    private static final int RESET = 30, SPAWN = 31, KILL = 32;

    private final BossManager manager;
    private final Inventory inventory;

    BossSettingsGui(BossManager manager) {
        this.manager = manager;
        this.inventory = Bukkit.createInventory(this, 36, Component.text("Sculk Tyrant Settings", NamedTextColor.DARK_AQUA));
        render();
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    private void render() {
        ItemStack pane = item(Material.BLACK_STAINED_GLASS_PANE, Component.text(" "), List.of());
        for (int i = 0; i < inventory.getSize(); i++) inventory.setItem(i, pane);

        double hp = manager.health();
        double dmg = manager.damageMultiplier();

        inventory.setItem(4, item(Material.SCULK_CATALYST, title("Sculk Tyrant", NamedTextColor.DARK_AQUA), List.of(
                line("3-phase boss: Sculk → Molten → Wither.", NamedTextColor.GRAY),
                line("Settings apply to the next spawn.", NamedTextColor.GRAY),
                line(manager.isActive() ? "A Tyrant is currently alive." : "No Tyrant is alive.",
                        manager.isActive() ? NamedTextColor.RED : NamedTextColor.GREEN))));

        inventory.setItem(HP_MINUS_BIG, item(Material.RED_CONCRETE, title("-1000 HP", NamedTextColor.RED), List.of()));
        inventory.setItem(HP_MINUS, item(Material.PINK_CONCRETE, title("-100 HP", NamedTextColor.RED), List.of()));
        inventory.setItem(HP_SHOW, item(Material.TOTEM_OF_UNDYING, title("Health: " + (int) hp, NamedTextColor.GOLD), List.of(
                line("Phase II at " + (int) (hp * 2 / 3) + " HP", NamedTextColor.RED),
                line("Phase III at " + (int) (hp / 3) + " HP", NamedTextColor.DARK_PURPLE),
                line("Range " + (int) BossManager.MIN_HEALTH + " – " + (int) BossManager.MAX_HEALTH, NamedTextColor.GRAY))));
        inventory.setItem(HP_PLUS, item(Material.LIME_CONCRETE, title("+100 HP", NamedTextColor.GREEN), List.of()));
        inventory.setItem(HP_PLUS_BIG, item(Material.GREEN_CONCRETE, title("+1000 HP", NamedTextColor.GREEN), List.of()));

        inventory.setItem(DMG_MINUS_BIG, item(Material.RED_CONCRETE, title("-0.5x damage", NamedTextColor.RED), List.of()));
        inventory.setItem(DMG_MINUS, item(Material.PINK_CONCRETE, title("-0.1x damage", NamedTextColor.RED), List.of()));
        inventory.setItem(DMG_SHOW, item(Material.NETHERITE_SWORD, title("Damage: x" + dmg, NamedTextColor.GOLD), List.of(
                line("Beam ≈ " + Math.round(18 * dmg) + " · Smash ≈ " + Math.round(26 * dmg) + " · Spikes ≈ " + Math.round(12 * dmg), NamedTextColor.GRAY),
                line("(+15% in phase II, +30% in phase III)", NamedTextColor.GRAY),
                line("Range x" + BossManager.MIN_DAMAGE + " – x" + BossManager.MAX_DAMAGE, NamedTextColor.GRAY))));
        inventory.setItem(DMG_PLUS, item(Material.LIME_CONCRETE, title("+0.1x damage", NamedTextColor.GREEN), List.of()));
        inventory.setItem(DMG_PLUS_BIG, item(Material.GREEN_CONCRETE, title("+0.5x damage", NamedTextColor.GREEN), List.of()));

        inventory.setItem(RESET, item(Material.BARRIER, title("Reset to defaults", NamedTextColor.YELLOW), List.of(
                line("1500 HP, x1.0 damage", NamedTextColor.GRAY))));
        inventory.setItem(SPAWN, item(Material.ECHO_SHARD, title("Summon the Tyrant here", NamedTextColor.AQUA), List.of(
                line("It crawls out of the ground where you stand.", NamedTextColor.GRAY))));
        if (manager.isActive()) {
            inventory.setItem(KILL, item(Material.WITHER_SKELETON_SKULL, title("Banish the active Tyrant", NamedTextColor.RED), List.of()));
        }
    }

    void click(Player player, int slot) {
        double hp = manager.health();
        double dmg = manager.damageMultiplier();
        switch (slot) {
            case HP_MINUS_BIG -> manager.setHealth(hp - 1000);
            case HP_MINUS -> manager.setHealth(hp - 100);
            case HP_PLUS -> manager.setHealth(hp + 100);
            case HP_PLUS_BIG -> manager.setHealth(hp + 1000);
            case DMG_MINUS_BIG -> manager.setDamageMultiplier(dmg - 0.5);
            case DMG_MINUS -> manager.setDamageMultiplier(dmg - 0.1);
            case DMG_PLUS -> manager.setDamageMultiplier(dmg + 0.1);
            case DMG_PLUS_BIG -> manager.setDamageMultiplier(dmg + 0.5);
            case RESET -> {
                manager.setHealth(1500);
                manager.setDamageMultiplier(1.0);
            }
            case SPAWN -> {
                player.closeInventory();
                if (!manager.spawn(player.getLocation())) {
                    player.sendMessage(Component.text("A Sculk Tyrant is already alive. Banish it first.", NamedTextColor.RED));
                }
                return;
            }
            case KILL -> {
                if (manager.kill()) player.closeInventory();
                return;
            }
            default -> {
                return;
            }
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        render();
    }

    private static Component title(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false).decoration(TextDecoration.BOLD, true);
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private static ItemStack item(Material material, Component name, List<Component> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(name);
        if (!lore.isEmpty()) meta.lore(new ArrayList<>(lore));
        meta.addItemFlags(ItemFlag.values());
        stack.setItemMeta(meta);
        return stack;
    }
}
