package com.example.wardenrod;

import com.example.wardenrod.boss.BossCommand;
import com.example.wardenrod.boss.BossManager;
import org.bukkit.NamespacedKey;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class WardenRodPlugin extends JavaPlugin {

    private NazdragonController dragons;
    private BossManager bossManager;

    @Override
    public void onEnable() {
        NamespacedKey typeKey = new NamespacedKey(this, "rod_type");
        NamespacedKey legacyWardenKey = new NamespacedKey(this, "warden_rod");
        NamespacedKey wardenKey = new NamespacedKey(this, "buffed_warden");
        NamespacedKey ownerKey = new NamespacedKey(this, "army_owner");
        NamespacedKey dragonKey = new NamespacedKey(this, "nazdragon");

        RodItem rodItem = new RodItem(typeKey, legacyWardenKey);
        ArmySpawner army = new ArmySpawner(ownerKey);
        FallProtection fallProtection = new FallProtection();
        WindLauncher wind = new WindLauncher(fallProtection);
        dragons = new NazdragonController(this, fallProtection, dragonKey);

        PluginCommand cmd = getCommand("rods");
        if (cmd != null) {
            WardenRodCommand executor = new WardenRodCommand(rodItem);
            cmd.setExecutor(executor);
            cmd.setTabCompleter(executor);
        }

        var pm = getServer().getPluginManager();
        pm.registerEvents(new RodGuiListener(rodItem), this);
        pm.registerEvents(new FishListener(this, rodItem, wardenKey, army, wind, dragons), this);
        pm.registerEvents(new ArmyProtectionListener(ownerKey), this);
        pm.registerEvents(fallProtection, this);
        pm.registerEvents(dragons, this);
        dragons.start();

        bossManager = new BossManager(this);
        pm.registerEvents(bossManager, this);
        bossManager.start();
        PluginCommand bossCmd = getCommand("wardenboss");
        if (bossCmd != null) {
            BossCommand bossExecutor = new BossCommand(bossManager);
            bossCmd.setExecutor(bossExecutor);
            bossCmd.setTabCompleter(bossExecutor);
        }

        getLogger().info("Fishing rods enabled: smp kit, cart kit, wind, warden, army, nazdragon + Sculk Tyrant boss.");
    }

    @Override
    public void onDisable() {
        if (dragons != null) dragons.shutdown(); // don't leave riderless dragons behind
        if (bossManager != null) bossManager.shutdown();
    }
}
