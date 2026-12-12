package com.example.wardenrod;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Cancels a player's next fall damage within a time window (after a wind launch or a dragon dismount). */
public final class FallProtection implements Listener {

    private final Map<UUID, Long> protectedUntil = new HashMap<>();

    public void protect(Player player, long millis) {
        protectedUntil.put(player.getUniqueId(), System.currentTimeMillis() + millis);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFall(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL) return;
        if (!(event.getEntity() instanceof Player player)) return;
        Long until = protectedUntil.remove(player.getUniqueId());
        if (until != null && until >= System.currentTimeMillis()) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        protectedUntil.remove(event.getPlayer().getUniqueId());
    }
}
