package dev.openfish.outfit;

import dev.openfish.PluginTestBase;
import dev.openfish.stats.PlayerStats;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ColorableArmorMeta;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The prestige outfit, its color track, store and editor. */
class OutfitTest extends PluginTestBase {
    private PlayerMock angler() {
        PlayerMock player = server.addPlayer("Angler");
        plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        return player;
    }

    private PlayerStats statsOf(PlayerMock player) {
        return plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
    }

    private ItemStack piece(PlayerMock player, OutfitPiece piece) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (plugin.outfits().items().piece(item) == piece
                    && plugin.outfits().items().isOwnedBy(item, player.getUniqueId())) {
                return item;
            }
        }
        return null;
    }

    private String loreOf(ItemStack item) {
        List<Component> lore = item == null ? null : item.lore();
        if (lore == null) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        for (Component line : lore) {
            text.append(PlainTextComponentSerializer.plainText().serialize(line)).append('\n');
        }
        return text.toString();
    }

    @Test
    void prestigeOneGivesTheBrownOutfitAndOneColor() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        assertFalse(plugin.outfits().unlocked(stats));

        stats.setPrestige(1);
        plugin.outfits().onPrestige(player, 1);

        assertTrue(plugin.outfits().items().hasFullSet(player));
        assertEquals(1, plugin.outfits().unlockedColorCount(stats));
        assertEquals(0, stats.outfitColor());
        ItemStack jacket = piece(player, OutfitPiece.JACKET);
        assertNotNull(jacket);
        assertTrue(plugin.outfits().items().isOutfit(jacket));
        assertEquals(player.getUniqueId(), plugin.outfits().items().owner(jacket));
        ColorableArmorMeta meta = (ColorableArmorMeta) jacket.getItemMeta();
        assertEquals(OutfitColor.BROWN.bukkitColor(), meta.getColor());
        assertNull(meta.getTrim(), "a new outfit has no trim");
        assertTrue(loreOf(jacket).contains("Color: Brown"), loreOf(jacket));
    }

    @Test
    void colorsUnlockOnePerPrestigeAndEndWhiteBlackPurple() {
        assertEquals(1, OutfitColor.unlockedCount(1));
        assertEquals(10, OutfitColor.unlockedCount(10));
        assertEquals(List.of(OutfitColor.WHITE, OutfitColor.BLACK, OutfitColor.PURPLE),
                OutfitColor.unlocked(10).subList(7, 10));
        assertEquals(OutfitColor.BROWN, OutfitColor.unlocked(1).get(0));
    }

    @Test
    void aLockedColorCannotBeSelected() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        plugin.outfits().onPrestige(player, 1);

        assertFalse(plugin.outfits().setColor(player, 1));
        assertEquals(0, stats.outfitColor());
        assertTrue(plugin.outfits().setColor(player, 0));
    }

    @Test
    void trimsAndStylesAreBoughtWithCoinsAndApplied() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        plugin.outfits().onPrestige(player, 1);
        stats.addCoins(10_000);

        assertTrue(plugin.outfits().buyTrim(player, "coast"));
        assertTrue(stats.ownsTrim("coast"));
        assertTrue(plugin.outfits().setTrim(player, "coast"));
        assertTrue(plugin.outfits().buyStyle(player, "captain"));
        assertTrue(stats.ownsStyle("captain"));
        assertTrue(plugin.outfits().setStyle(player, "captain"));

        ItemStack jacket = piece(player, OutfitPiece.JACKET);
        assertNotNull(jacket);
        ColorableArmorMeta meta = (ColorableArmorMeta) jacket.getItemMeta();
        assertEquals(OutfitTrim.COAST.armorTrim(), meta.getTrim());
        String lore = loreOf(jacket);
        assertTrue(lore.contains("Trim: Coast"), lore);
        assertTrue(lore.contains("Style: Captain"), lore);
        String name = PlainTextComponentSerializer.plainText()
                .serialize(meta.displayName());
        assertTrue(name.contains("Captain Fishing Jacket"), name);
    }

    @Test
    void theStoreNeedsCoinsAndKeepsOwnedItems() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        plugin.outfits().onPrestige(player, 1);

        assertFalse(plugin.outfits().buyTrim(player, "coast"));
        assertFalse(stats.ownsTrim("coast"));
        stats.addCoins(OutfitTrim.COAST.price());
        assertTrue(plugin.outfits().buyTrim(player, "coast"));
        assertFalse(plugin.outfits().buyTrim(player, "coast"),
                "a second purchase must not charge again");
    }

    @Test
    void theOutfitEditorShowsEverySection() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        plugin.outfits().onPrestige(player, 1);

        plugin.gui().openOutfit(player);

        Inventory top = player.getOpenInventory().getTopInventory();
        assertNotNull(top.getItem(4));
        assertTrue(loreOf(top.getItem(20)).contains("Current: Brown"), loreOf(top.getItem(20)));
        assertTrue(loreOf(top.getItem(21)).contains("Current: None"), loreOf(top.getItem(21)));
        assertTrue(loreOf(top.getItem(22)).contains("Current: Classic"), loreOf(top.getItem(22)));
        assertTrue(loreOf(top.getItem(30)).contains("Buy trims and outfit styles"),
                loreOf(top.getItem(30)));
    }

    @Test
    void theColorAndStoreMenusShowTheirChoices() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        plugin.outfits().onPrestige(player, 1);

        plugin.gui().openOutfitColors(player);
        Inventory colors = player.getOpenInventory().getTopInventory();
        assertTrue(loreOf(colors.getItem(10)).contains("Selected"), loreOf(colors.getItem(10)));
        assertTrue(loreOf(colors.getItem(11)).contains("Unlocks at prestige 2"),
                loreOf(colors.getItem(11)));

        plugin.gui().openOutfitStore(player);
        Inventory store = player.getOpenInventory().getTopInventory();
        assertTrue(loreOf(store.getItem(10)).contains("Coast"), loreOf(store.getItem(10)));
        assertTrue(loreOf(store.getItem(21)).contains("Bolt"), loreOf(store.getItem(21)));
        assertTrue(loreOf(store.getItem(28)).contains("Owned"), loreOf(store.getItem(28)));
        assertTrue(loreOf(store.getItem(31)).contains("Abyssal"), loreOf(store.getItem(31)));
    }

    @Test
    void theTrimMenuShowsAllTwelveTrimsAndNoTrim() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        plugin.outfits().onPrestige(player, 1);

        plugin.gui().openOutfitTrims(player);

        Inventory top = player.getOpenInventory().getTopInventory();
        for (OutfitTrim trim : OutfitTrim.values()) {
            boolean present = false;
            for (ItemStack item : top.getContents()) {
                if (loreOf(item).contains("Pattern: " + trim.displayName())) {
                    present = true;
                    break;
                }
            }
            assertTrue(present, trim.displayName() + " must be in the trim menu");
        }
        assertTrue(loreOf(top.getItem(22)).contains("Pattern: Silence"),
                "slot 22 must keep the last trim instead of the no-trim button");
        ItemStack noTrim = top.getItem(24);
        assertNotNull(noTrim);
        assertTrue(loreOf(noTrim).contains("Wear the outfit without a trim"),
                "the no-trim button lives in the free slot");
    }

    @Test
    void outfitChoicesSurviveAReload() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        stats.setOutfitColor(2);
        stats.setOutfitTrim("coast");
        stats.setOutfitStyle("captain");
        stats.unlockTrim("coast");
        stats.unlockStyle("captain");
        plugin.stats().saveNow();

        plugin.stats().load();

        PlayerStats reloaded = plugin.stats().get(player.getUniqueId());
        assertNotNull(reloaded);
        assertEquals(2, reloaded.outfitColor());
        assertEquals("coast", reloaded.outfitTrim());
        assertEquals("captain", reloaded.outfitStyle());
        assertTrue(reloaded.ownsTrim("coast"));
        assertTrue(reloaded.ownsStyle("captain"));
    }
}
