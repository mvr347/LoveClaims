package me.lovelace.loveclaims.gems;

public enum GemRarity {
    BASIC(1, 1, true),
    /** Between basic and modified. No workbench recipe since 2026-12-29 (owner). */
    IMPROVED(2, 1, true),
    /** Made at the craftsman from an improved gem (coins) or given for a quest; hybrids are modified too. */
    MODIFIED(2, 2, true),
    LEGENDARY(3, 3, false); // Крафт строго запрещён

    private final int slotCost;
    private final int minAnchorLevel;
    private final boolean craftable;

    GemRarity(int slotCost, int minAnchorLevel, boolean craftable) {
        this.slotCost = slotCost;
        this.minAnchorLevel = minAnchorLevel;
        this.craftable = craftable;
    }

    public int slotCost() {
        return slotCost;
    }

    public int minAnchorLevel() {
        return minAnchorLevel;
    }

    public boolean isCraftable() {
        return craftable;
    }
}
