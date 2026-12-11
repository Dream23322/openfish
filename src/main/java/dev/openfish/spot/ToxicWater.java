package dev.openfish.spot;

import dev.openfish.OpenFishPlugin;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;

/**
 * Optional hazard for fishing spots: a player standing in spot water loses one
 * heart every second.
 *
 * <p>The damage uses {@code minecraft:generic_kill}, the damage type behind
 * {@code /kill}. It bypasses armor, the Protection enchantment and the
 * Resistance effect, so a player always loses exactly one heart per second.</p>
 */
public final class ToxicWater {
    /** One heart, expressed in health points. */
    private static final double DAMAGE = 2.0;
    private static final long PERIOD_TICKS = 20L;

    private final OpenFishPlugin plugin;
    private int taskId = -1;

    public ToxicWater(OpenFishPlugin plugin) {
        this.plugin = plugin;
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

    /**
     * The damage source this hazard deals. It lives in one place so the
     * autorod window can recognise the exact hazard damage instead of guessing
     * at the damage type again; see {@code Combat.isHazard}.
     */
    public static DamageSource damageSource(Location location) {
        return DamageSource.builder(DamageType.GENERIC_KILL)
                .withDamageLocation(location)
                .build();
    }

    /**
     * The generic_kill type also ignores invulnerability, so without this the
     * hazard would hurt creative and spectator players too.
     */
    private static boolean isDamageImmune(Player player) {
        GameMode mode = player.getGameMode();
        return mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR;
    }

    private void tick() {
        if (!plugin.config().toxicWater()) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (isDamageImmune(player)) {
                continue;
            }
            if (plugin.config().isWorldDisabled(player.getWorld().getName())) {
                continue;
            }
            Location location = player.getLocation();
            Block feet = location.getBlock();
            if (!SpotBuilder.isFishable(feet, plugin.config())) {
                continue;
            }
            if (plugin.spots().findAt(location) == null) {
                continue;
            }
            player.damage(DAMAGE, damageSource(location));
        }
    }
}
