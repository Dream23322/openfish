package dev.openfish.fishing;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;

/**
 * Detects kelp or seagrass in the column at and below a bobber.
 *
 * <p>A bobber can float in the surface water block, in the air block just
 * above it, or inside the top of a tall plant. The search therefore starts at
 * the bobber's own block and walks down through water and air until the first
 * block that is neither. Any kelp or seagrass in that column counts once; the
 * size bonus is flat, not one per plant block.</p>
 */
final class WaterWeeds {
    private WaterWeeds() {
    }

    static boolean below(Location bobber) {
        World world = bobber.getWorld();
        if (world == null) {
            return false;
        }
        int x = bobber.getBlockX();
        int z = bobber.getBlockZ();
        for (int y = bobber.getBlockY(); y >= world.getMinHeight(); y--) {
            Material type = world.getBlockAt(x, y, z).getType();
            if (isWeed(type)) {
                return true;
            }
            if (!isWaterOrAir(type)) {
                return false;
            }
        }
        return false;
    }

    private static boolean isWeed(Material type) {
        return type == Material.KELP
                || type == Material.KELP_PLANT
                || type == Material.SEAGRASS
                || type == Material.TALL_SEAGRASS;
    }

    private static boolean isWaterOrAir(Material type) {
        return type == Material.WATER
                || type == Material.BUBBLE_COLUMN
                || type.isAir();
    }
}
