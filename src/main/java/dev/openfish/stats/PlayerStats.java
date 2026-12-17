package dev.openfish.stats;

import dev.openfish.fishing.Bait;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class PlayerStats {
    /**
     * Absolute storage ceiling. The configured {@code rods.max-enchant-level}
     * is enforced where points are spent, so a lowered cap never rewrites data.
     */
    public static final int MAX_ENCHANT_LEVEL = 50;
    /** Highest stored outfit color index; the palette has ten colors. */
    public static final int MAX_OUTFIT_COLOR = 9;

    private final UUID uuid;
    private String name;
    private int totalFish;
    private double totalWeight;
    private CatchRecord biggest;
    private CatchRecord smallest;
    private CatchRecord last;
    private long xp;
    private String rodName;
    private String rodLore;
    private int lureLevel;
    private int luckLevel;
    private int weightLevel;
    private int multiHookLevel;
    private int outfitColor;
    private String outfitTrim = "";
    private String outfitStyle = "classic";
    private final Set<String> ownedTrims = new LinkedHashSet<>();
    private final Set<String> ownedStyles = new LinkedHashSet<>(Set.of("classic"));
    private int baitLevel;
    private boolean alertsEnabled;
    private long coins;
    private int currentStreak;
    private int bestStreak;
    private int prestige;
    private int questsCompleted;
    private final Map<String, QuestState> quests = new LinkedHashMap<>();
    private final List<CatchRecord> history = new ArrayList<>();
    private final Set<String> achievements = new LinkedHashSet<>();
    private final Map<String, SpeciesRecord> species = new LinkedHashMap<>();

    public PlayerStats(UUID uuid, String name) {
        this(uuid, name, 0, 0, null, null, null, 0, "", "", 0, 0, 0, 1, false, 0, 0, 0,
                List.of(), Set.of());
    }

    public PlayerStats(UUID uuid, String name, int totalFish, double totalWeight,
                       CatchRecord biggest, CatchRecord smallest, CatchRecord last,
                       long xp, String rodName, String rodLore, int lureLevel, int luckLevel,
                       int weightLevel, int baitLevel, boolean alertsEnabled, long coins,
                       int currentStreak, int bestStreak, List<CatchRecord> history) {
        this(uuid, name, totalFish, totalWeight, biggest, smallest, last, xp, rodName, rodLore,
                lureLevel, luckLevel, weightLevel, baitLevel, alertsEnabled, coins,
                currentStreak, bestStreak, history, Set.of());
    }

    public PlayerStats(UUID uuid, String name, int totalFish, double totalWeight,
                       CatchRecord biggest, CatchRecord smallest, CatchRecord last,
                       long xp, String rodName, String rodLore, int lureLevel, int luckLevel,
                       int weightLevel, int baitLevel, boolean alertsEnabled, long coins,
                       int currentStreak, int bestStreak, List<CatchRecord> history,
                       Set<String> achievements) {
        this(uuid, name, totalFish, totalWeight, biggest, smallest, last, xp, rodName, rodLore,
                lureLevel, luckLevel, weightLevel, baitLevel, alertsEnabled, coins,
                currentStreak, bestStreak, history, achievements, Map.of());
    }

    public PlayerStats(UUID uuid, String name, int totalFish, double totalWeight,
                       CatchRecord biggest, CatchRecord smallest, CatchRecord last,
                       long xp, String rodName, String rodLore, int lureLevel, int luckLevel,
                       int weightLevel, int baitLevel, boolean alertsEnabled, long coins,
                       int currentStreak, int bestStreak, List<CatchRecord> history,
                       Set<String> achievements, Map<String, SpeciesRecord> speciesRecords) {
        this(uuid, name, totalFish, totalWeight, biggest, smallest, last, xp, rodName, rodLore,
                lureLevel, luckLevel, weightLevel, baitLevel, alertsEnabled, coins,
                currentStreak, bestStreak, history, achievements, speciesRecords, 0);
    }

    public PlayerStats(UUID uuid, String name, int totalFish, double totalWeight,
                       CatchRecord biggest, CatchRecord smallest, CatchRecord last,
                       long xp, String rodName, String rodLore, int lureLevel, int luckLevel,
                       int weightLevel, int baitLevel, boolean alertsEnabled, long coins,
                       int currentStreak, int bestStreak, List<CatchRecord> history,
                       Set<String> achievements, Map<String, SpeciesRecord> speciesRecords,
                       int prestige) {
        this(uuid, name, totalFish, totalWeight, biggest, smallest, last, xp, rodName, rodLore,
                lureLevel, luckLevel, weightLevel, baitLevel, alertsEnabled, coins,
                currentStreak, bestStreak, history, achievements, speciesRecords, prestige,
                Map.of(), 0);
    }

    public PlayerStats(UUID uuid, String name, int totalFish, double totalWeight,
                       CatchRecord biggest, CatchRecord smallest, CatchRecord last,
                       long xp, String rodName, String rodLore, int lureLevel, int luckLevel,
                       int weightLevel, int baitLevel, boolean alertsEnabled, long coins,
                       int currentStreak, int bestStreak, List<CatchRecord> history,
                       Set<String> achievements, Map<String, SpeciesRecord> speciesRecords,
                       int prestige, Map<String, QuestState> questStates, int questsCompleted) {
        this.uuid = uuid;
        this.name = name == null ? "?" : name;
        this.totalFish = Math.max(0, totalFish);
        this.totalWeight = Math.max(0, totalWeight);
        this.biggest = biggest;
        this.smallest = smallest;
        this.last = last;
        this.xp = Math.max(0, xp);
        this.rodName = rodName == null ? "" : rodName;
        this.rodLore = rodLore == null ? "" : rodLore;
        this.lureLevel = Math.max(0, Math.min(MAX_ENCHANT_LEVEL, lureLevel));
        this.luckLevel = Math.max(0, Math.min(MAX_ENCHANT_LEVEL, luckLevel));
        this.weightLevel = Math.max(0, Math.min(MAX_ENCHANT_LEVEL, weightLevel));
        this.multiHookLevel = 0;
        this.outfitColor = 0;
        this.baitLevel = Math.max(1, Math.min(Bait.MAX_LEVEL, baitLevel));
        this.alertsEnabled = alertsEnabled;
        this.coins = Math.max(0, coins);
        this.bestStreak = Math.max(0, bestStreak);
        this.currentStreak = Math.max(0, Math.min(currentStreak, this.bestStreak));
        this.prestige = Math.max(0, prestige);
        this.questsCompleted = Math.max(0, questsCompleted);
        if (questStates != null) {
            for (Map.Entry<String, QuestState> entry : questStates.entrySet()) {
                if (entry.getKey() != null && !entry.getKey().isBlank() && entry.getValue() != null) {
                    this.quests.put(entry.getKey(), entry.getValue());
                }
            }
        }
        if (history != null) {
            this.history.addAll(history);
        }
        if (achievements != null) {
            for (String achievement : achievements) {
                unlockAchievement(achievement);
            }
        }
        if (speciesRecords != null) {
            for (Map.Entry<String, SpeciesRecord> entry : speciesRecords.entrySet()) {
                if (entry.getKey() != null && !entry.getKey().isBlank() && entry.getValue() != null) {
                    this.species.put(entry.getKey(), entry.getValue());
                }
            }
        }
    }

    public UUID uuid() {
        return uuid;
    }

    public String name() {
        return name;
    }

    public void setName(String name) {
        if (name != null && !name.isBlank()) {
            this.name = name;
        }
    }

    public int totalFish() {
        return totalFish;
    }

    public double totalWeight() {
        return totalWeight;
    }

    public double averageWeight() {
        return totalFish == 0 ? 0 : totalWeight / totalFish;
    }

    public CatchRecord biggest() {
        return biggest;
    }

    public CatchRecord smallest() {
        return smallest;
    }

    public CatchRecord last() {
        return last;
    }

    public long xp() {
        return xp;
    }

    public void setXp(long xp) {
        this.xp = Math.max(0, xp);
    }

    public void addXp(long amount) {
        if (amount > 0) {
            // Saturate instead of overflowing through a negative value, which
            // would silently reset a plugin-driven balance to zero.
            this.xp = this.xp > Long.MAX_VALUE - amount ? Long.MAX_VALUE : this.xp + amount;
        }
    }

    public String rodName() {
        return rodName;
    }

    public void setRodName(String rodName) {
        this.rodName = rodName == null ? "" : rodName;
    }

    public String rodLore() {
        return rodLore;
    }

    public void setRodLore(String rodLore) {
        this.rodLore = rodLore == null ? "" : rodLore;
    }

    public int lureLevel() {
        return lureLevel;
    }

    public void setLureLevel(int lureLevel) {
        this.lureLevel = Math.max(0, Math.min(MAX_ENCHANT_LEVEL, lureLevel));
    }

    public int luckLevel() {
        return luckLevel;
    }

    public void setLuckLevel(int luckLevel) {
        this.luckLevel = Math.max(0, Math.min(MAX_ENCHANT_LEVEL, luckLevel));
    }

    public int weightLevel() {
        return weightLevel;
    }

    public void setWeightLevel(int weightLevel) {
        this.weightLevel = Math.max(0, Math.min(MAX_ENCHANT_LEVEL, weightLevel));
    }

    /** Multi-Hook is the fourth rod enchant; it unlocks after prestige 1. */
    public int multiHookLevel() {
        return multiHookLevel;
    }

    public void setMultiHookLevel(int multiHookLevel) {
        this.multiHookLevel = Math.max(0, Math.min(MAX_ENCHANT_LEVEL, multiHookLevel));
    }

    /** Stored outfit color index, 0 (brown) through 9 (purple). */
    public int outfitColor() {
        return outfitColor;
    }

    public void setOutfitColor(int outfitColor) {
        this.outfitColor = Math.max(0, Math.min(MAX_OUTFIT_COLOR, outfitColor));
    }

    /** Selected trim id, or an empty string for no trim. */
    public String outfitTrim() {
        return outfitTrim;
    }

    public void setOutfitTrim(String outfitTrim) {
        this.outfitTrim = outfitTrim == null ? "" : outfitTrim.trim().toLowerCase(Locale.ROOT);
    }

    /** Selected outfit style id; classic is always owned. */
    public String outfitStyle() {
        return outfitStyle;
    }

    public void setOutfitStyle(String outfitStyle) {
        String value = outfitStyle == null ? "" : outfitStyle.trim().toLowerCase(Locale.ROOT);
        this.outfitStyle = value.isEmpty() ? "classic" : value;
    }

    public Set<String> ownedTrims() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(ownedTrims));
    }

    public boolean ownsTrim(String id) {
        return id != null && ownedTrims.contains(id.trim().toLowerCase(Locale.ROOT));
    }

    public void unlockTrim(String id) {
        if (id != null && !id.isBlank()) {
            ownedTrims.add(id.trim().toLowerCase(Locale.ROOT));
        }
    }

    public void setOwnedTrims(Collection<String> ids) {
        ownedTrims.clear();
        if (ids != null) {
            for (String id : ids) {
                unlockTrim(id);
            }
        }
    }

    public Set<String> ownedStyles() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(ownedStyles));
    }

    public boolean ownsStyle(String id) {
        return id != null && ownedStyles.contains(id.trim().toLowerCase(Locale.ROOT));
    }

    public void unlockStyle(String id) {
        if (id != null && !id.isBlank()) {
            ownedStyles.add(id.trim().toLowerCase(Locale.ROOT));
        }
    }

    public void setOwnedStyles(Collection<String> ids) {
        ownedStyles.clear();
        ownedStyles.add("classic");
        if (ids != null) {
            for (String id : ids) {
                unlockStyle(id);
            }
        }
    }

    public int baitLevel() {
        return baitLevel;
    }

    public void setBaitLevel(int baitLevel) {
        this.baitLevel = Math.max(1, Math.min(Bait.MAX_LEVEL, baitLevel));
    }

    public boolean alertsEnabled() {
        return alertsEnabled;
    }

    public void setAlertsEnabled(boolean alertsEnabled) {
        this.alertsEnabled = alertsEnabled;
    }

    public long coins() {
        return coins;
    }

    /** Resets the coin balance to zero. */
    public void clearCoins() {
        this.coins = 0;
    }

    public void addCoins(long amount) {
        if (amount > 0) {
            this.coins = this.coins > Long.MAX_VALUE - amount ? Long.MAX_VALUE : this.coins + amount;
        }
    }

    /** Spends coins only when the balance covers the price. */
    public boolean spendCoins(long amount) {
        if (amount <= 0) {
            return true;
        }
        if (this.coins < amount) {
            return false;
        }
        this.coins -= amount;
        return true;
    }

    public int currentStreak() {
        return currentStreak;
    }

    public int bestStreak() {
        return bestStreak;
    }

    /**
     * Prestiges completed at the level cap. A prestige raises the XP each
     * level needs and the catch XP this player earns, so the track is longer
     * than one climb from level 1 to the cap.
     */
    public int prestige() {
        return prestige;
    }

    public void setPrestige(int prestige) {
        this.prestige = Math.max(0, prestige);
    }

    /** Total quests this player has ever completed, across every rotation. */
    public int questsCompleted() {
        return questsCompleted;
    }

    public void incrementQuestsCompleted() {
        if (questsCompleted < Integer.MAX_VALUE) {
            questsCompleted++;
        }
    }

    /** One stored row per rotation quest; a missing id means zero progress. */
    public record QuestState(int progress, boolean completed) {
        public QuestState {
            progress = Math.max(0, progress);
        }
    }

    public QuestState questState(String questId) {
        return questId == null ? null : quests.get(questId);
    }

    /** Stable copy of the stored quest rows. */
    public Map<String, QuestState> questStates() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(quests));
    }

    public void setQuestState(String questId, int progress, boolean completed) {
        if (questId == null || questId.isBlank()) {
            return;
        }
        quests.put(questId, new QuestState(progress, completed));
    }

    /** Drops rows whose rotation is over; returns true when anything went. */
    public boolean retainQuests(Set<String> keep) {
        if (keep == null) {
            return false;
        }
        return quests.keySet().removeIf(id -> !keep.contains(id));
    }

    /** Newest first, capped by {@code stats.history-size}. */
    public List<CatchRecord> history() {
        return List.copyOf(history);
    }

    /** Stable copy of the achievement IDs this player has unlocked. */
    public Set<String> unlockedAchievements() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(achievements));
    }

    /** Stable copy of the fishing-log entries, keyed by species enum name. */
    public Map<String, SpeciesRecord> speciesRecords() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(species));
    }

    public SpeciesRecord speciesRecord(String speciesKey) {
        return speciesKey == null ? null : species.get(speciesKey);
    }

    public int speciesCount() {
        return species.size();
    }

    /**
     * Records one catch of a species. The first catch fills the entry; later
     * catches only raise the count and the personal bests.
     */
    public SpeciesUpdate recordSpecies(String speciesKey, double kg, double cm, long at) {
        if (speciesKey == null || speciesKey.isBlank()) {
            return new SpeciesUpdate(null, false);
        }
        SpeciesRecord previous = species.get(speciesKey);
        SpeciesRecord next = previous == null
                ? new SpeciesRecord(speciesKey, 1, kg, cm, at)
                : previous.withCatch(kg, cm, at);
        species.put(speciesKey, next);
        return new SpeciesUpdate(next, previous == null);
    }

    public record SpeciesUpdate(SpeciesRecord record, boolean first) {
    }

    /** Junk breaks the catch streak; any fish keeps it. */
    public void breakStreak() {
        currentStreak = 0;
    }

    public boolean hasAchievement(String id) {
        return id != null && achievements.contains(id);
    }

    /** @return true when this call unlocked a new achievement */
    public boolean unlockAchievement(String id) {
        return id != null && !id.isBlank() && achievements.add(id);
    }

    public RecordUpdate add(CatchRecord record, String playerName, int historyLimit) {
        CatchRecord previousBiggest = biggest;
        CatchRecord previousSmallest = smallest;
        boolean newBiggest = biggest == null || record.weightKg() > biggest.weightKg();
        boolean newSmallest = smallest == null || record.weightKg() < smallest.weightKg();

        if (newBiggest) {
            biggest = record;
        }
        if (newSmallest) {
            smallest = record;
        }
        totalFish++;
        totalWeight += record.weightKg();
        last = record;
        setName(playerName);

        currentStreak++;
        // Any recorded fish keeps the run alive; junk is handled by the
        // fishing listener and never reaches this method.
        if (currentStreak > bestStreak) {
            bestStreak = currentStreak;
        }

        history.add(0, record);
        int limit = Math.max(1, historyLimit);
        while (history.size() > limit) {
            history.remove(history.size() - 1);
        }

        return new RecordUpdate(newBiggest, newSmallest, previousBiggest, previousSmallest,
                currentStreak, bestStreak);
    }

    public record RecordUpdate(
            boolean newBiggest,
            boolean newSmallest,
            CatchRecord previousBiggest,
            CatchRecord previousSmallest,
            int currentStreak,
            int bestStreak
    ) {
    }
}
