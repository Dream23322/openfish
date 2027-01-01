package dev.openfish.gui;

import dev.openfish.OpenFishPlugin;
import dev.openfish.achievements.Achievement;
import dev.openfish.api.CustomRodView;
import dev.openfish.beta.BetaScreen;
import dev.openfish.collection.SizeMilestone;
import dev.openfish.config.OpenFishConfig;
import dev.openfish.fishing.Bait;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.outfit.OutfitColor;
import dev.openfish.outfit.OutfitMaterial;
import dev.openfish.outfit.OutfitTrim;
import dev.openfish.quest.Quest;
import dev.openfish.quest.QuestManager;
import dev.openfish.quest.QuestType;
import dev.openfish.rod.RodManager;
import dev.openfish.rod.RodRank;
import dev.openfish.spot.Spot;
import dev.openfish.stats.CatchRecord;
import dev.openfish.stats.PlayerStats;
import dev.openfish.stats.SpeciesRecord;
import dev.openfish.stats.StatsManager;
import dev.openfish.util.Fmt;
import dev.openfish.util.Text;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class GuiManager {
    private static final int PAGE_SIZE = 28;
    static final int QUALITY_STEP = 5;
    private static final int[] CONTENT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };
    private static final int[] OUTFIT_TRIM_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23
    };
    private static final int[] OUTFIT_MATERIAL_SLOTS = {
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40
    };

    private final OpenFishPlugin plugin;
    private final ItemBuilder items;
    private final NamespacedKey actionKey;
    private final NamespacedKey argKey;

    public GuiManager(OpenFishPlugin plugin) {
        this.plugin = plugin;
        this.actionKey = new NamespacedKey(plugin, "gui-action");
        this.argKey = new NamespacedKey(plugin, "gui-arg");
        this.items = new ItemBuilder(actionKey, argKey);
    }

    public NamespacedKey actionKey() {
        return actionKey;
    }

    public NamespacedKey argKey() {
        return argKey;
    }

    /** Routes to the beta in-world panel when enabled, otherwise to a chest menu. */
    private void route(Player player, BetaScreen screen, String arg) {
        if (plugin.betaUi() != null && plugin.betaUi().tryOpen(player, screen, arg)) {
            return;
        }
        openChest(player, screen, arg);
    }

    /** Opens the classic chest version of a screen, ignoring the beta UI setting. */
    public void openChest(Player player, BetaScreen screen, String arg) {
        switch (screen) {
            case MAIN -> openChestMain(player);
            case ROD -> openChestRod(player);
            case PROGRESSION -> openChestProgression(player);
            case SPOTS -> openChestSpots(player, intArg(arg, 1));
            case SPOT -> openChestSpot(player, arg == null ? "" : arg);
            case STATS -> openChestStats(player, statsArg(player, arg));
            case COLLECTION -> openChestCollection(player, intArg(arg, 1));
            case ACHIEVEMENTS -> openChestAchievements(player);
            case QUESTS -> openChestQuests(player);
            case HISTORY -> openChestHistory(player, intArg(arg, 1));
            case TOP -> {
                String value = arg == null ? "" : arg;
                String[] parts = value.split("\\|", 2);
                TopMode mode = parseTopMode(parts.length > 0 ? parts[0] : "BIGGEST");
                openChestTop(player, mode, parts.length > 1 ? intArg(parts[1], 1) : 1);
            }
            case CONFIG -> openChestConfig(player, intArg(arg, 1));
            case OUTFIT -> openChestOutfit(player);
            case OUTFIT_COLORS -> openChestOutfitColors(player);
            case OUTFIT_TRIMS -> openChestOutfitTrims(player);
            case OUTFIT_MATERIALS -> openChestOutfitMaterials(player);
            case OUTFIT_STORE -> openChestOutfitStore(player);
            case CONFIRM_DELETE -> openChestConfirmDelete(player, arg == null ? "" : arg);
        }
    }

    /** Closes whichever OpenFish surface the player currently has open. */
    public void closeSurface(Player player) {
        if (plugin.betaUi() != null) {
            plugin.betaUi().close(player);
        }
        player.closeInventory();
    }

    private PlayerStats statsArg(Player player, String arg) {
        try {
            PlayerStats target = plugin.stats().get(java.util.UUID.fromString(arg));
            if (target != null) {
                return target;
            }
        } catch (RuntimeException ignored) {
            // not a uuid: fall back to the viewer
        }
        return plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
    }

    private static int intArg(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        String part = value;
        int bar = part.indexOf('|');
        if (bar >= 0) {
            part = part.substring(0, bar);
        }
        try {
            return Integer.parseInt(part.trim());
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private Inventory base(GuiHolder holder, int size, String title) {
        Inventory inventory = Bukkit.createInventory(holder, size, Text.parse(title));
        holder.setInventory(inventory);
        ItemStack black = items.filler(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack gray = items.filler(Material.GRAY_STAINED_GLASS_PANE);
        for (int index = 0; index < size; index++) {
            inventory.setItem(index, gray);
        }
        for (int index = 0; index < 9; index++) {
            inventory.setItem(index, black);
            inventory.setItem(size - 9 + index, black);
        }
        for (int index = 0; index < size; index += 9) {
            inventory.setItem(index, black);
            inventory.setItem(index + 8, black);
        }
        return inventory;
    }

    private void titleAndClose(Inventory inventory, int size) {
        int slot = size == 54 ? 49 : 26;
        inventory.setItem(slot, items.build(Material.BARRIER, "<red><bold>Close</bold></red>",
                List.of("<gray>Close this menu."), "close", null, false));
    }

    /**
     * Closes every menu whose holder belongs to this plugin instance. Open
     * inventories keep their holder through the view, so a plugin reload must
     * not leave them pointing at a discarded classloader.
     */
    public void closeOpenMenus() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            // A player can be in a transient view with no top inventory (for
            // example while logging in), and this also runs on disable.
            InventoryView view = player.getOpenInventory();
            Inventory top = view == null ? null : view.getTopInventory();
            if (top != null && top.getHolder() instanceof GuiHolder) {
                player.closeInventory();
            }
        }
    }

    public void openMain(Player player) {
        route(player, BetaScreen.MAIN, "");
    }

    private void openChestMain(Player player) {
        // A config change or an external XP update can leave the stored budget
        // over-spent until the next sweep; repair before showing its numbers.
        plugin.rods().reconcileCustomRod(player);
        plugin.achievements().check(player);
        GuiHolder holder = new GuiHolder(GuiType.MAIN, "");
        Inventory inventory = base(holder, 54,
                "<aqua><bold>OpenFish</bold></aqua> <dark_gray>» <gray>Menu");

        int spots = plugin.spots().count();
        int volume = plugin.spots().all().stream().mapToInt(Spot::volume).sum();
        PlayerStats stats = plugin.stats().get(player.getUniqueId());
        int total = stats == null ? 0 : stats.totalFish();
        long coins = stats == null ? 0 : stats.coins();
        String best = stats == null || stats.biggest() == null
                ? "<dark_gray>—" : "<white>" + Fmt.kg(stats.biggest().weightKg());

        inventory.setItem(4, items.build(Material.FISHING_ROD,
                "<aqua><bold>OpenFish</bold></aqua>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Fishing spots: <white>" + spots,
                        "<gray>Registered water: <white>" + Fmt.number(volume) + " <gray>blocks",
                        "<gray>Your fish: <white>" + Fmt.number(total),
                        "<gray>Your best: " + best,
                        "<gray>Junk coins: <gold>" + Fmt.coins(coins),
                        "<gray>Best streak: <white>" + (stats == null ? 0 : stats.bestStreak()),
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<dark_gray>Paper 1.21.11"
                ), null, null, false));

        if (player.hasPermission("openfish.admin")) {
            inventory.setItem(19, items.build(Material.WATER_BUCKET,
                    "<aqua><bold>Fishing Spots</bold></aqua>",
                    List.of(
                            "<dark_gray><strikethrough>                          </strikethrough>",
                            "<gray>Manage the <white>" + spots + "</white> registered spots.",
                            "<gray>Teleport, inspect, set level and quality,",
                            "<gray>and remove them.",
                            "<dark_gray><strikethrough>                          </strikethrough>",
                            "<yellow>Click to open!"
                    ), "main-spots", null, false));
        }

        CustomRodView rod = plugin.rods().getCustomRod(player);
        RodRank mainRank = RodRank.forLevel(rod.level(), rod.maxLevel());
        RodManager.Unlock mainNext = plugin.rods().nextUnlock(rod.level(), rod.prestige());
        inventory.setItem(20, items.build(Material.EXPERIENCE_BOTTLE,
                "<aqua><bold>Progression Tree</bold></aqua>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Level: <white>" + rod.level() + "</white>/<white>" + rod.maxLevel()
                                + (rod.prestige() > 0 ? " <gold>" + rod.prestigeStars() : "")
                                + " <dark_gray>| <gray>Rank <" + mainRank.color() + ">"
                                + mainRank.displayName(),
                        mainNext == null
                                ? "<gold>Maximum level reached"
                                : "<gray>Next: <yellow>Level " + mainNext.level()
                                        + "</yellow> <gray>— <white>" + mainNext.label(),
                        "<gray>Levels, enchants, prestige and",
                        "<gray>bait in one tree.",
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<yellow>Click to view!"
                ), "main-progression", null, false));
        inventory.setItem(21, items.build(Material.FISHING_ROD,
                "<aqua><bold>Your Rod</bold></aqua>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Level: <white>" + rod.level() + "</white>/<white>" + rod.maxLevel()
                                + (rod.prestige() > 0 ? " <gold>" + rod.prestigeStars() : ""),
                        "<gray>XP: <aqua>" + Long.toString(rod.xp()),
                        "<gray>Enchant points: <white>" + rod.enchantPointsUsed()
                                + "</white>/<white>" + rod.enchantPoints(),
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<yellow>Click to upgrade!"
                ), "main-rod", null, false));

        PlayerStats outfitStats = stats == null
                ? plugin.stats().getOrCreate(player.getUniqueId(), player.getName()) : stats;
        boolean outfitUnlocked = plugin.outfits().unlocked(outfitStats);
        OutfitColor outfitColor = OutfitColor.byIndex(outfitStats.outfitColor());
        OutfitTrim outfitTrim = OutfitTrim.byId(outfitStats.outfitTrim());
        OutfitMaterial outfitMaterial = OutfitMaterial.byId(outfitStats.outfitMaterial());
        List<String> outfitLore = new ArrayList<>();
        outfitLore.add("<dark_gray><strikethrough>                          </strikethrough>");
        if (outfitUnlocked) {
            outfitLore.add("<gray>Color: <color:" + outfitColor.hex() + ">"
                    + outfitColor.displayName() + "</color>");
            outfitLore.add("<gray>Trim: <white>"
                    + (outfitTrim == null ? "None" : outfitTrim.displayName()));
            outfitLore.add("<gray>Material: <white>"
                    + (outfitMaterial == null ? "None" : outfitMaterial.displayName()));
            outfitLore.add("<gray>Colors unlocked: <white>"
                    + plugin.outfits().unlockedColorCount(outfitStats) + "</white>/<white>"
                    + OutfitColor.values().length);
            outfitLore.add("<dark_gray><strikethrough>                          </strikethrough>");
            outfitLore.add("<yellow>Click to edit!");
        } else {
            outfitLore.add("<gray>Unlocks after your first prestige.");
            outfitLore.add("<gray>Each prestige adds one more color.");
            outfitLore.add("<dark_gray><strikethrough>                          </strikethrough>");
            outfitLore.add("<dark_gray>Locked");
        }
        inventory.setItem(22, items.build(Material.LEATHER_CHESTPLATE,
                (outfitUnlocked ? "<color:" + outfitColor.hex() + "><bold>Fishing Outfit</bold></color>"
                        : "<dark_gray><bold>Fishing Outfit</bold>"),
                outfitLore, "main-outfit", null, false,
                meta -> {
                    if (meta instanceof LeatherArmorMeta leather) {
                        leather.setColor(outfitColor.bukkitColor());
                    }
                }));

        inventory.setItem(23, items.build(Material.COD,
                "<aqua><bold>Your Stats</bold></aqua>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Total fish: <white>" + Fmt.number(total),
                        "<gray>Biggest: " + best,
                        "<gray>Junk coins: <gold>" + Fmt.coins(coins),
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<yellow>Click to view!"
                ), "main-stats", null, false));

        inventory.setItem(24, items.build(Material.WRITTEN_BOOK,
                "<green><bold>Fishing Log</bold></green>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Every species you have discovered.",
                        "<gray>Species: <white>" + plugin.collection().uniqueCount(stats)
                                + "</white>/<white>" + plugin.collection().totalSpecies(),
                        "<gray>Personal bests, tier by tier.",
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<yellow>Click to view!"
                ), "main-collection", null, false));

        inventory.setItem(30, items.build(Material.WRITTEN_BOOK,
                "<aqua><bold>Catch History</bold></aqua>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Revisit your last catches.",
                        "<dark_gray>Keeps <white>" + plugin.config().historySize() + "</white> catches.",
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<yellow>Click to view!"
                ), "main-history", "1", false));

        inventory.setItem(25, items.build(Material.GOLDEN_HELMET,
                "<gold><bold>Top Fishers</bold></gold>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>See the biggest catches",
                        "<gray>and the busiest fishers.",
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<yellow>Click to view!"
                ), "main-top", null, false));

        int unlockedAchievements = plugin.achievements().unlockedCount(stats);
        inventory.setItem(32, items.build(Material.NETHER_STAR,
                "<gold><bold>Achievements</bold></gold>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Unlocked: <white>" + unlockedAchievements + "</white>/<white>"
                                + Achievement.values().length,
                        "<gray>Track milestones and",
                        "<gray>legendary finds.",
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<yellow>Click to view!"
                ), "main-achievements", null, false));

        if (plugin.quests().enabled()) {
            PlayerStats questStats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
            int questsDone = plugin.quests().completedCount(questStats);
            int questsTotal = plugin.quests().active(questStats).size();
            Quest nextQuest = plugin.quests().nextUnfinished(questStats);
            List<String> questLore = new ArrayList<>();
            questLore.add("<dark_gray><strikethrough>                          </strikethrough>");
            questLore.add("<gray>Completed: <white>" + questsDone + "</white>/<white>" + questsTotal);
            questLore.add("<gray>Lifetime: <white>" + questStats.questsCompleted());
            if (nextQuest != null) {
                questLore.add("<gray>Next: <white>" + plugin.quests().description(nextQuest, questStats));
                questLore.add("<gray>Progress: <white>"
                        + plugin.quests().progressCount(questStats, nextQuest) + "</white>/<white>"
                        + plugin.quests().target(nextQuest, questStats));
            } else {
                questLore.add("<green>Every quest is done!");
            }
            questLore.add("<dark_gray><strikethrough>                          </strikethrough>");
            questLore.add("<yellow>Click to view!");
            inventory.setItem(33, items.build(Material.CLOCK,
                    "<gold><bold>Fishing Quests</bold></gold>",
                    questLore, "main-quests", null, false));
        }

        if (player.hasPermission("openfish.admin")) {
            inventory.setItem(40, items.build(Material.COMPARATOR,
                    "<yellow><bold>Configuration</bold></yellow>",
                    List.of(
                            "<dark_gray><strikethrough>                          </strikethrough>",
                            "<gray>Browse every OpenFish setting.",
                            "<gray>Click an entry to copy its command.",
                            "<dark_gray><strikethrough>                          </strikethrough>",
                            "<yellow>Click to open!"
                    ), "main-config", null, false));
        }

        Inventory finalInventory = inventory;
        finalInventory.setItem(45, items.build(Material.BOOK,
                "<white><bold>Command Help</bold></white>",
                List.of("<gray>Show the OpenFish command list.", "<yellow>Click to view!"),
                "main-help", null, false));
        titleAndClose(finalInventory, 54);
        player.openInventory(finalInventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.CLICK);
    }

    /**
     * Rod progression menu shared by every player. Enchant points are spent
     * here instead of through a command, and the rename button starts the
     * chat prompt handled by {@link GuiListener}.
     */
    public void openRod(Player player) {
        route(player, BetaScreen.ROD, "");
    }

    private void openChestRod(Player player) {
        if (!plugin.rods().hasRodAccess(player)) {
            plugin.messages().send(player, "rod-nofish-denied", Map.of());
            plugin.sounds().play(player, dev.openfish.util.UiSound.ERROR);
            return;
        }
        // Make sure the points the player is about to spend are the ones their
        // level really grants, even if the periodic sweep has not run yet.
        plugin.rods().reconcileCustomRod(player);
        CustomRodView rod = plugin.rods().getCustomRod(player);
        PlayerStats rodStats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        RodRank rank = RodRank.forLevel(rod.level(), rod.maxLevel());
        boolean owned = plugin.rods().hasCustomRod(player);
        GuiHolder holder = new GuiHolder(GuiType.ROD, "");
        Inventory inventory = base(holder, 54,
                "<aqua><bold>Custom Rod</bold></aqua> <dark_gray>» <gray>Level "
                        + rod.level());

        List<String> info = new ArrayList<>();
        info.add("<dark_gray><strikethrough>                          </strikethrough>");
        String stars = rod.prestige() > 0 ? " <gold>" + rod.prestigeStars() : "";
        if (rod.level() >= rod.maxLevel()) {
            info.add("<gray>Level: <white>" + rod.level() + "</white>/<white>" + rod.maxLevel()
                    + stars + " <dark_gray>(max) <dark_gray>| <gray>Rank <" + rank.color() + ">"
                    + rank.displayName());
        } else {
            info.add("<gray>Level: <white>" + rod.level() + "</white>/<white>" + rod.maxLevel()
                    + stars + " <dark_gray>| <gray>Rank <" + rank.color() + ">" + rank.displayName());
            info.add("<gray>XP: <aqua>" + Long.toString(rod.xp()) + "</aqua><dark_gray>/</dark_gray><white>"
                    + rod.xpForNextLevel());
            info.add(progressLine(rod));
        }
        int enchantCount = plugin.rods().enchantCount(rod.prestige());
        info.add("<gray>Enchant points: <white>" + rod.enchantPointsUsed()
                + "</white>/<white>" + rod.enchantPoints() + " <dark_gray>| <gray>all "
                + (enchantCount == 4 ? "four" : "three") + " need <white>"
                + plugin.rods().maxEnchantPoints(rod.prestige()));
        if (plugin.rods().multiHookUnlocked(rod.prestige())) {
            info.add("<gray>Multi-Hook: <white>" + rodStats.multiHookLevel()
                    + "</white>/<white>" + plugin.rods().multiHookMaxLevel(rod.prestige())
                    + "</white> <dark_gray>| <gray>"
                    + Math.round(plugin.rods().multiHookChance(rodStats) * 100)
                    + "% chance for a second fish");
        }
        if (rod.prestige() > 0) {
            info.add("<gray>Prestige bonus: <green>+" + plugin.rods().prestigeEnchantPointBonus(rod.prestige())
                    + " points</green> <dark_gray>| <green>max enchant <white>"
                    + plugin.rods().maxEnchantLevel(rod.prestige()) + "</white></green>");
        }
        info.add("<gray>Species: <white>" + plugin.collection().uniqueCount(
                plugin.stats().getOrCreate(player.getUniqueId(), player.getName()))
                + "</white>/<white>" + plugin.collection().totalSpecies());
        RodManager.Unlock nextUnlock = plugin.rods().nextUnlock(rod.level(), rod.prestige());
        info.add(nextUnlock == null
                ? "<gold>Maximum level reached"
                : "<dark_gray>Next: <gray>Level <white>" + nextUnlock.level()
                        + "</white> — " + nextUnlock.label());
        if (nextUnlock == null && plugin.rods().maxPrestige() > 0
                && rod.prestige() < plugin.rods().maxPrestige()) {
            info.add("<yellow>Prestige ready: <white>/openfish prestige");
            info.add(prestigeResetWarning());
            RodManager.PrestigeEnchantGain gain = plugin.rods().nextPrestigeEnchantGain(rod.prestige());
            if (gain.points() > 0 && gain.raisesCap()) {
                info.add("<gray>Prestige gives <green>+" + gain.points()
                        + " points</green> and raises the enchant cap to <green>"
                        + gain.maxEnchantLevel() + "</green>.");
            } else if (gain.points() > 0) {
                info.add("<gray>Prestige gives <green>+" + gain.points() + " points</green>.");
            } else if (gain.raisesCap()) {
                info.add("<gray>Prestige raises the enchant cap to <green>"
                        + gain.maxEnchantLevel() + "</green>.");
            }
        }
        if (plugin.quests().enabled()) {
            PlayerStats questStats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
            int questsTotal = plugin.quests().active(questStats).size();
            info.add("<gray>Quests: <white>" + plugin.quests().completedCount(questStats)
                    + "</white>/<white>" + questsTotal + "</white> <gray>done");
            Quest nextQuest = plugin.quests().nextUnfinished(questStats);
            if (nextQuest != null) {
                info.add("<dark_gray>" + plugin.quests().description(nextQuest, questStats)
                        + " <white>" + plugin.quests().progressCount(questStats, nextQuest)
                        + "/" + plugin.quests().target(nextQuest, questStats));
            }
        }
        info.add("<gray>Name: " + (rod.customName().isBlank()
                ? "<dark_gray>—" : "<white>" + rod.customName()));
        info.add("<gray>Lure <white>" + rod.lureLevel() + "</white> <dark_gray>| <gray>Luck of the Sea <white>"
                + rod.luckLevel() + "</white> <dark_gray>| <gray>Weight <white>" + rod.weightLevel());
        info.add("<gray>Junk coins: <gold>" + Fmt.coins(plugin.rods().getCoins(player)));
        info.add("<dark_gray><strikethrough>                          </strikethrough>");
        if (!owned) {
            info.add("<yellow>You do not have a rod yet. Run <white>/openfish rod</white>.");
        } else {
            info.add("<yellow>Earn XP by catching fish inside spots.");
        }
        inventory.setItem(4, items.build(Material.FISHING_ROD,
                "<aqua><bold>Custom Fishing Rod</bold></aqua>", info, null, null, false));

        inventory.setItem(19, multiHookButton(rodStats, rod));
        int lureTuningPercent = plugin.rods().lureTuningPercent(rod.lureLevel(), rodStats.currentStreak());
        inventory.setItem(20, enchantButton("Lure",
                "Faster bites. Slowly tunes RNG on streaks: better fish, catches and fewer junk.",
                rod.lureLevel(), rod, "rod-enchant", "lure",
                List.of("<gray>Streak tuning: <aqua>" + lureTuningPercent
                        + "%</aqua> <dark_gray>(streak <white>" + rodStats.currentStreak()
                        + "</white>)")));
        inventory.setItem(21, enchantButton("Weight",
                "Each level: +1% junk value; sneaking: +1 percentage point junk chance per level.",
                rod.weightLevel(), rod, "rod-enchant", "weight", List.of()));
        inventory.setItem(22, enchantButton("Luck of the Sea",
                "Improves size and catch quality. Raises minimum catch XP.",
                rod.luckLevel(), rod, "rod-enchant", "luck",
                List.of("<gray>Minimum catch XP: <aqua>"
                        + plugin.rods().minimumCatchXp(rod.luckLevel()))));

        int baitLevel = plugin.rods().baitLevel(player);
        boolean baitMaxed = baitLevel >= Bait.MAX_LEVEL;
        int currentRodLevel = plugin.rods().getRodLevel(player);
        int abyssalLevel = plugin.rods().abyssalUnlockLevel();
        boolean baitLocked = !baitMaxed && Bait.needsAbyssalUnlock(baitLevel)
                && currentRodLevel < abyssalLevel;
        long baitCost = plugin.rods().baitUpgradeCost(baitLevel);
        List<String> bait = new ArrayList<>();
        bait.add("<dark_gray><strikethrough>                          </strikethrough>");
        bait.add("<gray>Each upgrade unlocks two more fish tiers, up to 15.");
        bait.add("<gray>Bait: <white>" + baitLevel + "</white>/<white>" + Bait.MAX_LEVEL
                + (baitLevel >= Bait.ABYSSAL_BAIT_LEVEL ? " <dark_aqua>(abyssal)" : ""));
        bait.add("<gray>Now catches: <white>tiers 1-" + Bait.maxFishTier(baitLevel));
        if (baitMaxed) {
            bait.add("<red>Bait is fully upgraded.");
        } else if (baitLocked) {
            bait.add("<dark_aqua>Abyssal bait unlocks at level <white>" + abyssalLevel + "</white>.");
            bait.add("<gray>Your level: <white>" + currentRodLevel);
        } else {
            bait.add("<gray>Next: <white>tiers 1-" + Bait.maxFishTier(baitLevel + 1));
            bait.add("<gray>Cost: <gold>" + Fmt.coins(baitCost));
            bait.add("<gray>Your coins: <gold>" + Fmt.coins(plugin.rods().getCoins(player)));
            bait.add(plugin.rods().getCoins(player) >= baitCost
                    ? "<yellow>Click to upgrade!" : "<red>Not enough junk coins yet.");
        }
        inventory.setItem(23, items.build(Material.SLIME_BALL,
                "<green><bold>Bait</bold></green> <gray>» <white>" + baitLevel + "/" + Bait.MAX_LEVEL,
                bait, "rod-bait", null, !baitMaxed && !baitLocked));

        int level = plugin.rods().getRodLevel(player);
        boolean canRename = level >= plugin.config().rodNameLevel()
                && plugin.rods().hasFeature(player, "name");
        List<String> rename = new ArrayList<>();
        rename.add("<dark_gray><strikethrough>                          </strikethrough>");
        rename.add("<gray>Current: " + (rod.customName().isBlank()
                ? "<dark_gray>—" : "<white>" + rod.customName()));
        if (canRename) {
            rename.add("<gray>Names may use letters, numbers,");
            rename.add("<gray>spaces, underscores and dashes.");
            rename.add("<dark_gray><strikethrough>                          </strikethrough>");
            rename.add("<yellow>Click to type a new name!");
        } else if (level < plugin.config().rodNameLevel()) {
            rename.add("<gray>Unlocks at level <white>" + plugin.config().rodNameLevel() + "</white>.");
        } else {
            rename.add("<red>You do not have permission to rename.");
        }
        inventory.setItem(24, items.build(Material.NAME_TAG,
                "<yellow><bold>Rename Rod</bold></yellow>", rename, "rod-rename", null, canRename));

        int rodLevel = plugin.rods().getRodLevel(player);
        boolean maxed = rodLevel >= rod.maxLevel();
        long cost = plugin.rods().levelCost(rodLevel);
        List<String> buy = new ArrayList<>();
        buy.add("<dark_gray><strikethrough>                          </strikethrough>");
        if (maxed) {
            buy.add("<gray>Level <white>" + rodLevel + "</white>/<white>" + rod.maxLevel()
                    + " <dark_gray>(max)");
            buy.add("<red>Your rod cannot be upgraded further.");
        } else {
            buy.add("<gray>Buy one level with junk money.");
            buy.add("<gray>Cost: <gold>" + Fmt.coins(cost));
            buy.add("<gray>Your coins: <gold>" + Fmt.coins(plugin.rods().getCoins(player)));
            buy.add("<gray>Level <white>" + rodLevel + "</white> <dark_gray>» <white>"
                    + (rodLevel + 1) + "</white>");
            buy.add("<dark_gray><strikethrough>                          </strikethrough>");
            buy.add(plugin.rods().getCoins(player) >= cost
                    ? "<yellow>Click to buy!"
                    : "<red>Not enough junk coins yet.");
        }
        inventory.setItem(30, items.build(Material.GOLD_INGOT,
                "<gold><bold>Buy Rod Level</bold></gold>", buy, "rod-buy-level", null, !maxed));

        List<String> respec = new ArrayList<>();
        respec.add("<dark_gray><strikethrough>                          </strikethrough>");
        respec.add("<gray>Frees every point spent on Lure,");
        respec.add("<gray>Luck of the Sea, Weight and Multi-Hook.");
        respec.add("<gray>Spent: <white>" + rod.enchantPointsUsed() + "</white>/<white>"
                + rod.enchantPoints());
        long respecCost = plugin.config().rodRespecCost();
        respec.add("<gray>Cost: <gold>" + Fmt.coins(respecCost));
        respec.add("<gray>Your coins: <gold>" + Fmt.coins(plugin.rods().getCoins(player)));
        respec.add("<dark_gray><strikethrough>                          </strikethrough>");
        if (rod.enchantPointsUsed() <= 0) {
            respec.add("<red>No points are spent on this rod.");
        } else if (plugin.rods().getCoins(player) < respecCost) {
            respec.add("<red>Not enough junk coins yet.");
        } else {
            respec.add("<yellow>Click twice to confirm.");
        }
        inventory.setItem(31, items.build(Material.GRINDSTONE,
                "<yellow><bold>Reset Enchant Points</bold></yellow>", respec,
                "rod-respec", null, rod.enchantPointsUsed() > 0));

        long junkValue = junkValue(player);
        inventory.setItem(32, items.build(Material.COMPASS,
                "<gold><bold>Sell Junk</bold></gold>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Sell every piece of junk you carry.",
                        "<gray>Value: <gold>" + Fmt.coins(junkValue),
                        "<dark_gray>Junk also sells itself when it",
                        "<dark_gray>leaves your inventory.",
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        junkValue > 0 ? "<yellow>Click to sell!" : "<red>You are not carrying any junk."
                ), "rod-sell-junk", null, junkValue > 0));

        inventory.setItem(45, items.build(Material.ARROW,
                "<white><bold>Back</bold></white>",
                List.of("<gray>Return to the OpenFish menu."),
                "back", "main", false));
        titleAndClose(inventory, 54);
        player.openInventory(inventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.CLICK);
    }

    private ItemStack enchantButton(String name, String description, int currentLevel,
                                    CustomRodView rod, String action, String arg,
                                    List<String> extraLore) {
        int available = rod.enchantPointsAvailable();
        int max = plugin.rods().maxEnchantLevel(rod.prestige());
        boolean maxed = currentLevel >= max;
        boolean canSpend = !maxed && available > 0;
        List<String> lore = new ArrayList<>();
        lore.add("<dark_gray><strikethrough>                          </strikethrough>");
        lore.add("<gray>" + description);
        lore.add("<gray>Current: " + name + " <white>" + currentLevel + "</white>/<white>" + max);
        lore.addAll(extraLore);
        lore.add("<gray>Cost: <white>1</white> enchant point");
        lore.add("<gray>Available: <white>" + available);
        lore.add("<dark_gray><strikethrough>                          </strikethrough>");
        RodManager.PrestigeEnchantGain nextPrestige = plugin.rods().nextPrestigeEnchantGain(rod.prestige());
        if (maxed) {
            lore.add("<red>Already at maximum level.");
            if (nextPrestige.raisesCap()) {
                lore.add("<gray>Prestige raises the cap to <white>"
                        + nextPrestige.maxEnchantLevel() + "</white>.");
            }
        } else if (available <= 0) {
            lore.add("<red>No enchant points available.");
            lore.add("<gray>One point every <white>" + plugin.config().rodEnchantPointEvery()
                    + "</white> rod levels.");
            if (nextPrestige.points() > 0) {
                lore.add("<gray>The next prestige grants <green>+" + nextPrestige.points()
                        + " points</green>.");
            }
        } else {
            lore.add("<yellow>Click to upgrade!");
        }
        return items.build(Material.ENCHANTED_BOOK,
                "<aqua><bold>" + name + "</bold></aqua> <gray>» <white>" + currentLevel + "/" + max,
                lore, action, arg, canSpend);
    }

    private ItemStack multiHookButton(PlayerStats stats, CustomRodView rod) {
        if (!plugin.rods().multiHookUnlocked(rod.prestige())) {
            return items.build(Material.BARRIER,
                    "<dark_gray><bold>Multi-Hook</bold>",
                    List.of(
                            "<dark_gray><strikethrough>                          </strikethrough>",
                            "<gray>Unlocks after your first prestige.",
                            "<gray>Each level adds a chance for a second fish.",
                            "<dark_gray><strikethrough>                          </strikethrough>",
                            "<dark_gray>Locked"
                    ), null, null, false);
        }
        int max = plugin.rods().multiHookMaxLevel(rod.prestige());
        int current = stats.multiHookLevel();
        int available = rod.enchantPointsAvailable();
        boolean maxed = current >= max;
        boolean canSpend = !maxed && available > 0;
        List<String> lore = new ArrayList<>();
        lore.add("<dark_gray><strikethrough>                          </strikethrough>");
        lore.add("<gray>Each level adds <white>"
                + Math.round(plugin.config().rodMultiHookChancePerLevel() * 100)
                + "%</white> chance for a second fish.");
        lore.add("<gray>Current: <white>" + current + "</white>/<white>" + max);
        lore.add("<gray>Chance: <white>"
                + Math.round(plugin.rods().multiHookChance(current) * 100) + "%");
        lore.add("<gray>Cost: <white>1</white> enchant point");
        lore.add("<gray>Available: <white>" + available);
        lore.add("<dark_gray><strikethrough>                          </strikethrough>");
        if (maxed) {
            lore.add("<red>Already at maximum level.");
            int nextMax = plugin.rods().multiHookMaxLevel(rod.prestige() + 1);
            if (nextMax > max) {
                lore.add("<gray>Prestige raises the cap to <white>" + nextMax + "</white>.");
            }
        } else if (available <= 0) {
            lore.add("<red>No enchant points available.");
            RodManager.PrestigeEnchantGain nextPrestige =
                    plugin.rods().nextPrestigeEnchantGain(rod.prestige());
            if (nextPrestige.points() > 0) {
                lore.add("<gray>The next prestige grants <green>+" + nextPrestige.points()
                        + " points</green>.");
            }
        } else {
            lore.add("<yellow>Click to upgrade!");
        }
        return items.build(Material.TRIDENT,
                "<aqua><bold>Multi-Hook</bold></aqua> <gray>» <white>" + current + "/" + max,
                lore, "rod-enchant", "multi", canSpend);
    }

    public void openSpots(Player player, int page) {
        route(player, BetaScreen.SPOTS, Integer.toString(page));
    }

    private void openChestSpots(Player player, int page) {
        List<Spot> spots = new ArrayList<>(plugin.spots().all());
        int pages = Math.max(1, (spots.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int safePage = Math.max(1, Math.min(pages, page));
        GuiHolder holder = new GuiHolder(GuiType.SPOTS, Integer.toString(safePage));
        Inventory inventory = base(holder, 54,
                "<aqua><bold>Fishing Spots</bold></aqua> <dark_gray>» <gray>" + safePage + "/" + pages);

        inventory.setItem(4, items.build(Material.WATER_BUCKET,
                "<aqua><bold>Fishing Spots</bold></aqua>",
                List.of(
                        "<gray>Registered spots: <white>" + spots.size(),
                        "<gray>Left-click: <white>teleport",
                        "<gray>Right-click: <white>manage",
                        "<gray>Shift-right-click: <red>delete",
                        "<dark_gray>Page " + safePage + "/" + pages
                ), null, null, false));

        int start = (safePage - 1) * PAGE_SIZE;
        for (int index = 0; index < PAGE_SIZE; index++) {
            int spotIndex = start + index;
            if (spotIndex >= spots.size()) {
                break;
            }
            Spot spot = spots.get(spotIndex);
            String status = spot.enabled() ? "<green>Enabled" : "<red>Disabled";
            inventory.setItem(CONTENT_SLOTS[index], items.build(
                    spot.enabled() ? Material.WATER_BUCKET : Material.BUCKET,
                    "<aqua><bold>" + spot.name() + "</bold></aqua> <dark_gray>#" + spot.id(),
                    List.of(
                            "<dark_gray><strikethrough>                          </strikethrough>",
                            "<gray>World: <white>" + spot.worldName(),
                            "<gray>Volume: <white>" + Fmt.number(spot.volume()) + " <gray>blocks",
                            "<gray>Size: <white>" + spot.dimensions(),
                            "<gray>Level: <white>" + spot.level() + "</white>/<white>" + Spot.MAX_LEVEL
                                    + " <dark_gray>(fish tiers 1-" + spot.level() + ")",
                            "<gray>Quality: <color:" + Spot.qualityColor(spot.quality()) + "><bold>"
                                    + Spot.qualityLabel(spot.quality()) + "</bold></color> <dark_gray>("
                                    + spot.quality() + "/100)",
                            "<gray>Status: " + status,
                            "<gray>Created by: <white>" + spot.createdByName(),
                            "<dark_gray><strikethrough>                          </strikethrough>",
                            "<yellow>Left-click <gray>to teleport",
                            "<yellow>Right-click <gray>to manage",
                            "<red>Shift-right-click <gray>to delete"
                    ), "spot", spot.id(), false));
        }

        if (spots.isEmpty()) {
            inventory.setItem(22, items.build(Material.BARRIER,
                    "<red><bold>No Spots Yet</bold></red>",
                    List.of("<gray>Use <white>/openfish create</white>", "<gray>while standing in water."),
                    null, null, false));
        }

        if (safePage > 1) {
            inventory.setItem(48, items.build(Material.ARROW,
                    "<green><bold>Previous Page</bold></green>",
                    List.of("<gray>Go to page <white>" + (safePage - 1) + "</white>."),
                    "page-spots", Integer.toString(safePage - 1), false));
        }
        if (safePage < pages) {
            inventory.setItem(50, items.build(Material.ARROW,
                    "<green><bold>Next Page</bold></green>",
                    List.of("<gray>Go to page <white>" + (safePage + 1) + "</white>."),
                    "page-spots", Integer.toString(safePage + 1), false));
        }

        inventory.setItem(45, items.build(Material.ARROW,
                "<white><bold>Back</bold></white>",
                List.of("<gray>Return to the OpenFish menu."),
                "back", "main", false));
        titleAndClose(inventory, 54);
        player.openInventory(inventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.PAGE);
    }

    public void openSpot(Player player, String spotId) {
        route(player, BetaScreen.SPOT, spotId);
    }

    private void openChestSpot(Player player, String spotId) {
        Spot spot = plugin.spots().find(spotId);
        if (spot == null) {
            openSpots(player, 1);
            return;
        }
        GuiHolder holder = new GuiHolder(GuiType.SPOT, spot.id());
        Inventory inventory = base(holder, 54,
                "<aqua><bold>" + spot.name() + "</bold></aqua>");

        inventory.setItem(4, items.build(Material.WATER_BUCKET,
                "<aqua><bold>" + spot.name() + "</bold></aqua>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>ID: <white>" + spot.id(),
                        "<gray>World: <white>" + spot.worldName(),
                        "<gray>Volume: <white>" + Fmt.number(spot.volume()) + " <gray>blocks",
                        "<gray>Size: <white>" + spot.dimensions(),
                        "<gray>Level: <white>" + spot.level() + "</white>/<white>" + Spot.MAX_LEVEL
                                + " <dark_gray>(fish tiers 1-" + spot.level() + ")",
                        "<gray>Quality: <color:" + Spot.qualityColor(spot.quality()) + "><bold>"
                                + Spot.qualityLabel(spot.quality()) + "</bold></color> <dark_gray>("
                                + spot.quality() + "/100)",
                        "<gray>Status: " + (spot.enabled() ? "<green>Enabled" : "<red>Disabled"),
                        "<gray>Created by: <white>" + spot.createdByName(),
                        "<dark_gray><strikethrough>                          </strikethrough>"
                ), null, null, true));

        inventory.setItem(20, items.build(Material.ENDER_PEARL,
                "<aqua><bold>Teleport</bold></aqua>",
                List.of("<gray>Travel to this fishing spot.", "<yellow>Click to teleport!"),
                "spot-tp", spot.id(), false));

        Material toggleMaterial = spot.enabled() ? Material.LIME_DYE : Material.GRAY_DYE;
        inventory.setItem(22, items.build(toggleMaterial,
                "<yellow><bold>" + (spot.enabled() ? "Disable Spot" : "Enable Spot") + "</bold></yellow>",
                List.of("<gray>Disabled spots do not count", "<gray>for fishing catches.",
                        "<yellow>Click to toggle!"),
                "spot-toggle", spot.id(), false));

        inventory.setItem(24, items.build(Material.BARRIER,
                "<red><bold>Delete Spot</bold></red>",
                List.of("<gray>Permanently remove this spot.", "<red>This cannot be undone!"),
                "spot-delete", spot.id(), false));

        boolean canLevelDown = spot.level() > Spot.MIN_LEVEL;
        boolean canLevelUp = spot.level() < Spot.MAX_LEVEL;
        inventory.setItem(28, stepButton(Material.RED_DYE, "Level -1", "red", canLevelDown,
                "<gray>Current level: <white>" + spot.level() + "</white>/<white>" + Spot.MAX_LEVEL,
                "Click to lower by 1.", "Already at the minimum.", "spot-level-down", spot.id()));
        inventory.setItem(29, items.build(Material.EXPERIENCE_BOTTLE,
                "<aqua><bold>Spot Level</bold></aqua> <gray>» <white>" + spot.level()
                        + "/" + Spot.MAX_LEVEL,
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Sets the highest fish tier",
                        "<gray>this spot can yield. Bait also caps it;",
                        "<gray>legendary finds keep their own chance.",
                        "<gray>Current: <white>" + spot.level() + "</white>/<white>" + Spot.MAX_LEVEL,
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<yellow>Click to type an exact level.",
                        "<gray>Use the dye buttons to change it by 1."),
                "spot-set-level", spot.id(), false));
        inventory.setItem(30, stepButton(Material.LIME_DYE, "Level +1", "green", canLevelUp,
                "<gray>Current level: <white>" + spot.level() + "</white>/<white>" + Spot.MAX_LEVEL,
                "Click to raise by 1.", "Already at the maximum.", "spot-level-up", spot.id()));

        boolean canQualityDown = spot.quality() > Spot.MIN_QUALITY;
        boolean canQualityUp = spot.quality() < Spot.MAX_QUALITY;
        inventory.setItem(32, stepButton(Material.RED_DYE, "Quality -" + QUALITY_STEP, "red",
                canQualityDown,
                "<gray>Current quality: <white>" + spot.quality() + "</white>/<white>"
                        + Spot.MAX_QUALITY,
                "Click to lower by " + QUALITY_STEP + ".", "Already at the minimum.",
                "spot-quality-down", spot.id()));
        inventory.setItem(33, items.build(Material.HEART_OF_THE_SEA,
                "<aqua><bold>Spot Quality</bold></aqua> <gray>» <color:"
                        + Spot.qualityColor(spot.quality()) + "><bold>"
                        + Spot.qualityLabel(spot.quality()) + "</bold></color>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Better quality gives bigger catches",
                        "<gray>and more catch XP.",
                        "<gray>Current: <color:" + Spot.qualityColor(spot.quality()) + "><bold>"
                                + Spot.qualityLabel(spot.quality()) + "</bold></color> <dark_gray>("
                                + spot.quality() + "/" + Spot.MAX_QUALITY + ")",
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<yellow>Click to type an exact quality.",
                        "<gray>Use the dye buttons to change it by " + QUALITY_STEP + "."),
                "spot-set-quality", spot.id(), false));
        inventory.setItem(34, stepButton(Material.LIME_DYE, "Quality +" + QUALITY_STEP, "green",
                canQualityUp,
                "<gray>Current quality: <white>" + spot.quality() + "</white>/<white>"
                        + Spot.MAX_QUALITY,
                "Click to raise by " + QUALITY_STEP + ".", "Already at the maximum.",
                "spot-quality-up", spot.id()));

        inventory.setItem(45, items.build(Material.ARROW,
                "<white><bold>Back</bold></white>",
                List.of("<gray>Return to the spot list."),
                "back", "spots", false));
        titleAndClose(inventory, 54);
        player.openInventory(inventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.CLICK);
    }

    private ItemStack stepButton(Material material, String label, String color, boolean enabled,
                                 String currentLine, String enabledHint, String disabledHint,
                                 String action, String spotId) {
        String name = enabled
                ? "<" + color + "><bold>" + label + "</bold></" + color + ">"
                : "<dark_gray><bold>" + label + "</bold></dark_gray>";
        return items.build(material, name,
                List.of(currentLine, enabled ? "<yellow>" + enabledHint : "<dark_gray>" + disabledHint),
                enabled ? action : null, spotId, false);
    }

    public void openConfirmDelete(Player player, String spotId) {
        route(player, BetaScreen.CONFIRM_DELETE, spotId);
    }

    private void openChestConfirmDelete(Player player, String spotId) {
        Spot spot = plugin.spots().find(spotId);
        if (spot == null) {
            openSpots(player, 1);
            return;
        }
        GuiHolder holder = new GuiHolder(GuiType.CONFIRM_DELETE, spot.id());
        Inventory inventory = base(holder, 54,
                "<red><bold>Delete " + spot.name() + "?</bold></red>");

        inventory.setItem(4, items.build(Material.BARRIER,
                "<red><bold>Delete " + spot.name() + "?</bold></red>",
                List.of("<gray>This removes the spot and its", "<gray>registered water permanently.",
                        "<red>This cannot be undone!"),
                null, null, false));

        inventory.setItem(20, items.build(Material.LIME_CONCRETE,
                "<green><bold>Keep Spot</bold></green>",
                List.of("<gray>Cancel and return to the spot."),
                "cancel-delete", spot.id(), false));

        inventory.setItem(24, items.build(Material.RED_CONCRETE,
                "<red><bold>Delete Forever</bold></red>",
                List.of("<red>This cannot be undone!", "<yellow>Click to confirm."),
                "confirm-delete", spot.id(), false));

        inventory.setItem(45, items.build(Material.ARROW,
                "<white><bold>Back</bold></white>",
                List.of("<gray>Return to the spot."),
                "back", "spot:" + spot.id(), false));
        titleAndClose(inventory, 54);
        player.openInventory(inventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.CLICK);
    }

    private String progressLine(CustomRodView rod) {
        long start = plugin.rods().xpForLevel(rod.level(), rod.prestige());
        long next = plugin.rods().xpForLevel(Math.min(rod.maxLevel(), rod.level() + 1),
                rod.prestige());
        long earned = Math.max(0, rod.xp() - start);
        long needed = Math.max(1, next - start);
        int percent = (int) Math.round(100.0 * Math.min(1.0, earned / (double) needed));
        return "<gray>" + Fmt.bar(earned, needed, 10) + " <white>" + percent + "%";
    }

    /**
     * Progression tree: a journey card at the root branches into three paths.
     * The left path is the rod level track, the middle path covers enchant
     * points, enchants and prestige, and the right path covers bait, the
     * abyssal depths and the fishing log. Nodes are green when unlocked,
     * yellow when they are the next goal and dark gray while locked.
     */
    public void openProgression(Player player) {
        route(player, BetaScreen.PROGRESSION, "");
    }

    private void openChestProgression(Player player) {
        plugin.rods().reconcileCustomRod(player);
        CustomRodView rod = plugin.rods().getCustomRod(player);
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        int level = rod.level();
        int maxLevel = rod.maxLevel();
        int prestige = rod.prestige();
        RodRank rank = RodRank.forLevel(level, maxLevel);
        RodManager.Unlock nextUnlock = plugin.rods().nextUnlock(level, prestige);
        String divider = "<dark_gray><strikethrough>                          </strikethrough>";
        String stars = prestige > 0 ? " <gold>" + rod.prestigeStars() : "";

        GuiHolder holder = new GuiHolder(GuiType.PROGRESSION, "");
        Inventory inventory = base(holder, 54,
                "<aqua><bold>Progression Tree</bold></aqua> <dark_gray>» <gray>Level "
                        + level + (prestige > 0 ? " " + rod.prestigeStars() : ""));

        // Root: the current journey and the next goal.
        List<String> journey = new ArrayList<>();
        journey.add(divider);
        journey.add("<gray>Level: <white>" + level + "</white>/<white>" + maxLevel + stars
                + " <dark_gray>| <gray>Rank <" + rank.color() + ">" + rank.displayName());
        journey.add("<gray>Prestige: <gold>"
                + (prestige > 0 ? rod.prestigeStars() + " (" + prestige + ")" : "0")
                + "</gold><dark_gray>/</dark_gray><white>" + plugin.rods().maxPrestige());
        journey.add("<gray>Enchant points: <white>" + rod.enchantPointsUsed()
                + "</white>/<white>" + rod.enchantPoints() + "</white> <dark_gray>| <gray>Bait: <white>"
                + stats.baitLevel() + "</white>/<white>" + Bait.MAX_LEVEL);
        journey.add("<gray>Species: <white>" + plugin.collection().uniqueCount(stats)
                + "</white>/<white>" + plugin.collection().totalSpecies());
        journey.add(divider);
        if (nextUnlock != null) {
            journey.add("<gray>Next unlock: <yellow>Level " + nextUnlock.level()
                    + "</yellow> <gray>— <white>" + nextUnlock.label());
        } else if (canPrestige(rod)) {
            journey.add("<yellow>Prestige ready! <gray>Run <white>/openfish prestige</white>.");
            journey.add(prestigeResetWarning());
        } else {
            journey.add("<gold><bold>Maximum level reached</bold></gold>");
        }
        inventory.setItem(13, items.build(Material.NETHER_STAR,
                "<gold><bold>Fishing Journey</bold></gold>",
                journey, null, null, false));

        // Branch headers: the root connects to the side branches with lines.
        inventory.setItem(11, items.build(Material.FISHING_ROD,
                "<aqua><bold>Rod Levels</bold></aqua>",
                List.of(divider,
                        "<gray>Ranks, names, lore and enchant",
                        "<gray>points unlocked on the climb to",
                        "<gray>level <white>" + maxLevel + "</white>.",
                        divider,
                        "<yellow>Click to open the rod menu!"),
                "main-rod", null, false));
        inventory.setItem(12, items.filler(Material.LIGHT_BLUE_STAINED_GLASS_PANE));
        inventory.setItem(14, items.filler(Material.YELLOW_STAINED_GLASS_PANE));
        inventory.setItem(15, items.build(Material.SLIME_BALL,
                "<yellow><bold>Bait & Depths</bold></yellow>",
                List.of(divider,
                        "<gray>Bait unlocks fish tiers, from the",
                        "<gray>pond up to the abyssal depths",
                        "<gray>and the Fishing Log.",
                        divider,
                        "<yellow>Click to open the rod menu!"),
                "main-rod", null, false));

        // ---- left branch: rod levels ----------------------------------------
        int loreLevel = Math.min(maxLevel, plugin.config().rodLoreLevel());
        int nameLevel = Math.min(maxLevel, plugin.config().rodNameLevel());
        int every = Math.max(1, plugin.config().rodEnchantPointEvery());
        int currentPoints = plugin.rods().enchantPointsFor(level, prestige);
        int nextPoint = -1;
        for (int next = level + 1; next <= maxLevel; next++) {
            if (plugin.rods().enchantPointsFor(next, prestige) > currentPoints) {
                nextPoint = next;
                break;
            }
        }
        int abyssalLevel = plugin.rods().abyssalUnlockLevel();
        boolean abyssalAvailable = plugin.rods().abyssalAvailable();
        boolean abyssalDone = abyssalAvailable && level >= abyssalLevel;

        List<String> levelLore = new ArrayList<>();
        levelLore.add(divider);
        levelLore.add("<gray>Rank: <" + rank.color() + ">" + rank.displayName()
                + " <dark_gray>| <gray>XP: <aqua>" + rod.xp() + "</aqua>"
                + (level >= maxLevel ? " <dark_gray>(max level)" : "<dark_gray>/</dark_gray><white>"
                + rod.xpForNextLevel()));
        levelLore.add(progressLine(rod));
        if (level >= maxLevel) {
            levelLore.add("<green><bold>Maximum level reached</bold></green>");
            levelLore.add(canPrestige(rod)
                    ? "<yellow>Prestige is ready in the Prestige node."
                    : "<gray>Every level reward is unlocked.");
            inventory.setItem(20, items.build(Material.EXPERIENCE_BOTTLE,
                    "<green><bold>Level Progress</bold></green> <gray>» <white>" + level + "/" + maxLevel
                            + stars,
                    levelLore, null, null, true));
        } else {
            levelLore.add("<gray>Next level: <white>" + (level + 1));
            if (nextUnlock != null) {
                levelLore.add("<yellow>Next unlock: <white>Level " + nextUnlock.level()
                        + "</white> — " + nextUnlock.label());
            }
            levelLore.add("<yellow><bold>Current goal</bold></yellow>");
            inventory.setItem(20, items.build(Material.EXPERIENCE_BOTTLE,
                    "<aqua><bold>Level Progress</bold></aqua> <gray>» <white>" + level + "/" + maxLevel
                            + stars,
                    levelLore, null, null, false));
        }

        boolean loreDone = level >= loreLevel;
        boolean nameDone = level >= nameLevel;
        List<String> unlockLore = new ArrayList<>();
        unlockLore.add(divider);
        unlockLore.add(unlockLine("Custom lore", loreLevel, loreDone));
        unlockLore.add(unlockLine("Custom name", nameLevel, nameDone));
        unlockLore.add(nextPoint > 0
                ? "<gray>Enchant point: <white>every " + every + " levels</white> <dark_gray>(next at level <white>"
                        + nextPoint + "</white>)"
                : "<green>✓ Enchant point every " + every + " levels</green>");
        unlockLore.add("<gray>Rank reward: <gold>" + Fmt.coins(plugin.config().rodRankRewardCoins())
                + "</gold> <gray>each");
        if (abyssalAvailable) {
            unlockLore.add(unlockLine("Abyssal bait", abyssalLevel, abyssalDone));
        }
        unlockLore.add(divider);
        boolean everyUnlockDone = loreDone && nameDone && nextPoint < 0 && (!abyssalAvailable || abyssalDone);
        unlockLore.add(everyUnlockDone
                ? "<green><bold>All level unlocks earned</bold></green>"
                : "<yellow><bold>Keep leveling to unlock more</bold></yellow>");
        inventory.setItem(29, items.build(loreDone || nameDone ? Material.NAME_TAG : Material.PAPER,
                (everyUnlockDone ? "<green>" : "<aqua>") + "<bold>Level Unlocks</bold>"
                        + (everyUnlockDone ? "</green>" : "</aqua>"),
                unlockLore, null, null, everyUnlockDone));

        int nextRankLevel = RodRank.nextLevel(level, maxLevel);
        RodRank topRank = RodRank.forLevel(maxLevel, maxLevel);
        List<String> rankLore = new ArrayList<>();
        rankLore.add(divider);
        rankLore.add("<gray>Current: <" + rank.color() + ">" + rank.displayName());
        if (nextRankLevel > 0) {
            RodRank nextRank = RodRank.forLevel(nextRankLevel, maxLevel);
            rankLore.add("<gray>Next: <" + nextRank.color() + ">" + nextRank.displayName()
                    + " <dark_gray>| <gray>at level <white>" + nextRankLevel);
        } else {
            rankLore.add("<green>Top rank reached</green>");
        }
        rankLore.add("<gray>Top rank: <" + topRank.color() + ">" + topRank.displayName()
                + " <dark_gray>| <gray>at level <white>" + maxLevel);
        rankLore.add("<gray>Each rank pays <gold>" + Fmt.coins(plugin.config().rodRankRewardCoins()) + "</gold>.");
        rankLore.add(divider);
        rankLore.add(nextRankLevel > 0
                ? "<yellow><bold>Next rank: level " + nextRankLevel + "</bold></yellow>"
                : "<green><bold>Every rank earned</bold></green>");
        inventory.setItem(38, items.build(Material.GOLDEN_APPLE,
                "<gold><bold>Ranks</bold></gold> <gray>» <" + rank.color() + ">" + rank.displayName(),
                rankLore, null, null, nextRankLevel < 0));

        // ---- middle branch: enchant points, enchants and prestige --------
        int availablePoints = rod.enchantPointsAvailable();
        List<String> pointLore = new ArrayList<>();
        pointLore.add(divider);
        pointLore.add("<gray>Available: <white>" + availablePoints + "</white>");
        pointLore.add("<gray>Spent: <white>" + rod.enchantPointsUsed() + "</white>/<white>"
                + rod.enchantPoints() + "</white>");
        pointLore.add("<gray>One point every <white>" + every + "</white> rod levels.");
        if (prestige > 0) {
            pointLore.add("<gray>Prestige bonus: <green>+"
                    + plugin.rods().prestigeEnchantPointBonus(prestige) + " points</green>");
        }
        pointLore.add(divider);
        pointLore.add(availablePoints > 0
                ? "<green><bold>" + availablePoints + " point(s) ready to spend</bold></green>"
                : nextPoint > 0
                        ? "<yellow>Next point at level <white>" + nextPoint + "</white></yellow>"
                        : "<dark_gray>No more points on this level track</dark_gray>");
        inventory.setItem(22, items.build(Material.AMETHYST_SHARD,
                (availablePoints > 0 ? "<green>" : "<aqua>") + "<bold>Enchant Points</bold>"
                        + (availablePoints > 0 ? "</green>" : "</aqua>") + " <gray>» <white>"
                        + availablePoints + " free",
                pointLore, null, null, availablePoints > 0));

        List<String> enchantLore = new ArrayList<>();
        enchantLore.add(divider);
        enchantLore.add("<gray>Lure <white>" + rod.lureLevel() + "</white>"
                + (rod.lureLevel() > 0
                        ? " <dark_gray>| <gray>streak tuning <white>"
                                + plugin.rods().lureTuningPercent(rod.lureLevel(), stats.currentStreak()) + "%"
                        : ""));
        enchantLore.add("<gray>Luck of the Sea <white>" + rod.luckLevel()
                + "</white> <dark_gray>| <gray>min catch XP <white>"
                + plugin.rods().minimumCatchXp(rod.luckLevel()));
        enchantLore.add("<gray>Weight <white>" + rod.weightLevel());
        if (plugin.rods().multiHookUnlocked(prestige)) {
            enchantLore.add("<gray>Multi-Hook <white>" + stats.multiHookLevel() + "</white>/<white>"
                    + plugin.rods().multiHookMaxLevel(prestige));
        } else {
            enchantLore.add("<dark_gray>Multi-Hook: unlocks at prestige 1");
        }
        enchantLore.add(divider);
        enchantLore.add("<gray>Enchant points: <white>" + rod.enchantPointsUsed()
                + "</white>/<white>" + rod.enchantPoints());
        enchantLore.add("<yellow>Click to open the rod menu!");
        inventory.setItem(31, items.build(Material.ENCHANTED_BOOK,
                "<aqua><bold>Fishing Enchants</bold></aqua>",
                enchantLore, "main-rod", null, availablePoints > 0));

        int maxPrestige = plugin.rods().maxPrestige();
        boolean prestigeReady = canPrestige(rod);
        List<String> prestigeLore = new ArrayList<>();
        prestigeLore.add(divider);
        prestigeLore.add("<gray>Prestige: <gold>"
                + (prestige > 0 ? rod.prestigeStars() + " (" + prestige + ")" : "0")
                + "</gold><dark_gray>/</dark_gray><white>" + maxPrestige);
        if (maxPrestige <= 0) {
            prestigeLore.add("<red>Prestige is disabled on this server.");
        } else if (prestige >= maxPrestige) {
            prestigeLore.add("<green><bold>Highest prestige reached</bold></green>");
        } else if (prestigeReady) {
            prestigeLore.add("<yellow><bold>Ready now! <white>/openfish prestige</bold></yellow>");
        } else {
            prestigeLore.add("<dark_gray>Reach level <white>" + maxLevel + "</white> to prestige.</dark_gray>");
        }
        if (maxPrestige > 0 && prestige < maxPrestige) {
            prestigeLore.add(prestigeResetWarning());
        }
        if (maxPrestige > 0) {
            if (prestige > 0) {
                prestigeLore.add("<gray>Current bonus: <green>+"
                        + Math.round(prestige * plugin.config().rodPrestigeXpBonus() * 100)
                        + "% catch XP</green>");
            }
            RodManager.PrestigeEnchantGain gain = plugin.rods().nextPrestigeEnchantGain(prestige);
            if (gain.grantsAnything()) {
                List<String> rewards = new ArrayList<>();
                if (gain.points() > 0) {
                    rewards.add("<green>+" + gain.points() + " points</green>");
                }
                if (gain.raisesCap()) {
                    rewards.add("<green>max enchant " + gain.maxEnchantLevel() + "</green>");
                }
                prestigeLore.add("<gray>Next prestige: " + String.join(" <dark_gray>| <gray>", rewards));
            }
            prestigeLore.add("<gray>Each prestige: <green>+"
                    + Math.round(plugin.config().rodPrestigeXpBonus() * 100)
                    + "% catch XP</green> <gray>and <green>+"
                    + Math.round(plugin.config().rodPrestigeXpStep() * 100)
                    + "% XP per level</green>.");
        }
        if (prestige < 1 && maxPrestige > 0) {
            prestigeLore.add(divider);
            prestigeLore.add("<dark_gray>Prestige 1 unlocks Multi-Hook");
            prestigeLore.add("<dark_gray>and the Fishing Outfit.");
        }
        prestigeLore.add(divider);
        inventory.setItem(40, items.build(Material.FIREWORK_ROCKET,
                (prestigeReady ? "<yellow>" : prestige >= 1 ? "<gold>" : "<dark_gray>")
                        + "<bold>Prestige</bold>"
                        + (prestigeReady ? "</yellow>" : prestige >= 1 ? "</gold>" : "</dark_gray>"),
                prestigeLore, null, null, prestigeReady || prestige >= 1));

        // ---- right branch: bait, abyssal depths and the fishing log ------
        int baitLevel = stats.baitLevel();
        boolean baitMaxed = baitLevel >= Bait.MAX_LEVEL;
        boolean baitLocked = !baitMaxed && Bait.needsAbyssalUnlock(baitLevel) && level < abyssalLevel;
        long baitCost = Bait.upgradeCost(baitLevel);
        List<String> baitLore = new ArrayList<>();
        baitLore.add(divider);
        baitLore.add("<gray>Bait: <white>" + baitLevel + "</white>/<white>" + Bait.MAX_LEVEL
                + (baitLevel >= Bait.ABYSSAL_BAIT_LEVEL ? " <dark_aqua>(abyssal)</dark_aqua>" : ""));
        baitLore.add("<gray>Now catches: <white>tiers 1-" + Bait.maxFishTier(baitLevel) + "</white>");
        if (baitMaxed) {
            baitLore.add("<green><bold>Bait fully upgraded</bold></green>");
        } else if (baitLocked) {
            baitLore.add("<dark_gray>Abyssal bait unlocks at level <white>" + abyssalLevel + "</white>.</dark_gray>");
        } else {
            baitLore.add("<gray>Next: <white>tiers 1-" + Bait.maxFishTier(baitLevel + 1) + "</white>");
            baitLore.add("<gray>Cost: <gold>" + Fmt.coins(baitCost)
                    + "</gold> <dark_gray>| <gray>You have <gold>" + Fmt.coins(stats.coins()) + "</gold>");
            baitLore.add(stats.coins() >= baitCost
                    ? "<yellow><bold>Can upgrade now</bold></yellow>"
                    : "<yellow>Save up to upgrade</yellow>");
        }
        baitLore.add(divider);
        baitLore.add("<yellow>Click to open the rod menu!");
        inventory.setItem(24, items.build(Material.TROPICAL_FISH,
                "<green><bold>Bait</bold></green> <gray>» <white>" + baitLevel + "/" + Bait.MAX_LEVEL,
                baitLore, "main-rod", null, baitMaxed));

        List<String> abyssLore = new ArrayList<>();
        abyssLore.add(divider);
        if (!abyssalAvailable) {
            abyssLore.add("<gray>Abyssal bait needs level <white>" + abyssalLevel + "</white>.");
            abyssLore.add("<dark_gray>This server's level cap is " + maxLevel + ".");
            abyssLore.add("<dark_gray><bold>Not available on this track</bold></dark_gray>");
        } else if (abyssalDone) {
            abyssLore.add("<green><bold>Unlocked</bold></green> <dark_gray>(level " + abyssalLevel + ")");
            abyssLore.add("<gray>Abyssal bait levels 6-8 open");
            abyssLore.add("<gray>fish tiers 11-15 for coins.");
            abyssLore.add(baitLevel >= Bait.ABYSSAL_BAIT_LEVEL
                    ? "<green>You are fishing the abyssal depths.</green>"
                    : "<yellow>Buy abyssal bait in the rod menu.");
        } else {
            abyssLore.add("<dark_gray><bold>Locked</bold></dark_gray>");
            abyssLore.add("<gray>Reach fishing level <white>" + abyssalLevel + "</white>.");
            abyssLore.add("<gray>You are level <white>" + level + "</white> <dark_gray>("
                    + Math.max(0, abyssalLevel - level) + " to go)");
            abyssLore.add("<gray>Opens fish tiers <white>11-15</white>.");
        }
        abyssLore.add(divider);
        inventory.setItem(33, items.build(Material.HEART_OF_THE_SEA,
                (abyssalDone ? "<dark_aqua>" : "<dark_gray>") + "<bold>Abyssal Depths</bold>"
                        + (abyssalDone ? "</dark_aqua>" : "</dark_gray>"),
                abyssLore, null, null, abyssalDone));

        int unique = plugin.collection().uniqueCount(stats);
        int totalSpecies = plugin.collection().totalSpecies();
        int percent = totalSpecies == 0 ? 0 : (int) Math.round(100.0 * unique / totalSpecies);
        List<String> logLore = new ArrayList<>();
        logLore.add(divider);
        logLore.add("<gray>Species discovered: <white>" + unique + "</white>/<white>" + totalSpecies + "</white>");
        logLore.add("<gray>Progress: " + Fmt.bar(unique, Math.max(1, totalSpecies), 10)
                + " <white>" + percent + "%");
        logLore.add(unique < totalSpecies
                ? "<yellow>Find the missing fish to complete the log.</yellow>"
                : "<green><bold>Every species discovered!</bold></green>");
        logLore.add(divider);
        logLore.add("<yellow>Click to open the Fishing Log!");
        inventory.setItem(42, items.build(Material.WRITTEN_BOOK,
                "<green><bold>Fishing Log</bold></green> <gray>» <white>" + unique + "/" + totalSpecies,
                logLore, "main-collection", null, unique >= totalSpecies));

        inventory.setItem(45, items.build(Material.ARROW,
                "<white><bold>Back</bold></white>",
                List.of("<gray>Return to the OpenFish menu."),
                "back", "main", false));
        inventory.setItem(47, legendPane(Material.LIME_STAINED_GLASS_PANE,
                "<green><bold>Unlocked</bold></green>", "Complete or already earned."));
        inventory.setItem(48, legendPane(Material.YELLOW_STAINED_GLASS_PANE,
                "<yellow><bold>Next goal</bold></yellow>", "What to work toward now."));
        inventory.setItem(50, legendPane(Material.GRAY_STAINED_GLASS_PANE,
                "<gray><bold>Locked</bold></gray>", "Unlocks later."));
        titleAndClose(inventory, 54);
        player.openInventory(inventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.PAGE);
    }

    private boolean canPrestige(CustomRodView rod) {
        return rod.level() >= rod.maxLevel()
                && plugin.rods().maxPrestige() > 0
                && rod.prestige() < plugin.rods().maxPrestige();
    }

    private String prestigeResetWarning() {
        long reward = Math.max(0L, plugin.config().rodPrestigeRewardCoins());
        return "<red>Resets XP, enchants and coins.</red> <gray>New balance: <gold>"
                + Fmt.coins(reward) + "</gold>.";
    }

    private ItemStack legendPane(Material material, String name, String text) {
        return items.build(material, name, List.of("<gray>" + text), null, null, false);
    }

    private static String unlockLine(String label, int unlockLevel, boolean unlocked) {
        return unlocked
                ? "<green>✓ " + label + "</green> <dark_gray>(level " + unlockLevel + ")"
                : "<dark_gray>• " + label + " <gray>at level " + unlockLevel + "</dark_gray>";
    }

    public void openStats(Player player, PlayerStats stats) {
        route(player, BetaScreen.STATS, stats.uuid().toString());
    }

    private void openChestStats(Player player, PlayerStats stats) {
        GuiHolder holder = new GuiHolder(GuiType.STATS, stats.uuid().toString());
        Inventory inventory = base(holder, 54,
                "<aqua><bold>Fishing Stats</bold></aqua> <dark_gray>» <white>" + stats.name());

        inventory.setItem(4, items.build(Material.COD,
                "<aqua><bold>" + stats.name() + "</bold></aqua>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Total Fish: <white>" + Fmt.number(stats.totalFish()),
                        "<gray>Custom Rod: <white>Level " + plugin.rods().getRodLevel(stats.uuid())
                                + "</white> <dark_gray>| <aqua>" + stats.xp() + " XP",
                        "<gray>Biggest Fish: " + (stats.biggest() == null ? "<dark_gray>—"
                                : "<white>" + Fmt.kg(stats.biggest().weightKg())),
                        "<gray>Smallest Fish: " + (stats.smallest() == null ? "<dark_gray>—"
                                : "<white>" + Fmt.kg(stats.smallest().weightKg())),
                        "<gray>Average Fish: " + (stats.totalFish() == 0 ? "<dark_gray>—"
                                : "<aqua>" + Fmt.average(stats.averageWeight())),
                        "<gray>Streak: <white>" + stats.currentStreak()
                                + "</white> <dark_gray>(best <white>" + stats.bestStreak() + "</white>)",
                        "<gray>Species found: <white>" + plugin.collection().uniqueCount(stats)
                                + "</white>/<white>" + plugin.collection().totalSpecies(),
                        "<gray>Junk coins: <gold>" + Fmt.coins(stats.coins()),
                        "<dark_gray><strikethrough>                          </strikethrough>"
                ), null, null, false));

        inventory.setItem(20, items.build(Material.TROPICAL_FISH,
                "<aqua><bold>Total Fish</bold></aqua>",
                List.of("<dark_gray>All fish counted by OpenFish.",
                        "<white>" + Fmt.number(stats.totalFish())),
                null, null, false));

        inventory.setItem(22, items.build(Material.COD,
                "<gold><bold>Biggest Fish</bold></gold>",
                recordLore(stats.biggest()),
                null, null, stats.biggest() != null));

        inventory.setItem(24, items.build(Material.PUFFERFISH,
                "<aqua><bold>Smallest Fish</bold></aqua>",
                recordLore(stats.smallest()),
                null, null, false));

        inventory.setItem(26, items.build(Material.SALMON,
                "<green><bold>Average Fish</bold></green>",
                List.of("<gray>Average weight per fish:",
                        stats.totalFish() == 0 ? "<dark_gray>—" : "<aqua>" + Fmt.average(stats.averageWeight())),
                null, null, false));

        inventory.setItem(30, items.build(Material.WRITTEN_BOOK,
                "<aqua><bold>Catch History</bold></aqua>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Recorded catches: <white>" + stats.history().size(),
                        "<gray>Shows your last <white>" + plugin.config().historySize() + "</white> catches.",
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<yellow>Click to view!"
                ), "stats-history", "1", false));

        inventory.setItem(45, items.build(Material.ARROW,
                "<white><bold>Back</bold></white>",
                List.of("<gray>Return to the OpenFish menu."),
                "back", "main", false));
        titleAndClose(inventory, 54);
        player.openInventory(inventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.CLICK);
    }

    /**
     * The fishing log, one page per fish tier. Undiscovered entries stay hidden
     * behind ??? but still show their tier and the bait level that reaches it,
     * so the page is a map of what is left rather than a list of names.
     */
    public void openCollection(Player player, int tier) {
        route(player, BetaScreen.COLLECTION, Integer.toString(tier));
    }

    private void openChestCollection(Player player, int tier) {
        int safeTier = Math.max(1, Math.min(Bait.MAX_FISH_TIER, tier));
        GuiHolder holder = new GuiHolder(GuiType.COLLECTION, Integer.toString(safeTier));
        Inventory inventory = base(holder, 54,
                "<green><bold>Fishing Log</bold></green> <dark_gray>» <gray>Tier "
                        + safeTier);
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        int unique = plugin.collection().uniqueCount(stats);
        int total = plugin.collection().totalSpecies();
        int caughtInTier = plugin.collection().tierCaught(stats, safeTier);
        int totalInTier = plugin.collection().tierTotal(safeTier);
        int sizeRecords = plugin.collection().sizeMilestonesUnlocked(stats);
        int sizeRecordTotal = plugin.collection().sizeMilestoneTotal();

        inventory.setItem(4, items.build(Material.WRITTEN_BOOK,
                "<green><bold>Fishing Log</bold></green>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Species: <white>" + unique + "</white>/<white>" + total,
                        "<gray>Tier " + safeTier + ": <white>" + caughtInTier
                                + "</white>/<white>" + totalInTier,
                        "<gray>Size records: <white>" + sizeRecords
                                + "</white>/<white>" + sizeRecordTotal,
                        "<gray>Bait level <white>" + ((safeTier + 1) / 2)
                                + "</white> reaches this tier.",
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Every entry keeps your best catch."
                ), null, null, false));

        int index = 0;
        for (FishSpecies species : FishSpecies.values()) {
            if (species.tier() != safeTier) {
                continue;
            }
            if (index >= CONTENT_SLOTS.length) {
                break;
            }
            SpeciesRecord record = stats.speciesRecord(species.name());
            boolean caught = record != null;
            List<String> lore = new ArrayList<>();
            lore.add("<dark_gray><strikethrough>                          </strikethrough>");
            lore.add("<gray>Tier <white>" + safeTier + "</white> <dark_gray>| <gray>Bait level <white>"
                    + ((safeTier + 1) / 2));
            if (caught) {
                lore.add("<gray>Best: <white>" + Fmt.kg(record.bestKg()) + "</white> <dark_gray>| <gray>"
                        + Fmt.cm(record.bestCm()));
                lore.add("<gray>Caught: <white>" + Fmt.number(record.count()) + "</white>");
                lore.add("<gray>First: <white>" + Fmt.date(record.firstAt()));
                lore.add(sizeRecordLine(stats, species));
            } else {
                lore.add("<dark_gray>Undiscovered");
                lore.add("<gray>Catch one to fill this entry.");
            }
            lore.add("<dark_gray><strikethrough>                          </strikethrough>");
            inventory.setItem(CONTENT_SLOTS[index], items.build(
                    species.material(),
                    (caught ? "<white>" : "<dark_gray>") + "<bold>"
                            + (caught ? species.displayName() : "???") + "</bold>",
                    lore, null, null, caught));
            index++;
        }

        inventory.setItem(48, items.build(Material.ARROW,
                "<white><bold>Previous Tier</bold></white>",
                List.of("<gray>Tier " + Math.max(1, safeTier - 1)),
                "collection-page", Integer.toString(safeTier - 1), safeTier > 1));
        inventory.setItem(50, items.build(Material.ARROW,
                "<white><bold>Next Tier</bold></white>",
                List.of("<gray>Tier " + Math.min(Bait.MAX_FISH_TIER, safeTier + 1)),
                "collection-page", Integer.toString(safeTier + 1),
                safeTier < Bait.MAX_FISH_TIER));
        inventory.setItem(45, items.build(Material.ARROW,
                "<white><bold>Back</bold></white>",
                List.of("<gray>Return to the OpenFish menu."),
                "back", "main", false));
        titleAndClose(inventory, 54);
        player.openInventory(inventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.PAGE);
    }

    private String sizeRecordLine(PlayerStats stats, FishSpecies species) {
        StringBuilder line = new StringBuilder("<gray>Records: ");
        SizeMilestone[] milestones = SizeMilestone.values();
        for (int index = 0; index < milestones.length; index++) {
            SizeMilestone milestone = milestones[index];
            boolean done = plugin.collection().hasSizeMilestone(stats, species.name(), milestone);
            if (index > 0) {
                line.append(" <dark_gray>| ");
            }
            line.append(done ? "<color:" + milestone.color() + ">" + milestone.displayName() + "</color>"
                    : "<dark_gray>" + milestone.displayName() + "</dark_gray>");
        }
        return line.toString();
    }

    /** Daily and weekly contracts with their live progress and reward. */
    public void openQuests(Player player) {
        route(player, BetaScreen.QUESTS, "");
    }

    private void openChestQuests(Player player) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        plugin.quests().prune(stats);
        List<Quest> active = plugin.quests().active(stats);
        int done = plugin.quests().completedCount(stats);
        CustomRodView rod = plugin.rods().getCustomRod(player);

        GuiHolder holder = new GuiHolder(GuiType.QUESTS, "");
        Inventory inventory = base(holder, 54,
                "<gold><bold>Fishing Quests</bold></gold> <dark_gray>» <gray>"
                        + done + "/" + active.size());

        inventory.setItem(4, items.build(Material.CLOCK,
                "<gold><bold>Fishing Quests</bold></gold>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Daily and weekly contracts.",
                        "<gray>Completed now: <white>" + done + "</white>/<white>" + active.size(),
                        "<gray>Lifetime completed: <white>" + stats.questsCompleted(),
                        "<gray>Prestige: <gold>" + (rod.prestige() > 0
                                ? rod.prestigeStars() + " (" + rod.prestige() + ")" : "0"),
                        "<gray>Targets and rewards scale with your level.",
                        "<gray>Rerolls left today: <white>"
                                + plugin.quests().rerollsRemaining(stats)
                                + "</white> <dark_gray>(/openfish quests reroll)",
                        "<gray>New daily quests in <white>"
                                + QuestManager.formatDuration(plugin.quests().secondsToRotation()),
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Every catch counts toward open quests."
                ), null, null, false));

        if (active.isEmpty()) {
            inventory.setItem(22, items.build(Material.BARRIER,
                    "<red><bold>No Quests</bold></red>",
                    List.of("<gray>Quests are turned off or empty.",
                            "<gray>Check <white>quests.enabled</white> in config.yml."),
                    null, null, false));
        } else {
            int index = 0;
            for (Quest quest : active) {
                if (index >= CONTENT_SLOTS.length) {
                    break;
                }
                PlayerStats.QuestState state = plugin.quests().progress(stats, quest);
                int target = plugin.quests().target(quest, stats);
                int progress = plugin.quests().progressCount(stats, quest);
                List<String> lore = new ArrayList<>();
                lore.add("<dark_gray><strikethrough>                          </strikethrough>");
                lore.add("<gray>" + (quest.weekly() ? "Weekly" : "Daily") + " contract");
                lore.add("<gray>Progress: <white>" + progress + "</white>/<white>" + target);
                lore.add("<gray>" + Fmt.bar(progress, target, 10) + " <white>"
                        + (int) Math.round(100.0 * Math.min(1.0,
                        progress / (double) Math.max(1, target))) + "%");
                lore.add("<gray>Reward: <gold>" + Fmt.coins(plugin.quests().rewardCoins(quest, stats))
                        + "</gold> <aqua>+ " + Fmt.number(plugin.quests().rewardXp(quest, stats))
                        + " XP");
                lore.add("<dark_gray><strikethrough>                          </strikethrough>");
                lore.add(state.completed() ? "<green><bold>Complete</bold>" : "<yellow>Keep fishing!");
                inventory.setItem(CONTENT_SLOTS[index], items.build(
                        questMaterial(quest.type()),
                        (state.completed() ? "<green>" : "<white>") + "<bold>"
                                + plugin.quests().description(quest, stats) + "</bold>",
                        lore, null, null, state.completed()));
                index++;
            }
        }

        inventory.setItem(45, items.build(Material.ARROW,
                "<white><bold>Back</bold></white>",
                List.of("<gray>Return to the OpenFish menu."),
                "back", "main", false));
        titleAndClose(inventory, 54);
        player.openInventory(inventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.PAGE);
    }

    private Material questMaterial(QuestType type) {
        return switch (type) {
            case CATCH_FISH -> Material.COD;
            case CATCH_TIER -> Material.TROPICAL_FISH;
            case CATCH_WEIGHT -> Material.PUFFERFISH;
            case CATCH_STREAK -> Material.BLAZE_POWDER;
            case CATCH_SPECIES -> Material.SALMON;
            case CATCH_RATING -> Material.EXPERIENCE_BOTTLE;
        };
    }

    /** Persistent achievement badges with progress and unlock state. */
    public void openAchievements(Player player) {
        route(player, BetaScreen.ACHIEVEMENTS, "");
    }

    private void openChestAchievements(Player player) {
        plugin.achievements().check(player);
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        int unlocked = plugin.achievements().unlockedCount(stats);
        int total = Achievement.values().length;

        GuiHolder holder = new GuiHolder(GuiType.ACHIEVEMENTS, "");
        Inventory inventory = base(holder, 54,
                "<gold><bold>Achievements</bold></gold> <dark_gray>» <gray>"
                        + unlocked + "/" + total);

        inventory.setItem(4, items.build(Material.NETHER_STAR,
                "<gold><bold>Achievements</bold></gold>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Unlocked: <white>" + unlocked + "</white>/<white>" + total,
                        "<gray>Milestones unlock as you fish.",
                        "<gray>Nemo and Dory are legendary finds.",
                        "<dark_gray><strikethrough>                          </strikethrough>"
                ), null, null, false));

        int index = 0;
        for (Achievement achievement : Achievement.values()) {
            if (index >= CONTENT_SLOTS.length) {
                break;
            }
            boolean done = stats.hasAchievement(achievement.id());
            int progress = Math.min(plugin.achievements().progress(achievement, player, stats),
                    achievement.target());
            List<String> lore = new ArrayList<>();
            lore.add("<dark_gray><strikethrough>                          </strikethrough>");
            lore.add("<gray>" + achievement.description());
            lore.add(done ? "<green><bold>Unlocked</bold>" : "<red>Locked");
            if (achievement.target() > 1) {
                lore.add("<gray>Progress: <white>" + progress + "</white>/<white>"
                        + achievement.target());
            }
            lore.add("<dark_gray><strikethrough>                          </strikethrough>");
            inventory.setItem(CONTENT_SLOTS[index], items.build(
                    achievement.icon(),
                    (done ? "<green>" : "<dark_gray>") + "<bold>"
                            + achievement.displayName() + "</bold>",
                    lore, null, null, done));
            index++;
        }

        inventory.setItem(45, items.build(Material.ARROW,
                "<white><bold>Back</bold></white>",
                List.of("<gray>Return to the OpenFish menu."),
                "back", "main", false));
        titleAndClose(inventory, 54);
        player.openInventory(inventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.PAGE);
    }

    /** Paginated list of the player's most recent catches, newest first. */
    public void openHistory(Player player, int page) {
        route(player, BetaScreen.HISTORY, Integer.toString(page));
    }

    private void openChestHistory(Player player, int page) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        List<CatchRecord> history = stats.history();
        int pages = Math.max(1, (history.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int safePage = Math.max(1, Math.min(pages, page));

        GuiHolder holder = new GuiHolder(GuiType.HISTORY, Integer.toString(safePage));
        Inventory inventory = base(holder, 54,
                "<aqua><bold>Catch History</bold></aqua> <dark_gray>» <gray>"
                        + safePage + "/" + pages);

        inventory.setItem(4, items.build(Material.WRITTEN_BOOK,
                "<aqua><bold>Catch History</bold></aqua>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Recorded catches: <white>" + Fmt.number(history.size()),
                        "<gray>Lifetime catches: <white>" + Fmt.number(stats.totalFish()),
                        "<gray>Best catch: " + (stats.biggest() == null ? "<dark_gray>—"
                                : "<white>" + Fmt.kg(stats.biggest().weightKg())),
                        "<dark_gray><strikethrough>                          </strikethrough>"
                ), null, null, false));

        if (history.isEmpty()) {
            inventory.setItem(22, items.build(Material.BARRIER,
                    "<red><bold>No Catches Yet</bold></red>",
                    List.of("<gray>Catch a fish inside a spot", "<gray>to start your history."),
                    null, null, false));
        } else {
            int start = (safePage - 1) * PAGE_SIZE;
            for (int index = 0; index < PAGE_SIZE; index++) {
                int entryIndex = start + index;
                if (entryIndex >= history.size()) {
                    break;
                }
                CatchRecord record = history.get(entryIndex);
                FishSpecies species = FishSpecies.byKey(record.speciesKey());
                List<String> lore = new ArrayList<>();
                lore.add("<dark_gray><strikethrough>                          </strikethrough>");
                lore.add("<gray>Weight: <aqua>" + Fmt.kg(record.weightKg()));
                lore.add("<gray>Length: <aqua>" + Fmt.cm(record.lengthCm()));
                lore.add("<gray>Spot: <white>" + record.spotName());
                lore.add("<gray>Caught: <white>" + Fmt.date(record.caughtAt()));
                if (record.special() != null) {
                    lore.add("<gold><bold>LEGENDARY FIND</bold></gold>");
                }
                lore.add("<dark_gray><strikethrough>                          </strikethrough>");
                inventory.setItem(CONTENT_SLOTS[index], items.build(
                        species == null ? Material.COD : species.material(),
                        "<aqua><bold>" + record.speciesName() + "</bold></aqua> <dark_gray>#"
                                + (entryIndex + 1),
                        lore, null, null, false));
            }
        }

        if (safePage > 1) {
            inventory.setItem(48, items.build(Material.ARROW,
                    "<green><bold>Previous Page</bold></green>",
                    List.of("<gray>Go to page <white>" + (safePage - 1) + "</white>."),
                    "page-history", Integer.toString(safePage - 1), false));
        }
        if (safePage < pages) {
            inventory.setItem(50, items.build(Material.ARROW,
                    "<green><bold>Next Page</bold></green>",
                    List.of("<gray>Go to page <white>" + (safePage + 1) + "</white>."),
                    "page-history", Integer.toString(safePage + 1), false));
        }

        inventory.setItem(45, items.build(Material.ARROW,
                "<white><bold>Back</bold></white>",
                List.of("<gray>Return to your stats."),
                "back", "stats", false));
        titleAndClose(inventory, 54);
        player.openInventory(inventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.PAGE);
    }

    /** Total coin value of the junk the player is carrying. */
    public long junkValue(Player player) {
        long total = 0;
        for (ItemStack stack : player.getInventory().getContents()) {
            if (plugin.junkItems().isJunk(stack)) {
                total += (long) plugin.junkItems().value(stack) * Math.max(1, stack.getAmount());
            }
        }
        return total;
    }

    private List<String> recordLore(CatchRecord record) {
        if (record == null) {
            return List.of("<gray>No fish recorded yet.");
        }
        return List.of(
                "<dark_gray><strikethrough>                          </strikethrough>",
                "<gray>Species: <white>" + record.speciesName(),
                "<gray>Weight: <aqua>" + Fmt.kg(record.weightKg()),
                "<gray>Length: <aqua>" + Fmt.cm(record.lengthCm()),
                "<gray>Spot: <white>" + record.spotName(),
                "<gray>Caught: <white>" + Fmt.date(record.caughtAt()),
                "<dark_gray><strikethrough>                          </strikethrough>"
        );
    }

    public void openTop(Player player, TopMode mode, int page) {
        route(player, BetaScreen.TOP, mode.name() + "|" + page);
    }

    private void openChestTop(Player player, TopMode mode, int page) {
        List<StatsManager.LeaderboardEntry> entries = mode == TopMode.BIGGEST
                ? plugin.stats().topByBiggest(plugin.config().leaderboardSize())
                : plugin.stats().topByTotal(plugin.config().leaderboardSize());
        int pageSize = PAGE_SIZE;
        int pages = Math.max(1, (entries.size() + pageSize - 1) / pageSize);
        int safePage = Math.max(1, Math.min(pages, page));

        GuiHolder holder = new GuiHolder(GuiType.TOP, mode.name() + ":" + safePage);
        Inventory inventory = base(holder, 54,
                "<gold><bold>Top Fishers</bold></gold> <dark_gray>» <gray>"
                        + (mode == TopMode.BIGGEST ? "Biggest" : "Total"));

        TopMode other = mode == TopMode.BIGGEST ? TopMode.TOTAL : TopMode.BIGGEST;
        inventory.setItem(4, items.build(mode == TopMode.BIGGEST ? Material.COD : Material.TROPICAL_FISH,
                "<gold><bold>" + (mode == TopMode.BIGGEST ? "Biggest Fish" : "Total Fish") + "</bold></gold>",
                List.of("<gray>Showing: <white>" + (mode == TopMode.BIGGEST ? "biggest fish" : "total fish"),
                        "<gray>Click to switch to <white>" + (other == TopMode.BIGGEST ? "biggest fish" : "total fish") + "</white>.",
                        "<yellow>Click to switch!"),
                "top-mode", other.name(), false));

        if (entries.isEmpty()) {
            inventory.setItem(22, items.build(Material.BARRIER,
                    "<red><bold>No Catches Yet</bold></red>",
                    List.of("<gray>Fish inside a spot to appear here."),
                    null, null, false));
        } else {
            int start = (safePage - 1) * pageSize;
            for (int index = 0; index < pageSize; index++) {
                int entryIndex = start + index;
                if (entryIndex >= entries.size()) {
                    break;
                }
                StatsManager.LeaderboardEntry entry = entries.get(entryIndex);
                inventory.setItem(CONTENT_SLOTS[index], items.build(Material.NAME_TAG,
                        "<aqua><bold>#" + (entryIndex + 1) + "</bold></aqua> <white>" + entry.name(),
                        List.of("<gray>Value: " + entry.value(), "<gray>" + entry.detail()),
                        null, null, entryIndex == 0));
            }
        }

        if (safePage > 1) {
            inventory.setItem(48, items.build(Material.ARROW,
                    "<green><bold>Previous Page</bold></green>",
                    List.of("<gray>Go to page <white>" + (safePage - 1) + "</white>."),
                    "page-top", mode.name() + "|" + (safePage - 1), false));
        }
        if (safePage < pages) {
            inventory.setItem(50, items.build(Material.ARROW,
                    "<green><bold>Next Page</bold></green>",
                    List.of("<gray>Go to page <white>" + (safePage + 1) + "</white>."),
                    "page-top", mode.name() + "|" + (safePage + 1), false));
        }

        inventory.setItem(45, items.build(Material.ARROW,
                "<white><bold>Back</bold></white>",
                List.of("<gray>Return to the OpenFish menu."),
                "back", "main", false));
        titleAndClose(inventory, 54);
        player.openInventory(inventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.PAGE);
    }

    public void openConfig(Player player, int page) {
        route(player, BetaScreen.CONFIG, Integer.toString(page));
    }

    private void openChestConfig(Player player, int page) {
        List<OpenFishConfig.Setting> settings = new ArrayList<>(plugin.config().settings());
        for (String key : plugin.config().messageKeys()) {
            OpenFishConfig.Setting setting = plugin.config().setting(key);
            if (setting != null) {
                settings.add(setting);
            }
        }
        int pages = Math.max(1, (settings.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int safePage = Math.max(1, Math.min(pages, page));

        GuiHolder holder = new GuiHolder(GuiType.CONFIG, Integer.toString(safePage));
        Inventory inventory = base(holder, 54,
                "<yellow><bold>Configuration</bold></yellow> <dark_gray>» <gray>"
                        + safePage + "/" + pages);

        inventory.setItem(4, items.build(Material.COMPARATOR,
                "<yellow><bold>Configuration</bold></yellow>",
                List.of("<gray>Settings: <white>" + settings.size(),
                        "<gray>Click a key for a copy prompt.",
                        "<gray>Edit with <white>/openfish config <key> <value>"),
                null, null, false));

        int start = (safePage - 1) * PAGE_SIZE;
        for (int index = 0; index < PAGE_SIZE; index++) {
            int settingIndex = start + index;
            if (settingIndex >= settings.size()) {
                break;
            }
            OpenFishConfig.Setting setting = settings.get(settingIndex);
            String current = setting.current(plugin.config().raw());
            if (current == null) {
                current = "";
            }
            if (current.length() > 38) {
                current = current.substring(0, 35) + "...";
            }
            inventory.setItem(CONTENT_SLOTS[index], items.build(Material.PAPER,
                    "<aqua><bold>" + setting.path() + "</bold></aqua>",
                    List.of(
                            "<gray>Current: <white>" + current,
                            "<gray>Type: <white>" + setting.type(),
                            "<gray>Default: <white>" + setting.defaultValue(),
                            "<gray>" + setting.description(),
                            "<dark_gray>Click to get a copy prompt."
                    ), "config-copy", setting.path(), false));
        }

        if (safePage > 1) {
            inventory.setItem(48, items.build(Material.ARROW,
                    "<green><bold>Previous Page</bold></green>",
                    List.of("<gray>Go to page <white>" + (safePage - 1) + "</white>."),
                    "config-page", Integer.toString(safePage - 1), false));
        }
        if (safePage < pages) {
            inventory.setItem(50, items.build(Material.ARROW,
                    "<green><bold>Next Page</bold></green>",
                    List.of("<gray>Go to page <white>" + (safePage + 1) + "</white>."),
                    "config-page", Integer.toString(safePage + 1), false));
        }

        inventory.setItem(45, items.build(Material.ARROW,
                "<white><bold>Back</bold></white>",
                List.of("<gray>Return to the OpenFish menu."),
                "back", "main", false));
        titleAndClose(inventory, 54);
        player.openInventory(inventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.PAGE);
    }

    /** The prestige outfit editor: color, trim, material, a free set and the store. */
    public void openOutfit(Player player) {
        route(player, BetaScreen.OUTFIT, "");
    }

    private void openChestOutfit(Player player) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        if (!plugin.outfits().unlocked(stats)) {
            plugin.messages().send(player, "outfit-locked", Map.of());
            plugin.sounds().play(player, dev.openfish.util.UiSound.ERROR);
            return;
        }
        OutfitColor color = OutfitColor.byIndex(stats.outfitColor());
        OutfitTrim trim = OutfitTrim.byId(stats.outfitTrim());
        OutfitMaterial material = OutfitMaterial.byId(stats.outfitMaterial());
        GuiHolder holder = new GuiHolder(GuiType.OUTFIT, "");
        Inventory inventory = base(holder, 54,
                "<gold><bold>Fishing Outfit</bold></gold> <dark_gray>» <gray>Prestige "
                        + stats.prestige());

        List<String> info = new ArrayList<>();
        info.add("<dark_gray><strikethrough>                          </strikethrough>");
        info.add("<gray>Color: <color:" + color.hex() + ">" + color.displayName() + "</color>");
        info.add("<gray>Trim: <white>" + (trim == null ? "None" : trim.displayName()));
        info.add("<gray>Material: <white>" + (material == null ? "None" : material.displayName()));
        info.add("<gray>Colors unlocked: <white>"
                + plugin.outfits().unlockedColorCount(stats) + "</white>/<white>"
                + OutfitColor.values().length);
        info.add("<gray>Trims owned: <white>" + stats.ownedTrims().size()
                + "</white>/<white>" + OutfitTrim.values().length);
        info.add("<gray>Materials owned: <white>" + stats.ownedMaterials().size()
                + "</white>/<white>" + OutfitMaterial.values().length);
        info.add("<dark_gray><strikethrough>                          </strikethrough>");
        info.add("<gray>Every prestige unlocks one more color.");
        inventory.setItem(4, items.build(Material.LEATHER_CHESTPLATE,
                "<color:" + color.hex() + "><bold>Fishing Outfit</bold></color>",
                info, null, null, false,
                meta -> {
                    if (meta instanceof LeatherArmorMeta leather) {
                        leather.setColor(color.bukkitColor());
                    }
                }));

        inventory.setItem(20, items.build(Material.LEATHER_CHESTPLATE,
                "<color:" + color.hex() + "><bold>Color</bold></color>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Current: <color:" + color.hex() + ">" + color.displayName() + "</color>",
                        "<gray>Unlocked: <white>" + plugin.outfits().unlockedColorCount(stats)
                                + "</white>/<white>" + OutfitColor.values().length,
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<yellow>Click to choose a color!"
                ), "outfit-colors", null, false,
                meta -> {
                    if (meta instanceof LeatherArmorMeta leather) {
                        leather.setColor(color.bukkitColor());
                    }
                }));
        List<String> trimLore = new ArrayList<>();
        trimLore.add("<dark_gray><strikethrough>                          </strikethrough>");
        trimLore.add("<gray>Current: <white>" + (trim == null ? "None" : trim.displayName()));
        trimLore.add("<gray>Owned: <white>" + stats.ownedTrims().size()
                + "</white>/<white>" + OutfitTrim.values().length);
        if (trim != null && material == null) {
            trimLore.add("<yellow>Choose a material to wear this trim.");
        }
        trimLore.add("<dark_gray><strikethrough>                          </strikethrough>");
        trimLore.add("<yellow>Click to choose a trim!");
        inventory.setItem(21, items.build(Material.SMITHING_TABLE,
                "<aqua><bold>Trim</bold></aqua>", trimLore, "outfit-trims", null, false));

        List<String> materialLore = new ArrayList<>();
        materialLore.add("<dark_gray><strikethrough>                          </strikethrough>");
        materialLore.add("<gray>Current: <white>"
                + (material == null ? "None" : material.displayName()));
        materialLore.add("<gray>Owned: <white>" + stats.ownedMaterials().size()
                + "</white>/<white>" + OutfitMaterial.values().length);
        if (material != null && trim == null) {
            materialLore.add("<yellow>Choose a trim to wear this material.");
        }
        materialLore.add("<dark_gray><strikethrough>                          </strikethrough>");
        materialLore.add("<yellow>Click to choose a material!");
        inventory.setItem(22, items.build(material == null ? Material.COPPER_INGOT : material.icon(),
                "<gold><bold>Material</bold></gold>", materialLore, "outfit-materials", null, false));
        inventory.setItem(23, items.build(Material.ARMOR_STAND,
                "<green><bold>Get Outfit</bold></green>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Get any missing outfit pieces.",
                        "<gray>Lost pieces can be replaced here.",
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<yellow>Click to get the set!"
                ), "outfit-get", null, false));
        inventory.setItem(30, items.build(Material.EMERALD,
                "<gold><bold>Outfit Store</bold></gold>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Buy trims and materials for",
                        "<gray>600 coins each with junk coins.",
                        "<gray>Your coins: <gold>" + Fmt.coins(stats.coins()),
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<yellow>Click to open!"
                ), "outfit-store", null, false));

        inventory.setItem(45, items.build(Material.ARROW,
                "<white><bold>Back</bold></white>",
                List.of("<gray>Return to the OpenFish menu."),
                "back", "main", false));
        titleAndClose(inventory, 54);
        player.openInventory(inventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.CLICK);
    }

    public void openOutfitColors(Player player) {
        route(player, BetaScreen.OUTFIT_COLORS, "");
    }

    private void openChestOutfitColors(Player player) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        if (!plugin.outfits().unlocked(stats)) {
            plugin.messages().send(player, "outfit-locked", Map.of());
            return;
        }
        GuiHolder holder = new GuiHolder(GuiType.OUTFIT, "colors");
        Inventory inventory = base(holder, 54,
                "<aqua><bold>Outfit Colors</bold></aqua> <dark_gray>» <gray>"
                        + plugin.outfits().unlockedColorCount(stats) + "/"
                        + OutfitColor.values().length);
        int unlocked = plugin.outfits().unlockedColorCount(stats);
        for (int index = 0; index < OutfitColor.values().length; index++) {
            OutfitColor color = OutfitColor.values()[index];
            boolean open = index < unlocked;
            boolean selected = stats.outfitColor() == index;
            List<String> lore = new ArrayList<>();
            lore.add("<dark_gray><strikethrough>                          </strikethrough>");
            lore.add("<gray>Color: <color:" + color.hex() + ">" + color.displayName() + "</color>");
            lore.add(open
                    ? (selected ? "<green><bold>Selected</bold>" : "<yellow>Click to wear this color!")
                    : "<red>Unlocks at prestige <white>" + color.unlockPrestige() + "</white>.");
            inventory.setItem(CONTENT_SLOTS[index], items.build(Material.LEATHER_CHESTPLATE,
                    "<color:" + color.hex() + "><bold>" + color.displayName() + "</bold></color>",
                    lore, open ? "outfit-color" : null,
                    open ? Integer.toString(index) : null, selected,
                    meta -> {
                        if (meta instanceof LeatherArmorMeta leather) {
                            leather.setColor(color.bukkitColor());
                        }
                    }));
        }
        inventory.setItem(45, items.build(Material.ARROW,
                "<white><bold>Back</bold></white>",
                List.of("<gray>Return to the outfit editor."),
                "back", "outfit", false));
        titleAndClose(inventory, 54);
        player.openInventory(inventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.PAGE);
    }

    public void openOutfitTrims(Player player) {
        route(player, BetaScreen.OUTFIT_TRIMS, "");
    }

    private void openChestOutfitTrims(Player player) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        if (!plugin.outfits().unlocked(stats)) {
            plugin.messages().send(player, "outfit-locked", Map.of());
            return;
        }
        GuiHolder holder = new GuiHolder(GuiType.OUTFIT, "trims");
        Inventory inventory = base(holder, 54,
                "<aqua><bold>Outfit Trims</bold></aqua> <dark_gray>» <gray>"
                        + stats.ownedTrims().size() + "/" + OutfitTrim.values().length);
        OutfitTrim[] trims = OutfitTrim.values();
        for (int index = 0; index < trims.length; index++) {
            OutfitTrim trim = trims[index];
            boolean owned = stats.ownsTrim(trim.id());
            boolean selected = trim.id().equals(stats.outfitTrim());
            List<String> lore = new ArrayList<>();
            lore.add("<dark_gray><strikethrough>                          </strikethrough>");
            lore.add("<gray>Pattern: <white>" + trim.displayName());
            if (owned) {
                lore.add(selected ? "<green><bold>Selected</bold>" : "<yellow>Click to wear this trim!");
                if (selected && stats.outfitMaterial().isBlank()) {
                    lore.add("<yellow>Choose a material to wear this trim.");
                }
            } else {
                lore.add("<red>Buy in the outfit store for <gold>" + Fmt.coins(trim.price()) + "</gold>.");
            }
            inventory.setItem(CONTENT_SLOTS[index], items.build(Material.SMITHING_TABLE,
                    (owned ? "<aqua>" : "<dark_gray>") + "<bold>" + trim.displayName() + "</bold>",
                    lore, owned ? "outfit-trim" : null, owned ? trim.id() : null, selected));
        }
        boolean noTrim = stats.outfitTrim().isBlank();
        inventory.setItem(24, items.build(Material.BARRIER,
                "<gray><bold>No Trim</bold>",
                List.of("<gray>Wear the outfit without a trim.",
                        noTrim ? "<green><bold>Selected</bold>" : "<yellow>Click to remove the trim!"),
                "outfit-trim", "none", noTrim));
        inventory.setItem(45, items.build(Material.ARROW,
                "<white><bold>Back</bold></white>",
                List.of("<gray>Return to the outfit editor."),
                "back", "outfit", false));
        titleAndClose(inventory, 54);
        player.openInventory(inventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.PAGE);
    }

    public void openOutfitMaterials(Player player) {
        route(player, BetaScreen.OUTFIT_MATERIALS, "");
    }

    private void openChestOutfitMaterials(Player player) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        if (!plugin.outfits().unlocked(stats)) {
            plugin.messages().send(player, "outfit-locked", Map.of());
            return;
        }
        GuiHolder holder = new GuiHolder(GuiType.OUTFIT, "materials");
        Inventory inventory = base(holder, 54,
                "<gold><bold>Outfit Materials</bold></gold> <dark_gray>» <gray>"
                        + stats.ownedMaterials().size() + "/" + OutfitMaterial.values().length);
        OutfitMaterial[] materials = OutfitMaterial.values();
        for (int index = 0; index < materials.length; index++) {
            OutfitMaterial material = materials[index];
            boolean owned = stats.ownsMaterial(material.id());
            boolean selected = material.id().equals(stats.outfitMaterial());
            List<String> lore = new ArrayList<>();
            lore.add("<dark_gray><strikethrough>                          </strikethrough>");
            lore.add("<gray>Material: <white>" + material.displayName());
            if (owned) {
                lore.add(selected ? "<green><bold>Selected</bold>" : "<yellow>Click to wear this material!");
                if (selected && stats.outfitTrim().isBlank()) {
                    lore.add("<yellow>Choose a trim to wear this material.");
                }
            } else {
                lore.add("<red>Buy in the outfit store for <gold>" + Fmt.coins(material.price()) + "</gold>.");
            }
            inventory.setItem(CONTENT_SLOTS[index], items.build(material.icon(),
                    (owned ? "<gold>" : "<dark_gray>") + "<bold>" + material.displayName() + "</bold>",
                    lore, owned ? "outfit-material" : null, owned ? material.id() : null, selected));
        }
        boolean noMaterial = stats.outfitMaterial().isBlank();
        inventory.setItem(24, items.build(Material.BARRIER,
                "<gray><bold>No Material</bold>",
                List.of("<gray>Clear the selected trim material.",
                        noMaterial ? "<green><bold>Selected</bold>" : "<yellow>Click to clear the material!"),
                "outfit-material", "none", noMaterial));
        inventory.setItem(45, items.build(Material.ARROW,
                "<white><bold>Back</bold></white>",
                List.of("<gray>Return to the outfit editor."),
                "back", "outfit", false));
        titleAndClose(inventory, 54);
        player.openInventory(inventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.PAGE);
    }

    public void openOutfitStore(Player player) {
        route(player, BetaScreen.OUTFIT_STORE, "");
    }

    private void openChestOutfitStore(Player player) {
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        if (!plugin.outfits().unlocked(stats)) {
            plugin.messages().send(player, "outfit-locked", Map.of());
            return;
        }
        GuiHolder holder = new GuiHolder(GuiType.OUTFIT_STORE, "");
        Inventory inventory = base(holder, 54,
                "<gold><bold>Outfit Store</bold></gold> <dark_gray>» <gray>"
                        + Fmt.coins(stats.coins()) + " coins");
        inventory.setItem(4, items.build(Material.EMERALD,
                "<gold><bold>Outfit Store</bold></gold>",
                List.of(
                        "<dark_gray><strikethrough>                          </strikethrough>",
                        "<gray>Buy trims and materials for 600 coins each.",
                        "<gray>Each purchase is permanent.",
                        "<gray>Your coins: <gold>" + Fmt.coins(stats.coins()),
                        "<dark_gray><strikethrough>                          </strikethrough>"
                ), null, null, false));

        OutfitTrim[] trims = OutfitTrim.values();
        for (int index = 0; index < trims.length; index++) {
            OutfitTrim trim = trims[index];
            boolean owned = stats.ownsTrim(trim.id());
            List<String> lore = new ArrayList<>();
            lore.add("<dark_gray><strikethrough>                          </strikethrough>");
            lore.add("<gray>Pattern: <white>" + trim.displayName());
            lore.add("<gray>Price: <gold>" + Fmt.coins(trim.price()));
            lore.add(owned ? "<green><bold>Owned</bold>" : "<yellow>Click to buy!");
            inventory.setItem(OUTFIT_TRIM_SLOTS[index], items.build(Material.SMITHING_TABLE,
                    (owned ? "<green>" : "<aqua>") + "<bold>" + trim.displayName() + " Trim</bold>",
                    lore, owned ? null : "outfit-buy-trim", owned ? null : trim.id(), owned));
        }

        OutfitMaterial[] materials = OutfitMaterial.values();
        for (int index = 0; index < materials.length; index++) {
            OutfitMaterial material = materials[index];
            boolean owned = stats.ownsMaterial(material.id());
            List<String> lore = new ArrayList<>();
            lore.add("<dark_gray><strikethrough>                          </strikethrough>");
            lore.add("<gray>Material: <white>" + material.displayName());
            lore.add("<gray>Price: <gold>" + Fmt.coins(material.price()));
            lore.add(owned ? "<green><bold>Owned</bold>" : "<yellow>Click to buy!");
            inventory.setItem(OUTFIT_MATERIAL_SLOTS[index], items.build(material.icon(),
                    (owned ? "<green>" : "<gold>") + "<bold>" + material.displayName()
                            + " Material</bold>",
                    lore, owned ? null : "outfit-buy-material", owned ? null : material.id(), owned));
        }

        inventory.setItem(45, items.build(Material.ARROW,
                "<white><bold>Back</bold></white>",
                List.of("<gray>Return to the outfit editor."),
                "back", "outfit", false));
        titleAndClose(inventory, 54);
        player.openInventory(inventory);
        plugin.sounds().play(player, dev.openfish.util.UiSound.PAGE);
    }

    public void sendHelp(CommandSender sender) {
        boolean admin = sender.hasPermission("openfish.admin");
        plugin.messages().sendRaw(sender, "<dark_gray><strikethrough>                                        </strikethrough>");
        plugin.messages().sendRaw(sender, "<aqua><bold>OpenFish</bold></aqua> <dark_gray>v" + plugin.getDescription().getVersion());
        if (admin) {
            plugin.messages().sendRaw(sender, "<yellow>/openfish create <gray>[radius=5] [shape=circle|sphere|square|cube] [name=slug]");
            plugin.messages().sendRaw(sender, "<yellow>/openfish list <gray>[page] <dark_gray>| <yellow>/openfish tp <gray><spot>");
            plugin.messages().sendRaw(sender, "<yellow>/openfish delete <gray><spot> confirm <dark_gray>| <yellow>/openfish rename <gray><spot> <name>");
            plugin.messages().sendRaw(sender, "<yellow>/openfish toggle <gray><spot>");
        }
        plugin.messages().sendRaw(sender, admin
                ? "<yellow>/openfish stats <gray>[player]"
                : "<yellow>/openfish stats");
        plugin.messages().sendRaw(sender, "<yellow>/openfish quests <gray>[reroll] Daily and weekly quests");
        plugin.messages().sendRaw(sender, "<yellow>/openfish spot <gray>[name] Inspect a fishing spot and its conditions");
        plugin.messages().sendRaw(sender, "<yellow>/openfish outfit <gray>Prestige outfit colors, trims and materials");
        if (sender.hasPermission("openfish.alerts")) {
            plugin.messages().sendRaw(sender, "<yellow>/openfish alerts <gray>Toggle AutoFish/Cast and AutoFish/Reel alerts.");
        }
        if (admin) {
            plugin.messages().sendRaw(sender, "<yellow>/openfish config <gray>[key] [value]");
            plugin.messages().sendRaw(sender, "<yellow>/openfish debug <gray>[player] <dark_gray>| <gray>AutoFish timings and AFK state");
            plugin.messages().sendRaw(sender, "<yellow>/openfish gui <gray>| <yellow>/openfish reload");
        }
        List<String> rodOptions = new ArrayList<>();
        rodOptions.add("info");
        if (sender.hasPermission("openfish.rod.name")) {
            rodOptions.add("name");
        }
        if (sender.hasPermission("openfish.rod.lore")) {
            rodOptions.add("lore");
        }
        if (sender.hasPermission("openfish.rod.enchant")) {
            rodOptions.add("enchant");
        }
        plugin.messages().sendRaw(sender, "<yellow>/openfish rod <gray>[claim|" + String.join("|", rodOptions) + "]");
        if (admin) {
            plugin.messages().sendRaw(sender, "<yellow>/openfish rod give <gray><player> <dark_gray>| <yellow>/openfish rod xp <player> <amount>");
            plugin.messages().sendRaw(sender, "<yellow>/openfish rod list <gray>| <yellow>/openfish rod setxp <player> <xp>");
        }
        plugin.messages().sendRaw(sender, "<yellow>/openfish gui <gray>Upgrade, enchant and rename your rod.");
        plugin.messages().sendRaw(sender, "<yellow>/openfish achievements <gray>View your fishing milestones.");
        plugin.messages().sendRaw(sender, "<gray>Junk sells for coins; spend them on rod levels in the rod menu.");
        plugin.messages().sendRaw(sender, "<dark_gray>Custom rods cannot be enchanted in an anvil or enchanting table.");
        if (admin) {
            plugin.messages().sendRaw(sender, "<yellow>/openfish autorod <gray>[wand|info|clear]");
            plugin.messages().sendRaw(sender, "<yellow>/openfish leaderboard <gray>create <best_streak|level|biggest|total|species>"
                    + " <dark_gray>| <yellow>remove <dark_gray>| <yellow>list <dark_gray>| <yellow>clear");
            plugin.messages().sendRaw(sender, "<yellow>/openfish contest <gray>[start [seconds]|stop|status]");
        }
        plugin.messages().sendRaw(sender, "<dark_gray><strikethrough>                                        </strikethrough>");
    }

    public static TopMode parseTopMode(String value) {
        try {
            return TopMode.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException exception) {
            return TopMode.BIGGEST;
        }
    }

    public enum TopMode {
        BIGGEST,
        TOTAL
    }
}
