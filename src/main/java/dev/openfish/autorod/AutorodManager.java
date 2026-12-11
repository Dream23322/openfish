package dev.openfish.autorod;

import dev.openfish.OpenFishPlugin;
import dev.openfish.util.FileUtil;
import dev.openfish.util.TaskGuard;
import dev.openfish.util.Text;
import dev.openfish.util.UiSound;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

public final class AutorodManager {
    private final OpenFishPlugin plugin;
    private final Path file;
    private final NamespacedKey wandKey;
    private final TaskGuard guard;
    private final Map<UUID, Location> firstCorner = new HashMap<>();
    private final Map<UUID, Location> secondCorner = new HashMap<>();
    private final Map<UUID, Long> lastCombatAt = new ConcurrentHashMap<>();
    private final Map<UUID, Long> damageNoticeAt = new ConcurrentHashMap<>();
    private final Map<UUID, Long> inventoryNoticeAt = new ConcurrentHashMap<>();
    private final Map<UUID, Long> accessNoticeAt = new ConcurrentHashMap<>();
    private final Set<UUID> insideArea = ConcurrentHashMap.newKeySet();
    private AutorodArea area;
    private int taskId = -1;

    public AutorodManager(OpenFishPlugin plugin) {
        this.plugin = plugin;
        this.file = plugin.getDataFolder().toPath().resolve("autorod.yml");
        this.wandKey = new NamespacedKey(plugin, "autorod-wand");
        this.guard = new TaskGuard("autorod check", plugin.getLogger());
    }

    public void load() {
        firstCorner.clear();
        secondCorner.clear();
        insideArea.clear();
        area = null;
        if (!Files.exists(file)) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file.toFile());
            String world = yaml.getString("world");
            List<Integer> min = yaml.getIntegerList("min");
            List<Integer> max = yaml.getIntegerList("max");
            if (world == null || world.isBlank() || min.size() != 3 || max.size() != 3) {
                throw new IllegalArgumentException("world/min/max are incomplete");
            }
            AutorodArea loaded = new AutorodArea(world, min.get(0), min.get(1), min.get(2),
                    max.get(0), max.get(1), max.get(2));
            if (loaded.volume() > plugin.config().autorodMaxVolume()) {
                throw new IllegalArgumentException("volume exceeds autorod.max-volume");
            }
            area = loaded;
            if (Bukkit.getWorld(world) == null) {
                plugin.getLogger().warning("Autorod area world '" + world
                        + "' is not loaded; the area stays inactive");
            }
            plugin.getLogger().info("Loaded autorod area in " + world + " (" + area.dimensions() + ")");
        } catch (IOException | InvalidConfigurationException | RuntimeException exception) {
            plugin.getLogger().log(Level.WARNING, "Could not read autorod.yml; no autorod area is active", exception);
        }
    }

    public void startTask() {
        if (taskId != -1) {
            Bukkit.getScheduler().cancelTask(taskId);
        }
        long ticks = Math.max(10, plugin.config().autorodCheckIntervalTicks());
        // The guard keeps the repeating task alive if a check ever throws, which
        // would otherwise silently stop every rod in the area until a restart.
        taskId = Bukkit.getScheduler().runTaskTimer(plugin, guard.wrap(this::runTick), ticks, ticks).getTaskId();
    }

    public TaskGuard health() {
        return guard;
    }

    private void runTick() {
        long now = System.currentTimeMillis();
        long cooldown = plugin.config().combatSeconds() * 1000L;
        lastCombatAt.entrySet().removeIf(entry -> now - entry.getValue() >= cooldown);
        damageNoticeAt.entrySet().removeIf(entry -> now - entry.getValue() >= 300_000L);
        inventoryNoticeAt.entrySet().removeIf(entry -> now - entry.getValue() >= 300_000L);
        accessNoticeAt.entrySet().removeIf(entry -> now - entry.getValue() >= 300_000L);
        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                check(player);
            } catch (RuntimeException exception) {
                plugin.getLogger().log(Level.WARNING,
                        "Could not hand out a rod to " + player.getName(), exception);
            }
        }
    }

    private void check(Player player) {
        if (!contains(player.getLocation())) {
            if (insideArea.remove(player.getUniqueId())) {
                clearAreaItems(player);
            }
            return;
        }
        insideArea.add(player.getUniqueId());
        if (plugin.rods().hasCustomRod(player)) {
            return;
        }
        if (!plugin.rods().hasRodAccess(player)) {
            notifyNoRodAccess(player);
            return;
        }
        if (inCombat(player)) {
            notifyInCombat(player);
            return;
        }
        if (plugin.rods().giveCustomRod(player)) {
            plugin.messages().send(player, "autorod-rod", Map.of());
            plugin.sounds().play(player, UiSound.SUCCESS);
        } else {
            notifyInventoryFull(player);
        }
    }

    /**
     * Called on the leaving transition so a player cannot carry an autorod rod
     * or OpenFish fish out of the area. The items are removed rather than
     * dropped, which also keeps a full inventory from creating item entities.
     */
    public void clearAreaItems(Player player) {
        Inventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getContents();
        boolean removed = false;
        for (int slot = 0; slot < contents.length; slot++) {
            if (!isAreaItem(player, contents[slot])) {
                continue;
            }
            inventory.setItem(slot, null);
            removed = true;
        }
        if (isAreaItem(player, player.getItemOnCursor())) {
            player.setItemOnCursor(null);
            removed = true;
        }
        if (removed) {
            plugin.messages().actionBar(player, "autorod-items-cleared", Map.of());
        }
    }

    private boolean isAreaItem(Player player, ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return false;
        }
        if (plugin.fishItems().isCustomFish(stack)) {
            return true;
        }
        return plugin.rods().items().isCustomRod(stack)
                && player.getUniqueId().equals(plugin.rods().items().owner(stack));
    }

    private void notifyInventoryFull(Player player) {
        long now = System.currentTimeMillis();
        long previous = inventoryNoticeAt.getOrDefault(player.getUniqueId(), 0L);
        if (now - previous < 10_000L) {
            return;
        }
        inventoryNoticeAt.put(player.getUniqueId(), now);
        plugin.messages().actionBar(player, "inventory-full", Map.of());
    }

    /**
     * A player who cannot receive a rod should never be left wondering why the
     * autorod area is doing nothing. Repeat sparingly so the action bar stays
     * readable, and name the node that is blocking them.
     */
    private void notifyNoRodAccess(Player player) {
        long now = System.currentTimeMillis();
        long previous = accessNoticeAt.getOrDefault(player.getUniqueId(), 0L);
        if (now - previous < 10_000L) {
            return;
        }
        accessNoticeAt.put(player.getUniqueId(), now);
        plugin.messages().actionBar(player, "rod-nofish-denied", Map.of());
    }

    /** True while the player is still inside the out-of-combat window. */
    public boolean inCombat(Player player) {
        return player != null && inCombat(player.getUniqueId());
    }

    public boolean inCombat(UUID playerId) {
        return inCombat(playerId, System.currentTimeMillis());
    }

    /**
     * The same window check at an explicit clock, so a test can look into the
     * future instead of sleeping through the cooldown.
     */
    boolean inCombat(UUID playerId, long now) {
        long last = lastCombatAt.getOrDefault(playerId, 0L);
        long cooldown = plugin.config().combatSeconds() * 1000L;
        return last > 0 && cooldown > 0 && now - last < cooldown;
    }

    private void notifyInCombat(Player player) {
        long now = System.currentTimeMillis();
        long previous = damageNoticeAt.getOrDefault(player.getUniqueId(), 0L);
        if (now - previous < 5000L) {
            return;
        }
        damageNoticeAt.put(player.getUniqueId(), now);
        long remaining = Math.max(1, plugin.config().combatSeconds()
                - (now - lastCombatAt.getOrDefault(player.getUniqueId(), now)) / 1000L);
        plugin.messages().actionBar(player, "autorod-damaged", Map.of(
                "seconds", Long.toString(remaining)
        ));
    }

    /** Records that the player took part in combat, restarting the out-of-combat window. */
    public void recordCombat(Player player) {
        if (player != null) {
            recordCombat(player.getUniqueId());
        }
    }

    public void recordCombat(UUID playerId) {
        if (playerId != null) {
            lastCombatAt.put(playerId, System.currentTimeMillis());
        }
    }

    /**
     * True when ordinary damage should be cancelled for this player: the
     * setting is on, the player stands in the area, may receive a custom rod,
     * and is out of combat. A player who is still fighting, or who is blocked
     * from fishing, has to take damage like anywhere else; the area is not a
     * combat bunker.
     */
    public boolean isProtected(Player player) {
        if (player == null || !plugin.config().autorodPreventDamage()) {
            return false;
        }
        if (!contains(player.getLocation()) || !plugin.rods().hasRodAccess(player)) {
            return false;
        }
        return !inCombat(player);
    }

    public boolean contains(Location location) {
        return area != null && area.contains(location);
    }

    public void giveWand(Player player) {
        ItemStack stack = new ItemStack(Material.WOODEN_HOE);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Text.parse("<gold><bold>Autorod Wand</bold></gold>"));
        meta.lore(List.of(
                Text.parse("<dark_gray><strikethrough>                          </strikethrough>"),
                Text.parse("<gray>Left-click a block: <white>first corner"),
                Text.parse("<gray>Right-click a block: <white>second corner"),
                Text.parse("<gray>Then run <aqua>/openfish autorod</aqua>."),
                Text.parse("<dark_gray><strikethrough>                          </strikethrough>")
        ));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(wandKey, PersistentDataType.STRING, "wand");
        stack.setItemMeta(meta);

        if (!player.getInventory().addItem(stack).isEmpty()) {
            plugin.messages().actionBar(player, "inventory-full", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return;
        }
        plugin.messages().send(player, "autorod-wand-given", Map.of());
        plugin.sounds().play(player, UiSound.SUCCESS);
    }

    public boolean isWand(ItemStack stack) {
        return stack != null && stack.getType() == Material.WOODEN_HOE
                && stack.getItemMeta() != null
                && "wand".equals(stack.getItemMeta().getPersistentDataContainer()
                .get(wandKey, PersistentDataType.STRING));
    }

    public void select(Player player, Block block, boolean first) {
        Location location = block.getLocation();
        if (first) {
            firstCorner.put(player.getUniqueId(), location);
            plugin.messages().send(player, "autorod-corner-first", Map.of(
                    "x", Integer.toString(location.getBlockX()),
                    "y", Integer.toString(location.getBlockY()),
                    "z", Integer.toString(location.getBlockZ())
            ));
        } else {
            Location other = firstCorner.get(player.getUniqueId());
            if (other != null && (other.getWorld() == null || !other.getWorld().equals(location.getWorld()))) {
                plugin.messages().send(player, "autorod-world-mismatch", Map.of());
                plugin.sounds().play(player, UiSound.ERROR);
                return;
            }
            secondCorner.put(player.getUniqueId(), location);
            plugin.messages().send(player, "autorod-corner-second", Map.of(
                    "x", Integer.toString(location.getBlockX()),
                    "y", Integer.toString(location.getBlockY()),
                    "z", Integer.toString(location.getBlockZ())
            ));
        }
        if (firstCorner.containsKey(player.getUniqueId()) && secondCorner.containsKey(player.getUniqueId())) {
            plugin.messages().send(player, "autorod-ready", Map.of());
            plugin.sounds().play(player, UiSound.CLICK);
        }
    }

    public boolean saveSelection(Player player) {
        Location first = firstCorner.get(player.getUniqueId());
        Location second = secondCorner.get(player.getUniqueId());
        if (first == null || second == null) {
            if (area != null) {
                status(player);
            } else {
                plugin.messages().send(player, "autorod-no-selection", Map.of());
            }
            return false;
        }
        if (first.getWorld() == null || second.getWorld() == null || !first.getWorld().equals(second.getWorld())) {
            plugin.messages().send(player, "autorod-world-mismatch", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        AutorodArea candidate = new AutorodArea(
                first.getWorld().getName(),
                Math.min(first.getBlockX(), second.getBlockX()),
                Math.min(first.getBlockY(), second.getBlockY()),
                Math.min(first.getBlockZ(), second.getBlockZ()),
                Math.max(first.getBlockX(), second.getBlockX()),
                Math.max(first.getBlockY(), second.getBlockY()),
                Math.max(first.getBlockZ(), second.getBlockZ())
        );
        if (candidate.volume() > plugin.config().autorodMaxVolume()) {
            plugin.messages().send(player, "autorod-too-large", Map.of(
                    "max", Long.toString(plugin.config().autorodMaxVolume()),
                    "volume", Long.toString(candidate.volume())
            ));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        AutorodArea previous = area;
        area = candidate;
        if (!save()) {
            area = previous;
            plugin.messages().send(player, "autorod-save-failed", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        plugin.messages().send(player, "autorod-saved", Map.of(
                "world", area.world(),
                "volume", Long.toString(area.volume()),
                "dims", area.dimensions()
        ));
        plugin.sounds().play(player, UiSound.SUCCESS);
        return true;
    }

    public boolean clear(Player player) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException exception) {
            plugin.getLogger().log(Level.WARNING, "Could not delete autorod.yml", exception);
            plugin.messages().send(player, "autorod-clear-failed", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        area = null;
        for (UUID uuid : List.copyOf(insideArea)) {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null) {
                clearAreaItems(online);
            }
        }
        insideArea.clear();
        firstCorner.remove(player.getUniqueId());
        secondCorner.remove(player.getUniqueId());
        plugin.messages().send(player, "autorod-cleared", Map.of());
        plugin.sounds().play(player, UiSound.DELETE);
        return true;
    }

    public void status(Player player) {
        if (area == null) {
            plugin.messages().send(player, "autorod-no-area", Map.of());
            return;
        }
        plugin.messages().send(player, "autorod-info", Map.of(
                "world", area.world(),
                "volume", Long.toString(area.volume()),
                "dims", area.dimensions(),
                "damage", damageStatus(player)
        ));
    }

    /**
     * Whether the area would actually cancel this player's damage right now.
     * The setting alone is misleading once combat and rod access are part of
     * the decision, so say when it is on but not applying to the caller.
     */
    private String damageStatus(Player player) {
        if (!plugin.config().autorodPreventDamage()) {
            return "<red>normal";
        }
        return isProtected(player) ? "<green>protected" : "<yellow>on (not for you now)";
    }

    private boolean save() {
        if (area == null) {
            return false;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("world", area.world());
        yaml.set("min", List.of(area.minX(), area.minY(), area.minZ()));
        yaml.set("max", List.of(area.maxX(), area.maxY(), area.maxZ()));
        try {
            FileUtil.writeAtomic(file, yaml.saveToString());
            return true;
        } catch (IOException exception) {
            plugin.getLogger().log(Level.SEVERE, "Could not write autorod.yml", exception);
            return false;
        }
    }

    public void cleanup(Player player) {
        UUID uuid = player.getUniqueId();
        firstCorner.remove(uuid);
        secondCorner.remove(uuid);
        damageNoticeAt.remove(uuid);
        inventoryNoticeAt.remove(uuid);
        accessNoticeAt.remove(uuid);
        insideArea.remove(uuid);
    }

    public AutorodArea area() {
        return area;
    }

}
