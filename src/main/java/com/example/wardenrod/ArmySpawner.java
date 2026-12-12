package com.example.wardenrod;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.PiglinBrute;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.concurrent.ThreadLocalRandom;

import static com.example.wardenrod.KitGiver.ench;

/** Spawns the Army Rod's brutes and zombies around a location. */
public final class ArmySpawner {

    /** Change these to adjust the army size. */
    public static final int BRUTE_COUNT = 48;
    public static final int ZOMBIE_COUNT = 10;

    private final NamespacedKey ownerKey;

    public ArmySpawner(NamespacedKey ownerKey) {
        this.ownerKey = ownerKey;
    }

    public void spawn(Player owner, Location center) {
        World world = center.getWorld();
        String ownerId = owner.getUniqueId().toString();

        for (int i = 0; i < BRUTE_COUNT; i++) {
            Location loc = findSpot(center, 8);
            world.spawn(loc, PiglinBrute.class, brute -> {
                brute.setImmuneToZombification(true); // don't turn into zombified piglins in the overworld
                brute.setPersistent(true);
                buff(brute);
                tag(brute, ownerId);
            });
            world.spawnParticle(Particle.PORTAL, loc.clone().add(0, 1, 0), 20, 0.3, 0.8, 0.3, 0.5);
        }

        for (int i = 0; i < ZOMBIE_COUNT; i++) {
            Location loc = findSpot(center, 6);
            world.spawn(loc, Zombie.class, zombie -> {
                zombie.setAdult();
                zombie.setShouldBurnInDay(false);
                zombie.setPersistent(true);
                zombie.setCanPickupItems(false);
                zombie.customName(Component.text("Netherite Zombie", NamedTextColor.DARK_GRAY));

                EntityEquipment eq = zombie.getEquipment();
                eq.setHelmet(ench(Material.NETHERITE_HELMET,
                        Enchantment.PROTECTION, 4, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1,
                        Enchantment.THORNS, 3, Enchantment.RESPIRATION, 3, Enchantment.AQUA_AFFINITY, 1));
                eq.setChestplate(ench(Material.NETHERITE_CHESTPLATE,
                        Enchantment.PROTECTION, 4, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1,
                        Enchantment.THORNS, 3));
                eq.setLeggings(ench(Material.NETHERITE_LEGGINGS,
                        Enchantment.PROTECTION, 4, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1,
                        Enchantment.THORNS, 3, Enchantment.SWIFT_SNEAK, 3));
                eq.setBoots(ench(Material.NETHERITE_BOOTS,
                        Enchantment.PROTECTION, 4, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1,
                        Enchantment.THORNS, 3, Enchantment.FEATHER_FALLING, 4,
                        Enchantment.DEPTH_STRIDER, 3, Enchantment.SOUL_SPEED, 3));
                eq.setItemInMainHand(ench(Material.NETHERITE_SWORD,
                        Enchantment.SHARPNESS, 5, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1,
                        Enchantment.FIRE_ASPECT, 2, Enchantment.KNOCKBACK, 2,
                        Enchantment.LOOTING, 3, Enchantment.SWEEPING_EDGE, 3));

                // Don't let players farm free netherite off them.
                eq.setHelmetDropChance(0f);
                eq.setChestplateDropChance(0f);
                eq.setLeggingsDropChance(0f);
                eq.setBootsDropChance(0f);
                eq.setItemInMainHandDropChance(0f);

                buff(zombie);
                tag(zombie, ownerId);
            });
        }

        world.playSound(center, Sound.ENTITY_PIGLIN_BRUTE_ANGRY, 2f, 0.8f);
        world.playSound(center, Sound.ENTITY_ENDERMAN_TELEPORT, 2f, 0.6f);
        owner.sendMessage(Component.text("Your army has arrived. They will not touch you.", NamedTextColor.GOLD));
    }

    private static void buff(LivingEntity e) {
        int inf = PotionEffect.INFINITE_DURATION;
        e.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, inf, 1, false, false));
        e.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, inf, 1, false, false));
    }

    private void tag(LivingEntity e, String ownerId) {
        e.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING, ownerId);
    }

    /** Random standable spot within radius of center, falling back to center. */
    private static Location findSpot(Location center, double radius) {
        World w = center.getWorld();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = r.nextDouble(Math.PI * 2);
            double dist = r.nextDouble(1.5, radius);
            int x = (int) Math.floor(center.getX() + Math.cos(angle) * dist);
            int z = (int) Math.floor(center.getZ() + Math.sin(angle) * dist);
            int startY = center.getBlockY() + 4;
            for (int y = startY; y > startY - 12 && y > w.getMinHeight(); y--) {
                Block ground = w.getBlockAt(x, y, z);
                if (ground.getType().isSolid()
                        && ground.getRelative(0, 1, 0).isPassable()
                        && ground.getRelative(0, 2, 0).isPassable()) {
                    return new Location(w, x + 0.5, y + 1, z + 0.5);
                }
            }
        }
        return center.clone();
    }
}
