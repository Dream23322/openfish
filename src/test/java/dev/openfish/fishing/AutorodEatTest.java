package dev.openfish.fishing;

import dev.openfish.PluginTestBase;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regeneration from an OpenFish fish is an autorod area perk. A fish eaten
 * outside the saved area still feeds the player, but it must not carry the
 * healing out of the area.
 */
class AutorodEatTest extends PluginTestBase {
    private PlayerMock player;

    /** Saves a 0..10 x 60..70 x 0..10 area and puts the player in it. */
    private void saveArea() {
        player = server.addPlayer("Angler");
        World world = player.getWorld();
        player.teleport(new Location(world, 5.5, 64, 5.5));
        plugin.autorod().select(player, world.getBlockAt(0, 60, 0), true);
        plugin.autorod().select(player, world.getBlockAt(10, 70, 10), false);
        assertTrue(plugin.autorod().saveSelection(player), "the area has to be saved");
    }

    private ItemStack fish() {
        FishSpecies species = FishSpecies.COD;
        return plugin.fishItems().create(new Catch(species,
                species.minKg() + 0.5 * (species.maxKg() - species.minKg()),
                species.minCm() + 0.5 * (species.maxCm() - species.minCm()),
                SizeTier.HUGE, CatchTier.GOOD, "test", "Test Spot", 50,
                System.currentTimeMillis()));
    }

    private void eat(PlayerMock eater) {
        ItemStack held = fish();
        eater.getInventory().setItemInMainHand(held);
        PlayerInteractEvent event = new PlayerInteractEvent(eater, Action.RIGHT_CLICK_AIR,
                held, null, BlockFace.SELF, EquipmentSlot.HAND);
        server.getPluginManager().callEvent(event);
    }

    private void leaveArea() {
        player.teleport(new Location(player.getWorld(), 200.5, 64, 200.5));
    }

    @Test
    void aFishEatenInsideTheAreaStillGrantsRegeneration() {
        saveArea();

        eat(player);

        assertNotNull(player.getPotionEffect(PotionEffectType.REGENERATION),
                "the autorod area keeps its Regeneration");
    }

    @Test
    void aFishEatenOutsideTheAreaGivesNoRegeneration() {
        saveArea();
        leaveArea();
        player.setFoodLevel(10);

        eat(player);

        assertNull(player.getPotionEffect(PotionEffectType.REGENERATION),
                "a fish must not carry the autorod healing out of the area");
        assertTrue(player.getFoodLevel() > 10, "the fish still feeds the player");
        assertTrue(player.getInventory().getItemInMainHand().getType().isAir(),
                "the fish is still eaten");
        String message = PlainTextComponentSerializer.plainText().serialize(player.nextActionBar());
        assertTrue(message.contains("The fish's Regeneration only works inside the autorod area"),
                "the action bar has to explain why the fish did not heal: " + message);
    }

    @Test
    void withoutASavedAreaAFishKeepsItsRegeneration() {
        player = server.addPlayer("Angler");

        eat(player);

        assertNotNull(player.getPotionEffect(PotionEffectType.REGENERATION),
                "with no area there is no zone to enforce");
    }

    @Test
    void theSettingOffGrantsRegenerationOutsideTheArea() {
        saveArea();
        plugin.getConfig().set("fishing.regen-only-in-autorod", false);
        leaveArea();

        eat(player);

        assertNotNull(player.getPotionEffect(PotionEffectType.REGENERATION),
                "a server can turn the restriction off");
    }
}
