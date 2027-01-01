package dev.openfish.outfit;

import dev.openfish.PluginTestBase;
import dev.openfish.gui.GuiHolder;
import dev.openfish.gui.GuiType;
import dev.openfish.stats.PlayerStats;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.ChatColor;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ColorableArmorMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The prestige outfit, its color track, trim and material store, and editor. */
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

    private String messagesOf(PlayerMock player) {
        StringBuilder text = new StringBuilder();
        String message;
        while ((message = player.nextMessage()) != null) {
            text.append(ChatColor.stripColor(message)).append('\n');
        }
        return text.toString();
    }

    private Inventory top(PlayerMock player) {
        return player.getOpenInventory().getTopInventory();
    }

    private GuiType typeOf(PlayerMock player) {
        InventoryHolder holder = top(player).getHolder();
        assertTrue(holder instanceof GuiHolder, "the open menu must be an OpenFish menu");
        return ((GuiHolder) holder).type();
    }

    private void click(PlayerMock player, int slot) {
        InventoryView view = player.getOpenInventory();
        InventoryClickEvent event = new InventoryClickEvent(view,
                InventoryType.SlotType.CONTAINER, slot, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(event);
    }

    private int slotWithLore(Inventory inventory, String... needles) {
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            String lore = loreOf(inventory.getItem(slot));
            boolean matches = true;
            for (String needle : needles) {
                if (!lore.contains(needle)) {
                    matches = false;
                    break;
                }
            }
            if (matches && inventory.getItem(slot) != null) {
                return slot;
            }
        }
        return -1;
    }

    private ItemStack findWithLore(Inventory inventory, String... needles) {
        for (ItemStack item : inventory.getContents()) {
            String lore = loreOf(item);
            boolean matches = true;
            for (String needle : needles) {
                if (!lore.contains(needle)) {
                    matches = false;
                    break;
                }
            }
            if (matches && item != null) {
                return item;
            }
        }
        return null;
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
        String name = PlainTextComponentSerializer.plainText().serialize(meta.displayName());
        assertEquals("Fishing Jacket", name);
        String lore = loreOf(jacket);
        assertTrue(lore.contains("Color: Brown"), lore);
        assertTrue(lore.contains("Trim: None"), lore);
        assertTrue(lore.contains("Material: None"), lore);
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
    void everyPrestigeUnlocksAndAnnouncesItsColor() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        plugin.outfits().onPrestige(player, 1);
        String first = messagesOf(player);
        assertTrue(first.contains("Brown"), first);

        stats.setPrestige(2);
        plugin.outfits().onPrestige(player, 2);

        assertEquals(2, plugin.outfits().unlockedColorCount(stats));
        assertTrue(messagesOf(player).contains("Green"));
        assertTrue(plugin.outfits().setColor(player, 1));
        assertEquals(1, stats.outfitColor());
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
    void everyTrimAndMaterialCostsSixHundredCoins() {
        for (OutfitTrim trim : OutfitTrim.values()) {
            assertEquals(600L, trim.price(), trim.id());
        }
        for (OutfitMaterial material : OutfitMaterial.values()) {
            assertEquals(600L, material.price(), material.id());
        }
    }

    @Test
    void trimsAndMaterialsAreBoughtSeparatelyAndAppliedTogether() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        plugin.outfits().onPrestige(player, 1);
        stats.addCoins(1_200);

        assertTrue(plugin.outfits().buyTrim(player, "coast"));
        assertTrue(stats.ownsTrim("coast"));
        assertFalse(stats.ownsMaterial("gold"));
        assertEquals(600L, stats.coins());

        assertTrue(plugin.outfits().setTrim(player, "coast"));
        ItemStack waiting = piece(player, OutfitPiece.JACKET);
        assertNotNull(waiting);
        assertNull(((ColorableArmorMeta) waiting.getItemMeta()).getTrim(),
                "a trim pattern needs a material before it shows on the armor");
        assertTrue(loreOf(waiting).contains("Trim: Coast"));
        assertTrue(loreOf(waiting).contains("Material: None"));

        assertTrue(plugin.outfits().buyMaterial(player, "gold"));
        assertTrue(stats.ownsMaterial("gold"));
        assertEquals(0L, stats.coins());
        assertTrue(plugin.outfits().setMaterial(player, "gold"));

        ItemStack jacket = piece(player, OutfitPiece.JACKET);
        assertNotNull(jacket);
        ColorableArmorMeta meta = (ColorableArmorMeta) jacket.getItemMeta();
        assertEquals(new ArmorTrim(TrimMaterial.GOLD, TrimPattern.COAST), meta.getTrim());
        String lore = loreOf(jacket);
        assertTrue(lore.contains("Trim: Coast"), lore);
        assertTrue(lore.contains("Material: Gold"), lore);
        String name = PlainTextComponentSerializer.plainText().serialize(meta.displayName());
        assertEquals("Fishing Jacket", name);
    }

    @Test
    void theStoreNeedsCoinsAndKeepsOwnedItems() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        plugin.outfits().onPrestige(player, 1);

        assertFalse(plugin.outfits().buyTrim(player, "coast"));
        assertFalse(stats.ownsTrim("coast"));
        stats.addCoins(599);
        assertFalse(plugin.outfits().buyTrim(player, "coast"),
                "599 coins must not buy a 600-coin trim");
        assertEquals(599L, stats.coins());
        stats.addCoins(1);
        assertTrue(plugin.outfits().buyTrim(player, "coast"));
        assertEquals(0L, stats.coins());
        assertFalse(plugin.outfits().buyTrim(player, "coast"),
                "a second purchase must not charge again");
        assertEquals(0L, stats.coins());

        stats.addCoins(600);
        assertTrue(plugin.outfits().buyMaterial(player, "diamond"));
        assertEquals(0L, stats.coins());
        assertFalse(plugin.outfits().buyMaterial(player, "diamond"),
                "a second material purchase must not charge again");
        assertEquals(0L, stats.coins());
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
        assertTrue(loreOf(top.getItem(22)).contains("Current: None"), loreOf(top.getItem(22)));
        assertTrue(loreOf(top.getItem(22)).contains("Owned: 0/11"), loreOf(top.getItem(22)));
        assertTrue(loreOf(top.getItem(30)).contains("600 coins each"),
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
        assertTrue(loreOf(store.getItem(4)).contains("600 coins each"), loreOf(store.getItem(4)));
        ItemStack coast = findWithLore(store, "Pattern: Coast", "Price:");
        assertNotNull(coast, "the store must list the Coast trim");
        assertTrue(loreOf(coast).contains("600 coins"), loreOf(coast));
        ItemStack copper = findWithLore(store, "Material: Copper", "Price:");
        assertNotNull(copper, "the store must list the Copper material");
        assertTrue(loreOf(copper).contains("600 coins"), loreOf(copper));
        assertNotNull(findWithLore(store, "Pattern: Bolt", "600 coins"),
                "the store must list every trim pattern");
        assertNotNull(findWithLore(store, "Material: Resin", "600 coins"),
                "the store must list every trim material");

        stats.addCoins(1_200);
        assertTrue(plugin.outfits().buyTrim(player, "coast"));
        assertTrue(plugin.outfits().buyMaterial(player, "diamond"));
        plugin.gui().openOutfitStore(player);
        Inventory ownedStore = player.getOpenInventory().getTopInventory();
        assertNotNull(findWithLore(ownedStore, "Pattern: Coast", "Owned"));
        assertNotNull(findWithLore(ownedStore, "Material: Diamond", "Owned"));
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
            assertNotNull(findWithLore(top, "Pattern: " + trim.displayName()),
                    trim.displayName() + " must be in the trim menu");
        }
        assertTrue(loreOf(top.getItem(22)).contains("Pattern: Silence"),
                "slot 22 must keep the last trim instead of the no-trim button");
        ItemStack noTrim = top.getItem(24);
        assertNotNull(noTrim);
        assertTrue(loreOf(noTrim).contains("Wear the outfit without a trim"),
                "the no-trim button lives in the free slot");
    }

    @Test
    void theMaterialMenuShowsAllElevenMaterialsAndNoMaterial() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        plugin.outfits().onPrestige(player, 1);

        plugin.gui().openOutfitMaterials(player);

        Inventory top = player.getOpenInventory().getTopInventory();
        for (OutfitMaterial material : OutfitMaterial.values()) {
            assertNotNull(findWithLore(top, "Material: " + material.displayName()),
                    material.displayName() + " must be in the material menu");
        }
        assertTrue(loreOf(top.getItem(22)).contains("Material: Resin"),
                "slot 22 must keep the last material instead of the no-material button");
        ItemStack noMaterial = top.getItem(24);
        assertNotNull(noMaterial);
        assertTrue(loreOf(noMaterial).contains("Clear the selected trim material"),
                "the no-material button lives in the free slot");
    }

    @Test
    void outfitCanBeBoughtAndWornThroughTheMenus() {
        plugin.getConfig().set("gui.click-cooldown", 0);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        plugin.outfits().onPrestige(player, 1);
        stats.addCoins(1_200);

        plugin.gui().openOutfit(player);
        click(player, 30);
        assertEquals(GuiType.OUTFIT_STORE, typeOf(player));

        int coastSlot = slotWithLore(top(player), "Pattern: Coast", "Price:");
        assertTrue(coastSlot >= 0, "the store must show the Coast trim");
        click(player, coastSlot);
        assertTrue(stats.ownsTrim("coast"));
        assertEquals(600L, stats.coins());
        assertEquals(GuiType.OUTFIT_STORE, typeOf(player));

        int goldSlot = slotWithLore(top(player), "Material: Gold", "Price:");
        assertTrue(goldSlot >= 0, "the store must show the Gold material");
        click(player, goldSlot);
        assertTrue(stats.ownsMaterial("gold"));
        assertEquals(0L, stats.coins());
        assertEquals(GuiType.OUTFIT_STORE, typeOf(player));

        click(player, 45);
        assertEquals(GuiType.OUTFIT, typeOf(player));
        click(player, 21);
        int trimSlot = slotWithLore(top(player), "Pattern: Coast");
        assertTrue(trimSlot >= 0, "the trim menu must show the owned Coast trim");
        click(player, trimSlot);
        assertEquals("coast", stats.outfitTrim());
        assertEquals(GuiType.OUTFIT, typeOf(player));

        click(player, 45);
        assertTrue(loreOf(top(player).getItem(21)).contains("Choose a material to wear this trim."),
                loreOf(top(player).getItem(21)));
        click(player, 22);
        int materialSlot = slotWithLore(top(player), "Material: Gold");
        assertTrue(materialSlot >= 0, "the material menu must show the owned Gold material");
        click(player, materialSlot);
        assertEquals("gold", stats.outfitMaterial());
        click(player, 45);
        assertEquals(GuiType.OUTFIT, typeOf(player));

        ItemStack jacket = piece(player, OutfitPiece.JACKET);
        assertNotNull(jacket);
        ColorableArmorMeta meta = (ColorableArmorMeta) jacket.getItemMeta();
        assertEquals(new ArmorTrim(TrimMaterial.GOLD, TrimPattern.COAST), meta.getTrim());
    }

    @Test
    void outfitChoicesSurviveAReload() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        stats.setOutfitColor(2);
        stats.setOutfitTrim("coast");
        stats.setOutfitMaterial("gold");
        stats.unlockTrim("coast");
        stats.unlockMaterial("gold");
        plugin.stats().saveNow();

        plugin.stats().load();

        PlayerStats reloaded = plugin.stats().get(player.getUniqueId());
        assertNotNull(reloaded);
        assertEquals(2, reloaded.outfitColor());
        assertEquals("coast", reloaded.outfitTrim());
        assertEquals("gold", reloaded.outfitMaterial());
        assertTrue(reloaded.ownsTrim("coast"));
        assertTrue(reloaded.ownsMaterial("gold"));
    }
}
