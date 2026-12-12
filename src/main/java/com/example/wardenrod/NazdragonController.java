package com.example.wardenrod;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.ComplexEntityPart;
import org.bukkit.entity.DragonFireball;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Nazdragon: a rideable Ender Dragon.
 *
 * How it moves: the rider sits on the dragon, and the dragon sits on an invisible armor stand
 * that gets pushed with velocity every tick (never teleported). Teleporting an entity that a
 * player is riding sends that player a position correction every tick, which wrecks steering;
 * pushing the bottom "seat" instead lets every client interpolate the whole stack smoothly.
 */
public final class NazdragonController implements Listener {

    // ---- Flight tuning (blocks per tick; 20 ticks = 1 second) ----
    private static final double CRUISE_SPEED = 1.3;   // W           (~26 blocks/s)
    private static final double BOOST_SPEED = 2.4;    // W + sprint  (~48 blocks/s)
    private static final double STRAFE_SPEED = 0.8;   // A / D
    private static final double REVERSE_SPEED = 0.6;  // S
    private static final double CLIMB_SPEED = 0.9;    // Space
    private static final double ACCELERATION = 0.16; // 0..1: how quickly you reach the speed of the keys you hold
    private static final double GLIDE = 0.10;         // 0..1: how quickly you coast to a hover with no keys held
    private static final float TURN_SMOOTHING = 0.35f;

    // ---- Dragon balls (F) ----
    private static final int FIREBALL_COOLDOWN_TICKS = 10;
    private static final double FIREBALL_SPEED = 2.2;

    // ---- Terrain smashing ----
    private static final double SMASH_MIN_SPEED = 0.35;
    private static final int MAX_BLOCKS_PER_TICK = 700;

    private final Plugin plugin;
    private final FallProtection fallProtection;
    private final NamespacedKey key;
    private final Map<UUID, Session> sessions = new HashMap<>(); // keyed by rider
    private BukkitTask task;
    private long tick;

    private static final class Session {
        final UUID riderId;
        final ArmorStand seat;
        final EnderDragon dragon;
        final Vector velocity = new Vector();
        float yaw;          // dragon yaw (the dragon model faces yaw + 180 compared to normal mobs)
        long nextShotTick;
        boolean ending;

        Session(UUID riderId, ArmorStand seat, EnderDragon dragon, float yaw) {
            this.riderId = riderId;
            this.seat = seat;
            this.dragon = dragon;
            this.yaw = yaw;
        }
    }

    public NazdragonController(Plugin plugin, FallProtection fallProtection, NamespacedKey key) {
        this.plugin = plugin;
        this.fallProtection = fallProtection;
        this.key = key;
    }

    public void start() {
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tickAll, 1L, 1L);
    }

    public void shutdown() {
        if (task != null) task.cancel();
        for (Session s : new ArrayList<>(sessions.values())) end(s, true);
    }

    // =====================================================================
    // Summoning
    // =====================================================================

    public void summon(Player player) {
        Session old = sessions.get(player.getUniqueId());
        if (old != null) end(old, false);
        if (player.isInsideVehicle()) player.leaveVehicle();

        Location base = player.getLocation();
        World world = base.getWorld();
        float dragonYaw = wrap(base.getYaw() + 180f);

        ArmorStand seat = world.spawn(base, ArmorStand.class, s -> {
            s.setInvisible(true);
            s.setSmall(true);
            s.setMarker(false);   // markers have no physics and would ignore velocity
            s.setBasePlate(false);
            s.setGravity(true);   // armor stands without gravity also ignore velocity
            s.setInvulnerable(true);
            s.setSilent(true);
            s.setCollidable(false);
            s.setCanTick(true);
            s.setCanMove(true);
            s.setNoPhysics(true); // pass straight through blocks
            s.setPersistent(false);
            s.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        });
        EnderDragon dragon = world.spawn(base, EnderDragon.class, d -> {
            d.customName(Component.text("Nazdragon", NamedTextColor.LIGHT_PURPLE));
            d.setCustomNameVisible(false);
            d.setPersistent(false);
            d.setPhase(EnderDragon.Phase.HOVER);
            d.setRotation(dragonYaw, 0f);
            d.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        });

        if (!seat.isValid() || !dragon.isValid()) { // another plugin blocked the spawn
            seat.remove();
            dragon.remove();
            player.sendMessage(Component.text("The Nazdragon couldn't spawn here.", NamedTextColor.RED));
            return;
        }

        seat.addPassenger(dragon);
        dragon.addPassenger(player);
        sessions.put(player.getUniqueId(), new Session(player.getUniqueId(), seat, dragon, dragonYaw));

        world.playSound(base, Sound.ENTITY_ENDER_DRAGON_GROWL, 3f, 1f);
        world.spawnParticle(Particle.REVERSE_PORTAL, base, 300, 4, 3, 4, 0.05);
        player.sendMessage(Component.text("The Nazdragon answers your call!", NamedTextColor.LIGHT_PURPLE));
        player.sendMessage(Component.text(
                "Look to steer · W fly · Ctrl boost · Space climb · S brake · A/D strafe · F dragon ball · Shift dismount",
                NamedTextColor.GRAY));
    }

    // =====================================================================
    // Flying
    // =====================================================================

    private void tickAll() {
        tick++;
        if (sessions.isEmpty()) return;
        for (Session s : new ArrayList<>(sessions.values())) {
            if (s.ending) continue;
            Player rider = plugin.getServer().getPlayer(s.riderId);
            if (rider == null || rider.isDead() || !s.seat.isValid() || !s.dragon.isValid() || s.dragon.isDead()) {
                end(s, true);
                continue;
            }
            if (!s.dragon.equals(rider.getVehicle())) { // got off somehow (pearl, /tp, ...)
                end(s, true);
                continue;
            }
            if (!s.seat.equals(s.dragon.getVehicle())) s.seat.addPassenger(s.dragon);
            fly(s, rider);
        }
    }

    private void fly(Session s, Player rider) {
        Input input = rider.getCurrentInput();
        Location eye = rider.getEyeLocation();
        Vector look = eye.getDirection();
        double yawRad = Math.toRadians(eye.getYaw());
        Vector flatForward = new Vector(-Math.sin(yawRad), 0, Math.cos(yawRad));
        Vector right = new Vector(-flatForward.getZ(), 0, flatForward.getX());

        // Where the keys you're holding want to go.
        Vector desired = new Vector();
        boolean steering = false;
        if (input.isForward()) {
            desired.add(look.clone().multiply(input.isSprint() ? BOOST_SPEED : CRUISE_SPEED));
            steering = true;
        }
        if (input.isBackward()) { desired.add(look.clone().multiply(-REVERSE_SPEED)); steering = true; }
        if (input.isRight()) { desired.add(right.clone().multiply(STRAFE_SPEED)); steering = true; }
        if (input.isLeft()) { desired.add(right.clone().multiply(-STRAFE_SPEED)); steering = true; }
        if (input.isJump()) { desired.add(new Vector(0, CLIMB_SPEED, 0)); steering = true; }

        // Ease toward it: snappy when steering, a gentle glide to a hover when you let go.
        double ease = steering ? ACCELERATION : GLIDE;
        s.velocity.add(desired.subtract(s.velocity).multiply(ease));
        if (s.velocity.lengthSquared() < 1.0E-4) s.velocity.zero();

        // Push the seat (keeps us inside the world's height limits).
        Location seatLoc = s.seat.getLocation();
        World world = seatLoc.getWorld();
        double minY = world.getMinHeight() + 2;
        double maxY = world.getMaxHeight() + 150;
        double nextY = seatLoc.getY() + s.velocity.getY();
        if (nextY < minY) { nextY = minY; if (s.velocity.getY() < 0) s.velocity.setY(0); }
        if (nextY > maxY) { nextY = maxY; if (s.velocity.getY() > 0) s.velocity.setY(0); }
        s.seat.setVelocity(new Vector(s.velocity.getX(), nextY - seatLoc.getY(), s.velocity.getZ()));

        // The dragon turns to face where you look.
        s.yaw = wrap(s.yaw + wrap(wrap(eye.getYaw() + 180f) - s.yaw) * TURN_SMOOTHING);
        s.dragon.setRotation(s.yaw, 0f);

        // Other dragon phases would make it strafe, shoot or fly home on its own.
        EnderDragon.Phase phase = s.dragon.getPhase();
        if (phase != EnderDragon.Phase.HOVER && phase != EnderDragon.Phase.DYING) {
            s.dragon.setPhase(EnderDragon.Phase.HOVER);
        }

        // Changing a synced value makes the server send position/rotation every tick
        // instead of every 3rd tick, which looks noticeably smoother.
        nudgeSync(s.seat);
        nudgeSync(s.dragon);

        if (s.velocity.lengthSquared() > SMASH_MIN_SPEED * SMASH_MIN_SPEED) smash(s, rider);
    }

    private static void nudgeSync(LivingEntity entity) {
        entity.setRemainingAir(entity.getMaximumAir() - 1); // vanilla refills it next tick
    }

    // =====================================================================
    // Terrain smashing
    // =====================================================================

    private void smash(Session s, Player rider) {
        Location dragonLoc = s.dragon.getLocation();
        World world = dragonLoc.getWorld();
        Vector base = dragonLoc.toVector();
        Vector facing = facing(s.yaw);
        Vector side = new Vector(-facing.getZ(), 0, facing.getX());
        Vector travel = s.velocity.clone().normalize();

        int[] budget = {MAX_BLOCKS_PER_TICK};
        int broken = 0;
        broken += carve(world, base.clone().add(new Vector(0, 1.5, 0)), 3.5, budget);                                  // body
        broken += carve(world, base.clone().add(facing.clone().multiply(6.0)).add(new Vector(0, 1.0, 0)), 3.0, budget); // head + neck
        broken += carve(world, base.clone().add(travel.clone().multiply(5.0)).add(new Vector(0, 1.5, 0)), 3.2, budget); // whatever's ahead
        broken += carve(world, base.clone().add(side.clone().multiply(5.0)).add(new Vector(0, 2.0, 0)), 2.2, budget);   // wings
        broken += carve(world, base.clone().add(side.clone().multiply(-5.0)).add(new Vector(0, 2.0, 0)), 2.2, budget);
        broken += carve(world, rider.getEyeLocation().toVector(), 1.6, budget);                                     // rider's head

        if (broken > 0 && tick % 3 == 0) {
            Location fx = base.clone().add(travel.multiply(5.0)).toLocation(world);
            world.spawnParticle(Particle.EXPLOSION, fx, 2, 1.5, 1.5, 1.5, 0);
            world.playSound(fx, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.2f);
        }
    }

    /** Clears a sphere of blocks. Skips air, liquids, unbreakable blocks and anything with an inventory. */
    private static int carve(World world, Vector center, double radius, int[] budget) {
        int broken = 0;
        double r2 = radius * radius;
        int minX = (int) Math.floor(center.getX() - radius), maxX = (int) Math.floor(center.getX() + radius);
        int minY = Math.max(world.getMinHeight(), (int) Math.floor(center.getY() - radius));
        int maxY = Math.min(world.getMaxHeight() - 1, (int) Math.floor(center.getY() + radius));
        int minZ = (int) Math.floor(center.getZ() - radius), maxZ = (int) Math.floor(center.getZ() + radius);

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (!world.isChunkLoaded(x >> 4, z >> 4)) continue; // never force-load chunks
                for (int y = minY; y <= maxY; y++) {
                    double dx = x + 0.5 - center.getX(), dy = y + 0.5 - center.getY(), dz = z + 0.5 - center.getZ();
                    if (dx * dx + dy * dy + dz * dz > r2) continue;
                    Block block = world.getBlockAt(x, y, z);
                    Material type = block.getType();
                    if (type.isAir() || block.isLiquid() || type.getHardness() < 0) continue;
                    if (block.getState(false) instanceof Container) continue; // don't delete chests and their items
                    if (budget[0]-- <= 0) return broken;
                    block.setType(Material.AIR, false);
                    broken++;
                }
            }
        }
        return broken;
    }

    // =====================================================================
    // Dragon balls (F / swap-hands key)
    // =====================================================================

    @EventHandler(ignoreCancelled = true)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        Session s = sessions.get(event.getPlayer().getUniqueId());
        if (s == null || s.ending) return;
        event.setCancelled(true);
        if (tick < s.nextShotTick) return;
        s.nextShotTick = tick + FIREBALL_COOLDOWN_TICKS;
        shoot(s, event.getPlayer());
    }

    private void shoot(Session s, Player rider) {
        World world = rider.getWorld();
        Location eye = rider.getEyeLocation();
        Vector look = eye.getDirection();
        Vector mouth = s.dragon.getLocation().toVector()
                .add(facing(s.yaw).multiply(8.5))
                .add(new Vector(0, 1.0, 0));

        // Aim from the dragon's mouth at whatever is under your crosshair.
        RayTraceResult hit = world.rayTrace(eye, look, 256, FluidCollisionMode.NEVER, true, 0.3,
                e -> !belongsTo(e, s, rider));
        Vector target = hit != null ? hit.getHitPosition() : eye.toVector().add(look.clone().multiply(256));
        Vector dir = target.subtract(mouth.clone());
        if (dir.lengthSquared() < 4 || dir.clone().normalize().dot(look) < 0.2) dir = look.clone();
        dir.normalize();

        final Vector shotDir = dir;
        Location spawnAt = mouth.toLocation(world);
        world.spawn(spawnAt, DragonFireball.class, fireball -> {
            fireball.setShooter(rider);
            fireball.setDirection(shotDir);
            fireball.setVelocity(shotDir.clone().multiply(FIREBALL_SPEED));
        });
        world.playSound(spawnAt, Sound.ENTITY_ENDER_DRAGON_SHOOT, 3f, 1f);
    }

    // =====================================================================
    // "Never hurts you" + keeping things tidy
    // =====================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        // The rider is never hurt by their own dragon, its dragon balls/breath, walls or the fall.
        if (event.getEntity() instanceof Player player) {
            Session s = sessions.get(player.getUniqueId());
            if (s == null) return;
            switch (event.getCause()) {
                case SUFFOCATION, FALL, FLY_INTO_WALL, DRAGON_BREATH -> {
                    event.setCancelled(true);
                    return;
                }
                default -> { }
            }
            if (event instanceof EntityDamageByEntityEvent byEntity && isFromOwnDragon(byEntity.getDamager(), s, player)) {
                event.setCancelled(true);
            }
            return;
        }

        // The rider can't accidentally hurt their own dragon either.
        EnderDragon dragon = dragonOf(event.getEntity());
        if (dragon != null && event instanceof EntityDamageByEntityEvent byEntity) {
            Session s = sessionFor(dragon);
            if (s != null && s.riderId.equals(attackerId(byEntity.getDamager()))) event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDismount(EntityDismountEvent event) {
        if (event.getEntity() instanceof Player player) {
            Session s = sessions.get(player.getUniqueId());
            if (s != null && !s.ending && event.getDismounted().equals(s.dragon)) {
                s.ending = true; // Shift pressed: the dragon leaves (next tick, outside the event)
                plugin.getServer().getScheduler().runTask(plugin, () -> end(s, true));
            }
            return;
        }
        // Keep the dragon glued to its seat unless we're the ones removing it.
        for (Session s : sessions.values()) {
            if (!s.ending && event.getEntity().equals(s.dragon)) {
                if (event.isCancellable()) event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof EnderDragon dragon)) return;
        Session s = sessionFor(dragon);
        if (s == null) return;
        event.setDroppedExp(0);
        event.getDrops().clear();
        s.ending = true;
        plugin.getServer().getScheduler().runTask(plugin, () -> end(s, true));
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Session s = sessions.get(event.getEntity().getUniqueId());
        if (s != null) end(s, false);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Session s = sessions.get(event.getPlayer().getUniqueId());
        if (s != null) end(s, false);
    }

    private void end(Session s, boolean protectRider) {
        if (sessions.get(s.riderId) != s) return; // already ended
        s.ending = true;
        sessions.remove(s.riderId);

        Player rider = plugin.getServer().getPlayer(s.riderId);
        if (rider != null) {
            if (s.dragon.equals(rider.getVehicle())) rider.leaveVehicle();
            if (protectRider) fallProtection.protect(rider, 20_000);
        }
        if (s.dragon.isValid()) {
            Location at = s.dragon.getLocation();
            at.getWorld().spawnParticle(Particle.REVERSE_PORTAL, at, 300, 4, 3, 4, 0.1);
            at.getWorld().playSound(at, Sound.ENTITY_ENDER_DRAGON_GROWL, 2f, 1.3f);
        }
        s.dragon.remove();
        s.seat.remove();
    }

    // =====================================================================
    // Helpers
    // =====================================================================

    private Session sessionFor(EnderDragon dragon) {
        for (Session s : sessions.values()) if (s.dragon.equals(dragon)) return s;
        return null;
    }

    private static EnderDragon dragonOf(Entity entity) {
        if (entity instanceof EnderDragon dragon) return dragon;
        if (entity instanceof ComplexEntityPart part && part.getParent() instanceof EnderDragon dragon) return dragon;
        return null;
    }

    private static boolean belongsTo(Entity e, Session s, Player rider) {
        return e.equals(rider) || e.equals(s.dragon) || e.equals(s.seat)
                || (e instanceof ComplexEntityPart part && part.getParent().equals(s.dragon));
    }

    private static boolean isFromOwnDragon(Entity damager, Session s, Player rider) {
        if (damager.equals(s.dragon) || damager.equals(s.seat)) return true;
        if (damager instanceof ComplexEntityPart part && part.getParent().equals(s.dragon)) return true;
        if (damager instanceof DragonFireball fireball && rider.equals(fireball.getShooter())) return true;
        return damager instanceof AreaEffectCloud cloud && rider.equals(cloud.getSource());
    }

    private static UUID attackerId(Entity damager) {
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Entity shooter) {
            return shooter.getUniqueId();
        }
        return damager.getUniqueId();
    }

    /** Direction the dragon's head points for a given dragon yaw. */
    private static Vector facing(float dragonYaw) {
        double r = Math.toRadians(dragonYaw);
        return new Vector(Math.sin(r), 0, -Math.cos(r));
    }

    private static float wrap(float degrees) {
        degrees %= 360f;
        if (degrees >= 180f) degrees -= 360f;
        if (degrees < -180f) degrees += 360f;
        return degrees;
    }
}
