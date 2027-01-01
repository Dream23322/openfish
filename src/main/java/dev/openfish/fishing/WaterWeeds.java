package dev.openfish.fishing;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;

/**
 * Detects kelp or seagrass in the column at and below a bobber and counts the
 * water blocks in that column for the depth bonus.
 *
 * <p>A bobber can float in the surface water block, in the air block just
 * above it, or inside the top of a tall plant. The search therefore starts at
 * the bobber's own block and walks down through water and air until the first
 * block that is neither. Any kelp or seagrass in that column counts once; the
 * size bonus is flat, not one per plant block.</p>
 */
final class WaterWeeds {
    /** Result of walking the bobber column downward. */
    record Measure(int depth, boolean weedy) {
    }

    private WaterWeeds() {
    }

    static boolean below(Location bobber) {
        return measure(bobber).weedy();
    }

    static Measure measure(Location bobber) {
        World world = bobber == null ? null : bobber.getWorld();
        if (world == null) {
            return new Measure(0, false);
        }
        int x = bobber.getBlockX();
        int z = bobber.getBlockZ();
        int depth = 0;
        boolean weedy = false;
        for (int y = bobber.getBlockY(); y >= world.getMinHeight(); y--) {
            Material type = world.getBlockAt(x, y, z).getType();
            if (isWeed(type)) {
                weedy = true;
                depth++;
                continue;
            }
            if (type == Material.WATER || type == Material.BUBBLE_COLUMN) {
                depth++;
                continue;
            }
            if (type.isAir()) {
                continue;
            }
            break;
        }
        return new Measure(depth, weedy);
    }

    private static boolean isWeed(Material type) {
        return type == Material.KELP
                || type == Material.KELP_PLANT
                || type == Material.SEAGRASS
                || type == Material.TALL_SEAGRASS;
    }
}
