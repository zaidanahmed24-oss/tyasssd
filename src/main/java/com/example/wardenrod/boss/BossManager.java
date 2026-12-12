package com.example.wardenrod.boss;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.EnumSet;
import java.util.Set;

/** Owns the (single) active Sculk Tyrant, its settings, and all boss-related events. */
public final class BossManager implements Listener {

    private static final Set<EntityDamageEvent.DamageCause> IMMUNE = EnumSet.of(
            EntityDamageEvent.DamageCause.FALL, EntityDamageEvent.DamageCause.SUFFOCATION,
            EntityDamageEvent.DamageCause.DROWNING, EntityDamageEvent.DamageCause.FIRE,
            EntityDamageEvent.DamageCause.FIRE_TICK, EntityDamageEvent.DamageCause.LAVA,
            EntityDamageEvent.DamageCause.HOT_FLOOR, EntityDamageEvent.DamageCause.CONTACT,
            EntityDamageEvent.DamageCause.WITHER, EntityDamageEvent.DamageCause.POISON,
            EntityDamageEvent.DamageCause.FREEZE, EntityDamageEvent.DamageCause.CRAMMING,
            EntityDamageEvent.DamageCause.FLY_INTO_WALL);

    static final double MIN_HEALTH = 100, MAX_HEALTH = 100_000;
    static final double MIN_DAMAGE = 0.1, MAX_DAMAGE = 10;

    private final JavaPlugin plugin;
    final NamespacedKey bossKey;
    private SculkTyrant boss;
    private BukkitTask task;

    public BossManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.bossKey = new NamespacedKey(plugin, "sculk_tyrant");
        FileConfiguration c = plugin.getConfig();
        c.addDefault("boss.health", 1500.0);
        c.addDefault("boss.damage-multiplier", 1.0);
        c.options().copyDefaults(true);
        plugin.saveConfig();
    }

    JavaPlugin plugin() {
        return plugin;
    }

    public void start() {
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    private void tick() {
        if (boss != null && !boss.tick()) boss = null;
    }

    public void shutdown() {
        if (task != null) task.cancel();
        if (boss != null) {
            boss.remove();
            boss = null;
        }
    }

    // ---------------------------------------------------------------- settings
    double health() {
        return plugin.getConfig().getDouble("boss.health", 1500);
    }

    double damageMultiplier() {
        return plugin.getConfig().getDouble("boss.damage-multiplier", 1.0);
    }

    void setHealth(double v) {
        plugin.getConfig().set("boss.health", Math.max(MIN_HEALTH, Math.min(MAX_HEALTH, Math.round(v))));
        plugin.saveConfig();
    }

    void setDamageMultiplier(double v) {
        double rounded = Math.round(v * 100) / 100.0;
        plugin.getConfig().set("boss.damage-multiplier", Math.max(MIN_DAMAGE, Math.min(MAX_DAMAGE, rounded)));
        plugin.saveConfig();
    }

    // ---------------------------------------------------------------- control
    boolean isActive() {
        return boss != null;
    }

    /** @return false if a Tyrant is already alive. */
    boolean spawn(Location at) {
        if (boss != null) return false;
        boss = new SculkTyrant(this, at, health(), damageMultiplier());
        return true;
    }

    boolean kill() {
        if (boss == null) return false;
        boss.remove();
        boss = null;
        broadcast(Component.text("☠ The Sculk Tyrant was banished by an admin.", NamedTextColor.GRAY));
        return true;
    }

    String status() {
        if (boss == null) return "No Sculk Tyrant is alive.";
        Location l = boss.warden.getLocation();
        return "Sculk Tyrant – phase " + boss.phase + ", " + (int) Math.max(0, boss.hp) + "/" + (int) boss.maxHp
                + " HP at " + l.getBlockX() + ", " + l.getBlockY() + ", " + l.getBlockZ() + " (" + l.getWorld().getName() + ")";
    }

    void broadcast(Component message) {
        plugin.getServer().broadcast(message);
    }

    private boolean isBossOwned(Entity e) {
        if (boss == null) return false;
        if (e.equals(boss.warden)) return true;
        return e instanceof Projectile p && boss.warden.equals(p.getShooter());
    }

    // ---------------------------------------------------------------- events
    /** All damage to the Tyrant goes into its own HP pool (so HP can go far beyond Minecraft's limits). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBossDamaged(EntityDamageEvent event) {
        if (boss == null || !event.getEntity().equals(boss.warden)) return;
        double amount = event.getFinalDamage();
        event.setCancelled(true);
        if (boss.invulnerable() || IMMUNE.contains(event.getCause())) return;
        Player attacker = null;
        if (event instanceof EntityDamageByEntityEvent byEntity) {
            Entity d = byEntity.getDamager();
            if (isBossOwned(d)) return;
            if (d instanceof Player p) attacker = p;
            else if (d instanceof Projectile pr && pr.getShooter() instanceof Player p) attacker = p;
            else if (d instanceof TNTPrimed tnt && tnt.getSource() instanceof Player p) attacker = p;
        }
        boss.damage(amount, attacker);
    }

    /** Scale the Tyrant's melee hits, vanilla sonic boom and wither skulls by the damage multiplier. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBossHits(EntityDamageByEntityEvent event) {
        if (boss == null || boss.applyingDamage) return;
        Entity d = event.getDamager();
        boolean melee = d.equals(boss.warden);
        if (!melee && !isBossOwned(d)) return;
        if (event.getEntity().equals(boss.warden)) return;
        event.setDamage(event.getDamage() * boss.damageFactor());
        if (melee) {
            if (event.getCause() == EntityDamageEvent.DamageCause.SONIC_BOOM) boss.onVanillaSonicBoom();
            else boss.onMelee();
        }
    }

    /** Wither skulls from the Tyrant don't blow up the terrain. */
    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        if (event.getEntity().getPersistentDataContainer().has(bossKey, PersistentDataType.BYTE)) {
            event.blockList().clear();
        }
    }

    @EventHandler
    public void onWardenDeath(EntityDeathEvent event) {
        if (event.getEntity().getPersistentDataContainer().has(bossKey, PersistentDataType.BYTE)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
        }
    }

    @EventHandler
    public void onGuiClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof BossSettingsGui gui)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() != event.getView().getTopInventory()) return;
        gui.click(player, event.getRawSlot());
    }

    @EventHandler
    public void onGuiDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof BossSettingsGui) event.setCancelled(true);
    }
}
