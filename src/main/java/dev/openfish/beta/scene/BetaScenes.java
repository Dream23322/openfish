package dev.openfish.beta.scene;

import dev.openfish.OpenFishPlugin;
import dev.openfish.achievements.Achievement;
import dev.openfish.api.CustomRodView;
import dev.openfish.beta.BetaScreen;
import dev.openfish.fishing.Bait;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.outfit.OutfitColor;
import dev.openfish.outfit.OutfitMaterial;
import dev.openfish.outfit.OutfitTrim;
import dev.openfish.quest.Quest;
import dev.openfish.rod.RodRank;
import dev.openfish.spot.Spot;
import dev.openfish.stats.CatchRecord;
import dev.openfish.stats.PlayerStats;
import dev.openfish.stats.SpeciesRecord;
import dev.openfish.util.Fmt;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** Builds every beta screen from the same managers the chest menus read. */
public final class BetaScenes {
    private static final int GRID_PAGE = 12;
    private static final int LIST_PAGE = 6;

    private BetaScenes() {
    }

    public static UiScene build(OpenFishPlugin plugin, Player player, BetaScreen screen, String arg) {
        return switch (screen) {
            case MAIN -> main(plugin, player);
            case STATS -> stats(plugin, player, arg);
            case ROD -> rod(plugin, player);
            case PROGRESSION -> progression(plugin, player);
            case COLLECTION -> collection(plugin, player, arg);
            case ACHIEVEMENTS -> achievements(plugin, player, arg);
            case QUESTS -> quests(plugin, player);
            case HISTORY -> history(plugin, player, arg);
            case TOP -> top(plugin, player, arg);
            case CONFIG -> config(plugin, player, arg);
            case OUTFIT -> outfit(plugin, player);
            case OUTFIT_COLORS -> outfitColors(plugin, player);
            case OUTFIT_TRIMS -> outfitTrims(plugin, player);
            case OUTFIT_MATERIALS -> outfitMaterials(plugin, player);
            case OUTFIT_STORE -> outfitStore(plugin, player, arg);
            case SPOTS -> spots(plugin, player, arg);
            case SPOT -> spot(plugin, player, arg);
            case CONFIRM_DELETE -> confirmDelete(plugin, player, arg);
        };
    }

    private static List<UiTab> tabs(String active) {
        return List.of(
                new UiTab("overview", "OVERVIEW", "back", "main"),
                new UiTab("rod", "ROD", "main-rod", null),
                new UiTab("log", "LOG", "main-collection", "1"),
                new UiTab("quests", "QUESTS", "main-quests", null));
    }

    private static UiProfile profile(OpenFishPlugin plugin, Player viewer, String name, String levelOverride) {
        PlayerStats stats = plugin.stats().getOrCreate(viewer.getUniqueId(), viewer.getName());
        CustomRodView rod = plugin.rods().getCustomRod(viewer);
        RodRank rank = RodRank.forLevel(rod.level(), rod.maxLevel());
        int online = Bukkit.getOnlinePlayers().size();
        String level = levelOverride != null ? levelOverride : "LEVEL " + rod.level();
        double fraction;
        if (rod.xpForNextLevel() <= 0) {
            fraction = rod.level() >= rod.maxLevel() ? 1.0 : 0.0;
        } else {
            fraction = Math.max(0.0, Math.min(1.0, rod.xp() / (double) rod.xpForNextLevel()));
        }
        int percent = (int) Math.round(fraction * 100.0);
        String meta = online + " ONLINE  \u00b7  " + Fmt.compactCoins(stats.coins()) + " COINS";
        return new UiProfile(name, rank.displayName(), rankTone(rank), level, fraction,
                percent + "% XP", meta,
                rod.customName().isBlank() ? "NO ROD NAME" : rod.customName());
    }

    private static String rankTone(RodRank rank) {
        return switch (rank) {
            case LEGEND, CORSAIR, TITAN -> "#F2B544";
            case MARINER, ADMIRAL, LEVIATHAN -> "#99F6E4";
            default -> "#5EEAD4";
        };
    }

    private static UiScene scene(String section, String activeTab, UiProfile profile,
                                 List<UiEntry> entries, UiLayoutKind layout,
                                 List<UiButton> buttons, String footer, boolean showModel) {
        return new UiScene("OPENFISH", section, tabs(activeTab), activeTab, profile,
                List.copyOf(entries), layout, List.copyOf(buttons), footer, showModel, UiTheme.OPENFISH);
    }

    private static UiButton back(String arg) {
        return new UiButton("back", "BACK", "back", arg);
    }

    private static String pageArg(BetaScreen screen, int page) {
        return screen.name() + "|" + page;
    }

    private static int parsePage(String arg, int fallback) {
        if (arg == null || arg.isBlank()) {
            return fallback;
        }
        String first = arg.contains("|") ? arg.substring(arg.lastIndexOf('|') + 1) : arg;
        try {
            return Math.max(1, Integer.parseInt(first.trim()));
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private static UiEntry entry(String id, String label, String value, String sublabel,
                                 String detail, Material icon, String accent, String action, String arg) {
        return new UiEntry(id, label, value, sublabel, detail,
                icon == null ? null : icon.name(), accent, action, arg);
    }

    private static UiScene main(OpenFishPlugin plugin, Player player) {
        plugin.rods().reconcileCustomRod(player);
        plugin.achievements().check(player);
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        CustomRodView rod = plugin.rods().getCustomRod(player);
        UiProfile profile = profile(plugin, player, player.getName(), null);

        List<UiEntry> cards = new ArrayList<>();
        cards.add(entry("total", "TOTAL FISH", Fmt.number(stats.totalFish()), "caught across every spot",
                "All fish counted by OpenFish.", Material.COD, "#E6F4F3", "main-stats", null));
        cards.add(entry("biggest", "BIGGEST CATCH",
                stats.biggest() == null ? "None" : Fmt.compactKg(stats.biggest().weightKg()),
                stats.biggest() == null ? "no catch yet" : stats.biggest().speciesName(),
                "Your heaviest recorded catch.", Material.PUFFERFISH, "#FFD98A", "main-stats", null));
        cards.add(entry("streak", "BEST STREAK", Integer.toString(stats.bestStreak()), "catches in a row",
                "Longest streak without junk.", Material.BLAZE_POWDER, "#99F6E4", "main-stats", null));
        cards.add(entry("coins", "JUNK COINS", Fmt.compactCoins(stats.coins()), "coins",
                "Coins from selling junk.", Material.SUNFLOWER, "#FFD98A", "main-rod", null));
        cards.add(entry("rod", "YOUR ROD", "Level " + rod.level(),
                RodRank.forLevel(rod.level(), rod.maxLevel()).displayName(),
                "Levels, enchants and bait.", Material.FISHING_ROD, "#5EEAD4", "main-rod", null));
        cards.add(entry("progression", "PROGRESSION", rod.level() + "/" + rod.maxLevel(), "tree",
                "Levels, enchants, prestige and bait.", Material.EXPERIENCE_BOTTLE, "#5EEAD4",
                "main-progression", null));
        cards.add(entry("log", "FISHING LOG",
                plugin.collection().uniqueCount(stats) + "/" + plugin.collection().totalSpecies(),
                "species found", "Every species you have discovered.", Material.WRITTEN_BOOK,
                "#99F6E4", "main-collection", "1"));
        cards.add(entry("history", "CATCH HISTORY", Integer.toString(stats.history().size()), "catches",
                "Revisit your last catches.", Material.BOOK, "#E6F4F3", "main-history", "1"));
        cards.add(entry("achievements", "ACHIEVEMENTS",
                plugin.achievements().unlockedCount(stats) + "/" + Achievement.values().length,
                "unlocked", "Milestones and legendary finds.", Material.NETHER_STAR, "#FFD98A",
                "main-achievements", null));
        cards.add(entry("top", "TOP FISHERS", "Leaderboard", "biggest & busiest",
                "See the biggest catches and busiest fishers.", Material.GOLDEN_HELMET, "#FFD98A",
                "main-top", null));
        cards.add(entry("outfit", "FISHING OUTFIT",
                plugin.outfits().unlocked(stats) ? "Unlocked" : "Prestige 1",
                "color, trim, material", "Edit your prestige fishing outfit.", Material.LEATHER_CHESTPLATE,
                "#5EEAD4", "main-outfit", null));
        if (plugin.quests().enabled()) {
            int done = plugin.quests().completedCount(stats);
            int total = plugin.quests().active().size();
            cards.add(entry("quests", "FISHING QUESTS", done + "/" + total, "contracts done",
                    "Daily and weekly contracts.", Material.CLOCK, "#99F6E4", "main-quests", null));
        }

        List<UiButton> buttons = new ArrayList<>();
        buttons.add(new UiButton("help", "COMMAND HELP", "main-help", null));
        if (player.hasPermission("openfish.admin")) {
            buttons.add(new UiButton("spots", "SPOTS", "main-spots", null));
            buttons.add(new UiButton("config", "CONFIG", "main-config", "1"));
        }
        return scene("MENU", "overview", profile, cards, UiLayoutKind.GRID, buttons,
                "Look at a card for more", true);
    }

    private static UiScene stats(OpenFishPlugin plugin, Player player, String arg) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        UiProfile profile = profile(plugin, player, stats.name(), "LEVEL " + plugin.rods().getRodLevel(stats.uuid()));
        int unique = plugin.collection().uniqueCount(stats);
        int totalSpecies = plugin.collection().totalSpecies();
        List<UiEntry> cards = new ArrayList<>();
        cards.add(entry("fish", "TOTAL FISH", Fmt.number(stats.totalFish()), "fish counted",
                "All fish counted by OpenFish.", Material.COD, "#E6F4F3", null, null));
        cards.add(entry("streak", "STREAK", Integer.toString(stats.currentStreak()),
                "best " + stats.bestStreak(), "Current and best catch streak.", Material.BLAZE_POWDER,
                "#99F6E4", null, null));
        cards.add(entry("biggest", "BIGGEST FISH",
                stats.biggest() == null ? "None" : Fmt.kg(stats.biggest().weightKg()),
                stats.biggest() == null ? "no record" : stats.biggest().speciesName(),
                "Your heaviest catch.", Material.PUFFERFISH, "#FFD98A", null, null));
        cards.add(entry("smallest", "SMALLEST FISH",
                stats.smallest() == null ? "None" : Fmt.kg(stats.smallest().weightKg()),
                stats.smallest() == null ? "no record" : stats.smallest().speciesName(),
                "Your lightest catch.", Material.TROPICAL_FISH, "#99F6E4", null, null));
        cards.add(entry("average", "AVERAGE FISH",
                stats.totalFish() == 0 ? "None" : Fmt.kg(stats.averageWeight()),
                "per catch", "Average weight per fish.", Material.SALMON, "#5EEAD4", null, null));
        cards.add(entry("coins", "JUNK COINS", Fmt.compactCoins(stats.coins()), "coins",
                "Coins from selling junk.", Material.SUNFLOWER, "#FFD98A", null, null));
        cards.add(entry("species", "SPECIES FOUND", unique + "/" + totalSpecies,
                totalSpecies == 0 ? "" : Math.round(100.0 * unique / totalSpecies) + "%",
                "Species discovered in your fishing log.", Material.WRITTEN_BOOK, "#99F6E4",
                "main-collection", "1"));
        cards.add(entry("history", "CATCH HISTORY", Integer.toString(stats.history().size()),
                "recorded catches", "Revisit your last catches.", Material.BOOK, "#E6F4F3",
                "main-history", "1"));
        return scene("STATISTICS", null, profile, cards, UiLayoutKind.GRID,
                List.of(back("main")), "Look at a card for more", true);
    }

    private static UiScene rod(OpenFishPlugin plugin, Player player) {
        plugin.rods().reconcileCustomRod(player);
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        CustomRodView rod = plugin.rods().getCustomRod(player);
        UiProfile profile = profile(plugin, player, player.getName(), null);
        List<UiEntry> cards = new ArrayList<>();

        int available = rod.enchantPointsAvailable();
        int maxEnchant = plugin.rods().maxEnchantLevel(rod.prestige());
        String empty = "<gold>Maximum level reached";
        cards.add(entry("lure", "LURE", rod.lureLevel() + "/" + maxEnchant,
                Math.round(plugin.rods().lureTuningPercent(rod.lureLevel(), stats.currentStreak()))
                        + "% streak tuning",
                "Faster bites and slowly better RNG on streaks.", Material.ENCHANTED_BOOK, "#5EEAD4",
                "rod-enchant", "lure"));
        cards.add(entry("luck", "LUCK OF THE SEA", rod.luckLevel() + "/" + maxEnchant,
                "min catch XP " + plugin.rods().minimumCatchXp(rod.luckLevel()),
                "Improves size and catch quality.", Material.ENCHANTED_BOOK, "#5EEAD4",
                "rod-enchant", "luck"));
        cards.add(entry("weight", "WEIGHT", rod.weightLevel() + "/" + maxEnchant,
                "+" + rod.weightLevel() + "% junk value",
                "Raises junk value; sneaking improves junk chance.", Material.ENCHANTED_BOOK,
                "#5EEAD4", "rod-enchant", "weight"));
        if (plugin.rods().multiHookUnlocked(rod.prestige())) {
            int max = plugin.rods().multiHookMaxLevel(rod.prestige());
            cards.add(entry("multi", "MULTI-HOOK", stats.multiHookLevel() + "/" + max,
                    Math.round(plugin.rods().multiHookChance(stats) * 100) + "% second fish",
                    "Chance for a second fish on one catch.", Material.TRIDENT, "#5EEAD4",
                    "rod-enchant", "multi"));
        } else {
            cards.add(entry("multi", "MULTI-HOOK", "Locked", "unlocks after prestige 1",
                    "Each level adds a chance for a second fish.", Material.BARRIER, null, null, null));
        }

        int baitLevel = plugin.rods().baitLevel(player);
        boolean baitMaxed = baitLevel >= Bait.MAX_LEVEL;
        cards.add(entry("bait", "BAIT", baitLevel + "/" + Bait.MAX_LEVEL,
                "tiers 1-" + Bait.maxFishTier(baitLevel),
                "Each upgrade unlocks two more fish tiers.", Material.SLIME_BALL, "#99F6E4",
                baitMaxed ? null : "rod-bait", null));

        int level = plugin.rods().getRodLevel(player);
        boolean maxed = level >= rod.maxLevel();
        cards.add(entry("buy-level", "BUY ROD LEVEL", maxed ? "MAX" : "Level " + (level + 1),
                maxed ? "maximum level" : Fmt.compactCoins(plugin.rods().levelCost(level)) + " coins",
                "Buy one rod level with junk coins.", Material.GOLD_INGOT, "#FFD98A",
                maxed ? null : "rod-buy-level", null));

        boolean canRename = level >= plugin.config().rodNameLevel()
                && plugin.rods().hasFeature(player, "name");
        cards.add(entry("rename", "RENAME ROD", rod.customName().isBlank()
                        ? "Not named" : "\"" + rod.customName() + "\"",
                "level " + plugin.config().rodNameLevel() + "+",
                "Type a new name in chat.", Material.NAME_TAG, "#5EEAD4",
                canRename ? "rod-rename" : null, null));

        boolean spent = rod.enchantPointsUsed() > 0;
        cards.add(entry("respec", "RESET ENCHANTS", spent ? "Spent " + rod.enchantPointsUsed() : "None",
                Fmt.compactCoins(plugin.config().rodRespecCost()) + " coins",
                "Free every spent enchant point.", Material.GRINDSTONE, "#F87171",
                spent ? "rod-respec" : null, null));

        long junkValue = plugin.gui().junkValue(player);
        cards.add(entry("sell-junk", "SELL JUNK", junkValue > 0 ? Fmt.compactCoins(junkValue) : "0",
                "coins available", "Sell every piece of junk you carry.", Material.COMPASS, "#FFD98A",
                junkValue > 0 ? "rod-sell-junk" : null, null));

        List<UiButton> buttons = List.of(back("main"), new UiButton("progression", "PROGRESSION",
                "main-progression", null));
        return scene("CUSTOM ROD", "rod", profile, cards, UiLayoutKind.GRID, buttons,
                "Look at a card for more", true);
    }

    private static UiScene progression(OpenFishPlugin plugin, Player player) {
        plugin.rods().reconcileCustomRod(player);
        CustomRodView rod = plugin.rods().getCustomRod(player);
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        UiProfile profile = profile(plugin, player, player.getName(), null);
        RodRank rank = RodRank.forLevel(rod.level(), rod.maxLevel());
        int level = rod.level();
        int maxLevel = rod.maxLevel();
        List<UiEntry> cards = new ArrayList<>();

        cards.add(entry("levels", "LEVEL PROGRESS", level + "/" + maxLevel + " " + rod.prestigeStars(),
                rank.displayName(), "Ranks, names and enchant points unlocked on the climb.",
                Material.EXPERIENCE_BOTTLE, "#5EEAD4", null, null));
        List<String> unlocks = new ArrayList<>();
        unlocks.add("lore " + plugin.config().rodLoreLevel());
        unlocks.add("name " + plugin.config().rodNameLevel());
        if (plugin.rods().abyssalAvailable()) {
            unlocks.add("abyssal " + plugin.rods().abyssalUnlockLevel());
        }
        cards.add(entry("unlocks", "LEVEL UNLOCKS", level >= Math.min(maxLevel, plugin.config().rodNameLevel())
                        ? "Unlocked" : "Next at " + Math.min(maxLevel, plugin.config().rodNameLevel()),
                String.join(" \u00b7 ", unlocks), "Custom lore, name, enchant points and abyssal bait.",
                Material.NAME_TAG, "#E6F4F3", null, null));
        int nextRank = RodRank.nextLevel(level, maxLevel);
        cards.add(entry("ranks", "RANKS", rank.displayName(),
                nextRank > 0 ? "next at level " + nextRank : "top rank reached",
                "Each rank pays " + Fmt.coins(plugin.config().rodRankRewardCoins()) + ".",
                Material.GOLDEN_APPLE, rankTone(rank), null, null));
        cards.add(entry("points", "ENCHANT POINTS", rod.enchantPointsAvailable() + " free",
                rod.enchantPointsUsed() + "/" + rod.enchantPoints() + " spent",
                "One point every " + plugin.config().rodEnchantPointEvery() + " rod levels.",
                Material.AMETHYST_SHARD, rod.enchantPointsAvailable() > 0 ? "#99F6E4" : "#5EEAD4",
                "main-rod", null));
        cards.add(entry("enchants", "FISHING ENCHANTS",
                rod.lureLevel() + " \u00b7 " + rod.luckLevel() + " \u00b7 " + rod.weightLevel(),
                "lure \u00b7 luck \u00b7 weight",
                "Lure, Luck of the Sea, Weight and Multi-Hook.", Material.ENCHANTED_BOOK,
                "#5EEAD4", "main-rod", null));
        boolean prestigeReady = level >= maxLevel && plugin.rods().maxPrestige() > 0
                && rod.prestige() < plugin.rods().maxPrestige();
        cards.add(entry("prestige", "PRESTIGE", rod.prestige() + "/" + plugin.rods().maxPrestige(),
                prestigeReady ? "READY NOW" : "at max level",
                "Resets XP, enchants and coins for permanent bonuses.",
                Material.FIREWORK_ROCKET, prestigeReady ? "#FFD98A" : "#8AA6AA", null, null));
        int bait = stats.baitLevel();
        cards.add(entry("bait", "BAIT", bait + "/" + Bait.MAX_LEVEL,
                "tiers 1-" + Bait.maxFishTier(bait),
                "Unlock higher fish tiers up to 15.", Material.TROPICAL_FISH, "#99F6E4",
                "main-rod", null));
        boolean abyss = plugin.rods().abyssalAvailable()
                && level >= plugin.rods().abyssalUnlockLevel();
        cards.add(entry("abyss", "ABYSSAL DEPTHS", abyss ? "Unlocked" : "Locked",
                "level " + plugin.rods().abyssalUnlockLevel(),
                "Opens fish tiers 11-15 with abyssal bait.", Material.HEART_OF_THE_SEA,
                abyss ? "#5EEAD4" : "#8AA6AA", null, null));
        int unique = plugin.collection().uniqueCount(stats);
        int total = plugin.collection().totalSpecies();
        cards.add(entry("log", "FISHING LOG", unique + "/" + total,
                (total == 0 ? 0 : Math.round(100.0 * unique / total)) + "%",
                "Every species you have discovered.", Material.WRITTEN_BOOK, "#99F6E4",
                "main-collection", "1"));
        return scene("PROGRESSION", "rod", profile, cards, UiLayoutKind.GRID,
                List.of(back("main"), new UiButton("rod", "OPEN ROD", "main-rod", null)),
                "Look at a card for more", true);
    }

    private static UiScene collection(OpenFishPlugin plugin, Player player, String arg) {
        int tier = 1;
        int page = 1;
        if (arg != null && !arg.isBlank()) {
            String[] parts = arg.split("\\|");
            tier = parseInt(parts[0], 1);
            if (parts.length > 1) {
                page = parseInt(parts[1], 1);
            }
        }
        int safeTier = Math.max(1, Math.min(Bait.MAX_FISH_TIER, tier));
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        UiProfile profile = profile(plugin, player, player.getName(), null);
        List<UiEntry> all = new ArrayList<>();
        for (FishSpecies species : FishSpecies.values()) {
            if (species.tier() != safeTier) {
                continue;
            }
            SpeciesRecord record = stats.speciesRecord(species.name());
            boolean caught = record != null;
            all.add(new UiEntry(species.name(), caught ? species.displayName() : "???",
                    caught ? Fmt.kg(record.bestKg()) : "Undiscovered",
                    caught ? Fmt.number(record.count()) + " caught" : "Tier " + safeTier,
                    caught ? "Best " + Fmt.kg(record.bestKg()) + " \u00b7 " + Fmt.cm(record.bestCm())
                            : "Catch one to fill this entry.",
                    species.material().name(), caught ? "#E6F4F3" : "#8AA6AA", null, null));
        }
        int pages = Math.max(1, (all.size() + GRID_PAGE - 1) / GRID_PAGE);
        int safePage = Math.max(1, Math.min(pages, page));
        List<UiEntry> shown = slice(all, safePage, GRID_PAGE);
        List<UiButton> buttons = new ArrayList<>();
        buttons.add(back("main"));
        if (safeTier > 1) {
            buttons.add(new UiButton("prev-tier", "TIER " + (safeTier - 1), "collection-page",
                    Integer.toString(safeTier - 1)));
        }
        if (safePage > 1) {
            buttons.add(new UiButton("prev", "PREV", "beta-page",
                    pageArg(BetaScreen.COLLECTION, safeTier) + "|" + (safePage - 1)));
        }
        if (safePage < pages) {
            buttons.add(new UiButton("next", "NEXT", "beta-page",
                    pageArg(BetaScreen.COLLECTION, safeTier) + "|" + (safePage + 1)));
        }
        if (safeTier < Bait.MAX_FISH_TIER) {
            buttons.add(new UiButton("next-tier", "TIER " + (safeTier + 1), "collection-page",
                    Integer.toString(safeTier + 1)));
        }
        return scene("FISHING LOG \u00b7 TIER " + safeTier, "log", profile, shown,
                UiLayoutKind.GRID, buttons,
                "Tier " + safeTier + " \u00b7 page " + safePage + "/" + pages, true);
    }

    private static UiScene achievements(OpenFishPlugin plugin, Player player, String arg) {
        plugin.achievements().check(player);
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        UiProfile profile = profile(plugin, player, player.getName(), null);
        int page = parsePage(arg, 1);
        List<UiEntry> all = new ArrayList<>();
        for (Achievement achievement : Achievement.values()) {
            boolean done = stats.hasAchievement(achievement.id());
            int progress = Math.min(plugin.achievements().progress(achievement, player, stats),
                    achievement.target());
            all.add(new UiEntry(achievement.id(), achievement.displayName(),
                    done ? "Unlocked" : progress + "/" + achievement.target(),
                    done ? "complete" : "locked",
                    achievement.description(), achievement.icon().name(),
                    done ? "#99F6E4" : "#8AA6AA", null, null));
        }
        int pages = Math.max(1, (all.size() + GRID_PAGE - 1) / GRID_PAGE);
        int safePage = Math.max(1, Math.min(pages, page));
        List<UiButton> buttons = new ArrayList<>();
        buttons.add(back("main"));
        if (safePage > 1) {
            buttons.add(new UiButton("prev", "PREV", "beta-page",
                    pageArg(BetaScreen.ACHIEVEMENTS, safePage - 1)));
        }
        if (safePage < pages) {
            buttons.add(new UiButton("next", "NEXT", "beta-page",
                    pageArg(BetaScreen.ACHIEVEMENTS, safePage + 1)));
        }
        return scene("ACHIEVEMENTS", null, profile, slice(all, safePage, GRID_PAGE),
                UiLayoutKind.GRID, buttons, "Page " + safePage + "/" + pages, true);
    }

    private static UiScene quests(OpenFishPlugin plugin, Player player) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        plugin.quests().prune(stats);
        UiProfile profile = profile(plugin, player, player.getName(), null);
        List<UiEntry> entries = new ArrayList<>();
        for (Quest quest : plugin.quests().active()) {
            int target = plugin.quests().target(quest, stats);
            int progress = plugin.quests().progressCount(stats, quest);
            boolean done = plugin.quests().progress(stats, quest).completed();
            double fraction = target <= 0 ? 0 : Math.max(0.0, Math.min(1.0, progress / (double) target));
            entries.add(new UiEntry(quest.id(), plugin.quests().description(quest, stats),
                    progress + "/" + target, (quest.weekly() ? "Weekly" : "Daily") + " contract",
                    "Reward " + Fmt.coins(plugin.quests().rewardCoins(quest, stats))
                            + " + " + Fmt.number(plugin.quests().rewardXp(quest, stats)) + " XP",
                    "CLOCK", done ? "#6EE7B7" : "#F2B544", null, null, fraction));
        }
        if (entries.isEmpty()) {
            entries.add(entry("none", "NO QUESTS", "Disabled", "check config",
                    "Quests are turned off or empty.", Material.BARRIER, null, null, null));
        }
        return scene("QUESTS", "quests", profile, entries, UiLayoutKind.LIST,
                List.of(back("main")), "Completed " + plugin.quests().completedCount(stats)
                        + "/" + plugin.quests().active().size(), true);
    }

    private static UiScene history(OpenFishPlugin plugin, Player player, String arg) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        UiProfile profile = profile(plugin, player, player.getName(), null);
        List<CatchRecord> history = stats.history();
        int page = parsePage(arg, 1);
        int pages = Math.max(1, (history.size() + LIST_PAGE - 1) / LIST_PAGE);
        int safePage = Math.max(1, Math.min(pages, page));
        List<UiEntry> entries = new ArrayList<>();
        int start = (safePage - 1) * LIST_PAGE;
        for (int index = 0; index < LIST_PAGE; index++) {
            int at = start + index;
            if (at >= history.size()) {
                break;
            }
            CatchRecord record = history.get(at);
            FishSpecies species = FishSpecies.byKey(record.speciesKey());
            entries.add(new UiEntry("catch-" + at, record.speciesName(),
                    Fmt.kg(record.weightKg()),
                    "#" + (at + 1) + " \u00b7 " + Fmt.date(record.caughtAt()),
                    "Length " + Fmt.cm(record.lengthCm()) + " \u00b7 " + record.spotName()
                            + (record.special() != null ? " \u00b7 LEGENDARY FIND" : ""),
                    species == null ? Material.COD.name() : species.material().name(),
                    "#E6F4F3", null, null));
        }
        List<UiButton> buttons = new ArrayList<>();
        buttons.add(back("stats"));
        if (safePage > 1) {
            buttons.add(new UiButton("prev", "PREV", "page-history",
                    Integer.toString(safePage - 1)));
        }
        if (safePage < pages) {
            buttons.add(new UiButton("next", "NEXT", "page-history",
                    Integer.toString(safePage + 1)));
        }
        return scene("CATCH HISTORY", null, profile, entries, UiLayoutKind.LIST, buttons,
                history.isEmpty() ? "No catches yet" : "Page " + safePage + "/" + pages, true);
    }

    private static UiScene top(OpenFishPlugin plugin, Player player, String arg) {
        String modeName = "BIGGEST";
        int page = 1;
        if (arg != null && !arg.isBlank()) {
            String[] parts = arg.split("\\|", 2);
            modeName = parts[0];
            if (parts.length > 1) {
                page = parseInt(parts[1], 1);
            }
        }
        dev.openfish.gui.GuiManager.TopMode mode =
                dev.openfish.gui.GuiManager.parseTopMode(modeName);
        UiProfile profile = profile(plugin, player, player.getName(), null);
        List<dev.openfish.stats.StatsManager.LeaderboardEntry> source =
                mode == dev.openfish.gui.GuiManager.TopMode.BIGGEST
                        ? plugin.stats().topByBiggest(plugin.config().leaderboardSize())
                        : plugin.stats().topByTotal(plugin.config().leaderboardSize());
        int pages = Math.max(1, (source.size() + LIST_PAGE - 1) / LIST_PAGE);
        int safePage = Math.max(1, Math.min(pages, page));
        List<UiEntry> entries = new ArrayList<>();
        int start = (safePage - 1) * LIST_PAGE;
        for (int index = 0; index < LIST_PAGE; index++) {
            int at = start + index;
            if (at >= source.size()) {
                break;
            }
            var leader = source.get(at);
            entries.add(new UiEntry("top-" + at, "#" + (at + 1) + " " + leader.name(),
                    leader.value(), mode == dev.openfish.gui.GuiManager.TopMode.BIGGEST
                            ? "biggest fish" : "total fish",
                    leader.detail(), Material.NAME_TAG.name(), at == 0 ? "#FFD98A" : "#E6F4F3", null, null));
        }
        List<UiButton> buttons = new ArrayList<>();
        buttons.add(back("main"));
        buttons.add(new UiButton("mode", mode == dev.openfish.gui.GuiManager.TopMode.BIGGEST
                ? "TOTAL FISH" : "BIGGEST FISH", "top-mode",
                mode == dev.openfish.gui.GuiManager.TopMode.BIGGEST ? "TOTAL" : "BIGGEST"));
        if (safePage > 1) {
            buttons.add(new UiButton("prev", "PREV", "page-top",
                    mode.name() + "|" + (safePage - 1)));
        }
        if (safePage < pages) {
            buttons.add(new UiButton("next", "NEXT", "page-top",
                    mode.name() + "|" + (safePage + 1)));
        }
        return scene("TOP FISHERS", null, profile, entries, UiLayoutKind.LIST, buttons,
                (mode == dev.openfish.gui.GuiManager.TopMode.BIGGEST ? "Biggest fish" : "Total fish")
                        + " \u00b7 page " + safePage + "/" + pages, true);
    }

    private static UiScene config(OpenFishPlugin plugin, Player player, String arg) {
        UiProfile profile = profile(plugin, player, player.getName(), null);
        int page = parsePage(arg, 1);
        List<dev.openfish.config.OpenFishConfig.Setting> settings = new ArrayList<>(plugin.config().settings());
        for (String key : plugin.config().messageKeys()) {
            dev.openfish.config.OpenFishConfig.Setting setting = plugin.config().setting(key);
            if (setting != null) {
                settings.add(setting);
            }
        }
        int pages = Math.max(1, (settings.size() + LIST_PAGE - 1) / LIST_PAGE);
        int safePage = Math.max(1, Math.min(pages, page));
        List<UiEntry> entries = new ArrayList<>();
        int start = (safePage - 1) * LIST_PAGE;
        for (int index = 0; index < LIST_PAGE; index++) {
            int at = start + index;
            if (at >= settings.size()) {
                break;
            }
            var setting = settings.get(at);
            String current = setting.current(plugin.config().raw());
            if (current == null) {
                current = "";
            }
            if (current.length() > 36) {
                current = current.substring(0, 33) + "...";
            }
            entries.add(new UiEntry("setting-" + at, setting.path(), current,
                    setting.type(), setting.description(), "PAPER", "#5EEAD4",
                    "config-copy", setting.path()));
        }
        List<UiButton> buttons = new ArrayList<>();
        buttons.add(back("main"));
        if (safePage > 1) {
            buttons.add(new UiButton("prev", "PREV", "config-page", Integer.toString(safePage - 1)));
        }
        if (safePage < pages) {
            buttons.add(new UiButton("next", "NEXT", "config-page", Integer.toString(safePage + 1)));
        }
        return scene("CONFIGURATION", null, profile, entries, UiLayoutKind.LIST, buttons,
                "Settings: " + settings.size() + " \u00b7 page " + safePage + "/" + pages, false);
    }

    private static UiScene outfit(OpenFishPlugin plugin, Player player) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        if (!plugin.outfits().unlocked(stats)) {
            return lockedOutfit(plugin, player);
        }
        OutfitColor color = OutfitColor.byIndex(stats.outfitColor());
        OutfitTrim trim = OutfitTrim.byId(stats.outfitTrim());
        OutfitMaterial material = OutfitMaterial.byId(stats.outfitMaterial());
        UiProfile profile = profile(plugin, player, player.getName(), null);
        List<UiEntry> cards = List.of(
                entry("color", "COLOR", color.displayName(),
                        plugin.outfits().unlockedColorCount(stats) + "/" + OutfitColor.values().length
                                + " unlocked", "Choose the leather color of your outfit.",
                        Material.LEATHER_CHESTPLATE, color.hex(), "outfit-colors", null),
                entry("trim", "TRIM", trim == null ? "None" : trim.displayName(),
                        stats.ownedTrims().size() + "/" + OutfitTrim.values().length + " owned",
                        "Choose a trim pattern.", Material.SMITHING_TABLE, "#5EEAD4",
                        "outfit-trims", null),
                entry("material", "MATERIAL", material == null ? "None" : material.displayName(),
                        stats.ownedMaterials().size() + "/" + OutfitMaterial.values().length + " owned",
                        "Choose the trim material.", material == null ? Material.COPPER_INGOT : material.icon(),
                        "#FFD98A", "outfit-materials", null),
                entry("get", "GET OUTFIT", "Free set", "replace lost pieces",
                        "Get any missing outfit pieces.", Material.ARMOR_STAND, "#99F6E4",
                        "outfit-get", null),
                entry("store", "OUTFIT STORE", "600 coins", "trims & materials",
                        "Buy permanent trims and materials.", Material.EMERALD, "#FFD98A",
                        "outfit-store", null));
        return scene("FISHING OUTFIT", "rod", profile, cards, UiLayoutKind.GRID,
                List.of(back("main")), "Prestige " + stats.prestige(), true);
    }

    private static UiScene lockedOutfit(OpenFishPlugin plugin, Player player) {
        UiProfile profile = profile(plugin, player, player.getName(), null);
        return scene("FISHING OUTFIT", "rod", profile,
                List.of(entry("locked", "FISHING OUTFIT", "Locked", "prestige 1",
                        "Unlocks after your first prestige.", Material.LEATHER_CHESTPLATE,
                        "#8AA6AA", null, null)),
                UiLayoutKind.GRID, List.of(back("main")), "Unlocks after your first prestige", true);
    }

    private static UiScene outfitColors(OpenFishPlugin plugin, Player player) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        if (!plugin.outfits().unlocked(stats)) {
            return lockedOutfit(plugin, player);
        }
        UiProfile profile = profile(plugin, player, player.getName(), null);
        int unlocked = plugin.outfits().unlockedColorCount(stats);
        List<UiEntry> cards = new ArrayList<>();
        for (int index = 0; index < OutfitColor.values().length; index++) {
            OutfitColor color = OutfitColor.values()[index];
            boolean open = index < unlocked;
            boolean selected = stats.outfitColor() == index;
            cards.add(entry("color-" + index, color.displayName(),
                    selected ? "Selected" : open ? "Click to wear" : "Prestige " + color.unlockPrestige(),
                    open ? "unlocked" : "locked", "Fishing outfit color.",
                    Material.LEATHER_CHESTPLATE, color.hex(), open ? "outfit-color" : null,
                    open ? Integer.toString(index) : null));
        }
        return scene("OUTFIT COLORS", "rod", profile, cards, UiLayoutKind.GRID,
                List.of(back("outfit")), unlocked + "/" + OutfitColor.values().length + " unlocked", true);
    }

    private static UiScene outfitTrims(OpenFishPlugin plugin, Player player) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        if (!plugin.outfits().unlocked(stats)) {
            return lockedOutfit(plugin, player);
        }
        UiProfile profile = profile(plugin, player, player.getName(), null);
        List<UiEntry> cards = new ArrayList<>();
        for (OutfitTrim trim : OutfitTrim.values()) {
            boolean owned = stats.ownsTrim(trim.id());
            boolean selected = trim.id().equals(stats.outfitTrim());
            cards.add(entry("trim-" + trim.id(), trim.displayName(),
                    selected ? "Selected" : owned ? "Owned" : Fmt.compactCoins(trim.price()) + " coins",
                    owned ? "click to wear" : "buy in store", "Fishing outfit trim pattern.",
                    Material.SMITHING_TABLE, owned ? "#5EEAD4" : "#8AA6AA",
                    owned ? "outfit-trim" : null, owned ? trim.id() : null));
        }
        cards.add(entry("trim-none", "NO TRIM", stats.outfitTrim().isBlank() ? "Selected" : "Remove",
                "no pattern", "Wear the outfit without a trim.", Material.BARRIER, "#8AA6AA",
                "outfit-trim", "none"));
        return scene("OUTFIT TRIMS", "rod", profile, cards, UiLayoutKind.GRID,
                List.of(back("outfit")), stats.ownedTrims().size() + "/"
                        + OutfitTrim.values().length + " owned", true);
    }

    private static UiScene outfitMaterials(OpenFishPlugin plugin, Player player) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        if (!plugin.outfits().unlocked(stats)) {
            return lockedOutfit(plugin, player);
        }
        UiProfile profile = profile(plugin, player, player.getName(), null);
        List<UiEntry> cards = new ArrayList<>();
        for (OutfitMaterial material : OutfitMaterial.values()) {
            boolean owned = stats.ownsMaterial(material.id());
            boolean selected = material.id().equals(stats.outfitMaterial());
            cards.add(entry("material-" + material.id(), material.displayName(),
                    selected ? "Selected" : owned ? "Owned" : Fmt.compactCoins(material.price()) + " coins",
                    owned ? "click to wear" : "buy in store", "Fishing outfit trim material.",
                    material.icon(), owned ? "#FFD98A" : "#8AA6AA",
                    owned ? "outfit-material" : null, owned ? material.id() : null));
        }
        cards.add(entry("material-none", "NO MATERIAL", stats.outfitMaterial().isBlank()
                        ? "Selected" : "Remove", "no material", "Clear the selected trim material.",
                Material.BARRIER, "#8AA6AA", "outfit-material", "none"));
        return scene("OUTFIT MATERIALS", "rod", profile, cards, UiLayoutKind.GRID,
                List.of(back("outfit")), stats.ownedMaterials().size() + "/"
                        + OutfitMaterial.values().length + " owned", true);
    }

    private static UiScene outfitStore(OpenFishPlugin plugin, Player player, String arg) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        if (!plugin.outfits().unlocked(stats)) {
            return lockedOutfit(plugin, player);
        }
        UiProfile profile = profile(plugin, player, player.getName(), null);
        List<UiEntry> cards = new ArrayList<>();
        for (OutfitTrim trim : OutfitTrim.values()) {
            boolean owned = stats.ownsTrim(trim.id());
            cards.add(entry("trim-" + trim.id(), trim.displayName() + " TRIM",
                    owned ? "Owned" : Fmt.compactCoins(trim.price()) + " coins",
                    owned ? "already owned" : "click to buy", "Permanent outfit trim pattern.",
                    Material.SMITHING_TABLE, owned ? "#99F6E4" : "#5EEAD4",
                    owned ? null : "outfit-buy-trim", owned ? null : trim.id()));
        }
        for (OutfitMaterial material : OutfitMaterial.values()) {
            boolean owned = stats.ownsMaterial(material.id());
            cards.add(entry("material-" + material.id(), material.displayName() + " MATERIAL",
                    owned ? "Owned" : Fmt.compactCoins(material.price()) + " coins",
                    owned ? "already owned" : "click to buy", "Permanent outfit trim material.",
                    material.icon(), owned ? "#99F6E4" : "#FFD98A",
                    owned ? null : "outfit-buy-material", owned ? null : material.id()));
        }
        int page = parsePage(arg, 1);
        int pages = Math.max(1, (cards.size() + GRID_PAGE - 1) / GRID_PAGE);
        int safePage = Math.max(1, Math.min(pages, page));
        List<UiButton> buttons = new ArrayList<>();
        buttons.add(back("outfit"));
        if (safePage > 1) {
            buttons.add(new UiButton("prev", "PREV", "beta-page",
                    pageArg(BetaScreen.OUTFIT_STORE, safePage - 1)));
        }
        if (safePage < pages) {
            buttons.add(new UiButton("next", "NEXT", "beta-page",
                    pageArg(BetaScreen.OUTFIT_STORE, safePage + 1)));
        }
        return scene("OUTFIT STORE", "rod", profile, slice(cards, safePage, GRID_PAGE),
                UiLayoutKind.GRID, buttons,
                Fmt.coins(stats.coins()) + " \u00b7 page " + safePage + "/" + pages, true);
    }

    private static UiScene spots(OpenFishPlugin plugin, Player player, String arg) {
        if (!player.hasPermission("openfish.admin")) {
            return scene("FISHING SPOTS", null, profile(plugin, player, player.getName(), null),
                    List.of(entry("denied", "NO PERMISSION", "Locked", "admin only",
                            "You do not have permission to manage spots.", Material.BARRIER,
                            null, null, null)), UiLayoutKind.GRID, List.of(back("main")),
                    "Admin only", false);
        }
        List<Spot> spots = new ArrayList<>(plugin.spots().all());
        int page = parsePage(arg, 1);
        int pages = Math.max(1, (spots.size() + GRID_PAGE - 1) / GRID_PAGE);
        int safePage = Math.max(1, Math.min(pages, page));
        List<UiEntry> entries = new ArrayList<>();
        int start = (safePage - 1) * GRID_PAGE;
        for (int index = 0; index < GRID_PAGE; index++) {
            int at = start + index;
            if (at >= spots.size()) {
                break;
            }
            Spot spot = spots.get(at);
            entries.add(new UiEntry("spot-" + spot.id(), spot.name(),
                    "Lv " + spot.level() + " \u00b7 " + Spot.qualityLabel(spot.quality()),
                    (spot.enabled() ? "Enabled" : "Disabled") + " \u00b7 " + Fmt.number(spot.volume()) + " blocks",
                    "World " + spot.worldName() + " \u00b7 " + spot.dimensions()
                            + " \u00b7 by " + spot.createdByName()
                            + "\nLeft-click to teleport \u00b7 right-click to manage",
                    spot.enabled() ? Material.WATER_BUCKET.name() : Material.BUCKET.name(),
                    Spot.qualityColor(spot.quality()), "spot", spot.id()));
        }
        if (entries.isEmpty()) {
            entries.add(entry("none", "NO SPOTS YET", "None", "use /openfish create",
                    "Create a spot while standing in water.", Material.BARRIER, null, null, null));
        }
        List<UiButton> buttons = new ArrayList<>();
        buttons.add(back("main"));
        if (safePage > 1) {
            buttons.add(new UiButton("prev", "PREV", "page-spots", Integer.toString(safePage - 1)));
        }
        if (safePage < pages) {
            buttons.add(new UiButton("next", "NEXT", "page-spots", Integer.toString(safePage + 1)));
        }
        return scene("FISHING SPOTS", null, profile(plugin, player, player.getName(), null),
                entries, UiLayoutKind.GRID, buttons,
                spots.size() + " spots \u00b7 page " + safePage + "/" + pages, false);
    }

    private static UiScene spot(OpenFishPlugin plugin, Player player, String arg) {
        Spot spot = plugin.spots().find(arg);
        if (spot == null) {
            return spots(plugin, player, "1");
        }
        UiProfile profile = profile(plugin, player, player.getName(), null);
        List<UiEntry> cards = List.of(
                entry("teleport", "TELEPORT", "Go", spot.worldName(),
                        "Travel to this fishing spot.", Material.ENDER_PEARL, "#5EEAD4",
                        "spot-tp", spot.id()),
                entry("toggle", spot.enabled() ? "DISABLE SPOT" : "ENABLE SPOT",
                        spot.enabled() ? "Enabled" : "Disabled", "click to toggle",
                        "Disabled spots do not count for fishing catches.",
                        spot.enabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                        spot.enabled() ? "#99F6E4" : "#8AA6AA", "spot-toggle", spot.id()),
                entry("level-down", "LEVEL -1", "Level " + spot.level(),
                        "1.." + Spot.MAX_LEVEL, "Lower the spot level by one.", Material.RED_DYE,
                        "#F87171", "spot-level-down", spot.id()),
                entry("level", "SPOT LEVEL", spot.level() + "/" + Spot.MAX_LEVEL,
                        "click to type", "Highest fish tier this spot can yield.", Material.EXPERIENCE_BOTTLE,
                        "#5EEAD4", "spot-set-level", spot.id()),
                entry("level-up", "LEVEL +1", "Level " + spot.level(),
                        "1.." + Spot.MAX_LEVEL, "Raise the spot level by one.", Material.LIME_DYE,
                        "#99F6E4", "spot-level-up", spot.id()),
                entry("quality-down", "QUALITY -5", "Quality " + spot.quality(),
                        "0.." + Spot.MAX_QUALITY, "Lower spot quality by five.", Material.RED_DYE,
                        "#F87171", "spot-quality-down", spot.id()),
                entry("quality", "SPOT QUALITY", Spot.qualityLabel(spot.quality()) + " " + spot.quality(),
                        "click to type", "Better quality gives bigger catches and more XP.",
                        Material.HEART_OF_THE_SEA, Spot.qualityColor(spot.quality()), "spot-set-quality", spot.id()),
                entry("quality-up", "QUALITY +5", "Quality " + spot.quality(),
                        "0.." + Spot.MAX_QUALITY, "Raise spot quality by five.", Material.LIME_DYE,
                        "#99F6E4", "spot-quality-up", spot.id()),
                entry("delete", "DELETE SPOT", "Delete", "cannot be undone",
                        "Permanently remove this spot.", Material.BARRIER, "#F87171",
                        "spot-delete", spot.id()));
        return scene(spot.name(), null, profile, cards, UiLayoutKind.GRID,
                List.of(back("spots")), "ID " + spot.id() + " \u00b7 " + spot.dimensions()
                        + " \u00b7 " + Fmt.number(spot.volume()) + " blocks", false);
    }

    private static UiScene confirmDelete(OpenFishPlugin plugin, Player player, String arg) {
        Spot spot = plugin.spots().find(arg);
        if (spot == null) {
            return spots(plugin, player, "1");
        }
        UiProfile profile = profile(plugin, player, player.getName(), null);
        List<UiEntry> cards = List.of(
                entry("keep", "KEEP SPOT", "Cancel", "return to spot",
                        "Keep this fishing spot.", Material.LIME_CONCRETE, "#99F6E4",
                        "cancel-delete", spot.id()),
                entry("delete", "DELETE FOREVER", "Confirm", "cannot be undone",
                        "Permanently remove " + spot.name() + " and its water.", Material.RED_CONCRETE,
                        "#F87171", "confirm-delete", spot.id()));
        return scene("DELETE " + spot.name() + "?", null, profile, cards, UiLayoutKind.GRID,
                List.of(back("spot:" + spot.id())), "This cannot be undone", false);
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private static <T> List<T> slice(List<T> list, int page, int size) {
        int start = (page - 1) * size;
        if (start >= list.size()) {
            return List.of();
        }
        return List.copyOf(list.subList(start, Math.min(list.size(), start + size)));
    }
}
