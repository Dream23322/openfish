package dev.openfish.gui;

import dev.openfish.PluginTestBase;
import dev.openfish.stats.PlayerStats;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The progression tree is reachable from the main menu and shows every branch. */
class GuiProgressionTest extends PluginTestBase {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private PlayerMock angler() {
        plugin.getConfig().set("gui.click-cooldown", 0);
        PlayerMock player = server.addPlayer("Angler");
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        stats.setXp(plugin.rods().xpForLevel(14));
        stats.setLureLevel(3);
        stats.setLuckLevel(2);
        stats.setWeightLevel(1);
        stats.setBaitLevel(3);
        stats.addCoins(500);
        plugin.rods().giveCustomRod(player);
        return player;
    }

    private static String name(ItemStack item) {
        assertNotNull(item, "slot must hold an item");
        assertNotNull(item.getItemMeta(), "item must have meta");
        return PLAIN.serialize(item.getItemMeta().displayName());
    }

    private static String lore(ItemStack item) {
        assertNotNull(item, "slot must hold an item");
        List<Component> lines = item.lore();
        assertNotNull(lines, "item must have lore");
        StringBuilder text = new StringBuilder();
        for (Component line : lines) {
            text.append(PLAIN.serialize(line)).append('\n');
        }
        return text.toString();
    }

    @Test
    void theWeightButtonShowsTheCurrentJunkBonus() {
        PlayerMock player = angler();
        plugin.gui().openRod(player);
        String weightLore = lore(player.getOpenInventory().getTopInventory().getItem(21));
        assertTrue(weightLore.contains("+1% junk value"), weightLore);
        assertTrue(weightLore.contains("+1 percentage point junk chance per level"), weightLore);
    }

    @Test
    void theMainMenuButtonOpensTheProgressionTree() {
        PlayerMock player = angler();
        plugin.gui().openMain(player);
        InventoryView view = player.getOpenInventory();
        InventoryClickEvent click = new InventoryClickEvent(view,
                InventoryType.SlotType.CONTAINER, 20, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(click);

        InventoryHolder holder = player.getOpenInventory().getTopInventory().getHolder();
        assertTrue(holder instanceof GuiHolder, "clicking the button must open a new OpenFish menu");
        assertEquals(GuiType.PROGRESSION, ((GuiHolder) holder).type());
    }

    @Test
    void clickingTheFishingEnchantsNodeOpensTheRodMenu() {
        PlayerMock player = angler();
        plugin.gui().openProgression(player);
        InventoryView view = player.getOpenInventory();
        InventoryClickEvent click = new InventoryClickEvent(view,
                InventoryType.SlotType.CONTAINER, 31, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(click);

        InventoryHolder holder = player.getOpenInventory().getTopInventory().getHolder();
        assertTrue(holder instanceof GuiHolder);
        assertEquals(GuiType.ROD, ((GuiHolder) holder).type());
    }

    @Test
    void theTreeShowsEveryBranchAndNode() {
        PlayerMock player = angler();
        plugin.gui().openProgression(player);
        Inventory top = player.getOpenInventory().getTopInventory();

        assertEquals(GuiType.PROGRESSION, ((GuiHolder) top.getHolder()).type());
        assertNotNull(top.getItem(13), "journey root");
        assertTrue(name(top.getItem(20)).contains("14/30"), name(top.getItem(20)));
        assertEquals(Material.NETHER_STAR, top.getItem(13).getType());
        assertEquals(Material.EXPERIENCE_BOTTLE, top.getItem(20).getType());
        assertEquals(Material.NAME_TAG, top.getItem(29).getType());
        assertEquals(Material.GOLDEN_APPLE, top.getItem(38).getType());
        assertEquals(Material.AMETHYST_SHARD, top.getItem(22).getType());
        assertEquals(Material.ENCHANTED_BOOK, top.getItem(31).getType());
        assertEquals(Material.FIREWORK_ROCKET, top.getItem(40).getType());
        assertEquals(Material.TROPICAL_FISH, top.getItem(24).getType());
        assertEquals(Material.HEART_OF_THE_SEA, top.getItem(33).getType());
        assertEquals(Material.WRITTEN_BOOK, top.getItem(42).getType());
        assertEquals(Material.ARROW, top.getItem(45).getType());
        assertEquals(Material.BARRIER, top.getItem(49).getType());
        assertEquals(Material.LIGHT_BLUE_STAINED_GLASS_PANE, top.getItem(12).getType());
        assertEquals(Material.YELLOW_STAINED_GLASS_PANE, top.getItem(14).getType());
    }
}
