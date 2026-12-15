package dev.openfish.fishing;

import dev.openfish.PluginTestBase;
import dev.openfish.spot.CreateRequest;
import dev.openfish.spot.SpotShape;
import dev.openfish.stats.PlayerStats;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.FishHookMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rod tooltip's Lure tuning percent has to follow catch streaks and junk breaks. */
class LureTooltipStreakTest extends PluginTestBase {
    private static final int TOP = 101;
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private PlayerMock angler(int lureLevel) throws Exception {
        PlayerMock player = server.addPlayer("Angler");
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

        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        stats.setXp(plugin.rods().xpForLevel(12));
        stats.setLureLevel(lureLevel);
        assertTrue(plugin.rods().giveCustomRod(player));
        ItemStack rod = rodOf(player);
        assertNotNull(rod, "the player must hold the custom rod");
        player.getInventory().setItemInMainHand(rod);
        return player;
    }

    private ItemStack rodOf(PlayerMock player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && plugin.rods().items().isCustomRod(item)) {
                return item;
            }
        }
        return null;
    }

    private String rodLore(PlayerMock player) {
        ItemStack rod = rodOf(player);
        assertNotNull(rod, "the custom rod must still be in the inventory");
        StringBuilder out = new StringBuilder();
        var meta = rod.getItemMeta();
        if (meta != null && meta.lore() != null) {
            for (Component line : meta.lore()) {
                out.append(PLAIN.serialize(line)).append('\n');
            }
        }
        return out.toString();
    }

    private static Catch fish() {
        return new Catch(FishSpecies.COD, 1, 10, SizeTier.AVERAGE, CatchTier.GOOD,
                "test", "Test Spot", 50, System.currentTimeMillis());
    }

    private PlayerFishEvent fireCatch(PlayerMock player) {
        World world = player.getWorld();
        FishHookMock hook = new Hook(server);
        hook.setLocation(new Location(world, 1.5, TOP + 0.5, 1.5));
        Item caught = world.dropItem(new Location(world, 1.5, TOP + 0.5, 1.5),
                new ItemStack(Material.COD));
        PlayerFishEvent event = new PlayerFishEvent(player, caught, hook,
                EquipmentSlot.HAND, PlayerFishEvent.State.CAUGHT_FISH);
        server.getPluginManager().callEvent(event);
        return event;
    }

    @Test
    void junkBreakResetsTheTuningPercentOnTheRodTooltip() throws Exception {
        plugin.getConfig().set("fishing.junk-chance", 0.0);
        PlayerMock player = angler(5);
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        for (int index = 0; index < 10; index++) {
            plugin.stats().record(player, fish());
        }
        assertEquals(10, stats.currentStreak());
        plugin.rods().refreshCustomRod(player);
        assertTrue(rodLore(player).contains("streak tuning 13%"), rodLore(player));

        // Junk chance is 1.0 before Lure's reduction, so junk is very likely;
        // retry a few times in case a fish slips through and raises the streak.
        plugin.getConfig().set("fishing.junk-chance", 1.0);
        boolean junk = false;
        for (int attempt = 0; attempt < 80 && !junk; attempt++) {
            PlayerFishEvent event = fireCatch(player);
            junk = event.getCaught() instanceof Item item
                    && plugin.junkItems().isJunk(item.getItemStack());
        }
        assertTrue(junk, "a 1.0 junk chance should produce junk");
        assertEquals(0, stats.currentStreak(), "junk breaks the streak");
        String lore = rodLore(player);
        assertTrue(lore.contains("streak tuning 0%"), lore);
        assertFalse(lore.contains("streak tuning 13%"), lore);
    }

    @Test
    void tuningFollowsTheStreakWhenInternalXpIsOff() throws Exception {
        plugin.getConfig().set("rods.internal-xp", false);
        plugin.getConfig().set("fishing.junk-chance", 0.0);
        PlayerMock player = angler(5);
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        for (int index = 0; index < 10; index++) {
            plugin.stats().record(player, fish());
        }
        plugin.rods().refreshCustomRod(player);
        assertTrue(rodLore(player).contains("streak tuning 13%"), rodLore(player));

        PlayerFishEvent event = fireCatch(player);
        assertTrue(event.getCaught() instanceof Item item
                && !plugin.junkItems().isJunk(item.getItemStack()), "zero junk chance must give a fish");
        assertEquals(11, stats.currentStreak());
        String lore = rodLore(player);
        // 5 Lure * 11 streak * 0.0025 = 13.75%, rounded to 14%.
        assertTrue(lore.contains("streak tuning 14%"), lore);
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
