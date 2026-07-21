package com.custompickaxe.gui;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.data.PlayerData;
import com.custompickaxe.enchants.CustomEnchant;
import com.custompickaxe.utils.ColorUtil;
import com.custompickaxe.utils.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the PurchaseEnchant GUI — opened when a player clicks an enchantment
 * in the EnchantGUI. Supports buying 1/50/100/500/MAX levels at once.
 */
public class PurchaseEnchantGUI {
    private final CustomPickaxe plugin;

    public PurchaseEnchantGUI(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    /** Open the purchase GUI for a specific enchantment. */
    public void open(Player player, CustomEnchant ench) {
        int rows = plugin.getPurchaseConfig().getInt("rows", 3);
        String title = ColorUtil.color(plugin.getPurchaseConfig().getString("title", "&8Purchase %enchant%")
                .replace("%enchant%", ench.getRawName()));
        int size = rows * 9;
        Inventory inv = Bukkit.createInventory(null, size, title);

        PlayerData data = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());
        int currentLevel = data.getEnchantLevel(ench.getRawName());

        ConfigurationSection items = plugin.getPurchaseConfig().getConfigurationSection("items");
        if (items != null) {
            for (String key : items.getKeys(false)) {
                ConfigurationSection itemSec = items.getConfigurationSection(key);
                if (itemSec == null) continue;
                String matName = itemSec.getString("material", "STAINED_GLASS_PANE");
                Material mat = Material.matchMaterial(matName);
                if (mat == null) mat = Material.STAINED_GLASS_PANE;
                int dataVal = itemSec.getInt("data", 0);
                String name = itemSec.getString("name", " ");
                List<String> lore = itemSec.getStringList("lore");

                String action = itemSec.getString("action", "");
                String quantityStr = itemSec.getString("quantity", "0");

                // Compute %tokens_to_remove% replacement.
                int quantity = parseQuantity(quantityStr, ench, data, currentLevel);
                long cost = 0;
                if ("PURCHASE_LEVELS".equals(action) && quantity > 0) {
                    cost = ench.costForBundle(currentLevel, quantity);
                }

                List<String> replacedLore = new ArrayList<>();
                for (String l : lore) {
                    replacedLore.add(l.replace("%tokens_to_remove%", String.valueOf(cost)));
                }

                ItemStack item = new ItemBuilder(mat, 1, (short) dataVal).name(name).lore(replacedLore).build();

                if (itemSec.contains("slot")) {
                    int slot = itemSec.getInt("slot");
                    if (slot >= 0 && slot < size) inv.setItem(slot, item);
                } else {
                    List<Integer> slots = itemSec.getIntegerList("slots");
                    for (int s : slots) if (s >= 0 && s < size) inv.setItem(s, item);
                }
            }
        }

        // Store context on the player via GUIManager.
        plugin.getGuiManager().setPurchaseContext(player, ench.getRawName());
        player.openInventory(inv);
    }

    /** Parse the quantity field; "MAX" computes the max affordable levels. */
    private int parseQuantity(String q, CustomEnchant ench, PlayerData data, int currentLevel) {
        if (q == null) return 0;
        if (q.equalsIgnoreCase("MAX")) {
            long tokens = data.getTokens();
            return ench.maxAffordable(currentLevel, tokens);
        }
        try { return Integer.parseInt(q.trim()); } catch (NumberFormatException e) { return 0; }
    }
}
