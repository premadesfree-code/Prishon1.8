package com.custompickaxe.data;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * In-memory representation of a single player's data, mirrored to disk
 * via PlayerDataManager. All fields are primitives/collections to keep
 * serialization straightforward.
 */
public class PlayerData {
    private long tokens = 0;
    private long blocksMined = 0;
    private int pickaxeLevel = 1;
    private final Set<Integer> claimedMilestones = new HashSet<>();
    private final Map<String, Integer> enchantments = new HashMap<>();
    private boolean receivedFirstJoinPickaxe = false;
    private boolean dirty = false;

    public long getTokens() { return tokens; }
    public void setTokens(long tokens) { this.tokens = tokens; this.dirty = true; }

    public long getBlocksMined() { return blocksMined; }
    public void setBlocksMined(long blocksMined) { this.blocksMined = blocksMined; this.dirty = true; }

    public int getPickaxeLevel() { return pickaxeLevel; }
    public void setPickaxeLevel(int pickaxeLevel) { this.pickaxeLevel = pickaxeLevel; this.dirty = true; }

    public Set<Integer> getClaimedMilestones() { return claimedMilestones; }

    public Map<String, Integer> getEnchantments() { return enchantments; }

    public int getEnchantLevel(String rawName) { return enchantments.getOrDefault(rawName, 0); }
    public void setEnchantLevel(String rawName, int level) {
        if (level <= 0) enchantments.remove(rawName);
        else enchantments.put(rawName, level);
        this.dirty = true;
    }

    public boolean isReceivedFirstJoinPickaxe() { return receivedFirstJoinPickaxe; }
    public void setReceivedFirstJoinPickaxe(boolean receivedFirstJoinPickaxe) {
        this.receivedFirstJoinPickaxe = receivedFirstJoinPickaxe;
        this.dirty = true;
    }

    public boolean isDirty() { return dirty; }
    public void setDirty(boolean dirty) { this.dirty = dirty; }

    public void markDirty() { this.dirty = true; }
}
