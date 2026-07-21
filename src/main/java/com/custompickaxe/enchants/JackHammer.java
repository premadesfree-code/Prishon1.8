package com.custompickaxe.enchants;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.managers.ZoneManager;
import com.custompickaxe.utils.ColorUtil;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * JackHammer — on activation, breaks every block at the same Y level as the
 * broken block, within the zone the player is mining in. Bedrock is never
 * broken. Returns the number of extra blocks broken so they count toward
 * the player's progress when count-blocks is true.
 */
public class JackHammer extends CustomEnchant {
    public JackHammer() {
        super("JackHammer");
    }

    @Override
    public int onActivate(Player player, Block block, int level) {
        CustomPickaxe plugin = CustomPickaxe.getInstance();

        // Find the zone containing the broken block.
        ZoneManager.Zone zone = plugin.getZoneManager().getZoneAt(block.getLocation());
        if (zone == null) return 0;

        int y = block.getY();
        org.bukkit.World world = block.getWorld();

        int extraBroken = 0;
        for (int x = zone.minX; x <= zone.maxX; x++) {
            for (int z = zone.minZ; z <= zone.maxZ; z++) {
                Block b = world.getBlockAt(x, y, z);
                if (b == null) continue;
                Material mat = b.getType();
                if (mat == Material.AIR) continue;
                if (mat == Material.BEDROCK) continue;
                // Skip the original block — the BlockBreakEvent already handles it.
                if (b.getX() == block.getX() && b.getZ() == block.getZ()) continue;
                b.breakNaturally();
                extraBroken++;
            }
        }

        // Feature 2 — when tokenhammer-count is enabled, award tokens for the
        // whole layer in a single transaction, reusing TokenHammer's reward
        // math so the per-block amount stays consistent with normal mining.
        if (extraBroken > 0 && isTokenhammerCount()) {
            TokenHammer tokenHammer = getTokenHammer(plugin);
            if (tokenHammer != null) {
                tokenHammer.awardForBlocks(player, level, extraBroken);
            }
        }

        // Send the activation message — unless the Whisperer zombie is mining
        // (in which case WhispererManager sends the ZOMBIE ENCHANT override).
        if (!CustomEnchant.isSuppressMessages()) {
            List<String> messages = getMessage("activated");
            if (!messages.isEmpty()) {
                for (String line : messages) {
                    player.sendMessage(ColorUtil.color(line.replace("%blocks_broken%", String.valueOf(extraBroken))));
                }
            }
        }

        return extraBroken;
    }

    /** Whether JackHammer should award TokenHammer tokens for broken layers. */
    private boolean isTokenhammerCount() {
        return getConfig().getBoolean("enchantment-information.tokenhammer-count", false);
    }

    /** Look up the registered TokenHammer enchant, if present. */
    private TokenHammer getTokenHammer(CustomPickaxe plugin) {
        return (TokenHammer) plugin.getEnchantManager().getEnchant("TokenHammer");
    }
}
