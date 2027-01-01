package dev.openfish.rod;

import dev.openfish.OpenFishPlugin;
import dev.openfish.api.CustomRodView;
import dev.openfish.quest.Quest;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.Text;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class CustomRodItemFactory {
    private final OpenFishPlugin plugin;
    private final NamespacedKey ownerKey;
    private final NamespacedKey levelKey;
    private final NamespacedKey weightKey;
    private final NamespacedKey multiHookKey;

    public CustomRodItemFactory(OpenFishPlugin plugin) {
        this.plugin = plugin;
        this.ownerKey = new NamespacedKey(plugin, "custom-rod-owner");
        this.levelKey = new NamespacedKey(plugin, "custom-rod-level");
        this.weightKey = new NamespacedKey(plugin, "custom-rod-weight");
        this.multiHookKey = new NamespacedKey(plugin, "custom-rod-multi-hook");
    }

    public ItemStack create(CustomRodView view) {
        ItemStack stack = new ItemStack(org.bukkit.Material.FISHING_ROD);
        ItemMeta meta = stack.getItemMeta();
        RodRank rank = RodRank.forLevel(view.level(), view.maxLevel());

        if (view.customName().isBlank()) {
            meta.displayName(Text.parse("<" + rank.color() + "><bold>Custom Fishing Rod</bold>"));
        } else {
            meta.displayName(Component.text(view.customName(), NamedTextColor.WHITE, TextDecoration.BOLD)
                    .decoration(TextDecoration.ITALIC, false));
        }

        List<Component> lore = new ArrayList<>();
        lore.add(Text.parse("<dark_gray><strikethrough>                    </strikethrough>"));
        String stars = view.prestigeStars();
        lore.add(Text.parse("<gray>Level <aqua>" + view.level() + "</aqua>"
                + (stars.isEmpty() ? "" : " <gold>" + stars) + " <dark_gray>| <gray>Rank <"
                + rank.color() + ">" + rank.displayName()));
        if (view.prestige() > 0) {
            int bonus = (int) Math.round(plugin.config().rodPrestigeXpBonus() * 100 * view.prestige());
            lore.add(Text.parse("<gold>Prestige " + view.prestige() + "</gold> <dark_gray>| <gray>+"
                    + bonus + "% catch XP"));
            lore.add(Text.parse("<gray>Prestige bonus: <green>+"
                    + plugin.rods().prestigeEnchantPointBonus(view.prestige())
                    + " enchant points</green> <dark_gray>| <gray>max "
                    + plugin.rods().maxEnchantLevel(view.prestige()) + " per enchant"));
        }
        PlayerStats ownerStats = plugin.stats().get(view.owner());
        int multiHookLevel = ownerStats == null ? 0 : ownerStats.multiHookLevel();
        if (ownerStats != null && plugin.quests().enabled()) {
            int questsDone = plugin.quests().completedCount(ownerStats);
            int questsTotal = plugin.quests().active(ownerStats).size();
            lore.add(Text.parse("<gray>Quests <white>" + questsDone + "</white>/<white>"
                    + questsTotal + "</white> <gray>done"));
            Quest nextQuest = plugin.quests().nextUnfinished(ownerStats);
            if (nextQuest != null) {
                lore.add(Text.parse("<dark_gray>" + plugin.quests().description(nextQuest, ownerStats)
                        + " <white>" + plugin.quests().progressCount(ownerStats, nextQuest)
                        + "/" + plugin.quests().target(nextQuest, ownerStats)));
            }
        }
        RodManager.Unlock nextUnlock = plugin.rods().nextUnlock(view.level(), view.prestige());
        if (nextUnlock == null) {
            lore.add(Text.parse("<gold>Maximum level reached"));
            if (plugin.rods().maxPrestige() > 0 && view.prestige() < plugin.rods().maxPrestige()) {
                RodManager.PrestigeEnchantGain gain = plugin.rods().nextPrestigeEnchantGain(view.prestige());
                lore.add(Text.parse("<yellow>Prestige ready: <white>/openfish prestige"));
                if (gain.points() > 0 && gain.raisesCap()) {
                    lore.add(Text.parse("<gray>Prestige gives <green>+" + gain.points()
                            + " enchant points</green> <dark_gray>| <gray>max <green>"
                            + gain.maxEnchantLevel() + "</green> per enchant"));
                } else if (gain.points() > 0) {
                    lore.add(Text.parse("<gray>Prestige gives <green>+" + gain.points()
                            + " enchant points</green>"));
                } else if (gain.raisesCap()) {
                    lore.add(Text.parse("<gray>Prestige raises max enchant to <green>"
                            + gain.maxEnchantLevel() + "</green> per enchant"));
                }
            }
        } else {
            lore.add(Text.parse("<dark_gray>Next: Level " + nextUnlock.level()
                    + " <dark_gray>— <gray>" + nextUnlock.label()));
        }
        if (view.level() >= view.maxLevel()) {
            lore.add(Text.parse("<gray>XP: <aqua>" + view.xp() + "</aqua> <dark_gray>(max level)"));
        } else {
            lore.add(Text.parse("<gray>XP: <aqua>" + view.xp() + "</aqua><dark_gray>/</dark_gray><white>"
                    + view.xpForNextLevel()));
        }
        if (!view.customLore().isBlank()) {
            lore.add(Component.text(view.customLore(), NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false));
        }

        if (view.lureLevel() > 0) {
            String tuning = "";
            if (ownerStats != null) {
                int percent = plugin.rods().lureTuningPercent(view.lureLevel(), ownerStats.currentStreak());
                tuning = " <dark_gray>| <gray>streak tuning <white>" + percent + "%";
            }
            lore.add(Text.parse("<gray>Lure <white>" + view.lureLevel() + tuning));
        }
        if (view.luckLevel() > 0) {
            lore.add(Text.parse("<gray>Luck of the Sea <white>" + view.luckLevel()));
        }
        if (view.weightLevel() > 0) {
            lore.add(Text.parse("<gray>Weight <white>" + view.weightLevel()));
        }
        if (multiHookLevel > 0) {
            lore.add(Text.parse("<gray>Multi-Hook <white>" + multiHookLevel
                    + "</white> <dark_gray>| <gray>"
                    + Math.round(plugin.rods().multiHookChance(ownerStats) * 100)
                    + "% chance for a second fish"));
        }

        int loreLevel = plugin.config().rodLoreLevel();
        int nameLevel = plugin.config().rodNameLevel();
        if (view.level() < loreLevel) {
            lore.add(Text.parse("<dark_gray>Level " + loreLevel + ": custom lore"));
        }
        if (view.level() < nameLevel) {
            lore.add(Text.parse("<dark_gray>Level " + nameLevel + ": custom name"));
        }
        if (view.enchantPointsAvailable() > 0) {
            lore.add(Text.parse("<yellow>" + view.enchantPointsAvailable()
                    + " enchant point(s) available"));
            lore.add(Text.parse("<yellow>Spend them in <white>/openfish gui"));
        } else if (view.enchantPoints() > 0) {
            lore.add(Text.parse("<dark_gray>Enchant points used: " + view.enchantPointsUsed()
                    + "/" + view.enchantPoints()));
        }
        lore.add(Text.parse("<dark_gray>All "
                + (plugin.rods().enchantCount(view.prestige()) == 4 ? "four" : "three")
                + " enchants need " + plugin.rods().maxEnchantPoints(view.prestige())
                + " points"));

        lore.add(Text.parse("<dark_gray><strikethrough>                    </strikethrough>"));
        lore.add(Text.parse("<dark_gray>OpenFish"));
        meta.lore(lore);

        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE);
        meta.setUnbreakable(true);
        if (view.lureLevel() > 0) {
            meta.addEnchant(Enchantment.LURE, view.lureLevel(), true);
        }
        if (view.luckLevel() > 0) {
            meta.addEnchant(Enchantment.LUCK_OF_THE_SEA, view.luckLevel(), true);
        }
        // Weight is an OpenFish enchantment, not a vanilla one. The item keeps
        // a copy for its tooltip and so a stale rod is recognizable; gameplay
        // reads the authoritative level from the player's stats.
        applyWeightLevel(meta, view.weightLevel());
        applyMultiHookLevel(meta, multiHookLevel);

        meta.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING, view.owner().toString());
        meta.getPersistentDataContainer().set(levelKey, PersistentDataType.LONG, (long) view.level());
        stack.setItemMeta(meta);
        return stack;
    }

    public boolean isCustomRod(ItemStack stack) {
        return owner(stack) != null;
    }

    public UUID owner(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || stack.getItemMeta() == null) {
            return null;
        }
        String owner = stack.getItemMeta().getPersistentDataContainer()
                .get(ownerKey, PersistentDataType.STRING);
        if (owner == null) {
            return null;
        }
        try {
            return UUID.fromString(owner);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    public int level(ItemStack stack) {
        if (stack == null || stack.getItemMeta() == null) {
            return 0;
        }
        Long level = stack.getItemMeta().getPersistentDataContainer()
                .get(levelKey, PersistentDataType.LONG);
        return level == null ? 0 : level.intValue();
    }

    /**
     * Writes the OpenFish Weight level into an item's data. The copy is for the
     * item's tooltip; gameplay reads the authoritative level from stats.
     */
    public void applyWeightLevel(ItemMeta meta, int level) {
        meta.getPersistentDataContainer().set(weightKey, PersistentDataType.INTEGER,
                Math.max(0, level));
    }

    /** Weight enchant level stored on a custom rod, or 0 for anything else. */
    public int weightLevel(ItemStack stack) {
        if (stack == null || stack.getItemMeta() == null) {
            return 0;
        }
        Integer level = stack.getItemMeta().getPersistentDataContainer()
                .get(weightKey, PersistentDataType.INTEGER);
        return level == null ? 0 : Math.max(0, level);
    }

    /**
     * Writes the Multi-Hook level into an item's data so a stale container rod
     * is recognizable when its owner's stats no longer have that enchant.
     */
    public void applyMultiHookLevel(ItemMeta meta, int level) {
        meta.getPersistentDataContainer().set(multiHookKey, PersistentDataType.INTEGER,
                Math.max(0, level));
    }

    /** Multi-Hook level stored on a custom rod, or 0 for anything else. */
    public int multiHookLevel(ItemStack stack) {
        if (stack == null || stack.getItemMeta() == null) {
            return 0;
        }
        Integer level = stack.getItemMeta().getPersistentDataContainer()
                .get(multiHookKey, PersistentDataType.INTEGER);
        return level == null ? 0 : Math.max(0, level);
    }

}
