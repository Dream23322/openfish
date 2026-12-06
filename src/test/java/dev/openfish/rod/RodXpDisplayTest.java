package dev.openfish.rod;

import dev.openfish.PluginTestBase;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** The XP line on a custom rod has to follow every gain, not only a level-up. */
class RodXpDisplayTest extends PluginTestBase {
    @Test
    void theRodXpLineFollowsGainsThatDoNotLevelUp() {
        Player player = server.addPlayer();
        assertTrue(plugin.rods().giveCustomRod(player), "the test needs a custom rod");

        plugin.rods().addFishingXp(player, 10);

        String lore = rodLore(player);
        assertTrue(lore.contains("XP: 10/250"),
                () -> "the rod should show the new XP total, got: " + lore);
    }

    private String rodLore(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (!plugin.rods().items().isCustomRod(item)) {
                continue;
            }
            List<Component> lore = item.lore();
            StringBuilder text = new StringBuilder();
            if (lore != null) {
                for (Component line : lore) {
                    text.append(PlainTextComponentSerializer.plainText().serialize(line)).append('\n');
                }
            }
            return text.toString();
        }
        return "";
    }
}
