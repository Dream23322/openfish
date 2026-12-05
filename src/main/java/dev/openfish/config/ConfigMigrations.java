package dev.openfish.config;

import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;

/**
 * Settings that moved between OpenFish releases.
 *
 * <p>Kept apart from the plugin so an upgrade can be tested without booting a
 * server. The order matters: this runs before {@code copyDefaults}, because a
 * config that already has its defaults applied reports every new key as
 * present, and a migration that only fills in a missing key would then keep the
 * default and drop the value the server was really using.</p>
 */
public final class ConfigMigrations {
    private ConfigMigrations() {
    }

    /**
     * Rewrites obsolete keys in place and returns one human-readable note per
     * change, for the plugin to log.
     */
    public static List<String> apply(FileConfiguration config) {
        List<String> notes = new ArrayList<>();
        // rods.require-permission switched the removed openfish.rod.use node on
        // and off. Custom rods now follow openfish.nofish.
        if (config.contains("rods.require-permission")) {
            config.set("rods.require-permission", null);
            notes.add("Removed obsolete rods.require-permission; custom rods now follow openfish.nofish.");
        }
        if (config.contains("rods.enchant-levels")) {
            config.set("rods.enchant-levels", null);
            notes.add("Removed obsolete rods.enchant-levels; enchant points now unlock with rods.enchant-point-every.");
        }
        // The old key only counted damage taken and included drowning, cactus
        // and fall damage. Carry its value over to the new out-of-combat window.
        // The legacy key is deleted by this migration, so a config that still has
        // it has never been migrated and its value is authoritative.
        if (config.contains("autorod.damage-cooldown-seconds")) {
            int legacy = config.getInt("autorod.damage-cooldown-seconds", 60);
            config.set("combat.out-of-combat-seconds", legacy);
            config.set("autorod.damage-cooldown-seconds", null);
            notes.add("Moved autorod.damage-cooldown-seconds to combat.out-of-combat-seconds (" + legacy + "s).");
        }
        return notes;
    }
}
