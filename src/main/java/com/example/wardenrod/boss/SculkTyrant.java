package com.example.wardenrod.boss;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Warden;
import org.bukkit.entity.WitherSkull;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** One live Sculk Tyrant fight. Ticked by {@link BossManager}. */
final class SculkTyrant {

    enum Action { SPAWNING, IDLE, ROAR, BEAM, SPIKES, SMASH, ERUPTION, SKULLS, PHASE_SHIFT, DYING }

    private interface Effect {
        boolean tick();   // false = finished
        void remove();
    }

    // ---- Tuning ----
    static final int SPAWN_TICKS = 150;
    static final double ANNOUNCE_RADIUS = 500;
    static final double BAR_RADIUS = 128;
    static final double AGGRO_RADIUS = 48;
    static final int COORDS_EVERY_TICKS = 20 * 60;
    static final float SPIKE_SCALE = 1.4f;

    private final BossManager manager;
    private final Plugin plugin;
    final Warden warden;
    final BossModel model;
    final double maxHp;
    double hp;
    private final double damageMultiplier;
    int phase = 1;
    Action action = Action.SPAWNING;
    private int at;                 // ticks into the current action
    private long tick;
    private long fightStartTick = -1;
    boolean applyingDamage;         // true while our own abilities deal damage

    private final Map<Action, Long> readyAt = new EnumMap<>(Action.class);
    private long nextAbility;
    private Player target;
    private boolean hadTarget;
    final BossBar bar;
    private final Set<UUID> barViewers = new HashSet<>();
    final Map<UUID, Double> damageBy = new HashMap<>();
    private final List<Effect> effects = new ArrayList<>();
    private final Infection infection = new Infection();
    private final BossModel.Pose goal = new BossModel.Pose();
    private final Location spawnPoint;
    private float yaw;
    private double walkPhase;
    private Location last;
    private int swingTicks, jawTicks, flashTicks;
    private boolean swingRight;
    private int ticketX, ticketZ;
    private boolean ticketHeld;
    private final ThreadLocalRandom rnd = ThreadLocalRandom.current();

    SculkTyrant(BossManager manager, Location at, double maxHp, double damageMultiplier) {
        this.manager = manager;
        this.plugin = manager.plugin();
        this.maxHp = maxHp;
        this.hp = maxHp;
        this.damageMultiplier = damageMultiplier;
        this.spawnPoint = at.clone();
        this.yaw = at.getYaw();

        Location base = at.clone();
        base.setPitch(0);
        warden = base.getWorld().spawn(base, Warden.class, w -> {
            w.setAI(false);
            w.setInvulnerable(true);
            w.setPersistent(false);
            w.setRemoveWhenFarAway(false);
            w.setCustomNameVisible(false);
            w.customName(Component.text("Sculk Tyrant"));
            w.setInvisible(true);
            w.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, PotionEffect.INFINITE_DURATION, 0, false, false, false));
            attr(w, Attribute.SCALE, 2.2);
            attr(w, Attribute.MAX_HEALTH, 1000);
            attr(w, Attribute.KNOCKBACK_RESISTANCE, 1.0);
            attr(w, Attribute.FOLLOW_RANGE, 64);
            attr(w, Attribute.STEP_HEIGHT, 1.6);
            w.setHealth(1000);
            w.getPersistentDataContainer().set(manager.bossKey, PersistentDataType.BYTE, (byte) 1);
        });

        model = new BossModel(plugin);
        model.pose.copyFrom(spawnPose(0));
        model.spawn(base, true);
        model.update(base, yaw);

        bar = BossBar.bossBar(barName(), 1f, BossBar.Color.BLUE, BossBar.Overlay.NOTCHED_20);
        announceSpawn(base);
    }

    // =====================================================================
    // Main loop
    // =====================================================================

    /** @return false once the fight is over and everything has been removed. */
    boolean tick() {
        tick++;
        at++;
        if (!warden.isValid()) {
            manager.broadcast(Component.text("☠ The Sculk Tyrant sank back into the deep dark...", NamedTextColor.DARK_AQUA));
            remove();
            return false;
        }
        Location loc = warden.getLocation();
        holdChunk(loc);

        if (tick % 10 == 0 && action != Action.DYING) target = findTarget(loc);

        boolean wantAi = action == Action.IDLE && target != null;
        if (warden.hasAI() != wantAi) warden.setAI(wantAi);
        if (wantAi && tick % 20 == 0) {
            warden.setAnger(target, 150);
            warden.setTarget(target);
        }

        // first sight of a player -> roar
        if (action == Action.IDLE && target != null && !hadTarget && ready(Action.ROAR)) start(Action.ROAR, 400);
        hadTarget = target != null;

        if (action == Action.IDLE && target != null && tick >= nextAbility) pickAbility(loc);

        boolean finished = runAction(loc);
        if (finished) return false;

        animate(loc);
        model.update(loc, yaw);
        if (flashTicks > 0 && --flashTicks == 0) model.flash(false);

        for (Iterator<Effect> it = effects.iterator(); it.hasNext(); ) {
            Effect e = it.next();
            if (!e.tick()) {
                e.remove();
                it.remove();
            }
        }
        infection.tick(action == Action.SPAWNING ? 90 : 40);

        if (tick % 5 == 0) bar.progress((float) Math.max(0, Math.min(1, hp / maxHp)));
        if (tick % 20 == 0) refreshBarViewers(loc);
        if (fightStartTick >= 0 && (tick - fightStartTick) % COORDS_EVERY_TICKS == 0 && tick != fightStartTick) {
            announceCoords(loc);
        }
        return true;
    }

    // =====================================================================
    // Actions
    // =====================================================================

    private boolean ready(Action a) {
        return tick >= readyAt.getOrDefault(a, 0L);
    }

    private void start(Action a, int cooldown) {
        action = a;
        at = 0;
        double speedUp = phase == 1 ? 1 : phase == 2 ? 0.85 : 0.7;
        readyAt.put(a, tick + (long) (cooldown * speedUp));
    }

    private void finish() {
        action = Action.IDLE;
        at = 0;
        double speedUp = phase == 1 ? 1 : phase == 2 ? 0.85 : 0.7;
        nextAbility = tick + (long) ((50 + rnd.nextInt(40)) * speedUp);
    }

    private void pickAbility(Location loc) {
        double dist = target.getLocation().distance(loc);
        List<Action> options = new ArrayList<>();
        if (ready(Action.BEAM) && dist > 5) options.add(Action.BEAM);
        if (ready(Action.SPIKES)) options.add(Action.SPIKES);
        if (ready(Action.SMASH) && dist < 11) { options.add(Action.SMASH); options.add(Action.SMASH); }
        if (phase >= 2 && ready(Action.ERUPTION)) options.add(Action.ERUPTION);
        if (phase >= 3 && ready(Action.SKULLS)) { options.add(Action.SKULLS); options.add(Action.SKULLS); }
        if (options.isEmpty()) return;
        Action a = options.get(rnd.nextInt(options.size()));
        switch (a) {
            case BEAM -> start(a, 180);
            case SPIKES -> start(a, 140);
            case SMASH -> start(a, 160);
            case ERUPTION -> start(a, 220);
            case SKULLS -> start(a, 120);
            default -> { }
        }
    }

    /** @return true if the fight is completely over. */
    private boolean runAction(Location loc) {
        World w = loc.getWorld();
        switch (action) {
            case SPAWNING -> tickSpawn(loc);
            case IDLE -> yaw = approachYaw(yaw, warden.getBodyYaw(), 0.3f);
            case ROAR -> {
                faceTarget(loc);
                if (at == 6) {
                    w.playSound(loc, Sound.ENTITY_WARDEN_ROAR, 6f, phase == 1 ? 0.8f : 0.6f);
                    for (LivingEntity e : victims(loc, 20)) {
                        if (e instanceof Player p) p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 80, 0));
                    }
                }
                if (at >= 40) finish();
            }
            case BEAM -> tickBeam(loc);
            case SPIKES -> tickSpikes(loc);
            case SMASH -> tickSmash(loc);
            case ERUPTION -> tickEruption(loc);
            case SKULLS -> tickSkulls(loc);
            case PHASE_SHIFT -> tickPhaseShift(loc);
            case DYING -> {
                return tickDying(loc);
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- spawn
    private void tickSpawn(Location loc) {
        World w = loc.getWorld();
        Location front = forward(loc, 3);
        Block groundBlock = front.clone().add(0, -1, 0).getBlock();
        BlockData dust = groundBlock.getType().isAir() ? Material.SCULK.createBlockData() : groundBlock.getBlockData();

        if (at % 10 == 1) {
            for (Player p : w.getPlayers()) {
                if (p.getLocation().distanceSquared(loc) <= ANNOUNCE_RADIUS * ANNOUNCE_RADIUS) model.showTo(p);
            }
        }
        if (at == 1) infection.spread(loc, 6, 1);
        if (at == 40) infection.spread(loc, 13, 1);
        if (at == 90) infection.spread(loc, 22, 1);

        if (at % 2 == 0) {
            w.spawnParticle(Particle.BLOCK, front.clone().add(0, 0.5, 0), 30, 2.5, 0.4, 2.5, 0.2, dust);
            w.spawnParticle(Particle.SCULK_SOUL, loc.clone().add(0, 0.5, 0), 6, 4, 0.5, 4, 0.02);
            w.spawnParticle(Particle.SCULK_CHARGE_POP, loc.clone().add(0, 0.3, 0), 10, 6, 0.2, 6, 0.01);
        }
        if (at % 18 == 0) w.playSound(loc, Sound.ENTITY_WARDEN_DIG, 5f, 0.6f);
        if (at % 8 == 0) w.playSound(loc, Sound.BLOCK_SCULK_SPREAD, 3f, 0.5f + rnd.nextFloat() * 0.3f);
        if (at == 30) w.playSound(loc, Sound.ENTITY_WARDEN_EMERGE, 8f, 0.7f);
        if (at == 60 || at == 95) {
            w.playSound(loc, Sound.BLOCK_DEEPSLATE_BREAK, 5f, 0.5f);
            w.spawnParticle(Particle.EXPLOSION, front, 3, 1.5, 0.5, 1.5, 0);
        }
        if (at == 124) {
            w.playSound(loc, Sound.ENTITY_WARDEN_ROAR, 10f, 0.65f);
            w.playSound(loc, Sound.ENTITY_ENDER_DRAGON_GROWL, 8f, 0.5f);
            w.spawnParticle(Particle.SONIC_BOOM, loc.clone().add(0, 4, 0), 1);
            for (LivingEntity e : victims(loc, 12)) push(e, loc, 1.3, 0.5);
        }
        if (at >= SPAWN_TICKS) {
            model.reveal();
            warden.setInvulnerable(false);
            fightStartTick = tick;
            refreshBarViewers(loc);
            finish();
            nextAbility = tick + 40;
        }
    }

    // ---------------------------------------------------------------- beam
    private void tickBeam(Location loc) {
        World w = loc.getWorld();
        faceTarget(loc);
        Location mouth = model.worldPoint("head", 0, -2, 25);
        if (at == 1) {
            w.playSound(loc, phase == 1 ? Sound.ENTITY_WARDEN_SONIC_CHARGE : phase == 2 ? Sound.ENTITY_BLAZE_AMBIENT
                    : Sound.ENTITY_WITHER_AMBIENT, 6f, phase == 1 ? 1f : 0.6f);
        }
        if (at < 30 && mouth != null) {
            for (int i = 0; i < 6; i++) {               // energy streaming into the mouth
                Vector off = randomUnit().multiply(3);
                Location p = mouth.clone().add(off);
                w.spawnParticle(phaseParticle(), p, 0, -off.getX(), -off.getY(), -off.getZ(), 0.12);
            }
        }
        if (at == 30 && mouth != null && target != null) {
            Vector dir = target.getEyeLocation().toVector().subtract(mouth.toVector());
            if (dir.lengthSquared() < 0.01) dir = forward(loc, 1).toVector().subtract(loc.toVector());
            fireBeam(mouth, dir.normalize());
        }
        if (at >= 55) finish();
    }

    private void fireBeam(Location from, Vector dir) {
        World w = from.getWorld();
        double max = 42;
        RayTraceResult hit = w.rayTraceBlocks(from, dir, max, FluidCollisionMode.NEVER, true);
        double len = hit != null ? hit.getHitPosition().distance(from.toVector()) : max;

        for (LivingEntity e : victims(from.clone().add(dir.clone().multiply(len / 2)), len / 2 + 3)) {
            Vector p = e.getLocation().add(0, e.getHeight() / 2, 0).toVector().subtract(from.toVector());
            double t = p.dot(dir);
            if (t < 0 || t > len) continue;
            if (p.subtract(dir.clone().multiply(t)).lengthSquared() > 1.7 * 1.7) continue;
            hurt(e, phase == 1 ? 18 : phase == 2 ? 20 : 16);
            if (phase == 2) e.setFireTicks(Math.max(e.getFireTicks(), 160));
            if (phase == 3) {
                e.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 160, 1));
                e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 120, 3));
            }
        }

        Particle.DustOptions dust = new Particle.DustOptions(phaseColor(), 2f);
        for (double d = 1; d < len; d += 0.8) {
            Location p = from.clone().add(dir.clone().multiply(d));
            w.spawnParticle(Particle.DUST, p, 2, 0.15, 0.15, 0.15, 0, dust);
            if (phase == 1 && ((int) d) % 3 == 0) w.spawnParticle(Particle.SONIC_BOOM, p, 1);
            if (phase == 2) w.spawnParticle(Particle.FLAME, p, 2, 0.2, 0.2, 0.2, 0.02);
            if (phase == 3) w.spawnParticle(Particle.LARGE_SMOKE, p, 1, 0.15, 0.15, 0.15, 0.01);
        }
        w.playSound(from, Sound.ENTITY_WARDEN_SONIC_BOOM, 6f, phase == 1 ? 1f : phase == 2 ? 0.7f : 0.5f);
        if (phase == 2) w.playSound(from, Sound.ENTITY_BLAZE_SHOOT, 4f, 0.6f);
        if (phase == 3) w.playSound(from, Sound.ENTITY_WITHER_SHOOT, 4f, 0.5f);

        Location end = from.clone().add(dir.clone().multiply(len));
        if (hit != null) {
            w.spawnParticle(Particle.EXPLOSION, end, 2, 0.4, 0.4, 0.4, 0);
            infection.spread(end, 3.5, phase);
            if (phase == 2) {
                Block above = end.getBlock();
                if (above.getType().isAir()) above.setType(Material.FIRE);
            }
        }
        effects.add(new BeamEffect(from, dir, len));
    }

    // ---------------------------------------------------------------- spikes
    private void tickSpikes(Location loc) {
        World w = loc.getWorld();
        faceTarget(loc);
        if (at == 1) w.playSound(loc, Sound.ENTITY_RAVAGER_ROAR, 4f, 0.6f);
        if (at == 14) {
            Location hand = forward(loc, 3);
            w.playSound(hand, Sound.ENTITY_GENERIC_EXPLODE, 3f, 0.6f);
            w.spawnParticle(Particle.EXPLOSION, hand, 2, 0.5, 0.2, 0.5, 0);
            Vector dir = target != null
                    ? target.getLocation().toVector().subtract(loc.toVector()).setY(0)
                    : forward(loc, 1).toVector().subtract(loc.toVector());
            if (dir.lengthSquared() < 0.01) dir = new Vector(0, 0, 1);
            dir.normalize();
            Vector side = new Vector(-dir.getZ(), 0, dir.getX());
            for (int i = 0; i < 14; i++) {                       // line toward the target
                Location p = loc.clone().add(dir.clone().multiply(3 + i * 1.9))
                        .add(side.clone().multiply(rnd.nextDouble(-0.6, 0.6)));
                addSpike(p, i * 2);
            }
            if (phase >= 2) {                                     // ring around the Tyrant
                for (int i = 0; i < 10; i++) {
                    double a = Math.PI * 2 * i / 10;
                    addSpike(loc.clone().add(Math.cos(a) * 4.5, 0, Math.sin(a) * 4.5), 6);
                }
            }
            if (phase >= 3) {                                     // one under every nearby player
                for (LivingEntity e : victims(loc, 25)) {
                    if (e instanceof Player) addSpike(e.getLocation(), 12);
                }
            }
        }
        if (at >= 50) finish();
    }

    private void addSpike(Location near, int delay) {
        Block ground = Infection.findGround(near.getWorld(), near.getBlockX(), near.getBlockY(), near.getBlockZ());
        Location base = ground != null
                ? ground.getLocation().add(0.5, 1, 0.5)
                : new Location(near.getWorld(), near.getBlockX() + 0.5, near.getBlockY(), near.getBlockZ() + 0.5);
        effects.add(new SpikeEffect(base, delay, ground));
    }

    // ---------------------------------------------------------------- smash
    private void tickSmash(Location loc) {
        World w = loc.getWorld();
        faceTarget(loc);
        if (at == 1) w.playSound(loc, Sound.ENTITY_RAVAGER_ROAR, 5f, 0.5f);
        if (at == 27) {
            Location impact = forward(loc, 3.2);
            Block g = Infection.findGround(w, impact.getBlockX(), impact.getBlockY(), impact.getBlockZ());
            if (g != null) impact = g.getLocation().add(0.5, 1, 0.5);
            BlockData debrisData = g != null ? g.getBlockData() : Material.DEEPSLATE.createBlockData();

            w.spawnParticle(Particle.EXPLOSION_EMITTER, impact, 1);
            w.playSound(impact, Sound.ENTITY_GENERIC_EXPLODE, 6f, 0.55f);
            w.playSound(impact, Sound.ENTITY_WARDEN_ATTACK_IMPACT, 6f, 0.6f);
            w.playSound(impact, Sound.BLOCK_ANVIL_LAND, 3f, 0.5f);

            double radius = 9;
            for (LivingEntity e : victims(impact, radius)) {
                double d = e.getLocation().distance(impact);
                if (d > radius) continue;
                hurt(e, 26 * (1 - d / radius * 0.6));
                push(e, impact, 1.5, 0.8);
                if (phase == 2) e.setFireTicks(Math.max(e.getFireTicks(), 100));
                if (phase == 3) e.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 1));
            }
            effects.add(new ShockwaveEffect(impact, debrisData));
            for (int i = 0; i < 10; i++) {
                Vector v = new Vector(rnd.nextDouble(-0.5, 0.5), rnd.nextDouble(0.6, 1.1), rnd.nextDouble(-0.5, 0.5));
                effects.add(new DebrisEffect(impact.clone().add(0, 0.5, 0), debrisData, v));
            }
            infection.spread(impact, 6, phase);
        }
        if (at >= 50) finish();
    }

    // ---------------------------------------------------------------- eruption (phase 2+)
    private void tickEruption(Location loc) {
        World w = loc.getWorld();
        faceTarget(loc);
        if (at == 1) {
            w.playSound(loc, Sound.ENTITY_WARDEN_ROAR, 5f, 0.5f);
            w.playSound(loc, Sound.ITEM_FIRECHARGE_USE, 4f, 0.5f);
        }
        if (at == 8) {
            int n = 0;
            for (LivingEntity e : victims(loc, 32)) {
                if (e instanceof Player && n++ < 10) addEruption(e.getLocation());
            }
            for (int i = 0; i < 4; i++) {
                addEruption(loc.clone().add(rnd.nextDouble(-10, 10), 0, rnd.nextDouble(-10, 10)));
            }
        }
        if (at >= 50) finish();
    }

    private void addEruption(Location near) {
        Block ground = Infection.findGround(near.getWorld(), near.getBlockX(), near.getBlockY(), near.getBlockZ());
        Location base = ground != null ? ground.getLocation().add(0.5, 1, 0.5) : near.clone();
        effects.add(new EruptionEffect(base, ground));
    }

    // ---------------------------------------------------------------- skulls (phase 3)
    private void tickSkulls(Location loc) {
        faceTarget(loc);
        if (at == 10 || at == 18 || at == 26 || at == 34) {
            List<LivingEntity> players = new ArrayList<>();
            for (LivingEntity e : victims(loc, 40)) if (e instanceof Player) players.add(e);
            if (players.isEmpty() && target != null) players.add(target);
            if (players.isEmpty()) return;
            for (String skull : new String[]{"skull_r", "skull_l"}) {
                Location mouth = model.worldPoint(skull, 0, 3, 9);
                if (mouth == null) continue;
                LivingEntity aim = players.get(rnd.nextInt(players.size()));
                Vector dir = aim.getEyeLocation().toVector().subtract(mouth.toVector());
                if (dir.lengthSquared() < 0.01) continue;
                dir.normalize().add(randomUnit().multiply(0.06)).normalize();
                final Vector shot = dir;
                mouth.getWorld().spawn(mouth, WitherSkull.class, s -> {
                    s.setShooter(warden);
                    s.setCharged(rnd.nextDouble() < 0.3);
                    s.setDirection(shot);
                    s.setVelocity(shot.clone().multiply(1.3));
                    s.getPersistentDataContainer().set(manager.bossKey, PersistentDataType.BYTE, (byte) 1);
                });
                mouth.getWorld().playSound(mouth, Sound.ENTITY_WITHER_SHOOT, 3f, 0.8f);
            }
        }
        if (at >= 50) finish();
    }

    // ---------------------------------------------------------------- phase shift
    private void startPhaseShift(int newPhase) {
        phase = newPhase;
        start(Action.PHASE_SHIFT, 0);
        Location loc = warden.getLocation();
        Component title = newPhase == 2
                ? Component.text("PHASE II", NamedTextColor.RED, TextDecoration.BOLD)
                : Component.text("PHASE III", NamedTextColor.DARK_PURPLE, TextDecoration.BOLD);
        Component sub = newPhase == 2
                ? Component.text("The Tyrant's sculk ignites into magma!", NamedTextColor.GOLD)
                : Component.text("The Tyrant rots into a Wither Tyrant!", NamedTextColor.GRAY);
        for (Player p : loc.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(loc) > 120 * 120) continue;
            p.showTitle(Title.title(title, sub, Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2500), Duration.ofMillis(600))));
        }
        loc.getWorld().playSound(loc, Sound.ENTITY_WARDEN_ANGRY, 6f, 0.5f);
    }

    private void tickPhaseShift(Location loc) {
        World w = loc.getWorld();
        if (at < 28 && at % 3 == 0) {
            w.spawnParticle(phase == 2 ? Particle.LAVA : Particle.SMOKE, loc.clone().add(0, 3, 0), 12, 1.5, 2, 1.5, 0.05);
        }
        if (at == 28) {
            model.setPhase(phase);
            bar.name(barName());
            bar.color(phase == 2 ? BossBar.Color.RED : BossBar.Color.PURPLE);
            AttributeInstance speed = warden.getAttribute(Attribute.MOVEMENT_SPEED);
            if (speed != null) speed.setBaseValue(phase == 2 ? 0.34 : 0.37);
            if (phase == 2) {
                w.spawnParticle(Particle.FLAME, loc.clone().add(0, 3, 0), 300, 3, 3, 3, 0.25);
                w.spawnParticle(Particle.LAVA, loc.clone().add(0, 3, 0), 60, 3, 2, 3, 0);
                w.playSound(loc, Sound.ITEM_FIRECHARGE_USE, 6f, 0.5f);
                w.playSound(loc, Sound.ENTITY_BLAZE_SHOOT, 6f, 0.5f);
            } else {
                w.spawnParticle(Particle.LARGE_SMOKE, loc.clone().add(0, 3, 0), 250, 3, 3, 3, 0.15);
                w.spawnParticle(Particle.SOUL, loc.clone().add(0, 3, 0), 80, 3, 3, 3, 0.05);
                w.playSound(loc, Sound.ENTITY_WITHER_SPAWN, 6f, 0.7f);
            }
            w.spawnParticle(Particle.EXPLOSION_EMITTER, loc.clone().add(0, 2, 0), 1);
            w.playSound(loc, Sound.ENTITY_WARDEN_ROAR, 8f, phase == 2 ? 0.6f : 0.45f);
            for (LivingEntity e : victims(loc, 10)) push(e, loc, 1.6, 0.6);
            infection.spread(loc, 16, phase);
        }
        if (at >= 70) finish();
    }

    // ---------------------------------------------------------------- death
    private void startDying(Player killer) {
        start(Action.DYING, 0);
        Location loc = warden.getLocation();
        World w = loc.getWorld();
        w.playSound(loc, Sound.ENTITY_WARDEN_DEATH, 8f, 0.5f);
        w.playSound(loc, Sound.ENTITY_WITHER_DEATH, 5f, 0.6f);
        UUID top = null;
        double best = -1;
        for (Map.Entry<UUID, Double> e : damageBy.entrySet()) {
            if (e.getValue() > best) { best = e.getValue(); top = e.getKey(); }
        }
        Player hero = top != null ? plugin.getServer().getPlayer(top) : killer;
        String name = hero != null ? hero.getName() : "the server";
        manager.broadcast(Component.text("☠ The Sculk Tyrant has been slain! ", NamedTextColor.GOLD, TextDecoration.BOLD)
                .append(Component.text("Most damage: " + name, NamedTextColor.YELLOW)));
    }

    private boolean tickDying(Location loc) {
        World w = loc.getWorld();
        if (at % 4 == 0) {
            w.spawnParticle(Particle.SCULK_SOUL, loc.clone().add(0, 3, 0), 20, 2, 2, 2, 0.05);
            w.spawnParticle(phaseParticle(), loc.clone().add(0, 2, 0), 20, 2, 2, 2, 0.05);
        }
        if (at == 40) w.playSound(loc, Sound.ENTITY_ENDER_DRAGON_DEATH, 6f, 0.8f);
        if (at == 95) {
            w.dropItemNaturally(loc, new ItemStack(Material.NETHER_STAR));
            w.dropItemNaturally(loc, new ItemStack(Material.ECHO_SHARD, 16));
            w.dropItemNaturally(loc, new ItemStack(Material.SCULK_CATALYST, 4));
            for (int i = 0; i < 12; i++) {
                w.spawn(loc.clone().add(rnd.nextDouble(-2, 2), 1, rnd.nextDouble(-2, 2)), ExperienceOrb.class, o -> o.setExperience(250));
            }
            w.spawnParticle(Particle.EXPLOSION_EMITTER, loc.clone().add(0, 1, 0), 2);
        }
        if (at >= 100) {
            remove();
            return true;
        }
        return false;
    }

    // =====================================================================
    // Damage taken / dealt
    // =====================================================================

    boolean invulnerable() {
        return action == Action.SPAWNING || action == Action.PHASE_SHIFT || action == Action.DYING;
    }

    void damage(double amount, Player attacker) {
        if (invulnerable() || amount <= 0) return;
        hp -= amount;
        if (attacker != null) damageBy.merge(attacker.getUniqueId(), amount, Double::sum);
        warden.getWorld().playSound(warden.getLocation(), Sound.ENTITY_WARDEN_HURT, 3f, phase == 1 ? 0.8f : 0.6f);
        model.flash(true);
        flashTicks = 3;
        warden.setHealth(Math.max(1, Math.min(1000, 1000 * hp / maxHp)));
        if (attacker != null && action == Action.IDLE && attacker.getGameMode() != GameMode.CREATIVE) {
            target = attacker;
            warden.setAnger(attacker, 150);
        }
        if (hp <= 0) startDying(attacker);
        else if (phase == 1 && hp <= maxHp * 2 / 3) startPhaseShift(2);
        else if (phase == 2 && hp <= maxHp / 3) startPhaseShift(3);
    }

    double damageFactor() {
        return damageMultiplier * (phase == 1 ? 1 : phase == 2 ? 1.15 : 1.3);
    }

    /** Called when the (invisible) warden lands a melee hit, so the model swings an arm. */
    void onMelee() {
        swingTicks = 10;
        swingRight = !swingRight;
    }

    void onVanillaSonicBoom() {
        jawTicks = 12;
    }

    private void hurt(LivingEntity e, double base) {
        if (e.equals(warden) || e.isDead() || !e.isValid()) return;
        applyingDamage = true;
        try {
            e.damage(base * damageFactor(), DamageSource.builder(DamageType.SONIC_BOOM)
                    .withCausingEntity(warden).withDirectEntity(warden).build());
        } finally {
            applyingDamage = false;
        }
    }

    private void push(LivingEntity e, Location from, double strength, double up) {
        if (e.equals(warden)) return;
        Vector v = e.getLocation().toVector().subtract(from.toVector()).setY(0);
        if (v.lengthSquared() < 0.01) v = randomUnit().setY(0);
        v.normalize().multiply(strength).setY(up);
        e.setVelocity(e.getVelocity().add(v));
    }

    /** Living things near loc that the boss may hit (never itself, never creative/spectator players). */
    private List<LivingEntity> victims(Location loc, double radius) {
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity e : loc.getWorld().getNearbyLivingEntities(loc, radius)) {
            if (e.equals(warden)) continue;
            if (e instanceof Player p && (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR)) continue;
            out.add(e);
        }
        return out;
    }

    // =====================================================================
    // Animation
    // =====================================================================

    private void animate(Location loc) {
        BossModel.Pose p = switch (action) {
            case SPAWNING -> spawnPose(at);
            case ROAR -> blendRoar(BossModel.Pose.rest(), env(at, 0, 8, 30, 40));
            case BEAM -> beamPose();
            case SPIKES -> spikesPose();
            case SMASH -> smashPose();
            case ERUPTION -> blendRoar(BossModel.Pose.rest(), env(at, 0, 8, 40, 50));
            case SKULLS -> skullsPose();
            case PHASE_SHIFT -> phaseShiftPose();
            case DYING -> dyingPose();
            default -> walkPose(loc);
        };
        // overlays
        if (swingTicks > 0) {
            swingTicks--;
            float k = (float) Math.sin((10 - swingTicks) / 10.0 * Math.PI);
            p.add(swingRight ? "arm_r" : "arm_l", -110 * k, 0, 0);
            p.add("chest", 10 * k, 0, 0);
        }
        if (jawTicks > 0) {
            jawTicks--;
            p.add("jaw", 35, 0, 0);
            p.add("head", -20, 0, 0);
        }
        float breathe = (float) Math.sin(tick * 0.08);
        p.add("chest", breathe * 2, 0, 0);
        p.add("head", (float) Math.sin(tick * 0.08 + 1) * 3, 0, 0);
        if (action != Action.DYING && action != Action.SPAWNING) {
            p.coreScale *= 1 + 0.1f * (float) Math.sin(tick * 0.2);
        }
        goal.copyFrom(p);
        model.pose.easeTo(goal, action == Action.SPAWNING ? 0.6f : 0.4f);
    }

    private BossModel.Pose walkPose(Location loc) {
        BossModel.Pose p = BossModel.Pose.rest();
        double dist = 0;
        if (last != null && last.getWorld() == loc.getWorld()) {
            double dx = loc.getX() - last.getX(), dz = loc.getZ() - last.getZ();
            dist = Math.sqrt(dx * dx + dz * dz);
        }
        last = loc.clone();
        walkPhase += dist * 1.3;
        float amp = (float) Math.min(1.2, dist / 0.15);
        float s = (float) Math.sin(walkPhase);
        p.add("leg_r", s * 28 * amp, 0, 0).add("leg_l", -s * 28 * amp, 0, 0);
        p.add("arm_r", -s * 18 * amp, 0, 0).add("arm_l", s * 18 * amp, 0, 0);
        p.add("torso", 0, s * 6 * amp, s * 3 * amp);
        p.root.y = (float) Math.abs(Math.cos(walkPhase)) * 1.5f * amp;
        return p;
    }

    /** Crawls out of the ground: hands first, then the head, then it hauls itself up and roars. */
    private BossModel.Pose spawnPose(int t) {
        BossModel.Pose p = BossModel.Pose.rest();
        float emerge = seg(t, 0, 55), pull = seg(t, 55, 100), stand = seg(t, 100, 122), roar = env(t, 120, 126, 142, 150);
        p.root.set(0, -80 + 55 * emerge + 17 * pull + 8 * stand, 0);
        p.rootPitch = 70 - 35 * pull - 35 * stand;
        float claw = (float) Math.sin(t * 0.35) * 28 * (1 - stand);
        float armX = lerp(lerp(-160, -70, pull), -12, stand);
        p.set("arm_r", armX + claw, 0, -15 * (1 - stand) - 8 * stand);
        p.set("arm_l", armX - claw, 0, 15 * (1 - stand) + 8 * stand);
        p.set("head", lerp(-60, -30, stand), (float) Math.sin(t * 0.12) * 15 * (1 - stand), 0);
        p.set("jaw", 25 * (1 - stand), 0, 0);
        p.set("chest", lerp(10, 22.5f, stand), 0, 0);
        float legBend = lerp(-70, 0, stand);
        p.set("leg_r", legBend, 0, 0).set("leg_l", legBend, 0, 0);
        p.coreScale = 1 + 0.3f * (float) Math.sin(t * 0.25);
        return roar > 0 ? blendRoar(p, roar) : p;
    }

    private BossModel.Pose blendRoar(BossModel.Pose p, float k) {
        p.set("head", lerp(p.r("head").x, -65, k), 0, 0);
        p.set("jaw", lerp(p.r("jaw").x, 45, k), 0, 0);
        p.set("chest", lerp(p.r("chest").x, 0, k), 0, 0);
        p.set("arm_r", lerp(p.r("arm_r").x, -55, k), 0, lerp(p.r("arm_r").z, -45, k));
        p.set("arm_l", lerp(p.r("arm_l").x, -55, k), 0, lerp(p.r("arm_l").z, 45, k));
        p.coreScale = lerp(p.coreScale, 1.7f, k);
        return p;
    }

    private BossModel.Pose beamPose() {
        BossModel.Pose p = BossModel.Pose.rest();
        float charge = seg(at, 0, 28), fire = env(at, 28, 31, 42, 52);
        p.set("chest", lerp(lerp(22.5f, 0, charge), 30, fire), 0, 0);
        p.set("head", lerp(lerp(-30, -50, charge), -15, fire), 0, 0);
        p.set("jaw", lerp(10 * charge, 45, Math.max(charge, fire)), 0, 0);
        p.set("arm_r", -30 * charge, 0, -8 - 25 * charge);
        p.set("arm_l", -30 * charge, 0, 8 + 25 * charge);
        p.coreScale = 1 + 0.8f * charge * (1 - fire) + 0.4f * fire;
        return p;
    }

    private BossModel.Pose spikesPose() {
        BossModel.Pose p = BossModel.Pose.rest();
        float up = seg(at, 0, 12), slam = env(at, 12, 15, 26, 40);
        p.set("arm_r", lerp(lerp(-12, -150, up), -20, slam), 0, -10);
        p.set("chest", lerp(lerp(22.5f, 5, up), 38, slam), 0, 0);
        p.set("head", -30 - 15 * up, 0, 0);
        p.set("jaw", 25 * up, 0, 0);
        return p;
    }

    private BossModel.Pose smashPose() {
        BossModel.Pose p = BossModel.Pose.rest();
        float up = seg(at, 0, 24), slam = env(at, 24, 28, 38, 50);
        float armX = lerp(lerp(-12, -165, up), -35, slam);
        p.set("arm_r", armX, 0, -10).set("arm_l", armX, 0, 10);
        p.set("chest", lerp(lerp(22.5f, -10, up), 48, slam), 0, 0);
        p.set("head", lerp(-25, -5, slam), 0, 0);
        p.set("jaw", 25 * up * (1 - slam), 0, 0);
        p.root.y = -6 * slam;
        return p;
    }

    private BossModel.Pose skullsPose() {
        BossModel.Pose p = BossModel.Pose.rest();
        float k = env(at, 0, 8, 38, 50);
        float kick = (at % 8 < 3 && at >= 10 && at <= 36) ? 1 : 0;
        p.set("chest", lerp(22.5f, 12, k), 0, 0);
        p.set("skull_r", -20 - 15 * k + 15 * kick, -15 * k, -15);
        p.set("skull_l", -20 - 15 * k + 15 * kick, 15 * k, 15);
        p.set("jaw", 15 * k, 0, 0);
        return p;
    }

    private BossModel.Pose phaseShiftPose() {
        BossModel.Pose p = BossModel.Pose.rest();
        float hunch = env(at, 0, 12, 24, 30), roar = env(at, 28, 32, 60, 70);
        p.set("chest", lerp(22.5f, 55, hunch), 0, 0);
        p.set("head", lerp(-30, 15, hunch), 0, 0);
        p.set("arm_r", lerp(-12, -40, hunch), 0, lerp(-8, 25, hunch));
        p.set("arm_l", lerp(-12, -40, hunch), 0, lerp(8, -25, hunch));
        p.coreScale = lerp(1, 0.5f, hunch);
        if (roar > 0) {
            blendRoar(p, roar);
            p.coreScale = lerp(p.coreScale, 2.1f, roar);
        }
        return p;
    }

    private BossModel.Pose dyingPose() {
        BossModel.Pose p = BossModel.Pose.rest();
        float agony = env(at, 0, 6, 18, 24), fall = seg(at, 20, 60), sink = seg(at, 60, 100);
        blendRoar(p, agony);
        p.rootPitch = 65 * fall;
        p.root.y = -18 * fall - 90 * sink;
        p.set("arm_r", lerp(p.r("arm_r").x, -80, fall), 0, -10);
        p.set("arm_l", lerp(p.r("arm_l").x, -80, fall), 0, 10);
        p.set("head", lerp(p.r("head").x, 20, fall), 0, 0);
        p.coreScale = lerp(1.6f, 0, seg(at, 30, 90));
        return p;
    }

    // =====================================================================
    // Announcements, boss bar, targeting
    // =====================================================================

    private void announceSpawn(Location loc) {
        World w = loc.getWorld();
        Title title = Title.title(
                Component.text("☠ THE SCULK TYRANT ☠", NamedTextColor.DARK_AQUA, TextDecoration.BOLD),
                Component.text("Something is clawing its way out of the deep dark...", NamedTextColor.AQUA),
                Title.Times.times(Duration.ofMillis(500), Duration.ofMillis(4500), Duration.ofMillis(1000)));
        for (Player p : w.getPlayers()) {
            double d2 = p.getLocation().distanceSquared(loc);
            if (d2 > ANNOUNCE_RADIUS * ANNOUNCE_RADIUS) continue;
            model.showTo(p);
            p.showTitle(title);
            Location ear = p.getLocation();
            p.playSound(ear, Sound.ENTITY_WITHER_SPAWN, 1f, 0.55f);
            p.playSound(ear, Sound.ENTITY_WARDEN_EMERGE, 1f, 0.6f);
            p.playSound(ear, Sound.BLOCK_SCULK_SHRIEKER_SHRIEK, 1f, 0.5f);
            p.playSound(ear, Sound.ENTITY_ENDER_DRAGON_GROWL, 0.8f, 0.45f);
            p.playSound(ear, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.7f, 0.5f);
            if (d2 < 64 * 64) p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 140, 0));
        }
        manager.broadcast(Component.text("☠ The Sculk Tyrant is rising at ", NamedTextColor.DARK_AQUA)
                .append(coords(loc)).append(Component.text("!", NamedTextColor.DARK_AQUA)));
    }

    private void announceCoords(Location loc) {
        String phaseName = phase == 1 ? "I" : phase == 2 ? "II" : "III";
        int pct = (int) Math.ceil(Math.max(0, hp) / maxHp * 100);
        manager.broadcast(Component.text("☠ " + bossName() + " ", phaseColor(phase))
                .append(coords(loc))
                .append(Component.text(" – Phase " + phaseName + " – " + pct + "% HP", NamedTextColor.GRAY)));
    }

    private static Component coords(Location l) {
        return Component.text("X " + l.getBlockX() + ", Y " + l.getBlockY() + ", Z " + l.getBlockZ()
                + " (" + l.getWorld().getName() + ")", NamedTextColor.YELLOW);
    }

    private String bossName() {
        return phase == 1 ? "Sculk Tyrant" : phase == 2 ? "Molten Tyrant" : "Wither Tyrant";
    }

    private Component barName() {
        return Component.text("☠ " + bossName() + " ☠", phaseColor(phase), TextDecoration.BOLD);
    }

    private static NamedTextColor phaseColor(int phase) {
        return phase == 1 ? NamedTextColor.DARK_AQUA : phase == 2 ? NamedTextColor.RED : NamedTextColor.DARK_PURPLE;
    }

    private void refreshBarViewers(Location loc) {
        if (action == Action.SPAWNING) return;
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            boolean near = p.getWorld() == loc.getWorld() && p.getLocation().distanceSquared(loc) <= BAR_RADIUS * BAR_RADIUS;
            if (near && barViewers.add(p.getUniqueId())) p.showBossBar(bar);
            else if (!near && barViewers.remove(p.getUniqueId())) p.hideBossBar(bar);
        }
    }

    private Player findTarget(Location loc) {
        Player best = null;
        double bestD = AGGRO_RADIUS * AGGRO_RADIUS;
        for (Player p : loc.getWorld().getPlayers()) {
            if (p.isDead() || p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) continue;
            double d = p.getLocation().distanceSquared(loc);
            if (d < bestD) { bestD = d; best = p; }
        }
        return best;
    }

    private void faceTarget(Location loc) {
        if (target == null) return;
        double dx = target.getX() - loc.getX(), dz = target.getZ() - loc.getZ();
        float want = (float) Math.toDegrees(Math.atan2(-dx, dz));
        yaw = approachYaw(yaw, want, 0.25f);
        warden.setRotation(yaw, 0);
    }

    private void holdChunk(Location loc) {
        int cx = loc.getBlockX() >> 4, cz = loc.getBlockZ() >> 4;
        if (ticketHeld && cx == ticketX && cz == ticketZ) return;
        if (ticketHeld) loc.getWorld().removePluginChunkTicket(ticketX, ticketZ, plugin);
        loc.getWorld().addPluginChunkTicket(cx, cz, plugin);
        ticketX = cx;
        ticketZ = cz;
        ticketHeld = true;
    }

    /** Removes everything this fight created (the infection stays – it's permanent). */
    void remove() {
        for (Effect e : effects) e.remove();
        effects.clear();
        infection.clear();
        model.remove();
        if (warden.isValid()) warden.remove();
        for (Player p : plugin.getServer().getOnlinePlayers()) p.hideBossBar(bar);
        barViewers.clear();
        if (ticketHeld) {
            spawnPoint.getWorld().removePluginChunkTicket(ticketX, ticketZ, plugin);
            ticketHeld = false;
        }
    }

    // =====================================================================
    // Visual effects
    // =====================================================================

    private final class SpikeEffect implements Effect {
        private final Location base;
        private final Block ground;
        private final float spin = rnd.nextFloat() * 360, tilt = rnd.nextFloat() * 14 - 7;
        private ItemDisplay display;
        private int t;

        SpikeEffect(Location base, int delay, Block ground) {
            this.base = base;
            this.ground = ground;
            this.t = -delay - 6; // 6 ticks of warning cracks before it erupts
        }

        private Matrix4f matrix(float s) {
            return new Matrix4f()
                    .rotateY((float) Math.toRadians(spin))
                    .rotateX((float) Math.toRadians(tilt))
                    .scale(SPIKE_SCALE * s / 16f)
                    .translate(-BossModelData.C_SPIKE[0], -BossModelData.C_SPIKE[1], -BossModelData.C_SPIKE[2])
                    .scale(16f);
        }

        @Override
        public boolean tick() {
            t++;
            World w = base.getWorld();
            if (t < 0) {
                if (t % 2 == 0 && ground != null) {
                    w.spawnParticle(Particle.BLOCK, base, 6, 0.4, 0.05, 0.4, 0, ground.getBlockData());
                }
                return true;
            }
            if (t == 0) {
                display = w.spawn(base, ItemDisplay.class, d -> {
                    d.setItemStack(BossModel.item("spike", phase));
                    d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    d.setBrightness(new Display.Brightness(13, 15));
                    d.setViewRange(3f);
                    d.setPersistent(false);
                    d.setTransformationMatrix(matrix(0.05f));
                });
                w.playSound(base, Sound.BLOCK_POINTED_DRIPSTONE_LAND, 2f, 0.5f);
                w.playSound(base, Sound.ENTITY_EVOKER_FANGS_ATTACK, 2f, 0.6f);
                if (ground != null) w.spawnParticle(Particle.BLOCK, base, 25, 0.6, 0.3, 0.6, 0.1, ground.getBlockData());
                w.spawnParticle(phaseParticle(), base.clone().add(0, 1, 0), 8, 0.4, 1, 0.4, 0.03);
            }
            if (t == 1 && display != null) {
                display.setInterpolationDuration(3);
                display.setTransformationMatrix(matrix(1f));
                display.setInterpolationDelay(0);
            }
            if (t == 3) {
                for (LivingEntity e : victims(base, 2.5)) {
                    Location l = e.getLocation();
                    double dx = l.getX() - base.getX(), dz = l.getZ() - base.getZ();
                    if (dx * dx + dz * dz > 1.6 * 1.6 || l.getY() < base.getY() - 1 || l.getY() > base.getY() + 3.5) continue;
                    hurt(e, 12);
                    e.setVelocity(e.getVelocity().setY(0.95));
                    if (phase == 2) e.setFireTicks(Math.max(e.getFireTicks(), 80));
                    if (phase == 3) e.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 1));
                }
            }
            if (t == 34 && display != null) {
                display.setInterpolationDuration(5);
                display.setTransformationMatrix(matrix(0.02f));
                display.setInterpolationDelay(0);
            }
            return t < 40;
        }

        @Override
        public void remove() {
            if (display != null) display.remove();
        }
    }

    private final class BeamEffect implements Effect {
        private final ItemDisplay display;
        private final Quaternionf rot;
        private final float half;
        private int t;

        BeamEffect(Location from, Vector dir, double len) {
            Location mid = from.clone().add(dir.clone().multiply(len / 2));
            mid.setYaw(0);
            mid.setPitch(0);
            rot = new Quaternionf().rotationTo(new Vector3f(0, 0, 1),
                    new Vector3f((float) dir.getX(), (float) dir.getY(), (float) dir.getZ()));
            half = (float) len / 2f;
            display = from.getWorld().spawn(mid, ItemDisplay.class, d -> {
                d.setItemStack(BossModel.item("beam", phase));
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setViewRange(5f);
                d.setPersistent(false);
                d.setTransformationMatrix(new Matrix4f().rotate(rot).scale(2.2f, 2.2f, half));
            });
        }

        @Override
        public boolean tick() {
            t++;
            if (t == 3) {
                display.setInterpolationDuration(9);
                display.setTransformationMatrix(new Matrix4f().rotate(rot).scale(0.05f, 0.05f, half));
                display.setInterpolationDelay(0);
            }
            return t < 13;
        }

        @Override
        public void remove() {
            display.remove();
        }
    }

    private final class EruptionEffect implements Effect {
        private final Location base;
        private final Block ground;
        private int t;

        EruptionEffect(Location base, Block ground) {
            this.base = base;
            this.ground = ground;
        }

        @Override
        public boolean tick() {
            t++;
            World w = base.getWorld();
            Particle fire = phase >= 3 ? Particle.SOUL_FIRE_FLAME : Particle.FLAME;
            if (t < 20) {
                if (t % 2 == 0) {
                    for (int i = 0; i < 12; i++) {
                        double a = Math.PI * 2 * i / 12;
                        w.spawnParticle(fire, base.clone().add(Math.cos(a) * 1.8, 0.1, Math.sin(a) * 1.8), 1, 0, 0, 0, 0);
                    }
                    w.spawnParticle(Particle.SMOKE, base, 4, 0.5, 0.1, 0.5, 0.01);
                }
                if (t == 1) w.playSound(base, Sound.BLOCK_FIRE_AMBIENT, 2f, 0.6f);
                return true;
            }
            if (t == 20) {
                for (int y = 0; y < 8; y++) {
                    Location c = base.clone().add(0, y, 0);
                    w.spawnParticle(fire, c, 10, 0.5, 0.4, 0.5, 0.05);
                    w.spawnParticle(Particle.LAVA, c, 2, 0.4, 0.3, 0.4, 0);
                    w.spawnParticle(Particle.LARGE_SMOKE, c, 2, 0.4, 0.3, 0.4, 0.02);
                }
                w.playSound(base, Sound.ENTITY_BLAZE_SHOOT, 3f, 0.5f);
                w.playSound(base, Sound.ENTITY_GENERIC_EXPLODE, 2f, 1.3f);
                for (LivingEntity e : victims(base, 4)) {
                    Location l = e.getLocation();
                    double dx = l.getX() - base.getX(), dz = l.getZ() - base.getZ();
                    if (dx * dx + dz * dz > 2.3 * 2.3) continue;
                    hurt(e, 14);
                    e.setFireTicks(Math.max(e.getFireTicks(), 120));
                    e.setVelocity(e.getVelocity().setY(1.1));
                }
                if (ground != null && Infection.isNatural(ground.getType())) {
                    ground.setType(phase >= 3 ? Material.SOUL_SOIL : Material.MAGMA_BLOCK, false);
                    Block above = ground.getRelative(0, 1, 0);
                    if (above.getType().isAir()) above.setType(phase >= 3 ? Material.SOUL_FIRE : Material.FIRE, false);
                }
            }
            return t < 24;
        }

        @Override
        public void remove() { }
    }

    private final class ShockwaveEffect implements Effect {
        private final Location center;
        private final BlockData data;
        private int t;

        ShockwaveEffect(Location center, BlockData data) {
            this.center = center;
            this.data = data;
        }

        @Override
        public boolean tick() {
            t++;
            World w = center.getWorld();
            double r = 1 + t;
            int points = (int) (r * 8);
            for (int i = 0; i < points; i++) {
                double a = Math.PI * 2 * i / points;
                Location p = center.clone().add(Math.cos(a) * r, 0.2, Math.sin(a) * r);
                w.spawnParticle(Particle.BLOCK, p, 2, 0.2, 0.1, 0.2, 0, data);
                if (i % 3 == 0) w.spawnParticle(phaseParticle(), p, 1, 0.1, 0.1, 0.1, 0.01);
            }
            return t < 10;
        }

        @Override
        public void remove() { }
    }

    private final class DebrisEffect implements Effect {
        private final BlockDisplay display;
        private final Location pos;
        private final Vector vel;
        private final Vector3f axis = new Vector3f(rnd.nextFloat() - 0.5f, rnd.nextFloat() - 0.5f, rnd.nextFloat() - 0.5f).normalize();
        private final BlockData data;
        private float angle;
        private int t;

        DebrisEffect(Location start, BlockData data, Vector vel) {
            this.pos = start.clone();
            this.pos.setYaw(0);
            this.pos.setPitch(0);
            this.vel = vel;
            this.data = data;
            display = start.getWorld().spawn(pos, BlockDisplay.class, d -> {
                d.setBlock(data);
                d.setTeleportDuration(1);
                d.setInterpolationDuration(1);
                d.setPersistent(false);
                d.setTransformationMatrix(matrix(0));
            });
        }

        private Matrix4f matrix(float a) {
            return new Matrix4f().rotate(new Quaternionf().rotationAxis(a, axis)).scale(0.7f).translate(-0.5f, -0.5f, -0.5f);
        }

        @Override
        public boolean tick() {
            t++;
            pos.add(vel);
            vel.setY(vel.getY() - 0.08).multiply(0.98);
            angle += 0.35f;
            display.teleport(pos);
            display.setTransformationMatrix(matrix(angle));
            display.setInterpolationDelay(0);
            boolean landed = vel.getY() < 0 && pos.getBlock().getType().isSolid();
            if (landed) pos.getWorld().spawnParticle(Particle.BLOCK, pos, 12, 0.3, 0.2, 0.3, 0.1, data);
            return t < 40 && !landed;
        }

        @Override
        public void remove() {
            display.remove();
        }
    }

    // =====================================================================
    // Small helpers
    // =====================================================================

    private Particle phaseParticle() {
        return phase == 1 ? Particle.SCULK_SOUL : phase == 2 ? Particle.FLAME : Particle.SMOKE;
    }

    private Color phaseColor() {
        return phase == 1 ? Color.fromRGB(60, 235, 255) : phase == 2 ? Color.fromRGB(255, 70, 10) : Color.fromRGB(60, 20, 90);
    }

    private Location forward(Location loc, double dist) {
        double r = Math.toRadians(yaw);
        return loc.clone().add(-Math.sin(r) * dist, 0, Math.cos(r) * dist);
    }

    private Vector randomUnit() {
        Vector v = new Vector(rnd.nextDouble(-1, 1), rnd.nextDouble(-1, 1), rnd.nextDouble(-1, 1));
        return v.lengthSquared() < 1.0E-4 ? new Vector(0, 1, 0) : v.normalize();
    }

    private static void attr(LivingEntity e, Attribute a, double v) {
        AttributeInstance i = e.getAttribute(a);
        if (i != null) i.setBaseValue(v);
    }

    private static float approachYaw(float from, float to, float k) {
        float diff = ((to - from) % 360 + 540) % 360 - 180;
        return from + diff * k;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** 0 before a, smooth ramp to 1 at b. */
    private static float seg(float t, float a, float b) {
        float x = Math.max(0, Math.min(1, (t - a) / (b - a)));
        return x * x * (3 - 2 * x);
    }

    /** Envelope: ramps 0→1 between a and b, holds, ramps 1→0 between c and d. */
    private static float env(float t, float a, float b, float c, float d) {
        return Math.min(seg(t, a, b), 1 - seg(t, c, d));
    }
}
