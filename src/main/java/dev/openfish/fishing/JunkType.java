package dev.openfish.fishing;

import org.bukkit.Material;

import java.util.concurrent.ThreadLocalRandom;

/**
 * One kind of junk that can be pulled out of the water.
 *
 * <p>Junk is worth coins instead of XP. It sells itself the moment it leaves the
 * player's inventory, so a full inventory is never punished with a dead item:
 * the sweep in {@link FishExpiry} removes stale junk and pays for it.</p>
 */
public enum JunkType {
    OLD_BOOT("Old Boot", Material.LEATHER_BOOTS, 8, 26, 900),
    RUSTY_CAN("Rusty Can", Material.IRON_NUGGET, 10, 34, 850),
    TANGLED_LINE("Tangled Fishing Line", Material.STRING, 12, 38, 800),
    SEAWEED("Clump of Seaweed", Material.KELP, 6, 20, 800),
    DRIFTWOOD("Driftwood", Material.STICK, 8, 24, 700),
    BROKEN_GLASS("Broken Bottle", Material.GLASS_PANE, 14, 44, 650),
    SOGGY_HAT("Soggy Hat", Material.LEATHER_HELMET, 18, 56, 500),
    BARNACLED_PLATE("Barnacled Plate", Material.PRISMARINE_SHARD, 26, 78, 400),
    TORN_NET("Torn Net", Material.COBWEB, 30, 92, 300),
    LOST_LURE("Lost Lure", Material.TRIPWIRE_HOOK, 40, 130, 200),
    OLD_COMPASS("Waterlogged Compass", Material.COMPASS, 55, 165, 120),
    CHIPPED_PEARL("Chipped Pearl", Material.PRISMARINE_CRYSTALS, 80, 240, 70),
    GOLD_TOOTH("Gold Tooth", Material.GOLD_NUGGET, 120, 360, 40),
    SUNKEN_COIN("Sunken Coin Pouch", Material.GOLD_INGOT, 200, 620, 14);

    private final String displayName;
    private final Material material;
    private final int minValue;
    private final int maxValue;
    private final int weight;

    JunkType(String displayName, Material material, int minValue, int maxValue, int weight) {
        this.displayName = displayName;
        this.material = material;
        this.minValue = minValue;
        this.maxValue = maxValue;
        this.weight = weight;
    }

    public String displayName() {
        return displayName;
    }

    public Material material() {
        return material;
    }

    public int minValue() {
        return minValue;
    }

    public int maxValue() {
        return maxValue;
    }

    public int weight() {
        return weight;
    }

    private static final int TOTAL_WEIGHT = totalWeight();

    private static int totalWeight() {
        int total = 0;
        for (JunkType type : values()) {
            total += type.weight;
        }
        return Math.max(1, total);
    }

    public static JunkType byKey(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        try {
            return valueOf(key.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    public int rollValue(ThreadLocalRandom random) {
        return random.nextInt(minValue, maxValue + 1);
    }

    public static JunkType random(ThreadLocalRandom random) {
        int roll = random.nextInt(TOTAL_WEIGHT);
        int cursor = 0;
        for (JunkType type : values()) {
            cursor += type.weight;
            if (roll < cursor) {
                return type;
            }
        }
        return OLD_BOOT;
    }
}
