package dev.openfish.outfit;

import dev.openfish.OpenFishPlugin;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.Fmt;
import dev.openfish.util.UiSound;
import org.bukkit.entity.Player;

import java.util.Map;

/**
 * The prestige outfit: one free leather set at prestige 1, one new color per
 * prestige, and trim patterns and trim materials sold for 600 coins each.
 */
public final class OutfitManager {
    private final OpenFishPlugin plugin;
    private final OutfitItemFactory items;

    public OutfitManager(OpenFishPlugin plugin) {
        this.plugin = plugin;
        this.items = new OutfitItemFactory(plugin);
    }

    public OutfitItemFactory items() {
        return items;
    }

    public boolean enabled() {
        return plugin.config().outfitEnabled();
    }

    public boolean unlocked(PlayerStats stats) {
        return enabled() && stats != null && stats.prestige() >= 1;
    }

    public int unlockedColorCount(PlayerStats stats) {
        return unlocked(stats) ? OutfitColor.unlockedCount(stats.prestige()) : 0;
    }

    /** Called by the prestige path after the new prestige count is stored. */
    public void onPrestige(Player player, int prestige) {
        if (prestige <= 0 || !enabled()) {
            return;
        }
        PlayerStats stats = stats(player);
        if (prestige == 1) {
            if (items.giveSet(player, stats)) {
                plugin.messages().send(player, "outfit-given", Map.of());
            } else {
                plugin.messages().send(player, "outfit-inventory-full", Map.of());
            }
        }
        if (prestige <= OutfitColor.values().length) {
            OutfitColor color = OutfitColor.byIndex(prestige - 1);
            plugin.messages().send(player, "outfit-color-unlocked", Map.of(
                    "color-name", color.displayName(),
                    "color-hex", color.hex()
            ));
        }
    }

    public boolean giveOutfit(Player player) {
        PlayerStats stats = stats(player);
        if (!unlocked(stats)) {
            plugin.messages().send(player, "outfit-locked", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (items.hasFullSet(player)) {
            plugin.messages().send(player, "outfit-already", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (!items.giveSet(player, stats)) {
            plugin.messages().send(player, "outfit-inventory-full", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        plugin.messages().send(player, "outfit-given", Map.of());
        plugin.sounds().play(player, UiSound.SUCCESS);
        return true;
    }

    public boolean setColor(Player player, int index) {
        PlayerStats stats = stats(player);
        if (!unlocked(stats)) {
            plugin.messages().send(player, "outfit-locked", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (index < 0 || index >= unlockedColorCount(stats)) {
            OutfitColor color = OutfitColor.byIndex(index);
            plugin.messages().send(player, "outfit-color-locked", Map.of(
                    "prestige", Integer.toString(color.unlockPrestige())
            ));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        OutfitColor color = OutfitColor.byIndex(index);
        stats.setOutfitColor(index);
        plugin.stats().markDirty();
        items.refresh(player, stats);
        plugin.messages().send(player, "outfit-color-set", Map.of(
                "color-name", color.displayName()
        ));
        plugin.sounds().play(player, UiSound.SUCCESS);
        return true;
    }

    public boolean setTrim(Player player, String id) {
        PlayerStats stats = stats(player);
        if (!unlocked(stats)) {
            plugin.messages().send(player, "outfit-locked", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (id == null || id.isBlank() || id.equalsIgnoreCase("none")) {
            stats.setOutfitTrim("");
            plugin.stats().markDirty();
            items.refresh(player, stats);
            plugin.messages().send(player, "outfit-trim-set", Map.of("trim", "None"));
            plugin.sounds().play(player, UiSound.SUCCESS);
            return true;
        }
        OutfitTrim trim = OutfitTrim.byId(id);
        if (trim == null) {
            plugin.messages().send(player, "outfit-invalid", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (!stats.ownsTrim(trim.id())) {
            plugin.messages().send(player, "outfit-trim-locked", Map.of("trim", trim.displayName()));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        stats.setOutfitTrim(trim.id());
        plugin.stats().markDirty();
        items.refresh(player, stats);
        plugin.messages().send(player, "outfit-trim-set", Map.of("trim", trim.displayName()));
        plugin.sounds().play(player, UiSound.SUCCESS);
        return true;
    }

    public boolean setMaterial(Player player, String id) {
        PlayerStats stats = stats(player);
        if (!unlocked(stats)) {
            plugin.messages().send(player, "outfit-locked", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (id == null || id.isBlank() || id.equalsIgnoreCase("none")) {
            stats.setOutfitMaterial("");
            plugin.stats().markDirty();
            items.refresh(player, stats);
            plugin.messages().send(player, "outfit-material-set", Map.of("material", "None"));
            plugin.sounds().play(player, UiSound.SUCCESS);
            return true;
        }
        OutfitMaterial material = OutfitMaterial.byId(id);
        if (material == null) {
            plugin.messages().send(player, "outfit-invalid", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (!stats.ownsMaterial(material.id())) {
            plugin.messages().send(player, "outfit-material-locked", Map.of(
                    "material", material.displayName()
            ));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        stats.setOutfitMaterial(material.id());
        plugin.stats().markDirty();
        items.refresh(player, stats);
        plugin.messages().send(player, "outfit-material-set", Map.of(
                "material", material.displayName()
        ));
        plugin.sounds().play(player, UiSound.SUCCESS);
        return true;
    }

    public boolean buyTrim(Player player, String id) {
        PlayerStats stats = stats(player);
        if (!unlocked(stats)) {
            plugin.messages().send(player, "outfit-locked", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        OutfitTrim trim = OutfitTrim.byId(id);
        if (trim == null) {
            plugin.messages().send(player, "outfit-invalid", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (stats.ownsTrim(trim.id())) {
            plugin.messages().send(player, "outfit-already-owned", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        long price = trim.price();
        if (!stats.spendCoins(price)) {
            plugin.messages().send(player, "outfit-no-coins", Map.of(
                    "coins", Fmt.coins(price),
                    "balance", Fmt.coins(stats.coins())
            ));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        stats.unlockTrim(trim.id());
        plugin.stats().markDirty();
        plugin.messages().send(player, "outfit-trim-bought", Map.of(
                "trim", trim.displayName(),
                "coins", Fmt.coins(price)
        ));
        plugin.sounds().play(player, UiSound.SUCCESS);
        return true;
    }

    public boolean buyMaterial(Player player, String id) {
        PlayerStats stats = stats(player);
        if (!unlocked(stats)) {
            plugin.messages().send(player, "outfit-locked", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        OutfitMaterial material = OutfitMaterial.byId(id);
        if (material == null) {
            plugin.messages().send(player, "outfit-invalid", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        if (stats.ownsMaterial(material.id())) {
            plugin.messages().send(player, "outfit-already-owned", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        long price = material.price();
        if (!stats.spendCoins(price)) {
            plugin.messages().send(player, "outfit-no-coins", Map.of(
                    "coins", Fmt.coins(price),
                    "balance", Fmt.coins(stats.coins())
            ));
            plugin.sounds().play(player, UiSound.ERROR);
            return false;
        }
        stats.unlockMaterial(material.id());
        plugin.stats().markDirty();
        plugin.messages().send(player, "outfit-material-bought", Map.of(
                "material", material.displayName(),
                "coins", Fmt.coins(price)
        ));
        plugin.sounds().play(player, UiSound.SUCCESS);
        return true;
    }

    public void refresh(Player player) {
        PlayerStats stats = plugin.stats().get(player.getUniqueId());
        if (stats != null) {
            items.refresh(player, stats);
        }
    }

    private PlayerStats stats(Player player) {
        return plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
    }
}
