package com.custompickaxe.listeners;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.data.PlayerData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Handles loading player data on join, issuing the first-join pickaxe, and
 * saving player data on quit.
 */
public class PlayerJoinQuitListener implements Listener {
    private final CustomPickaxe plugin;

    public PlayerJoinQuitListener(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        PlayerData data = plugin.getPlayerDataManager().load(player.getUniqueId());

        boolean firstJoin = !data.isReceivedFirstJoinPickaxe();
        if (firstJoin && plugin.getConfig().getBoolean("first-join-pickaxe.enabled", true)) {
            // Apply custom enchant levels from config to data, then give the pickaxe.
            plugin.getPickaxeManager().giveStarterPickaxe(player);
        } else {
            // Already joined before — refresh pickaxe lore in inventory.
            plugin.getPickaxeManager().refreshPickaxeInInventory(player);
        }
        // Feature 1 — show the player's pickaxe level/progress on the XP bar.
        plugin.getXpBarManager().refresh(player);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        plugin.getPlayerDataManager().unload(player.getUniqueId());
        plugin.getGuiManager().clearPurchaseContext(player);
    }
}
