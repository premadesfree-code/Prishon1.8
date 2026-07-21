package com.custompickaxe.managers;

import com.custompickaxe.CustomPickaxe;
import com.custompickaxe.data.PlayerData;
import com.custompickaxe.enchants.CustomEnchant;
import com.custompickaxe.utils.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Feature 3 — Whisperer zombie manager.
 *
 * Spawns a flying baby zombie at the top-center of a mine zone. The zombie
 * actively flies toward the nearest non-bedrock block inside the zone, faces
 * the block it is mining, breaks it, then searches for the next nearest block.
 * All token/enchant rewards are credited to the owning player.
 *
 * Suffocation handling: if the zombie takes suffocation damage it is
 * immediately teleported to the zone center (X/Z) at its original spawn Y.
 * The duration/despawn timer is NOT reset — it continues uninterrupted.
 *
 * Enchant message override: when the zombie mines a block and triggers an
 * enchantment, the enchant's original activation message is suppressed and
 * replaced with the "enchant-activated" message from whisperer.yml.
 */
public class WhispererManager implements Listener {
    private final CustomPickaxe plugin;
    private final Random random = new Random();
    private FileConfiguration config;
    private BukkitTask task;
    private final ConcurrentHashMap<UUID, ActiveZombie> activeZombies = new ConcurrentHashMap<>();

    private static final double MOVE_SPEED = 0.5;
    private static final double MINE_DISTANCE = 1.5;

    public WhispererManager(CustomPickaxe plugin) {
        this.plugin = plugin;
        loadConfig();
    }

    public void loadConfig() {
        File file = new File(plugin.getDataFolder(), "whisperer.yml");
        if (!file.exists()) {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try {
                plugin.saveResource("whisperer.yml", false);
            } catch (IllegalArgumentException e) {
                try { file.createNewFile(); } catch (Throwable ignored) {}
            }
        }
        config = YamlConfiguration.loadConfiguration(file);
    }

    public FileConfiguration getConfig() { return config; }

    /** Start the per-tick movement + mining task. */
    public void start() {
        if (task != null) task.cancel();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    public void stop() {
        if (task != null) { task.cancel(); task = null; }
        for (ActiveZombie az : new ArrayList<>(activeZombies.values())) {
            if (az.entity != null && az.entity.isValid()) az.entity.remove();
        }
        activeZombies.clear();
    }

    /** Spawn a Whisperer zombie for the given player inside the given zone. */
    public void spawnZombie(Player player, ZoneManager.Zone zone, int enchantLevel) {
        World world = player.getWorld();
        if (world == null) return;

        int cx = (zone.minX + zone.maxX) / 2;
        int cz = (zone.minZ + zone.maxZ) / 2;
        int spawnY = zone.maxY + 1;

        Location spawn = new Location(world, cx + 0.5, spawnY, cz + 0.5);
        Zombie zombie = (Zombie) world.spawnEntity(spawn, EntityType.ZOMBIE);
        zombie.setBaby(true);

        zombie.addPotionEffect(new PotionEffect(PotionEffectType.JUMP, Integer.MAX_VALUE, 10, true, false), true);
        zombie.addPotionEffect(new PotionEffect(PotionEffectType.DAMAGE_RESISTANCE, Integer.MAX_VALUE, 4, true, false), true);

        String name = config.getString("zombie-name", "&2&lWhisperer Zombie");
        zombie.setCustomName(ColorUtil.color(name));
        zombie.setCustomNameVisible(true);

        ItemStack playerPickaxe = player.getItemInHand();
        if (playerPickaxe != null && playerPickaxe.getType() != Material.AIR) {
            zombie.getEquipment().setItemInHand(playerPickaxe.clone());
            zombie.getEquipment().setItemInHandDropChance(0f);
        }

        long durationTicks = Math.max(1, config.getInt("zombie-duration", 30)) * 20L;
        ActiveZombie az = new ActiveZombie();
        az.entity = zombie;
        az.ownerId = player.getUniqueId();
        az.zone = zone;
        az.enchantLevel = enchantLevel;
        az.spawnY = spawnY;
        az.expireAt = System.currentTimeMillis() + (durationTicks / 20) * 1000L;
        activeZombies.put(zombie.getUniqueId(), az);
    }

    /**
     * Per-tick: enforce boundary, expire zombies, find nearest target block,
     * fly toward it while facing it, and break it when close enough.
     */
    private void tick() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, ActiveZombie>> it = activeZombies.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ActiveZombie> e = it.next();
            ActiveZombie az = e.getValue();
            Zombie z = az.entity;
            if (z == null || !z.isValid() || z.isDead()) { it.remove(); continue; }
            if (now >= az.expireAt) {
                z.remove();
                it.remove();
                continue;
            }

            // Hard clamp the zombie inside the zone bounds.
            Location loc = z.getLocation();
            double x = clamp(loc.getX(), az.zone.minX, az.zone.maxX);
            double y = clamp(loc.getY(), az.zone.minY, az.zone.maxY + 2);
            double zc = clamp(loc.getZ(), az.zone.minZ, az.zone.maxZ);
            if (x != loc.getX() || y != loc.getY() || zc != loc.getZ()) {
                z.teleport(new Location(z.getWorld(), x, y, zc, loc.getYaw(), loc.getPitch()));
            }

            // Find a new target if we don't have one or the current one is gone.
            if (az.targetBlock == null || isInvalidTarget(az.targetBlock)) {
                az.targetBlock = findNearestBlock(az);
                if (az.targetBlock == null) {
                    // No more mineable blocks in the zone — despawn.
                    z.remove();
                    it.remove();
                    continue;
                }
            }

            Block target = az.targetBlock;
            Location zombieLoc = z.getLocation();
            Location targetCenter = target.getLocation().add(0.5, 0.5, 0.5);

            double dx = targetCenter.getX() - zombieLoc.getX();
            double dy = targetCenter.getY() - zombieLoc.getY();
            double dz = targetCenter.getZ() - zombieLoc.getZ();
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);

            // Compute facing direction toward the block being mined.
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            double horizontalDist = Math.sqrt(dx * dx + dz * dz);
            float pitch = (float) -Math.toDegrees(Math.atan2(dy, horizontalDist));

            if (dist <= MINE_DISTANCE) {
                // Close enough — mine the block, then search for the next one.
                mineBlock(az, target);
                az.targetBlock = null;
            } else {
                // Fly toward the block, facing it.
                double ratio = MOVE_SPEED / dist;
                double newX = zombieLoc.getX() + dx * ratio;
                double newY = zombieLoc.getY() + dy * ratio;
                double newZ = zombieLoc.getZ() + dz * ratio;
                z.teleport(new Location(z.getWorld(), newX, newY, newZ, yaw, pitch));
            }
        }
    }

    /** Whether a block is air/bedrock (no longer a valid mining target). */
    private boolean isInvalidTarget(Block b) {
        if (b == null) return true;
        Material mat = b.getType();
        return mat == Material.AIR || mat == Material.BEDROCK;
    }

    /**
     * Search every block in the zone and return the non-air, non-bedrock
     * block closest (3D distance) to the zombie's current position.
     */
    private Block findNearestBlock(ActiveZombie az) {
        Zombie z = az.entity;
        if (z == null || !z.isValid()) return null;
        World world = z.getWorld();
        if (world == null) return null;

        Location zombieLoc = z.getLocation();
        Block nearest = null;
        double nearestDistSq = Double.MAX_VALUE;

        for (int x = az.zone.minX; x <= az.zone.maxX; x++) {
            for (int y = az.zone.minY; y <= az.zone.maxY; y++) {
                for (int zz = az.zone.minZ; zz <= az.zone.maxZ; zz++) {
                    Block b = world.getBlockAt(x, y, zz);
                    Material mat = b.getType();
                    if (mat == Material.AIR || mat == Material.BEDROCK) continue;
                    double dx = x + 0.5 - zombieLoc.getX();
                    double dy = y + 0.5 - zombieLoc.getY();
                    double dz = zz + 0.5 - zombieLoc.getZ();
                    double distSq = dx * dx + dy * dy + dz * dz;
                    if (distSq < nearestDistSq) {
                        nearestDistSq = distSq;
                        nearest = b;
                    }
                }
            }
        }
        return nearest;
    }

    /** Break a single block, credit the owner, and roll their enchantments. */
    private void mineBlock(ActiveZombie az, Block block) {
        Zombie z = az.entity;
        if (z == null || !z.isValid()) return;

        Player owner = Bukkit.getPlayer(az.ownerId);
        if (owner == null) {
            z.remove();
            activeZombies.remove(z.getUniqueId());
            return;
        }

        PlayerData data = plugin.getPlayerDataManager().getOrLoad(az.ownerId);

        block.breakNaturally();
        data.setBlocksMined(data.getBlocksMined() + 1);

        rollEnchantsForOwner(owner, block, data);

        plugin.getPlayerDataManager().save(az.ownerId);
    }

    /**
     * Roll each of the owner's enchantments for a zombie-mined block, crediting
     * all rewards to the owning player. The enchant's original activation
     * message is suppressed; instead the "enchant-activated" override message
     * is sent so the player knows the zombie triggered it.
     */
    private void rollEnchantsForOwner(Player owner, Block block, PlayerData data) {
        for (CustomEnchant ench : plugin.getEnchantManager().getEnchants()) {
            // Don't recursively spawn more Whisperer zombies from a Whisperer zombie.
            if (ench.getRawName().equals("Whisperer")) continue;
            int level = data.getEnchantLevel(ench.getRawName());
            if (level <= 0) continue;
            double chance = ench.finalChance(level);
            if (random.nextDouble() < chance) {
                // Suppress the enchant's own activation message — the zombie
                // mined this block, so we send the ZOMBIE ENCHANT override below.
                CustomEnchant.setSuppressMessages(true);
                try {
                    int extraBlocks = ench.onActivate(owner, block, level);
                    if (ench.isCountBlocks() && extraBlocks > 0) {
                        data.setBlocksMined(data.getBlocksMined() + extraBlocks);
                    }
                } finally {
                    CustomEnchant.setSuppressMessages(false);
                }
                sendActivatedMessage(owner, ench.getRawName());
            }
        }
    }

    /** Send the "enchant-activated" override message with %Enchant% replaced. */
    private void sendActivatedMessage(Player owner, String enchantName) {
        ConfigurationSection sec = config.getConfigurationSection("messages.enchant-activated");
        if (sec == null || !sec.getBoolean("enabled", false)) return;
        List<String> messages = sec.getStringList("message");
        for (String line : messages) {
            owner.sendMessage(ColorUtil.color(line.replace("%Enchant%", enchantName)));
        }
    }

    /**
     * Suffocation handling — if a Whisperer zombie takes suffocation damage,
     * cancel the damage and teleport it to the zone center (X/Z) at the Y
     * height it originally spawned at. The duration timer is NOT reset.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.SUFFOCATION) return;
        ActiveZombie az = activeZombies.get(event.getEntity().getUniqueId());
        if (az == null || az.entity == null || !az.entity.isValid()) return;
        event.setCancelled(true);

        int cx = (az.zone.minX + az.zone.maxX) / 2;
        int cz = (az.zone.minZ + az.zone.maxZ) / 2;
        Location safe = new Location(az.entity.getWorld(), cx + 0.5, az.spawnY, cz + 0.5);
        az.entity.teleport(safe);
        // Clear the target so the zombie searches for a new nearest block.
        az.targetBlock = null;
    }

    private static double clamp(double v, int min, int max) {
        if (v < min) return min;
        if (v > max) return max;
        return v;
    }

    /** Runtime state for one active Whisperer zombie. */
    private static class ActiveZombie {
        Zombie entity;
        UUID ownerId;
        ZoneManager.Zone zone;
        int enchantLevel;
        int spawnY;
        Block targetBlock;
        long expireAt;
    }
}
