package com.example.wardenrod.boss;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Sculk Tyrant's body: one ItemDisplay per body part (models come from the resource pack),
 * posed every tick through a simple skeleton.
 */
final class BossModel {

    static final String NS = "wardenboss";
    /** 1 model pixel = MODEL_SCALE / 16 blocks. The model is ~70 px tall → ~6.6 blocks. */
    static final float MODEL_SCALE = 1.5f;

    private record PartDef(String id, String model, String parent, float[] joint, float[] c,
                           boolean glow, boolean phase3Only) {}

    private static final List<PartDef> DEFS = List.of(
            new PartDef("torso", "torso", "root", BossModelData.J_TORSO, BossModelData.C_TORSO, false, false),
            new PartDef("chest", "chest", "torso", BossModelData.J_CHEST, BossModelData.C_CHEST, false, false),
            new PartDef("leg_r", "leg_r", "root", BossModelData.J_LEG_R, BossModelData.C_LEG_R, false, false),
            new PartDef("leg_l", "leg_l", "root", BossModelData.J_LEG_L, BossModelData.C_LEG_L, false, false),
            new PartDef("head", "head", "chest", BossModelData.J_HEAD, BossModelData.C_HEAD, false, false),
            new PartDef("jaw", "jaw", "head", BossModelData.J_JAW, BossModelData.C_JAW, false, false),
            new PartDef("core", "core", "chest", BossModelData.J_CORE, BossModelData.C_CORE, true, false),
            new PartDef("arm_r", "arm_r", "chest", BossModelData.J_ARM_R, BossModelData.C_ARM_R, false, false),
            new PartDef("arm_l", "arm_l", "chest", BossModelData.J_ARM_L, BossModelData.C_ARM_L, false, false),
            new PartDef("skull_r", "skull", "chest", BossModelData.J_SKULL_R, BossModelData.C_SKULL, false, true),
            new PartDef("skull_l", "skull", "chest", BossModelData.J_SKULL_L, BossModelData.C_SKULL, false, true));

    /** A full body pose: Euler rotations (degrees) per part plus whole-body offsets. */
    static final class Pose {
        final Map<String, Vector3f> rot = new HashMap<>();
        final Vector3f root = new Vector3f();   // whole-body offset in model pixels
        float rootPitch;                        // whole-body forward tilt (degrees), pivot at the feet
        float coreScale = 1f;

        Vector3f r(String part) {
            return rot.computeIfAbsent(part, k -> new Vector3f());
        }

        Pose set(String part, float x, float y, float z) {
            r(part).set(x, y, z);
            return this;
        }

        Pose add(String part, float x, float y, float z) {
            r(part).add(x, y, z);
            return this;
        }

        void copyFrom(Pose o) {
            rot.clear();
            o.rot.forEach((k, v) -> rot.put(k, new Vector3f(v)));
            root.set(o.root);
            rootPitch = o.rootPitch;
            coreScale = o.coreScale;
        }

        /** Move this pose a fraction k (0..1) of the way toward target. */
        void easeTo(Pose target, float k) {
            for (Map.Entry<String, Vector3f> e : target.rot.entrySet()) r(e.getKey()).lerp(e.getValue(), k);
            for (Map.Entry<String, Vector3f> e : rot.entrySet()) {
                if (!target.rot.containsKey(e.getKey())) e.getValue().lerp(new Vector3f(), k);
            }
            root.lerp(target.root, k);
            rootPitch += (target.rootPitch - rootPitch) * k;
            coreScale += (target.coreScale - coreScale) * k;
        }

        /** The Tyrant's natural hunched stance. */
        static Pose rest() {
            return new Pose()
                    .set("chest", 22.5f, 0, 0)
                    .set("head", -30, 0, 0)
                    .set("arm_r", -12, 0, -8)
                    .set("arm_l", -12, 0, 8)
                    .set("skull_r", -20, 0, -15)
                    .set("skull_l", -20, 0, 15);
        }
    }

    private final Plugin plugin;
    private final Map<String, ItemDisplay> displays = new LinkedHashMap<>();
    private final Map<String, Matrix4f> matrices = new HashMap<>();
    final Pose pose = Pose.rest();
    private int phase = 1;
    private Location base;
    private boolean hidden;

    BossModel(Plugin plugin) {
        this.plugin = plugin;
    }

    /** Spawns every part at base. If hidden, nobody sees them until {@link #showTo} / {@link #reveal}. */
    void spawn(Location base, boolean hidden) {
        this.base = flat(base);
        this.hidden = hidden;
        for (PartDef def : DEFS) {
            if (!def.phase3Only) displays.put(def.id, create(def));
        }
    }

    private ItemDisplay create(PartDef def) {
        return base.getWorld().spawn(base, ItemDisplay.class, d -> {
            d.setItemStack(item(def.model, phase));
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setBrightness(def.glow ? new Display.Brightness(15, 15) : new Display.Brightness(11, 15));
            d.setViewRange(4f);
            d.setInterpolationDuration(2);
            d.setTeleportDuration(2);
            d.setPersistent(false);
            if (def.id.equals("torso")) {
                d.setShadowRadius(2.6f);
                d.setShadowStrength(0.9f);
            }
            if (hidden) d.setVisibleByDefault(false);
        });
    }

    static ItemStack item(String model, int phase) {
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey(NS, model + "_p" + phase));
        stack.setItemMeta(meta);
        return stack;
    }

    /** Red outline for a few ticks when the Tyrant takes damage. */
    void flash(boolean on) {
        for (ItemDisplay d : displays.values()) {
            d.setGlowing(on);
            if (on) d.setGlowColorOverride(Color.fromRGB(255, 40, 40));
        }
    }

    void showTo(Player player) {
        for (ItemDisplay d : displays.values()) player.showEntity(plugin, d);
    }

    void reveal() {
        hidden = false;
        for (ItemDisplay d : displays.values()) d.setVisibleByDefault(true);
    }

    /** Re-skins every part for the new phase; phase 3 also grows the two shoulder skulls. */
    void setPhase(int newPhase) {
        phase = newPhase;
        for (PartDef def : DEFS) {
            ItemDisplay d = displays.get(def.id);
            if (d != null) d.setItemStack(item(def.model, phase));
            else if (phase >= 3 && def.phase3Only) displays.put(def.id, create(def));
        }
    }

    /** Applies the current pose at the given position/facing. Call once per tick. */
    void update(Location newBase, float yawDeg) {
        Location b = flat(newBase);
        boolean moved = base == null || base.getWorld() != b.getWorld() || base.distanceSquared(b) > 1.0E-6;
        base = b;

        Matrix4f root = new Matrix4f()
                .rotateY((float) Math.toRadians(-yawDeg))
                .scale(MODEL_SCALE / 16f)
                .translate(pose.root)
                .rotateX((float) Math.toRadians(pose.rootPitch));
        matrices.put("root", root);

        for (PartDef def : DEFS) {
            Matrix4f parent = matrices.get(def.parent);
            Vector3f r = pose.r(def.id);
            Matrix4f m = new Matrix4f(parent)
                    .translate(def.joint[0], def.joint[1], def.joint[2])
                    .rotateX((float) Math.toRadians(r.x))
                    .rotateY((float) Math.toRadians(r.y))
                    .rotateZ((float) Math.toRadians(r.z));
            if (def.id.equals("core")) m.scale(pose.coreScale);
            matrices.put(def.id, m);

            ItemDisplay d = displays.get(def.id);
            if (d == null || !d.isValid()) continue;
            // display-local v (blocks, model centred) -> local px = 16v - C -> world via m
            Matrix4f dm = new Matrix4f(m).translate(-def.c[0], -def.c[1], -def.c[2]).scale(16f);
            d.setTransformationMatrix(dm);
            d.setInterpolationDelay(0);
            if (moved) d.teleport(base);
        }
    }

    /** World position of a point given in a part's local pixel space (after the last update). */
    Location worldPoint(String part, float x, float y, float z) {
        Matrix4f m = matrices.get(part);
        if (m == null || base == null) return base == null ? null : base.clone();
        Vector3f v = m.transformPosition(new Vector3f(x, y, z));
        return base.clone().add(v.x, v.y, v.z);
    }

    void remove() {
        for (ItemDisplay d : displays.values()) d.remove();
        displays.clear();
    }

    private static Location flat(Location l) {
        Location c = l.clone();
        c.setYaw(0);
        c.setPitch(0);
        return c;
    }
}
