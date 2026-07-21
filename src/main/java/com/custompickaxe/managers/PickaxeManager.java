package com.custompickaxe.managers;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.data.PlayerData;
import com.custompickaxe.enchants.CustomEnchant;
import com.custompickaxe.utils.ColorUtil;
import com.custompickaxe.utils.ItemBuilder;
import com.custompickaxe.utils.NBTUtil;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds and maintains the custom pickaxe item, including its dynamic lore.
 *
 * The pickaxe is identified by an NBT tag (NBTUtil). Its lore is rebuilt from
 * the template in config.yml whenever enchants change, the pickaxe levels up,
 * or the player joins.
 */
public class PickaxeManager {
    private final CustomPickaxe plugin;

    public PickaxeManager(CustomPickaxe plugin) {
        this.plugin = plugin;
    }

    /** Parse a "name level" vanilla enchant string (e.g. "efficiency 10"). */
    private static Map<Enchantment, Integer> parseVanillaEnchants(List<String> list) {
        Map<Enchantment, Integer> out = new HashMap<>();
        if (list == null) return out;
        for (String s : list) {
            if (s == null) continue;
            String[] parts = s.trim().split("\\s+");
            if (parts.length != 2) continue;
            Enchantment ench = Enchantment.getByName(parts[0].toUpperCase());
            if (ench == null) {
                // Common aliases
                switch (parts[0].toLowerCase()) {
                    case "efficiency": ench = Enchantment.DIG_SPEED; break;
                    case "unbreaking": ench = Enchantment.DURABILITY; break;
                    case "fortune": ench = Enchantment.LOOT_BONUS_BLOCKS; break;
                    case "silk_touch": ench = Enchantment.SILK_TOUCH; break;
                    default: continue;
                }
            }
            try { out.put(ench, Integer.parseInt(parts[1])); } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    /** Create a brand-new starter pickaxe for a player. */
    public ItemStack createStarterPickaxe(Player player) {
        String name = plugin.getConfig().getString("first-join-pickaxe.name", "&8[&e&lStarter Pickaxe&8]");
        Material mat = Material.matchMaterial(plugin.getConfig().getString("first-join-pickaxe.material", "DIAMOND_PICKAXE"));
        if (mat == null) mat = Material.DIAMOND_PICKAXE;

        // Apply vanilla enchants from config; custom enchants are applied via player data + lore.
        Map<Enchantment, Integer> vanilla = parseVanillaEnchants(plugin.getConfig().getStringList("first-join-pickaxe.enchants"));
        ItemBuilder builder = new ItemBuilder(mat, 1, (short) 0).name(name).enchantAll(vanilla);
        ItemStack item = NBTUtil.markCustomPickaxe(builder.build());
        return rebuildLore(item, player);
    }

    /** Rebuild the lore of a custom pickaxe item based on the player's current data. */
    public ItemStack rebuildLore(ItemStack item, Player player) {
        if (item == null) return item;
        PlayerData data = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());
        List<String> template = plugin.getConfig().getStringList("Pickaxe.lore");

        // Collect active enchants (level > 0) in stable order.
        List<String> activeEnchantLines = new ArrayList<>();
        for (CustomEnchant ench : plugin.getEnchantManager().getEnchants()) {
            int level = data.getEnchantLevel(ench.getRawName());
            if (level > 0) {
                // &e<raw-name> &7[&6<level>&7]
                activeEnchantLines.add("&e" + ench.getRawName() + " &7[&6" + level + "&7]");
            }
        }

        List<String> out = new ArrayList<>();
        for (String line : template) {
            if (line == null) { out.add(""); continue; }
            String replaced = line
                    .replace("%player_name%", player.getName())
                    .replace("%PickaxeLevel%", String.valueOf(data.getPickaxeLevel()))
                    .replace("%blocksbroken%", String.valueOf(data.getBlocksMined()));

            if (replaced.contains("%Enchant-")) {
                // Find the N index.
                int idxStart = replaced.indexOf("%Enchant-");
                if (idxStart == -1) { out.add(ColorUtil.color(replaced)); continue; }
                int idxEnd = replaced.indexOf("%", idxStart + 9);
                if (idxEnd == -1) { out.add(ColorUtil.color(replaced)); continue; }
                String numStr = replaced.substring(idxStart + 9, idxEnd);
                try {
                    int n = Integer.parseInt(numStr);
                    if (n >= 1 && n <= activeEnchantLines.size()) {
                        String filled = replaced.replace("%Enchant-" + n + "%", activeEnchantLines.get(n - 1));
                        out.add(ColorUtil.color(filled));
                    }
                    // else: omit the line entirely (player has fewer than N enchants)
                } catch (NumberFormatException ignored) {
                    out.add(ColorUtil.color(replaced));
                }
            } else {
                out.add(ColorUtil.color(replaced));
            }
        }

        // Preserve existing meta (enchants, NBT) and only replace name + lore.
        org.bukkit.inventory.meta.ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setLore(out);
            item.setItemMeta(meta);
        }
        return item;
    }

    /** Update the pickaxe in the player's hand with rebuilt lore. */
    public void updateHeldPickaxe(Player player) {
        PlayerInventory inv = player.getInventory();
        ItemStack hand = inv.getItemInHand();
        if (hand != null && NBTUtil.isCustomPickaxe(hand)) {
            ItemStack rebuilt = rebuildLore(hand, player);
            inv.setItemInHand(rebuilt);
            player.updateInventory();
        }
    }

    /** Find the custom pickaxe anywhere in the player's inventory, rebuild lore, and put it back. */
    public void refreshPickaxeInInventory(Player player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it != null && NBTUtil.isCustomPickaxe(it)) {
                inv.setItem(i, rebuildLore(it, player));
            }
        }
        player.updateInventory();
    }

    /** Give the starter pickaxe to a player (first join). */
    public void giveStarterPickaxe(Player player) {
        ItemStack pick = createStarterPickaxe(player);
        // Apply custom enchants from config to player data.
        PlayerData data = plugin.getPlayerDataManager().getOrLoad(player.getUniqueId());
        for (String s : plugin.getConfig().getStringList("first-join-pickaxe.enchants")) {
            if (s == null) continue;
            String[] parts = s.trim().split("\\s+");
            if (parts.length != 2) continue;
            if (plugin.getEnchantManager().isRegistered(parts[0])) {
                try { data.setEnchantLevel(parts[0], Integer.parseInt(parts[1])); } catch (NumberFormatException ignored) {}
            }
        }
        data.setReceivedFirstJoinPickaxe(true);
        plugin.getPlayerDataManager().save(player.getUniqueId());
        // Rebuild with the now-set enchant levels.
        pick = rebuildLore(pick, player);
        player.getInventory().addItem(pick);
    }
}
