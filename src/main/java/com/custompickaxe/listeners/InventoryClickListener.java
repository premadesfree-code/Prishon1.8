package com.custompickaxe.listeners;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.enchants.CustomEnchant;
import com.custompickaxe.data.PlayerData;
import com.custompickaxe.gui.EnchantGUI;
import com.custompickaxe.utils.ColorUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * Handles clicks in the EnchantGUI and PurchaseEnchant GUI.
 *
 * We identify which GUI is open by the inventory title, since 1.8.9 does not
 * provide a holder-based custom inventory API out of the box (we use a plain
 * Bukkit.createInventory(null, ...) so the holder is null). Title matching is
 * safe here because the titles are color-coded and unlikely to collide.
 */
public class InventoryClickListener implements Listener {
    private final CustomPickaxe plugin;

    public InventoryClickListener(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        Inventory inv = event.getInventory();
        if (inv == null) return;
        String title = event.getView().getTitle();
        if (title == null) return;

        String enchantGuiTitle = ColorUtil.color(plugin.getEnchantGuiConfig().getString("title", "&8Custom Enchantments"));
        String purchaseTitleTemplate = ColorUtil.color(plugin.getPurchaseConfig().getString("title", "&8Purchase %enchant%"));

        boolean isEnchantGui = title.equals(enchantGuiTitle);
        boolean isPurchaseGui = title.startsWith(purchaseTitleTemplate.split("%enchant%")[0]);

        if (!isEnchantGui && !isPurchaseGui) return;

        // Cancel the click to prevent item theft in all our GUIs.
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= inv.getSize()) return;

        if (isEnchantGui) {
            handleEnchantGuiClick(player, slot);
        } else if (isPurchaseGui) {
            handlePurchaseGuiClick(player, slot);
        }
    }

    /** Click on an enchantment item in the EnchantGUI → open the purchase GUI. */
    private void handleEnchantGuiClick(Player player, int slot) {
        CustomEnchant ench = plugin.getGuiManager().getEnchantGUI().getEnchantAtSlot(slot);
        if (ench == null) return;
        plugin.getGuiManager().getPurchaseGUI().open(player, ench);
    }

    /** Click on a buy button in the PurchaseEnchant GUI → execute purchase. */
    private void handlePurchaseGuiClick(Player player, int slot) {
        String rawName = plugin.getGuiManager().getPurchaseContext(player);
        if (rawName == null) return;
        CustomEnchant ench = plugin.getEnchantManager().getEnchant(rawName);
        if (ench == null) return;

        // Find the clicked item config to read action + quantity.
        org.bukkit.configuration.ConfigurationSection items = plugin.getPurchaseConfig().getConfigurationSection("items");
        if (items == null) return;
        for (String key : items.getKeys(false)) {
            org.bukkit.configuration.ConfigurationSection itemSec = items.getConfigurationSection(key);
            if (itemSec == null) continue;
            if (!itemSec.contains("slot")) continue;
            if (itemSec.getInt("slot") != slot) continue;

            String action = itemSec.getString("action", "");
            String quantityStr = itemSec.getString("quantity", "0");
            if (!"PURCHASE_LEVELS".equals(action)) return;

            int quantity;
            if (quantityStr.equalsIgnoreCase("MAX")) {
                PlayerData pd = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());
                int current = pd.getEnchantLevel(ench.getRawName());
                long tokens = pd.getTokens();
                quantity = ench.maxAffordable(current, tokens);
            } else {
                try { quantity = Integer.parseInt(quantityStr.trim()); } catch (NumberFormatException e) { return; }
            }

            boolean ok = plugin.getGuiManager().purchaseEnchant(player, ench, quantity);
            if (ok) {
                // Reopen the EnchantGUI to reflect changes.
                plugin.getGuiManager().getEnchantGUI().open(player);
            }
            return;
        }
    }
}
