package dev.openfish.rod;

import dev.openfish.PluginTestBase;
import dev.openfish.spot.CreateRequest;
import dev.openfish.spot.SpotShape;
import dev.openfish.stats.PlayerStats;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.FishHookMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Multi-Hook unlocks after prestige 1 and can add a second fish to a catch. */
class MultiHookTest extends PluginTestBase {
    private static final int TOP = 101;

    private PlayerMock angler() {
        PlayerMock player = server.addPlayer("Angler");
        plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        return player;
    }

    private PlayerStats statsOf(PlayerMock player) {
        return plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
    }

    private ItemStack ownedRod(PlayerMock player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && plugin.rods().items().isCustomRod(item)) {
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
    void multiHookIsLockedBeforeTheFirstPrestige() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(10));
        assertFalse(plugin.rods().multiHookUnlocked(0));
        assertFalse(plugin.rods().addRodEnchant(player, "multi"));
        assertEquals(0, stats.multiHookLevel());
    }

    @Test
    void multiHookGrowsWithPrestigeAndReachesTwoFishAtItsCap() {
        assertEquals(12, plugin.rods().multiHookMaxLevel(1));
        assertEquals(0.60, plugin.rods().multiHookChance(12), 1e-9);
        assertEquals(20, plugin.rods().multiHookMaxLevel(5),
                "prestige 5 raises the enchant cap to 20, the Multi-Hook maximum");
        assertEquals(20, plugin.rods().multiHookMaxLevel(10),
                "Multi-Hook stays at its own maximum when the enchant cap is higher");
        assertEquals(1.0, plugin.rods().multiHookChance(20), 1e-9);
        assertEquals(0.05, plugin.rods().multiHookChance(1), 1e-9);
    }

    @Test
    void multiHookCanBeSpentLikeTheOtherEnchants() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        stats.setXp(plugin.rods().xpForLevel(30, 1));

        assertTrue(plugin.rods().addRodEnchant(player, "multi"));
        assertEquals(1, stats.multiHookLevel());
        assertTrue(plugin.rods().addRodEnchant(player, "multi-hook"));
        assertEquals(2, stats.multiHookLevel());
        assertTrue(plugin.rods().addRodEnchant(player, "multihook"));
        assertEquals(3, stats.multiHookLevel());
        assertEquals(3, plugin.rods().getCustomRod(player).enchantPointsUsed());
    }

    @Test
    void anOverCapMultiHookIsRefundedWithTheOtherEnchants() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        stats.setXp(plugin.rods().xpForLevel(30, 1));
        stats.setMultiHookLevel(13); // the prestige 1 cap is 12

        assertTrue(plugin.rods().repairExcessEnchants(player).repaired());
        assertEquals(0, stats.multiHookLevel());
    }

    @Test
    void aStaleMultiHookTooltipIsRebuiltWhenAContainerOpens() {
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        stats.setXp(plugin.rods().xpForLevel(30, 1));
        stats.setMultiHookLevel(1);
        assertTrue(plugin.rods().giveCustomRod(player));
        ItemStack rod = ownedRod(player);
        assertNotNull(rod);
        assertTrue(loreOf(rod).contains("Multi-Hook"), loreOf(rod));
        player.getInventory().clear();
        stats.setMultiHookLevel(0);
        Inventory container = Bukkit.createInventory(null, 9);
        container.setItem(0, rod);

        assertTrue(plugin.rods().normalizeCustomRodEnchantments(player, container),
                "the stale Multi-Hook line has to trigger a re-render");
        assertFalse(loreOf(container.getItem(0)).contains("Multi-Hook"),
                loreOf(container.getItem(0)));
    }

    @Test
    void aGuaranteedMultiHookCatchAddsASecondFish() throws Exception {
        plugin.getConfig().set("fishing.junk-chance", 0.0);
        plugin.getConfig().set("rods.multi-hook-chance-per-level", 1.0);
        PlayerMock player = angler();
        World world = player.getWorld();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                for (int y = TOP - 1; y <= TOP; y++) {
                    world.getBlockAt(x, y, z).setType(Material.WATER);
                }
            }
        }
        player.teleport(new Location(world, 1.5, TOP + 1, 1.5));
        plugin.spots().create(player, new CreateRequest(null, SpotShape.FLOOD, "pond"));

        PlayerStats stats = statsOf(player);
        stats.setPrestige(1);
        stats.setXp(plugin.rods().xpForLevel(30, 1));
        stats.setMultiHookLevel(1);
        assertTrue(plugin.rods().giveCustomRod(player));

        FishHookMock hook = new Hook(server);
        hook.setLocation(new Location(world, 1.5, TOP + 0.5, 1.5));
        Item caught = world.dropItem(new Location(world, 1.5, TOP + 0.5, 1.5),
                new ItemStack(Material.COD));
        PlayerFishEvent event = new PlayerFishEvent(player, caught, hook,
                EquipmentSlot.HAND, PlayerFishEvent.State.CAUGHT_FISH);
        server.getPluginManager().callEvent(event);

        assertEquals(2, stats.totalFish(), "the first fish and the Multi-Hook fish both count");
        assertEquals(2, stats.currentStreak());
        assertTrue(plugin.fishItems().isCustomFish(((Item) event.getCaught()).getItemStack()));
        int inInventory = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (plugin.fishItems().isCustomFish(item)) {
                inInventory++;
            }
        }
        assertEquals(1, inInventory, "the second fish goes straight into the inventory");
    }

    /** MockBukkit throws for the open-water flag; OpenFish only uses it to bias a roll. */
    private static final class Hook extends FishHookMock {
        private Hook(ServerMock server) {
            super(server, UUID.randomUUID());
        }

        @Override
        public boolean isInOpenWater() {
            return false;
        }
    }
}
