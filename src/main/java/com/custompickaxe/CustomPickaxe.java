package com.custompickaxe;

import com.custompickaxe.commands.CustomPickaxeCommand;
import com.custompickaxe.commands.EnchantWandCommand;
import com.custompickaxe.commands.TokensCommand;
import com.custompickaxe.data.PlayerDataManager;
import com.custompickaxe.gui.GUIManager;
import com.custompickaxe.listeners.BlockBreakListener;
import com.custompickaxe.listeners.InventoryClickListener;
import com.custompickaxe.listeners.PlayerInteractListener;
import com.custompickaxe.listeners.PlayerJoinQuitListener;
import com.custompickaxe.managers.EnchantManager;
import com.custompickaxe.managers.PickaxeManager;
import com.custompickaxe.managers.TokenManager;
import com.custompickaxe.managers.WhispererManager;
import com.custompickaxe.managers.XPBarManager;
import com.custompickaxe.managers.ZoneManager;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;

/**
 * CustomPickaxe — feature-rich mining plugin.
 *
 * Systems:
 *   - Custom enchantments (YAML-driven, zone-restricted, GUI-based)
 *   - Pickaxe level progression
 *   - Block break milestone rewards
 *   - Built-in token economy
 *   - Custom pickaxe with dynamic lore
 *   - Staff wand for defining enchantment zones
 *
 * All player data is stored in per-player YAML files. No external plugin
 * dependencies are required.
 */
public class CustomPickaxe extends JavaPlugin {
    private static CustomPickaxe instance;

    private PlayerDataManager playerDataManager;
    private TokenManager tokenManager;
    private ZoneManager zoneManager;
    private EnchantManager enchantManager;
    private PickaxeManager pickaxeManager;
    private GUIManager guiManager;
    private XPBarManager xpBarManager;       // Feature 1 — visual XP bar
    private WhispererManager whispererManager; // Feature 3 — Whisperer zombies

    // Separate config files.
    private FileConfiguration blockRewardsConfig;
    private FileConfiguration pickaxeLevelsConfig;
    private FileConfiguration enchantGuiConfig;
    private FileConfiguration purchaseConfig;

    @Override
    public void onEnable() {
        instance = this;

        // Save default configs.
        saveDefaultConfig();
        saveResourceIfMissing("block-rewards.yml");
        saveResourceIfMissing("pickaxe-levels.yml");
        saveResourceIfMissing("EnchantGUI.yml");
        saveResourceIfMissing("PurchaseEnchant.yml");
        saveResourceIfMissing("enchants/TokenHammer.yml");
        saveResourceIfMissing("enchants/JackHammer.yml");
        saveResourceIfMissing("enchants/Whisperer.yml");
        saveResourceIfMissing("whisperer.yml");

        // Load separate config files.
        loadSubConfigs();

        // Initialize managers.
        playerDataManager = new PlayerDataManager(this);
        tokenManager = new TokenManager(this);
        zoneManager = new ZoneManager(this);
        enchantManager = new EnchantManager(this);
        pickaxeManager = new PickaxeManager(this);
        guiManager = new GUIManager(this);
        xpBarManager = new XPBarManager(this);
        whispererManager = new WhispererManager(this);

        // Load enchantments.
        enchantManager.reload();

        // Register commands.
        getCommand("enchantwand").setExecutor(new EnchantWandCommand(this));
        getCommand("tokens").setExecutor(new TokensCommand(this));
        getCommand("custompickaxe").setExecutor(new CustomPickaxeCommand(this));

        // Register listeners.
        getServer().getPluginManager().registerEvents(new PlayerJoinQuitListener(this), this);
        getServer().getPluginManager().registerEvents(new BlockBreakListener(this), this);
        getServer().getPluginManager().registerEvents(new InventoryClickListener(this), this);
        getServer().getPluginManager().registerEvents(new PlayerInteractListener(this), this);
        // Feature 3 — register the Whisperer manager so its suffocation handler fires.
        getServer().getPluginManager().registerEvents(whispererManager, this);

        // Start auto-save.
        playerDataManager.startAutoSave();

        // Feature 3 — start the Whisperer zombie AI/boundary task.
        whispererManager.start();

        // Refresh every online player's pickaxe lore once per second so that
        // dynamic placeholders like %blocksbroken% stay up to date while mining.
        // Feature 1 — also refresh the visual XP bar here so it stays pinned.
        getServer().getScheduler().runTaskTimer(this, () -> {
            for (org.bukkit.entity.Player p : getServer().getOnlinePlayers()) {
                pickaxeManager.refreshPickaxeInInventory(p);
                xpBarManager.refresh(p);
            }
        }, 20L, 20L);

        getLogger().info("CustomPickaxe enabled.");
    }

    @Override
    public void onDisable() {
        if (whispererManager != null) {
            whispererManager.stop();
        }
        if (playerDataManager != null) {
            playerDataManager.shutdown();
        }
        getLogger().info("CustomPickaxe disabled.");
    }

    /** Reload all YAML configs without restarting. */
    public void reloadAll() {
        reloadConfig();
        loadSubConfigs();
        zoneManager.reload();
        enchantManager.reload();
        if (whispererManager != null) whispererManager.loadConfig();
    }

    /** Load the auxiliary YAML config files from disk. */
    private void loadSubConfigs() {
        blockRewardsConfig = loadYaml("block-rewards.yml");
        pickaxeLevelsConfig = loadYaml("pickaxe-levels.yml");
        enchantGuiConfig = loadYaml("EnchantGUI.yml");
        purchaseConfig = loadYaml("PurchaseEnchant.yml");
    }

    private FileConfiguration loadYaml(String name) {
        File file = new File(getDataFolder(), name);
        if (!file.exists()) saveResourceIfMissing(name);
        return YamlConfiguration.loadConfiguration(file);
    }

    private void saveResourceIfMissing(String name) {
        File file = new File(getDataFolder(), name);
        if (file.exists()) return;
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try {
            saveResource(name, false);
        } catch (IllegalArgumentException e) {
            // Resource not packaged; create empty file as fallback.
            try { file.createNewFile(); } catch (IOException ignored) {}
        }
    }

    // --- Static / accessor API ---

    public static CustomPickaxe getInstance() { return instance; }

    public PlayerDataManager getPlayerDataManager() { return playerDataManager; }
    public TokenManager getTokenManager() { return tokenManager; }
    public ZoneManager getZoneManager() { return zoneManager; }
    public EnchantManager getEnchantManager() { return enchantManager; }
    public PickaxeManager getPickaxeManager() { return pickaxeManager; }
    public GUIManager getGuiManager() { return guiManager; }
    public XPBarManager getXpBarManager() { return xpBarManager; }
    public WhispererManager getWhispererManager() { return whispererManager; }

    public FileConfiguration getBlockRewardsConfig() { return blockRewardsConfig; }
    public FileConfiguration getPickaxeLevelsConfig() { return pickaxeLevelsConfig; }
    public FileConfiguration getEnchantGuiConfig() { return enchantGuiConfig; }
    public FileConfiguration getPurchaseConfig() { return purchaseConfig; }
}
