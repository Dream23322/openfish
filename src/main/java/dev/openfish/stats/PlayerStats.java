package dev.openfish.stats;

import dev.openfish.fishing.Bait;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class PlayerStats {
    /**
     * Absolute storage ceiling. The configured {@code rods.max-enchant-level}
     * is enforced where points are spent, so a lowered cap never rewrites data.
     */
    private static final int MAX_ENCHANT_LEVEL = 50;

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
    private int baitLevel;
    private boolean alertsEnabled;
    private long coins;
    private int currentStreak;
    private int bestStreak;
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
        this.baitLevel = Math.max(1, Math.min(Bait.MAX_LEVEL, baitLevel));
        this.alertsEnabled = alertsEnabled;
        this.coins = Math.max(0, coins);
        this.bestStreak = Math.max(0, bestStreak);
        this.currentStreak = Math.max(0, Math.min(currentStreak, this.bestStreak));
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
