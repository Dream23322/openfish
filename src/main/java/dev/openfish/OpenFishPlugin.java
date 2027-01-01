package dev.openfish;

import dev.openfish.achievements.AchievementManager;
import dev.openfish.anticheat.AfkDetector;
import dev.openfish.collection.CollectionManager;
import dev.openfish.anticheat.AutoFishDetector;
import dev.openfish.api.OpenFishApi;
import dev.openfish.autorod.AutorodListener;
import dev.openfish.autorod.AutorodManager;
import dev.openfish.beta.BetaUiListener;
import dev.openfish.beta.BetaUiManager;
import dev.openfish.command.OpenFishCommand;
import dev.openfish.config.ConfigMigrations;
import dev.openfish.config.Messages;
import dev.openfish.config.OpenFishConfig;
import dev.openfish.contest.ContestManager;
import dev.openfish.db.Database;
import dev.openfish.fishing.FishExpiry;
import dev.openfish.fishing.FishingListener;
import dev.openfish.fishing.FishItemFactory;
import dev.openfish.fishing.JunkItemFactory;
import dev.openfish.feedback.ProgressionBarManager;
import dev.openfish.gui.GuiActions;
import dev.openfish.gui.GuiListener;
import dev.openfish.leaderboard.LeaderboardListener;
import dev.openfish.leaderboard.LeaderboardManager;
import dev.openfish.gui.GuiManager;
import dev.openfish.outfit.OutfitManager;
import dev.openfish.quest.QuestManager;
import dev.openfish.rod.RodListener;
import dev.openfish.rod.RodManager;
import dev.openfish.spot.SpotManager;
import dev.openfish.spot.ToxicWater;
import dev.openfish.stats.StatsManager;
import dev.openfish.util.Sounds;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * OpenFish entry point.
 *
 * <p>Deliberately not final: the regression suite boots this class through
 * MockBukkit, which needs to subclass a plugin to give it a data folder and a
 * logger. Nothing else about the plugin depends on being subclassable.</p>
 */
public class OpenFishPlugin extends JavaPlugin {
    private OpenFishConfig config;
    private Messages messages;
    private Sounds sounds;
    private SpotManager spots;
    private StatsManager stats;
    private AchievementManager achievements;
    private CollectionManager collection;
    private OutfitManager outfits;
    private RodManager rods;
    private ProgressionBarManager progressionBars;
    private AutorodManager autorod;
    private ToxicWater toxicWater;
    private FishItemFactory fishItems;
    private JunkItemFactory junkItems;
    private FishExpiry fishExpiry;
    private LeaderboardManager leaderboards;
    private AutoFishDetector autoFish;
    private AfkDetector afk;
    private GuiActions guiActions;
    private GuiManager gui;
    private BetaUiManager betaUi;
    private QuestManager quests;
    private ContestManager contests;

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
        // One line per start that says where the data lives; the stores below
        // each open their own connection, so this is the only place it is told.
        getLogger().info("Storage backend: " + new Database(this).describe());

        spots = new SpotManager(this);
        spots.load();

        stats = new StatsManager(this);
        stats.load();
        achievements = new AchievementManager(this);
        collection = new CollectionManager(this);

        // Quests come before the rods: a rod render reads the quest board for
        // its tooltip, and the rod migration can render an online player while
        // it loads.
        quests = new QuestManager(this);
        quests.load();
        outfits = new OutfitManager(this);
        rods = new RodManager(this);
        rods.load();
        quests.startTask();
        progressionBars = new ProgressionBarManager(this);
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
        contests = new ContestManager(this);

        guiActions = new GuiActions(this);
        betaUi = new BetaUiManager(this);
        gui = new GuiManager(this);
        betaUi.start();
        getServer().getPluginManager().registerEvents(new FishingListener(this, fishItems), this);
        getServer().getPluginManager().registerEvents(progressionBars, this);
        getServer().getPluginManager().registerEvents(new GuiListener(this), this);
        getServer().getPluginManager().registerEvents(new BetaUiListener(this), this);
        getServer().getPluginManager().registerEvents(new AutorodListener(this), this);
        getServer().getPluginManager().registerEvents(new RodListener(this), this);
        getServer().getPluginManager().registerEvents(new LeaderboardListener(this), this);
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

    /** Rewrites keys that moved between releases; see {@link ConfigMigrations}. */
    private void removeObsoleteSettings() {
        ConfigMigrations.apply(getConfig()).forEach(getLogger()::info);
    }

    /**
     * Re-reads config.yml for {@code /openfish reload}.
     *
     * <p>Deliberately does not save: {@code saveConfig()} rewrites the whole
     * file and drops the admin's comments and ordering. Defaults are added in
     * memory only, which is enough for the typed config to see a key a newer
     * OpenFish introduced, and they reach the disk the next time a setting is
     * actually changed.</p>
     */
    public void reloadRuntimeConfig() {
        reloadConfig();
        // Apply the same migrations a restart does, in memory only, so
        // /openfish reload also heals an upgraded message and drops a retired
        // key such as the old configurable alert until the next restart.
        removeObsoleteSettings();
        getConfig().options().copyDefaults(true);
        // Check intervals are captured when a task is scheduled, so the timer
        // driven work has to be rescheduled for the new values to apply.
        if (autorod != null) {
            autorod.startTask();
        }
        if (leaderboards != null) {
            leaderboards.startTask();
        }
        if (progressionBars != null) {
            progressionBars.applyConfig();
        }
        if (quests != null) {
            quests.reload();
        }
        if (rods != null) {
            rods.refreshCustomRodTooltips();
        }
        if (betaUi != null) {
            betaUi.reload();
        }
    }

    @Override
    public void onDisable() {
        // Plugin managers such as PlugManX disable and re-enable this instance,
        // then drop its classloader. Release every server-side registration and
        // close menus that still hold objects from this classloader first.
        if (betaUi != null) {
            betaUi.shutdown();
        }
        if (progressionBars != null) {
            // Boss bars live on the client. Hiding them here keeps a reload from
            // leaving a bar owned by the discarded classloader on screen.
            progressionBars.hideAll();
        }
        if (contests != null) {
            contests.shutdown();
        }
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

    public AchievementManager achievements() {
        return achievements;
    }

    public CollectionManager collection() {
        return collection;
    }

    public OutfitManager outfits() {
        return outfits;
    }

    public RodManager rods() {
        return rods;
    }

    public ProgressionBarManager progressionBars() {
        return progressionBars;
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

    public GuiActions guiActions() {
        return guiActions;
    }

    public BetaUiManager betaUi() {
        return betaUi;
    }

    public QuestManager quests() {
        return quests;
    }

    public ContestManager contests() {
        return contests;
    }

}
