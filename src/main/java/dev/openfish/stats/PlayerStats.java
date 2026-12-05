package dev.openfish.stats;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class PlayerStats {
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
    private boolean alertsEnabled;
    private long coins;
    private int currentStreak;
    private int bestStreak;
    private final List<CatchRecord> history = new ArrayList<>();

    public PlayerStats(UUID uuid, String name) {
        this(uuid, name, 0, 0, null, null, null, 0, "", "", 0, 0, false, 0, 0, 0, List.of());
    }

    public PlayerStats(UUID uuid, String name, int totalFish, double totalWeight,
                       CatchRecord biggest, CatchRecord smallest, CatchRecord last,
                       long xp, String rodName, String rodLore, int lureLevel, int luckLevel,
                       boolean alertsEnabled, long coins, int currentStreak, int bestStreak,
                       List<CatchRecord> history) {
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
        this.lureLevel = Math.max(0, Math.min(3, lureLevel));
        this.luckLevel = Math.max(0, Math.min(3, luckLevel));
        this.alertsEnabled = alertsEnabled;
        this.coins = Math.max(0, coins);
        this.bestStreak = Math.max(0, bestStreak);
        this.currentStreak = Math.max(0, Math.min(currentStreak, this.bestStreak));
        if (history != null) {
            this.history.addAll(history);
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
            this.xp = Math.max(0, this.xp + amount);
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
        this.lureLevel = Math.max(0, Math.min(3, lureLevel));
    }

    public int luckLevel() {
        return luckLevel;
    }

    public void setLuckLevel(int luckLevel) {
        this.luckLevel = Math.max(0, Math.min(3, luckLevel));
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
            this.coins = Math.max(0, this.coins + amount);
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

    public RecordUpdate add(CatchRecord record, String playerName, boolean streakHit, int historyLimit) {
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

        currentStreak = streakHit ? currentStreak + 1 : 0;
        if (currentStreak > bestStreak) {
            bestStreak = currentStreak;
        }

        history.add(0, record);
        int limit = Math.max(1, historyLimit);
        while (history.size() > limit) {
            history.remove(history.size() - 1);
        }

        return new RecordUpdate(newBiggest, newSmallest, previousBiggest, previousSmallest,
                currentStreak, bestStreak, streakHit);
    }

    public record RecordUpdate(
            boolean newBiggest,
            boolean newSmallest,
            CatchRecord previousBiggest,
            CatchRecord previousSmallest,
            int currentStreak,
            int bestStreak,
            boolean streakHit
    ) {
    }
}
