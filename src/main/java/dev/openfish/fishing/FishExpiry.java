package dev.openfish.fishing;

import dev.openfish.OpenFishPlugin;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.Fmt;
import dev.openfish.util.TaskGuard;
import dev.openfish.util.UiSound;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Map;

/**
 * Ages OpenFish items in player inventories.
 *
 * <p>Fish are cleared after {@code fishing.fish-lifetime-seconds} so they cannot
 * pile up. Junk is cleared on the same clock, but removing it pays the player
 * its coin value: the sale happens automatically the moment the item leaves the
 * inventory. Only online players are swept; an item stored elsewhere keeps its
 * catch time and ages out as soon as it is back in an inventory.</p>
 *
 * <p>The inventory work is separate from the player wrappers so the same code
 * runs for a real player inventory and for any other {@link Inventory}.</p>
 */
public final class FishExpiry {
    private static final long PERIOD_TICKS = 20L;

    private final OpenFishPlugin plugin;
    private final FishItemFactory items;
    private final TaskGuard guard;
    private int taskId = -1;

    public FishExpiry(OpenFishPlugin plugin, FishItemFactory items) {
        this.plugin = plugin;
        this.items = items;
        this.guard = new TaskGuard("inventory sweep", plugin.getLogger());
    }

    public void start() {
        stop();
        taskId = Bukkit.getScheduler().runTaskTimer(plugin, guard.wrap(this::tick),
                PERIOD_TICKS, PERIOD_TICKS).getTaskId();
    }

    public void stop() {
        if (taskId == -1) {
            return;
        }
        Bukkit.getScheduler().cancelTask(taskId);
        taskId = -1;
    }

    public TaskGuard health() {
        return guard;
    }

    private void tick() {
        long lifetimeMs = plugin.config().fishLifetimeSeconds() * 1000L;
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (plugin.config().isWorldDisabled(player.getWorld().getName())) {
                continue;
            }
            try {
                Sales sales = sweepInventory(player.getInventory(), now, lifetimeMs);
                if (sales.any()) {
                    credit(player, sales);
                }
            } catch (RuntimeException exception) {
                // Keep the failure local to one player: the guard would swallow
                // it too, but this way the other players are still swept.
                plugin.getLogger().warning("Could not age OpenFish items for "
                        + player.getName() + ": " + exception.getMessage());
            }
        }
    }

    /** Items sold and coins earned by one inventory operation. */
    public record Sales(int coins, int items) {
        public static final Sales EMPTY = new Sales(0, 0);

        public boolean any() {
            return coins > 0;
        }
    }

    /**
     * Removes aged fish and junk from an inventory and reports what the junk was
     * worth. Junk pays out here, which is the automatic sale.
     */
    public Sales sweepInventory(Inventory inventory, long now, long lifetimeMs) {
        ItemStack[] contents = inventory.getContents();
        int coins = 0;
        int sold = 0;
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack stack = contents[slot];
            if (plugin.junkItems().isJunk(stack)) {
                long caughtAt = plugin.junkItems().caughtAt(stack);
                if (caughtAt < 0 || now - caughtAt < lifetimeMs) {
                    continue;
                }
                inventory.setItem(slot, null);
                int amount = Math.max(1, stack.getAmount());
                coins += plugin.junkItems().value(stack) * amount;
                sold += amount;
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
        return new Sales(coins, sold);
    }

    /** Takes every piece of junk out of an inventory, for example from the menu. */
    public Sales sellAll(Inventory inventory) {
        ItemStack[] contents = inventory.getContents();
        int coins = 0;
        int sold = 0;
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack stack = contents[slot];
            if (!plugin.junkItems().isJunk(stack)) {
                continue;
            }
            int amount = Math.max(1, stack.getAmount());
            coins += plugin.junkItems().value(stack) * amount;
            sold += amount;
            inventory.setItem(slot, null);
        }
        return new Sales(coins, sold);
    }

    /** Coin value of one junk stack, without removing it. */
    public int valueOf(ItemStack stack) {
        return plugin.junkItems().isJunk(stack) ? plugin.junkItems().value(stack) : 0;
    }

    /** Sells every piece of junk the player carries. Returns the coins paid. */
    public int sellAll(Player player) {
        Sales sales = sellAll(player.getInventory());
        if (sales.any()) {
            credit(player, sales);
        }
        return sales.coins();
    }

    /** Pays for one junk stack the caller is about to remove. */
    public int sell(Player player, ItemStack stack) {
        int value = valueOf(stack);
        if (value <= 0) {
            return 0;
        }
        credit(player, new Sales(value, Math.max(1, stack.getAmount())));
        return value;
    }

    private void credit(Player player, Sales sales) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        stats.addCoins(sales.coins());
        plugin.stats().markDirty();
        plugin.messages().actionBar(player, "junk-sold", Map.of(
                "value", Fmt.coins(sales.coins()),
                "stacks", Integer.toString(sales.items()),
                "balance", Fmt.coins(stats.coins())
        ));
        plugin.sounds().play(player, UiSound.SELL);
    }

    /** Clears aged items from a player immediately, used by tests and admin tooling. */
    public Sales sweepPlayer(Player player) {
        PlayerInventory inventory = player.getInventory();
        Sales sales = sweepInventory(inventory, System.currentTimeMillis(),
                plugin.config().fishLifetimeSeconds() * 1000L);
        if (sales.any()) {
            credit(player, sales);
        }
        return sales;
    }
}
