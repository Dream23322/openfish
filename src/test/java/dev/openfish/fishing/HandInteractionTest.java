package dev.openfish.fishing;

import dev.openfish.PluginTestBase;
import dev.openfish.api.CustomRodView;
import dev.openfish.stats.PlayerStats;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Item;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * One right-click is one action. Eating a fish or selling junk with the main
 * hand must not also cast or reel in a rod held in the off hand, and a custom
 * rod's bobber must not vanish when it brushes an entity.
 */
class HandInteractionTest extends PluginTestBase {

    private ItemStack fish() {
        FishSpecies species = FishSpecies.COD;
        return plugin.fishItems().create(new Catch(species,
                species.minKg() + 0.5 * (species.maxKg() - species.minKg()),
                species.minCm() + 0.5 * (species.maxCm() - species.minCm()),
                SizeTier.HUGE, CatchTier.GOOD, "test", "Test Spot", 50,
                System.currentTimeMillis()));
    }

    private PlayerInteractEvent rightClickAir(PlayerMock player, EquipmentSlot hand) {
        ItemStack item = hand == EquipmentSlot.HAND
                ? player.getInventory().getItemInMainHand()
                : player.getInventory().getItemInOffHand();
        PlayerInteractEvent event = new PlayerInteractEvent(player, Action.RIGHT_CLICK_AIR,
                item, null, BlockFace.SELF, hand);
        server.getPluginManager().callEvent(event);
        return event;
    }

    @Test
    void eatingAFishDoesNotAlsoUseTheOffHandRod() {
        PlayerMock player = server.addPlayer("Angler");
        player.getInventory().setItemInMainHand(fish());
        player.getInventory().setItemInOffHand(new ItemStack(Material.FISHING_ROD));

        PlayerInteractEvent main = rightClickAir(player, EquipmentSlot.HAND);
        PlayerInteractEvent off = rightClickAir(player, EquipmentSlot.OFF_HAND);

        assertTrue(main.isCancelled(), "the fish is eaten by OpenFish");
        assertTrue(player.getInventory().getItemInMainHand().getType().isAir(), "the fish is gone");
        assertTrue(off.useItemInHand() == org.bukkit.event.Event.Result.DENY,
                "the same click must not cast or reel in the off-hand rod");
    }

    @Test
    void sellingJunkDoesNotAlsoUseTheOffHandRod() {
        PlayerMock player = server.addPlayer("Angler");
        player.getInventory().setItemInMainHand(junk(JunkType.RUSTY_CAN, 10, System.currentTimeMillis()));
        player.getInventory().setItemInOffHand(new ItemStack(Material.FISHING_ROD));

        rightClickAir(player, EquipmentSlot.HAND);
        PlayerInteractEvent off = rightClickAir(player, EquipmentSlot.OFF_HAND);

        assertTrue(off.useItemInHand() == org.bukkit.event.Event.Result.DENY,
                "selling junk must not cast or reel in the off-hand rod");
    }

    @Test
    void theOffHandRodStillWorksWithoutAMainHandAction() {
        PlayerMock player = server.addPlayer("Angler");
        player.getInventory().setItemInMainHand(new ItemStack(Material.STONE_SWORD));
        player.getInventory().setItemInOffHand(new ItemStack(Material.FISHING_ROD));

        rightClickAir(player, EquipmentSlot.HAND);
        PlayerInteractEvent off = rightClickAir(player, EquipmentSlot.OFF_HAND);

        assertFalse(off.useItemInHand() == org.bukkit.event.Event.Result.DENY,
                "an off-hand rod is used normally when the main hand did nothing");
    }

    @Test
    void aLaterOffHandClickIsNotSwallowed() {
        PlayerMock player = server.addPlayer("Angler");
        player.getInventory().setItemInMainHand(fish());
        player.getInventory().setItemInOffHand(new ItemStack(Material.FISHING_ROD));

        rightClickAir(player, EquipmentSlot.HAND);
        server.getScheduler().performTicks(5);
        PlayerInteractEvent off = rightClickAir(player, EquipmentSlot.OFF_HAND);

        assertFalse(off.useItemInHand() == org.bukkit.event.Event.Result.DENY,
                "only the follow-up of the same click is cancelled");
    }

    @Test
    void aCustomBobberHittingAnEntityKeepsFishing() {
        PlayerMock player = server.addPlayer("Angler");
        World world = player.getWorld();
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        int level = plugin.rods().getRodLevel(player);
        CustomRodView rod = new CustomRodView(player.getUniqueId(), stats.xp(), level,
                plugin.rods().maxLevel(),
                plugin.rods().xpForLevel(Math.min(plugin.rods().maxLevel(), level + 1)),
                "", "", 0, 0, 0, plugin.rods().enchantPointsFor(level), 0);
        player.getInventory().setItemInMainHand(plugin.rods().items().create(rod));

        FishHook hook = world.spawn(player.getLocation().add(0, 1, 2), FishHook.class);
        hook.setShooter(player);
        server.getPluginManager().callEvent(new PlayerFishEvent(player, null, hook,
                EquipmentSlot.HAND, PlayerFishEvent.State.FISHING));

        Item floating = world.dropItem(new Location(world, 0, 100, 3), new ItemStack(Material.STICK));
        ProjectileHitEvent hit = new ProjectileHitEvent(hook, floating, null, null);
        server.getPluginManager().callEvent(hit);

        assertTrue(hit.isCancelled(), "a custom bobber never latches onto an entity");
        assertTrue(hook.isValid(), "the cast must survive brushing an entity");

        // Still tracked: a second hit is cancelled as well.
        ProjectileHitEvent again = new ProjectileHitEvent(hook, floating, null, null);
        server.getPluginManager().callEvent(again);
        assertTrue(again.isCancelled(), "the bobber stays tracked after the first hit");
    }
}
