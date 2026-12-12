package com.example.wardenrod;

import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WindCharge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Wind Rod: detonates 128 real wind charges at the player's feet.
 *
 * Every wind burst adds ~1.2 blocks/tick of upward knockback, so 128 stacked bursts would be
 * ~150 blocks/tick – you'd fly thousands of blocks up and get kicked for "flying". So only the
 * first PUSHING_CHARGES bursts launch you (≈9 blocks/tick, ~230 blocks high); the rest go off
 * for the effect while everyone in the blast briefly has full explosion-knockback resistance.
 */
public final class WindLauncher {

    public static final int CHARGES = 128;
    /** Raise for a higher launch (each one adds roughly 25-30 blocks of height). 12+ may get you kicked for flying. */
    public static final int PUSHING_CHARGES = 8;

    private final FallProtection fallProtection;

    public WindLauncher(FallProtection fallProtection) {
        this.fallProtection = fallProtection;
    }

    public void launch(Player player) {
        Location feet = player.getLocation();
        World world = feet.getWorld();
        // Just above the feet so the burst is never "behind" the block you're standing on.
        Location burst = feet.clone().add(0, 0.1, 0);

        // Everything close enough to be caught by the bursts (a wind burst reaches ~2.4 blocks).
        List<LivingEntity> caught = new ArrayList<>();
        for (Entity e : world.getNearbyEntities(burst, 3.5, 3.5, 3.5)) {
            if (e instanceof LivingEntity living) caught.add(living);
        }
        if (!caught.contains(player)) caught.add(player);

        Map<AttributeInstance, Double> savedResistance = new HashMap<>();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        try {
            for (int i = 0; i < CHARGES; i++) {
                if (i == PUSHING_CHARGES) {
                    // From here on the bursts are just for show.
                    for (LivingEntity living : caught) {
                        AttributeInstance resistance = living.getAttribute(Attribute.EXPLOSION_KNOCKBACK_RESISTANCE);
                        if (resistance != null) {
                            savedResistance.put(resistance, resistance.getBaseValue());
                            resistance.setBaseValue(1.0);
                        }
                    }
                }
                Location at = i < PUSHING_CHARGES
                        ? burst
                        : burst.clone().add(random.nextDouble(-0.8, 0.8), random.nextDouble(0, 0.6), random.nextDouble(-0.8, 0.8));
                WindCharge charge = world.spawn(at, WindCharge.class, c -> c.setShooter(player));
                charge.explode();
                charge.remove(); // no-op if explode() already removed it
            }
        } finally {
            savedResistance.forEach(AttributeInstance::setBaseValue);
        }

        fallProtection.protect(player, 30_000);
        world.playSound(feet, Sound.ENTITY_BREEZE_WIND_BURST, 2f, 0.6f);
    }
}
