package com.example.wardenrod.boss;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Permanently converts the ground around the Tyrant: sculk (phase 1), magma/blackstone (phase 2),
 * soul soil/wither roses (phase 3). Work is queued and spread over ticks so big rings don't lag.
 * Only natural ground blocks are touched – never builds, containers or anything with an inventory.
 */
final class Infection {

    private record Column(World world, int x, int y, int z, int phase, double chance) {}

    private static final Set<Material> EXTRA_NATURAL = EnumSet.of(
            Material.GRAVEL, Material.CLAY, Material.SNOW_BLOCK, Material.SANDSTONE, Material.RED_SANDSTONE,
            Material.COBBLESTONE, Material.MOSSY_COBBLESTONE, Material.CALCITE, Material.DRIPSTONE_BLOCK,
            Material.SMOOTH_BASALT, Material.PACKED_ICE, Material.MUD, Material.MOSS_BLOCK,
            // already infected blocks, so later phases can re-infect earlier ones
            Material.SCULK, Material.SCULK_CATALYST, Material.MAGMA_BLOCK, Material.BLACKSTONE, Material.BASALT,
            Material.NETHERRACK, Material.SOUL_SOIL, Material.SOUL_SAND);

    private final ArrayDeque<Column> queue = new ArrayDeque<>();

    /** Queue a ring of infection around center (columns closest to the center go first). */
    void spread(Location center, double radius, int phase) {
        World w = center.getWorld();
        int cx = center.getBlockX(), cy = center.getBlockY(), cz = center.getBlockZ();
        int r = (int) Math.ceil(radius);
        List<int[]> cols = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz <= radius * radius) cols.add(new int[]{dx, dz});
            }
        }
        cols.sort(Comparator.comparingInt(a -> a[0] * a[0] + a[1] * a[1]));
        for (int[] c : cols) {
            double d = Math.sqrt(c[0] * c[0] + c[1] * c[1]) / Math.max(radius, 1);
            double chance = 1.0 - Math.pow(d, 3) * 0.65; // ragged edge
            queue.add(new Column(w, cx + c[0], cy, cz + c[1], phase, chance));
        }
    }

    /** Process up to budget queued columns. */
    void tick(int budget) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        while (budget-- > 0 && !queue.isEmpty()) {
            Column c = queue.poll();
            if (rnd.nextDouble() > c.chance) continue;
            if (!c.world.isChunkLoaded(c.x >> 4, c.z >> 4)) continue;
            Block ground = findGround(c.world, c.x, c.y, c.z);
            if (ground != null) convert(ground, c.phase, rnd);
        }
    }

    static boolean isNatural(Material m) {
        return Tag.DIRT.isTagged(m) || Tag.BASE_STONE_OVERWORLD.isTagged(m) || Tag.SAND.isTagged(m)
                || Tag.TERRACOTTA.isTagged(m) || EXTRA_NATURAL.contains(m);
    }

    private static boolean isClearable(Material m) {
        return m.isAir() || Tag.REPLACEABLE.isTagged(m) || Tag.FLOWERS.isTagged(m) || m == Material.SCULK_SENSOR
                || m == Material.FIRE || m == Material.SOUL_FIRE || m == Material.WITHER_ROSE;
    }

    /** Top natural block of the column near y (searches a few blocks up and down). */
    static Block findGround(World w, int x, int y, int z) {
        int top = Math.min(w.getMaxHeight() - 2, y + 6);
        int bottom = Math.max(w.getMinHeight(), y - 10);
        for (int by = top; by >= bottom; by--) {
            Block b = w.getBlockAt(x, by, z);
            if (isNatural(b.getType()) && isClearable(b.getRelative(0, 1, 0).getType())) return b;
        }
        return null;
    }

    static void convert(Block ground, int phase, ThreadLocalRandom rnd) {
        Block above = ground.getRelative(0, 1, 0);
        if (!above.getType().isAir()) above.setType(Material.AIR, false); // clear grass/flowers
        double roll = rnd.nextDouble();
        switch (phase) {
            case 1 -> {
                ground.setType(roll < 0.006 ? Material.SCULK_CATALYST : Material.SCULK, false);
                if (rnd.nextDouble() < 0.03) above.setType(Material.SCULK_SENSOR, false);
            }
            case 2 -> {
                Material m = roll < 0.4 ? Material.MAGMA_BLOCK : roll < 0.7 ? Material.BLACKSTONE
                        : roll < 0.88 ? Material.NETHERRACK : Material.BASALT;
                ground.setType(m, false);
                if (rnd.nextDouble() < 0.06) above.setType(Material.FIRE, false);
            }
            default -> {
                ground.setType(roll < 0.6 ? Material.SOUL_SOIL : roll < 0.85 ? Material.SOUL_SAND : Material.BLACKSTONE, false);
                Material g = ground.getType();
                if (g == Material.SOUL_SOIL || g == Material.SOUL_SAND) {
                    double d = rnd.nextDouble();
                    if (d < 0.03) above.setType(Material.WITHER_ROSE, false);
                    else if (d < 0.06) above.setType(Material.SOUL_FIRE, false);
                }
            }
        }
    }

    void clear() {
        queue.clear();
    }
}
