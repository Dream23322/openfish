package dev.openfish.anticheat;

import dev.openfish.OpenFishPlugin;
import org.bukkit.Bukkit;

/**
 * Runs the configured console punish command for an anticheat check.
 *
 * <p>Punishments are opt-in: {@code anticheat.punishments} defaults to false.
 * While it is off the strike bar still fills, nothing is executed, and the
 * command that would have run is logged instead.</p>
 */
public final class Punishments {
    private Punishments() {
    }

    /**
     * Runs one command with {@code %player%} replaced by the player's name.
     * Returns true only when a command actually ran and was handled, so a
     * disabled or unknown command is visible in the log.
     */
    public static boolean run(OpenFishPlugin plugin, String template, String playerName) {
        String command = template == null ? "" : template.trim();
        if (command.isEmpty()) {
            return false;
        }
        String resolved = command.replace("%player%", playerName);
        if (!plugin.config().anticheatPunishments()) {
            plugin.getLogger().info("[Anticheat] Punishments are off; would run: " + resolved);
            return false;
        }
        boolean dispatched = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), resolved);
        if (!dispatched) {
            plugin.getLogger().warning("[Anticheat] Punish command failed: " + resolved);
        }
        return dispatched;
    }
}
