package com.custompickaxe.enchants;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.managers.WhispererManager;
import com.custompickaxe.managers.ZoneManager;
import com.custompickaxe.utils.ColorUtil;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * Feature 3 — Whisperer enchantment.
 *
 * On activation while mining inside a zone, spawns a flying baby zombie at
 * the top-center of the mine region. The zombie mines blocks downward using
 * the owning player's pickaxe + enchantments, with all token/enchant rewards
 * credited to the player. The zombie despawns after `zombie-duration`
 * seconds (see whisperer.yml).
 *
 * Activation follows the same pattern as JackHammer/TokenHammer: the chance
 * roll happens in BlockBreakListener via finalChance(level); on a successful
 * roll onActivate runs, applies the effect, and sends the "activated" message
 * so the player gets visible confirmation the enchant triggered.
 */
public class Whisperer extends CustomEnchant {
    public Whisperer() {
        super("Whisperer");
    }

    @Override
    public int onActivate(Player player, Block block, int level) {
        CustomPickaxe plugin = CustomPickaxe.getInstance();

        // Only spawn a zombie if the player is mining inside a defined zone.
        ZoneManager.Zone zone = plugin.getZoneManager().getZoneAt(block.getLocation());
        if (zone == null) return 0;

        WhispererManager manager = plugin.getWhispererManager();
        if (manager == null) return 0;

        // Apply the effect: spawn the mining zombie.
        manager.spawnZombie(player, zone, level);

        // Send the activation message — unless the Whisperer zombie is mining
        // (WhispererManager handles the override). Also skip when the zombie
        // itself is mining, since Whisperer zombies don't recursively spawn.
        if (!CustomEnchant.isSuppressMessages()) {
            List<String> messages = getMessage("activated");
            if (!messages.isEmpty()) {
                for (String line : messages) {
                    player.sendMessage(ColorUtil.color(line));
                }
            }
        }

        return 0;
    }
}
