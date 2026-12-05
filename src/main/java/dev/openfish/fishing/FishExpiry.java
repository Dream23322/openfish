package dev.openfish.fishing;

import dev.openfish.OpenFishPlugin;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.UiSound;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Map;

/**
 * Ages OpenFish items in player inventories.
 *
 * <p>Fish are cleared after {@code fishing.fish-lifetime-seconds} so they cannot
 * pile up. Junk is cleared on the same clock, but removing it pays the player
 * {@code junk-value} coins: the sale happens automatically the moment the item
 * leaves the inventory. Only online players are swept; an item stored elsewhere
 * keeps its catch time and ages out as soon as it is back in an inventory.</p>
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
            try {
                sweep(player, now, lifetimeMs);
            } catch (RuntimeException exception) {
                // Never let one bad stack cancel the repeating task: a cancelled
                // sweeper would leave every fish and junk item on the server
                // stuck in inventories until the next restart.
                plugin.getLogger().warning("Could not age OpenFish items for "
                        + player.getName() + ": " + exception.getMessage());
            }
        }
    }

    private void sweep(Player player, long now, long lifetimeMs) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getContents();
        int sold = 0;
        int stacks = 0;
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack stack = contents[slot];
            if (plugin.junkItems().isJunk(stack)) {
                long caughtAt = plugin.junkItems().caughtAt(stack);
                if (caughtAt < 0 || now - caughtAt < lifetimeMs) {
                    continue;
                }
                inventory.setItem(slot, null);
                sold += plugin.junkItems().value(stack) * Math.max(1, stack.getAmount());
                stacks += Math.max(1, stack.getAmount());
                continue;
            }
            if (!items.isCustomFish(stack)) {
                continue;
            }
            long caughtAt = items.caughtAt(stack);
            if (caughtAt < 0 || now - caughtAt < lifetimeMs) {
                continue;
            }
            inventory.setItem(slot, null);
        }
        if (sold > 0) {
            credit(player, sold, stacks);
        }
    }

    /** Sells one junk stack right now. Returns the coins paid, or 0. */
    public int sell(Player player, ItemStack stack) {
        if (!plugin.junkItems().isJunk(stack)) {
            return 0;
        }
        int value = plugin.junkItems().value(stack);
        credit(player, value, Math.max(1, stack.getAmount()));
        return value;
    }

    /**
     * Sells every piece of junk in the player's inventory. Returns the coins
     * paid, which is 0 when the player carries no junk.
     */
    public int sellAll(Player player) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getContents();
        int total = 0;
        int stacks = 0;
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack stack = contents[slot];
            if (!plugin.junkItems().isJunk(stack)) {
                continue;
            }
            total += plugin.junkItems().value(stack) * Math.max(1, stack.getAmount());
            stacks += Math.max(1, stack.getAmount());
            inventory.setItem(slot, null);
        }
        if (total > 0) {
            credit(player, total, stacks);
        }
        return total;
    }

    private void credit(Player player, int coins, int stacks) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        stats.addCoins(coins);
        plugin.stats().markDirty();
        plugin.messages().actionBar(player, "junk-sold", Map.of(
                "value", dev.openfish.util.Fmt.coins(coins),
                "stacks", Integer.toString(stacks),
                "balance", dev.openfish.util.Fmt.coins(stats.coins())
        ));
        plugin.sounds().play(player, UiSound.SELL);
    }
}
