package dev.openfish.rod;

import dev.openfish.PluginTestBase;
import dev.openfish.fishing.Catch;
import dev.openfish.fishing.CatchTier;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.fishing.SizeTier;
import dev.openfish.spot.CreateRequest;
import dev.openfish.spot.SpotShape;
import dev.openfish.stats.PlayerStats;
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

import java.util.Locale;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Luck of the Sea raises the minimum catch XP floor with a small, slow scale. */
class LuckMinXpTest extends PluginTestBase {
    private Catch catchOf(FishSpecies species, double kg, int quality, CatchTier tier) {
        return new Catch(species, kg, species.minCm(), SizeTier.AVERAGE, tier,
                "test", "Test Spot", quality, System.currentTimeMillis());
    }

    @Test
    void theBaseFloorAndLuckStepAreConfigurable() {
        assertEquals(2, plugin.config().rodMinCatchXp());
        assertEquals(0.5, plugin.config().rodLuckMinXpPerLevel(), 1e-9);
        assertEquals(2, plugin.rods().minimumCatchXp(0));
        assertEquals(3, plugin.rods().minimumCatchXp(1));
        assertEquals(3, plugin.rods().minimumCatchXp(2));
        assertEquals(7, plugin.rods().minimumCatchXp(10));
        assertEquals(12, plugin.rods().minimumCatchXp(20));
        assertEquals(2, plugin.rods().minimumCatchXp(-5),
                "negative Luck must not lower the floor");

        plugin.getConfig().set("rods.min-catch-xp", 4);
        plugin.getConfig().set("rods.luck-min-xp-per-level", 1.0);
        assertEquals(14, plugin.rods().minimumCatchXp(10));
    }

    @Test
    void luckLiftsWeakFishButLeavesStrongerCatchesAlone() {
        Catch tiny = catchOf(FishSpecies.SARDINE, FishSpecies.SARDINE.minKg(), 0, CatchTier.GOOD);
        long plain = plugin.rods().catchXp(tiny, 0, 0, 0);
        long lucky = plugin.rods().catchXp(tiny, 0, 10, 0);
        assertTrue(plain < lucky, "Luck must raise a tiny catch to its floor");
        assertEquals(plugin.rods().minimumCatchXp(0), plain);
        assertEquals(plugin.rods().minimumCatchXp(10), lucky);

        Catch good = catchOf(FishSpecies.COD, 10, 100, CatchTier.OUTSTANDING);
        long goodPlain = plugin.rods().catchXp(good, 0, 0, 0);
        long goodLucky = plugin.rods().catchXp(good, 0, 10, 0);
        assertTrue(goodPlain > plugin.rods().minimumCatchXp(10));
        assertEquals(goodPlain, goodLucky,
                "a catch already above the floor must pay the same with Luck");
    }

    @Test
    void theFloorScalesSlowerThanStreakAndPrestigeXpGain() {
        Catch tiny = catchOf(FishSpecies.SARDINE, FishSpecies.SARDINE.minKg(), 0, CatchTier.GOOD);
        long floor = plugin.rods().minimumCatchXp(10);
        long boosted = plugin.rods().catchXp(tiny, 10, 10, 5);

        assertEquals(floor, boosted,
                "streak and prestige multiply normal catch XP, not the Luck floor");
        assertTrue(plugin.rods().minimumCatchXp(20) < plugin.rods().minimumCatchXp(10) * 2,
                "the floor must keep scaling lower than the catch XP gain");
    }

    @Test
    void awardingATinyFishUsesThePlayersLuckFloor() {
        Catch tiny = catchOf(FishSpecies.SARDINE, FishSpecies.SARDINE.minKg(), 0, CatchTier.GOOD);
        PlayerMock plainPlayer = server.addPlayer("Plain");
        plugin.stats().getOrCreate(plainPlayer.getUniqueId(), plainPlayer.getName());
        long plainGain = plugin.rods().awardCatch(plainPlayer, tiny, 0).xpGained();
        assertEquals(plugin.rods().minimumCatchXp(0), plainGain);

        PlayerMock luckyPlayer = server.addPlayer("Lucky");
        PlayerStats luckyStats = plugin.stats().getOrCreate(
                luckyPlayer.getUniqueId(), luckyPlayer.getName());
        long luckyGain = plugin.rods().awardCatch(luckyPlayer, tiny, 10).xpGained();

        assertEquals(plugin.rods().minimumCatchXp(10), luckyGain);
        assertEquals(luckyGain, luckyStats.xp());
        assertTrue(luckyGain > plainGain);
    }

    @Test
    void aNormalRodDoesNotInheritStoredCustomRodLuck() throws Exception {
        int top = 101;
        PlayerMock player = server.addPlayer("Angler");
        World world = player.getWorld();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                for (int y = top - 1; y <= top; y++) {
                    world.getBlockAt(x, y, z).setType(Material.WATER);
                }
            }
        }
        player.teleport(new Location(world, 1.5, top + 1, 1.5));
        plugin.spots().create(player, new CreateRequest(null, SpotShape.FLOOD, "pond"));
        plugin.getConfig().set("fishing.junk-chance", 0.0);
        plugin.getConfig().set("rods.catch-xp-multiplier", 0.00001);

        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        stats.setXp(plugin.rods().xpForLevel(30));
        stats.setLuckLevel(10);
        assertTrue(plugin.rods().giveCustomRod(player));
        ItemStack customRod = ownedRod(player);
        assertTrue(customRod != null);

        player.getInventory().setItemInMainHand(new ItemStack(Material.FISHING_ROD));
        long beforeNormal = stats.xp();
        fireCatch(player, top);
        long normalGain = stats.xp() - beforeNormal;
        assertEquals(plugin.rods().minimumCatchXp(0), normalGain,
                "a normal rod must not use the stored custom-rod Luck floor");

        player.getInventory().setItemInMainHand(customRod);
        long beforeCustom = stats.xp();
        fireCatch(player, top);
        long customGain = stats.xp() - beforeCustom;
        assertEquals(plugin.rods().minimumCatchXp(10), customGain,
                "the active custom rod applies its stored Luck floor");
    }

    private ItemStack ownedRod(PlayerMock player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (plugin.rods().items().isCustomRod(item)) {
                return item;
            }
        }
        return null;
    }

    private void fireCatch(PlayerMock player, int top) {
        World world = player.getWorld();
        FishHookMock hook = new Hook(server);
        hook.setLocation(new Location(world, 1.5, top + 0.5, 1.5));
        Item caught = world.dropItem(new Location(world, 1.5, top + 0.5, 1.5),
                new ItemStack(Material.COD));
        PlayerFishEvent event = new PlayerFishEvent(player, caught, hook,
                EquipmentSlot.HAND, PlayerFishEvent.State.CAUGHT_FISH);
        server.getPluginManager().callEvent(event);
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

    @Test
    void theLuckFloorIsOnlyASlightBuffToAverageCatchXp() {
        double plain = averageCatchXp(0);
        double lucky = averageCatchXp(10);
        double highLuck = averageCatchXp(20);
        double uplift = lucky / plain - 1.0;
        double highUplift = highLuck / plain - 1.0;
        System.out.printf(Locale.ROOT,
                "[luck min xp] average fish XP: luck 0=%.2f, luck 10=%.2f (+%.1f%%), "
                        + "luck 20=%.2f (+%.1f%%)%n",
                plain, lucky, uplift * 100.0, highLuck, highUplift * 100.0);

        assertTrue(uplift > 0, "Luck 10 has to raise the average at least a little");
        assertTrue(uplift < 0.10,
                "the floor must stay a slight buff, was +" + (uplift * 100.0) + "%");
        assertTrue(highUplift < 0.15,
                "even max prestige Luck must stay a slight buff, was +"
                        + (highUplift * 100.0) + "%");
        assertTrue(plugin.rods().minimumCatchXp(10) * 100
                        < plugin.rods().xpForNextLevel(plugin.rods().maxLevel() - 1),
                "the floor stays small next to the level curve");
    }

    private double averageCatchXp(int luckLevel) {
        int totalWeight = 0;
        double weighted = 0;
        for (FishSpecies species : FishSpecies.values()) {
            if (!species.regular()) {
                continue;
            }
            double percentile = 0.25 * 1.15;
            double kg = species.minKg() + percentile * (species.maxKg() - species.minKg());
            Catch caught = catchOf(species, kg, 50, CatchTier.GOOD);
            weighted += plugin.rods().catchXp(caught, 0, luckLevel, 0) * species.weight();
            totalWeight += species.weight();
        }
        return weighted / totalWeight;
    }
}
