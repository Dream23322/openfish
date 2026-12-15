package dev.openfish.gui;

import dev.openfish.PluginTestBase;
import dev.openfish.spot.CreateRequest;
import dev.openfish.spot.Spot;
import dev.openfish.spot.SpotShape;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.HashSet;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The spot screen edits level and quality in place or through a chat value. */
class GuiSpotSettingsTest extends PluginTestBase {
    private static final int TOP = 101;

    private PlayerMock admin;
    private Spot spot;

    @BeforeEach
    void createSpot() throws Exception {
        plugin.getConfig().set("gui.click-cooldown", 0);
        admin = server.addPlayer("Admin");
        admin.setOp(true);
        World world = admin.getWorld();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                for (int y = TOP - 1; y <= TOP; y++) {
                    world.getBlockAt(x, y, z).setType(Material.WATER);
                }
            }
        }
        admin.teleport(new Location(world, 1.5, TOP + 1, 1.5));
        spot = plugin.spots().create(admin,
                new CreateRequest(null, SpotShape.FLOOD, "pond")).spot();
        plugin.spots().setQuality(spot, 50);
    }

    private void click(int slot) {
        InventoryView view = admin.getOpenInventory();
        InventoryClickEvent event = new InventoryClickEvent(view,
                InventoryType.SlotType.CONTAINER, slot, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(event);
    }

    private void setInChat(int buttonSlot, String value) {
        plugin.gui().openSpot(admin, spot.id());
        click(buttonSlot);
        Component text = Component.text(value);
        AsyncChatEvent chat = new AsyncChatEvent(true, admin, new HashSet<>(),
                ChatRenderer.defaultRenderer(), text, text, null);
        CompletableFuture.runAsync(() -> server.getPluginManager().callEvent(chat)).join();
        server.getScheduler().performTicks(1);
    }

    @Test
    void theArrowButtonsAdjustLevelAndQuality() {
        plugin.gui().openSpot(admin, spot.id());

        click(28);
        assertEquals(14, spot.level());
        click(30);
        assertEquals(15, spot.level());
        click(34);
        assertEquals(55, spot.quality());
        click(32);
        assertEquals(50, spot.quality());
    }

    @Test
    void theCentreButtonsTakeAnExactValueFromChat() {
        setInChat(29, "4");
        assertEquals(4, spot.level());
        InventoryHolder holder = admin.getOpenInventory().getTopInventory().getHolder();
        assertEquals(GuiType.SPOT, ((GuiHolder) holder).type(),
                "the spot menu has to reopen after the value is applied");

        setInChat(33, "87");
        assertEquals(87, spot.quality());
    }

    @Test
    void cancelKeepsTheValueAndReopensTheSpotScreen() {
        setInChat(29, "cancel");
        assertEquals(15, spot.level());
        InventoryHolder holder = admin.getOpenInventory().getTopInventory().getHolder();
        assertEquals(GuiType.SPOT, ((GuiHolder) holder).type());
    }

    @Test
    void anOutOfRangeChatValueLeavesTheSpotUnchanged() {
        setInChat(29, "16");
        assertEquals(15, spot.level());

        setInChat(33, "not a number");
        assertEquals(50, spot.quality());
    }

    @Test
    void aPlayerWithoutAdminCannotUseTheSpotButtons() {
        PlayerMock guest = server.addPlayer("Guest");
        plugin.gui().openSpot(guest, spot.id());

        InventoryView view = guest.getOpenInventory();
        InventoryClickEvent event = new InventoryClickEvent(view,
                InventoryType.SlotType.CONTAINER, 28, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(event);

        assertEquals(15, spot.level(), "spot editing needs openfish.admin");
    }
}
