package dev.openfish;

import dev.openfish.anticheat.AfkDetector;
import dev.openfish.anticheat.AutoFishDetector;
import dev.openfish.api.OpenFishApi;
import dev.openfish.autorod.AutorodListener;
import dev.openfish.autorod.AutorodManager;
import dev.openfish.command.OpenFishCommand;
import dev.openfish.config.Messages;
import dev.openfish.config.OpenFishConfig;
import dev.openfish.fishing.FishExpiry;
import dev.openfish.fishing.FishingListener;
import dev.openfish.fishing.FishItemFactory;
import dev.openfish.fishing.JunkItemFactory;
import dev.openfish.gui.GuiListener;
import dev.openfish.leaderboard.LeaderboardManager;
import dev.openfish.gui.GuiManager;
import dev.openfish.rod.RodListener;
import dev.openfish.rod.RodManager;
import dev.openfish.spot.SpotManager;
import dev.openfish.spot.ToxicWater;
import dev.openfish.stats.StatsManager;
import dev.openfish.util.Sounds;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;

public final class OpenFishPlugin extends JavaPlugin {
    private OpenFishConfig config;
    private Messages messages;
    private Sounds sounds;
    private SpotManager spots;
    private StatsManager stats;
    private RodManager rods;
    private AutorodManager autorod;
    private ToxicWater toxicWater;
    private FishItemFactory fishItems;
    private JunkItemFactory junkItems;
    private FishExpiry fishExpiry;
    private LeaderboardManager leaderboards;
    private AutoFishDetector autoFish;
    private AfkDetector afk;
    private GuiManager gui;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        // Migrate before copyDefaults: copying defaults first makes every new key
        // "present" with its default value, so a migration that only fills in a
        // key when it is absent would silently keep the default and drop the
        // value the server was actually using.
        removeObsoleteSettings();
        getConfig().options().copyDefaults(true);
        saveConfig();

        config = new OpenFishConfig(this);
        messages = new Messages(this);
        sounds = new Sounds(this);

        spots = new SpotManager(this);
        spots.load();

        stats = new StatsManager(this);
        stats.load();

        rods = new RodManager(this);
        rods.load();
        fishItems = new FishItemFactory(this);
        junkItems = new JunkItemFactory(this);
        fishExpiry = new FishExpiry(this, fishItems);
        fishExpiry.start();
        leaderboards = new LeaderboardManager(this);
        leaderboards.load();
        leaderboards.startTask();
        autorod = new AutorodManager(this);
        autorod.load();
        autorod.startTask();
        toxicWater = new ToxicWater(this);
        toxicWater.start();
        autoFish = new AutoFishDetector(this);
        afk = new AfkDetector(this);
        afk.startTask();

        gui = new GuiManager(this);
        getServer().getPluginManager().registerEvents(new FishingListener(this, fishItems), this);
        getServer().getPluginManager().registerEvents(new GuiListener(this), this);
        getServer().getPluginManager().registerEvents(new AutorodListener(this), this);
        getServer().getPluginManager().registerEvents(new RodListener(this), this);
        getServer().getPluginManager().registerEvents(autoFish, this);
        getServer().getPluginManager().registerEvents(afk, this);
        OpenFishCommand command = new OpenFishCommand(this);
        command.register();
        // Runtime plugin managers do not replay Paper's COMMANDS event for a
        // Bukkit plugin, so publish the tree before this enable returns.
        command.ensureRegistered();

        getServer().getScheduler().runTaskTimer(this, () -> stats.saveAsync(),
                20L * 60 * 5, 20L * 60 * 5);

        getLogger().info("OpenFish " + getDescription().getVersion() + " enabled with "
                + spots.count() + " spot(s), custom rods, and autorod support");
    }

    /**
     * {@code rods.require-permission} switched the removed
     * {@code openfish.rod.use} node on and off. Custom rods now follow
     * {@code openfish.nofish}, so drop the dead key from upgraded configs
     * instead of leaving a setting that no longer does anything.
     */
    private void removeObsoleteSettings() {
        if (getConfig().contains("rods.require-permission")) {
            getConfig().set("rods.require-permission", null);
            getLogger().info("Removed obsolete rods.require-permission; custom rods now follow openfish.nofish.");
        }
        if (getConfig().contains("rods.enchant-levels")) {
            getConfig().set("rods.enchant-levels", null);
            getLogger().info("Removed obsolete rods.enchant-levels; enchant points now unlock with rods.enchant-point-every.");
        }
        // The old key only counted damage taken and included drowning, cactus
        // and fall damage. Carry its value over to the new out-of-combat window.
        if (getConfig().contains("autorod.damage-cooldown-seconds")) {
            int legacy = getConfig().getInt("autorod.damage-cooldown-seconds", 60);
            // Always carry the value across. The legacy key is deleted by this
            // migration, so a config that still has it has never been migrated
            // and its value is the one the server was really using.
            getConfig().set("combat.out-of-combat-seconds", legacy);
            getConfig().set("autorod.damage-cooldown-seconds", null);
            getLogger().info("Moved autorod.damage-cooldown-seconds to combat.out-of-combat-seconds (" + legacy + "s).");
        }
    }

    @Override
    public void onDisable() {
        // Plugin managers such as PlugManX disable and re-enable this instance,
        // then drop its classloader. Release every server-side registration and
        // close menus that still hold objects from this classloader first.
        if (gui != null) {
            gui.closeOpenMenus();
        }
        getServer().getScheduler().cancelTasks(this);
        HandlerList.unregisterAll(this);
        if (leaderboards != null) {
            leaderboards.shutdown();
        }
        if (stats != null) {
            stats.saveNow();
        }
        if (spots != null) {
            spots.saveNow();
        }
    }

    public OpenFishConfig config() {
        return config;
    }

    public Messages messages() {
        return messages;
    }

    public Sounds sounds() {
        return sounds;
    }

    public SpotManager spots() {
        return spots;
    }

    public StatsManager stats() {
        return stats;
    }

    public RodManager rods() {
        return rods;
    }

    public FishItemFactory fishItems() {
        return fishItems;
    }

    public JunkItemFactory junkItems() {
        return junkItems;
    }

    public LeaderboardManager leaderboards() {
        return leaderboards;
    }

    public FishExpiry fishExpiry() {
        return fishExpiry;
    }

    public AutorodManager autorod() {
        return autorod;
    }

    public ToxicWater toxicWater() {
        return toxicWater;
    }

    public AutoFishDetector autoFish() {
        return autoFish;
    }

    public AfkDetector afk() {
        return afk;
    }

    public OpenFishApi api() {
        return rods;
    }

    public GuiManager gui() {
        return gui;
    }

}
