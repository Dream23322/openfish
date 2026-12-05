package dev.openfish.fishing;

import dev.openfish.OpenFishPlugin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * Clears OpenFish fish from player inventories after
 * {@code fishing.fish-lifetime-seconds}, counted from the catch time stored on
 * the item itself, so fish cannot pile up in inventories. Only online players
 * are swept, and a fish stored elsewhere keeps its catch time and expires as
 * soon as it is back in a player's inventory past that age.
 */
public final class FishExpiry {
    private static final long PERIOD_TICKS = 20L;

    private final OpenFishPlugin plugin;
    private final FishItemFactory items;
    private int taskId = -1;

    public FishExpiry(OpenFishPlugin plugin, FishItemFactory items) {
        this.plugin = plugin;
        this.items = items;
    }

    public void start() {
        stop();
        taskId = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, PERIOD_TICKS, PERIOD_TICKS).getTaskId();
    }

    public void stop() {
        if (taskId == -1) {
            return;
        }
        Bukkit.getScheduler().cancelTask(taskId);
        taskId = -1;
    }

    private void tick() {
        long lifetimeMs = plugin.config().fishLifetimeSeconds() * 1000L;
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (plugin.config().isWorldDisabled(player.getWorld().getName())) {
                continue;
            }
            PlayerInventory inventory = player.getInventory();
            ItemStack[] contents = inventory.getContents();
            for (int slot = 0; slot < contents.length; slot++) {
                ItemStack stack = contents[slot];
                if (!items.isCustomFish(stack)) {
                    continue;
                }
                long caughtAt = items.caughtAt(stack);
                if (caughtAt < 0 || now - caughtAt < lifetimeMs) {
                    continue;
                }
                inventory.setItem(slot, null);
            }
        }
    }
}
