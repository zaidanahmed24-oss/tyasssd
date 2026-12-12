package com.example.wardenrod;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.persistence.PersistentDataType;

/** Army mobs can never target or damage the player who summoned them. */
public final class ArmyProtectionListener implements Listener {

    private final NamespacedKey ownerKey;

    public ArmyProtectionListener(NamespacedKey ownerKey) {
        this.ownerKey = ownerKey;
    }

    private String ownerOf(Entity e) {
        if (e == null) return null;
        return e.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onTarget(EntityTargetLivingEntityEvent event) {
        String owner = ownerOf(event.getEntity());
        if (owner != null && event.getTarget() != null
                && owner.equals(event.getTarget().getUniqueId().toString())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageByEntityEvent event) {
        Entity damager = event.getDamager();
        if (damager instanceof Projectile p && p.getShooter() instanceof Entity shooter) damager = shooter;
        String owner = ownerOf(damager);
        if (owner != null && owner.equals(event.getEntity().getUniqueId().toString())) {
            event.setCancelled(true);
        }
    }
}
