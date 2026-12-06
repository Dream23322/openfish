package dev.openfish.fishing;

import dev.openfish.PluginTestBase;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Kelp/seagrass is a flat 20% size-roll bonus, on top of the other factors. */
class CatchRollerSizeTest extends PluginTestBase {
    @Test
    void kelpBelowAddsTwentyPercentToTheSizeBias() {
        CatchRoller roller = new CatchRoller(plugin.config());

        assertEquals(0.20, plugin.config().kelpBonus(), 1e-9);
        assertEquals(1.0, roller.sizeBias(null, false, false, null, false), 1e-9);
        assertEquals(1.20, roller.sizeBias(null, false, false, null, true), 1e-9);
    }

    @Test
    void theWeedBonusMultipliesTheOtherSizeBonuses() {
        CatchRoller roller = new CatchRoller(plugin.config());
        ItemStack rod = new ItemStack(Material.FISHING_ROD);
        ItemMeta meta = rod.getItemMeta();
        meta.addEnchant(Enchantment.LUCK_OF_THE_SEA, 2, true);
        rod.setItemMeta(meta);

        double plain = roller.sizeBias(rod, true, true, null, false);
        double weedy = roller.sizeBias(rod, true, true, null, true);

        assertEquals(plain * 1.20, weedy, 1e-9);
    }

    @Test
    void theBonusCanBeDisabled() {
        plugin.getConfig().set("sizes.kelp-bonus", 0.0);
        CatchRoller roller = new CatchRoller(plugin.config());

        assertEquals(1.0, roller.sizeBias(null, false, false, null, true), 1e-9);
    }
}
