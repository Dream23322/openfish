package dev.openfish.spot;

import dev.openfish.OpenFishPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public final class SpotManager {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{1,24}");

    private final OpenFishPlugin plugin;
    private final SpotStore store;
    private final Map<String, Spot> byId = new LinkedHashMap<>();
    private final Map<String, Spot> byName = new LinkedHashMap<>();

    public SpotManager(OpenFishPlugin plugin) {
        this.plugin = plugin;
        this.store = new SpotStore(plugin);
    }

    public void load() {
        byId.clear();
        byName.clear();
        for (Spot spot : store.load()) {
            if (byId.putIfAbsent(spot.id(), spot) != null) {
                plugin.getLogger().warning("Duplicate spot id " + spot.id() + " in openfish.db");
                continue;
            }
            Spot previous = byName.putIfAbsent(spot.name().toLowerCase(Locale.ROOT), spot);
            if (previous != null) {
                plugin.getLogger().warning("Duplicate spot name '" + spot.name() + "' in openfish.db; id lookup still works");
            }
        }
        plugin.getLogger().info("Loaded " + byId.size() + " fishing spot(s)");
    }

    public Collection<Spot> all() {
        List<Spot> spots = new ArrayList<>(byId.values());
        spots.sort(Comparator.comparingLong(Spot::createdAt));
        return List.copyOf(spots);
    }

    public int count() {
        return byId.size();
    }

    public Spot find(String input) {
        if (input == null) {
            return null;
        }
        String key = input.trim().toLowerCase(Locale.ROOT);
        Spot byIdentifier = byId.get(key);
        if (byIdentifier != null) {
            return byIdentifier;
        }
        return byName.get(key);
    }

    public Spot findAt(Location location) {
        if (location == null || location.getWorld() == null) {
            return null;
        }
        String world = location.getWorld().getName();
        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();
        for (Spot spot : byId.values()) {
            if (spot.enabled() && spot.contains(world, x, y, z)) {
                return spot;
            }
        }
        return null;
    }

    /**
     * The spot a fishing bobber is in. The hook floats in the surface water
     * cell, which can be one above the spot's recorded top; a shape spot created
     * from in or under the water looks like that. Checking the cell under the
     * hook keeps those catches in the spot instead of silently skipping them.
     */
    public Spot findAtBobber(Location location) {
        Spot spot = findAt(location);
        if (spot != null || location == null || location.getWorld() == null) {
            return spot;
        }
        return findAt(location.clone().subtract(0, 1, 0));
    }

    public boolean isReadOnly() {
        return store.isReadOnly();
    }

    public CreateResult create(Player player, CreateRequest request) throws SpotException {
        if (store.isReadOnly()) {
            throw new SpotException("storage-readonly", Map.of());
        }
        if (byId.size() >= plugin.config().maxSpots()) {
            throw new SpotException("spot-limit", Map.of("max", Integer.toString(plugin.config().maxSpots())));
        }

        Block feet = player.getLocation().getBlock();
        Block seed = null;
        for (int depth = 0; depth <= 4; depth++) {
            Block candidate = feet.getRelative(0, -depth, 0);
            if (SpotBuilder.isFishable(candidate, plugin.config())) {
                seed = candidate;
                break;
            }
        }
        if (seed == null) {
            throw new SpotException("no-water", Map.of());
        }

        BuildResult result = SpotBuilder.build(seed.getWorld(), seed, request, plugin.config());
        if (!result.success()) {
            throw buildFailure(result);
        }

        if (plugin.config().preventOverlap()) {
            for (Spot existing : byId.values()) {
                if (existing.overlapsCells(result.cells())) {
                    throw new SpotException("overlap", Map.of("other", existing.name()));
                }
            }
        }

        int number = 1;
        while (byId.containsKey("spot-" + number) || store.isSkipped("spot-" + number)) {
            number++;
        }
        String id = "spot-" + number;
        String name = request.name();
        if (name == null) {
            name = "spot-" + number;
            int suffix = number;
            while (byName.containsKey(name.toLowerCase(Locale.ROOT))
                    || byId.containsKey(name.toLowerCase(Locale.ROOT))
                    || store.isSkipped(name)) {
                suffix++;
                name = "spot-" + suffix;
            }
        } else if (byName.containsKey(name.toLowerCase(Locale.ROOT))
                || byId.containsKey(name.toLowerCase(Locale.ROOT))
                || store.isSkipped(name)) {
            throw new SpotException("name-taken", Map.of("spot", name));
        }

        long now = System.currentTimeMillis();
        Spot spot = new Spot(
                id, name, seed.getWorld().getName(),
                result.minX(), result.minY(), result.minZ(),
                result.maxX(), result.maxY(), result.maxZ(),
                Spot.bitsetFromCells(result.cells(), result.minX(), result.minY(), result.minZ(),
                        result.maxX(), result.maxY(), result.maxZ()), result.volume(),
                result.quality(), Spot.DEFAULT_LEVEL, request.shape(),
                player.getUniqueId(), player.getName(), now,
                player.getLocation().clone(), true
        );

        byId.put(id, spot);
        byName.put(name.toLowerCase(Locale.ROOT), spot);
        store.saveAsync(all());
        return new CreateResult(spot, result.elapsedMs());
    }

    private SpotException buildFailure(BuildResult result) {
        return switch (result.error()) {
            case "TOO_LARGE" -> new SpotException("too-large",
                    Map.of("max", Integer.toString(plugin.config().maxVolume())));
            case "TOO_SMALL" -> new SpotException("too-small",
                    Map.of("blocks", Integer.toString(result.volume()),
                            "min", Integer.toString(plugin.config().minVolume())));
            default -> new SpotException("no-water", Map.of());
        };
    }

    public boolean delete(Spot spot) {
        if (store.isReadOnly()) {
            return false;
        }
        if (byId.remove(spot.id()) == null) {
            return false;
        }
        byName.remove(spot.name().toLowerCase(Locale.ROOT), spot);
        store.saveAsync(all());
        return true;
    }

    public void rename(Spot spot, String name) throws SpotException {
        if (store.isReadOnly()) {
            throw new SpotException("storage-readonly", Map.of());
        }
        validateName(name);
        String lower = name.toLowerCase(Locale.ROOT);
        Spot existing = byName.get(lower);
        Spot idOwner = byId.get(lower);
        if ((existing != null && existing != spot)
                || (idOwner != null && idOwner != spot)
                || store.isSkipped(name)) {
            throw new SpotException("name-taken", Map.of("spot", name));
        }
        byName.remove(spot.name().toLowerCase(Locale.ROOT), spot);
        spot.setName(name);
        byName.put(lower, spot);
        store.saveAsync(all());
    }

    public void toggle(Spot spot) {
        spot.setEnabled(!spot.enabled());
        store.saveAsync(all());
    }

    public void setLevel(Spot spot, int level) throws SpotException {
        if (store.isReadOnly()) {
            throw new SpotException("storage-readonly", Map.of());
        }
        if (level < Spot.MIN_LEVEL || level > Spot.MAX_LEVEL) {
            throw new SpotException("spot-level-invalid",
                    Map.of("max", Integer.toString(Spot.MAX_LEVEL)));
        }
        if (spot.level() == level) {
            return;
        }
        spot.setLevel(level);
        store.saveAsync(all());
    }

    public void setQuality(Spot spot, int quality) throws SpotException {
        if (store.isReadOnly()) {
            throw new SpotException("storage-readonly", Map.of());
        }
        if (quality < Spot.MIN_QUALITY || quality > Spot.MAX_QUALITY) {
            throw new SpotException("spot-quality-invalid", Map.of());
        }
        if (spot.quality() == quality) {
            return;
        }
        spot.setQuality(quality);
        store.saveAsync(all());
    }

    /** Steps the level for the GUI buttons and stops at the range limits. */
    public void adjustLevel(Spot spot, int delta) throws SpotException {
        setLevel(spot, Math.max(Spot.MIN_LEVEL, Math.min(Spot.MAX_LEVEL, spot.level() + delta)));
    }

    /** Steps the quality for the GUI buttons and stops at the range limits. */
    public void adjustQuality(Spot spot, int delta) throws SpotException {
        setQuality(spot, Math.max(Spot.MIN_QUALITY,
                Math.min(Spot.MAX_QUALITY, spot.quality() + delta)));
    }

    public void teleport(Player player, Spot spot) throws SpotException {
        World world = Bukkit.getWorld(spot.worldName());
        if (world == null) {
            throw new SpotException("no-world", Map.of());
        }
        Location target = spot.home();
        target.setWorld(world);
        if (!isSafe(target)) {
            target = findSafe(world, spot);
        }
        if (!player.teleport(target)) {
            throw new SpotException("no-world", Map.of());
        }
    }

    private Location findSafe(World world, Spot spot) {
        int centerX = (spot.minX() + spot.maxX()) / 2;
        int centerZ = (spot.minZ() + spot.maxZ()) / 2;
        int maxY = world.getMaxHeight() - 2;
        int startY = Math.min(maxY, spot.maxY() + 1);
        float yaw = spot.home().getYaw();
        float pitch = spot.home().getPitch();

        // Prefer a genuinely supported block above the water, then a dry air pocket
        // over the spot (the player can land in the water), then a lower safe cave.
        for (int y = startY; y <= maxY; y++) {
            Location candidate = new Location(world, centerX + 0.5, y, centerZ + 0.5, yaw, pitch);
            if (isSafe(candidate)) {
                return candidate;
            }
        }
        for (int y = startY; y <= maxY; y++) {
            Location candidate = new Location(world, centerX + 0.5, y, centerZ + 0.5, yaw, pitch);
            Block feet = candidate.getBlock();
            Block head = feet.getRelative(0, 1, 0);
            if (feet.isPassable() && !feet.isLiquid() && head.isPassable() && !head.isLiquid()) {
                return candidate;
            }
        }
        for (int y = startY - 1; y > world.getMinHeight(); y--) {
            Location candidate = new Location(world, centerX + 0.5, y, centerZ + 0.5, yaw, pitch);
            if (isSafe(candidate)) {
                return candidate;
            }
        }
        return new Location(world, centerX + 0.5, startY, centerZ + 0.5, yaw, pitch);
    }

    private boolean isSafe(Location location) {
        World world = location.getWorld();
        if (world == null) {
            return false;
        }
        if (location.getY() < world.getMinHeight() + 1 || location.getY() >= world.getMaxHeight() - 1) {
            return false;
        }
        Block feet = location.getBlock();
        if (!feet.isPassable() || feet.isLiquid()) {
            return false;
        }
        Block head = feet.getRelative(0, 1, 0);
        if (!head.isPassable() || head.isLiquid()) {
            return false;
        }
        Block below = feet.getRelative(0, -1, 0);
        Material material = below.getType();
        if (below.isLiquid() || !material.isSolid()) {
            return false;
        }
        return material != Material.LAVA
                && material != Material.FIRE
                && material != Material.CACTUS
                && material != Material.MAGMA_BLOCK
                && material != Material.POWDER_SNOW;
    }

    public static void validateName(String name) throws SpotException {
        if (name == null || !NAME.matcher(name).matches()) {
            throw new SpotException("name-invalid", Map.of());
        }
    }

    public void saveNow() {
        store.saveNow(all());
    }

    public record CreateResult(Spot spot, long elapsedMs) {
    }
}
