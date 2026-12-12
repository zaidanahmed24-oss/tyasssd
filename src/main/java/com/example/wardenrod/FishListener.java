package com.example.wardenrod;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Warden;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Triggers a rod's effect when it gets reeled in, then breaks the rod. */
public final class FishListener implements Listener {

    private final Plugin plugin;
    private final RodItem rodItem;
    private final NamespacedKey wardenKey;
    private final ArmySpawner army;
    private final WindLauncher wind;
    private final NazdragonController dragons;

    public FishListener(Plugin plugin, RodItem rodItem, NamespacedKey wardenKey, ArmySpawner army,
                        WindLauncher wind, NazdragonController dragons) {
        this.plugin = plugin;
        this.rodItem = rodItem;
        this.wardenKey = wardenKey;
        this.army = army;
        this.wind = wind;
        this.dragons = dragons;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        switch (event.getState()) {
            case REEL_IN, IN_GROUND, CAUGHT_FISH, CAUGHT_ENTITY, FAILED_ATTEMPT -> { }
            default -> { return; } // ignore casting, bites, etc.
        }

        Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand() == EquipmentSlot.OFF_HAND ? EquipmentSlot.OFF_HAND : EquipmentSlot.HAND;
        RodType type = rodItem.typeOf(player.getInventory().getItem(hand));
        if (type == null) return;

        Location loc = event.getHook().getLocation().clone();
        int tries = 0;
        while (loc.getBlock().getType().isSolid() && tries++ < 5) loc.add(0, 1, 0);

        // A fish on the hook isn't the point – drop it.
        if (event.getState() == PlayerFishEvent.State.CAUGHT_FISH && event.getCaught() != null) {
            event.getCaught().remove();
        }

        // Run next tick so vanilla rod handling is finished before we touch the inventory.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            switch (type) {
                case KIT -> {
                    KitGiver.applySmp(player); // wipes inventory, so the rod is gone too
                    player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1f, 1f);
                    player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_DIAMOND, 1f, 1f);
                    player.sendMessage(Component.text("SMP kit equipped!", NamedTextColor.AQUA));
                }
                case CART -> {
                    KitGiver.applyCart(player);
                    player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1f, 1f);
                    player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_NETHERITE, 1f, 1f);
                    player.sendMessage(Component.text("Cart kit equipped!", NamedTextColor.RED));
                }
                case WIND -> {
                    breakRod(player, hand);
                    wind.launch(player);
                }
                case WARDEN -> {
                    breakRod(player, hand);
                    spawnWarden(loc);
                    player.sendMessage(Component.text("The depths answer your call...", NamedTextColor.DARK_AQUA));
                }
                case ARMY -> {
                    breakRod(player, hand);
                    army.spawn(player, loc);
                }
                case NAZDRAGON -> {
                    breakRod(player, hand);
                    dragons.summon(player);
                }
            }
        });
    }

    /** Reeling in with nothing hooked doesn't cost durability in vanilla, so break it ourselves. */
    private void breakRod(Player player, EquipmentSlot hand) {
        if (rodItem.typeOf(player.getInventory().getItem(hand)) != null) {
            player.getInventory().setItem(hand, null);
        }
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1f, 1f);
    }

    private void spawnWarden(Location loc) {
        loc.getWorld().spawn(loc, Warden.class, warden -> {
            warden.customName(Component.text("Buffed Warden", NamedTextColor.DARK_RED));
            warden.setCustomNameVisible(true);
            warden.setPersistent(true);
            warden.getPersistentDataContainer().set(wardenKey, PersistentDataType.BYTE, (byte) 1);

            int inf = PotionEffect.INFINITE_DURATION;
            // Amplifier is 0-based: 1 = level II.
            warden.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, inf, 1, false, false));
            warden.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, inf, 1, false, false));
        });

        loc.getWorld().playSound(loc, Sound.ENTITY_WARDEN_EMERGE, 2f, 1f);
        loc.getWorld().playSound(loc, Sound.ENTITY_WARDEN_ROAR, 2f, 1f);
    }
}
