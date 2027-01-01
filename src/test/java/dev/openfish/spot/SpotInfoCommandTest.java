package dev.openfish.spot;

import dev.openfish.PluginTestBase;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Players can inspect the spot around them and see its live conditions. */
class SpotInfoCommandTest extends PluginTestBase {
    private static final int TOP = 101;

    private PlayerMock buildSpot(PlayerMock admin) throws Exception {
        World world = admin.getWorld();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                for (int y = TOP - 2; y <= TOP; y++) {
                    world.getBlockAt(x, y, z).setType(Material.WATER);
                }
            }
        }
        admin.teleport(new Location(world, 1.5, TOP + 1, 1.5));
        plugin.spots().create(admin, new CreateRequest(null, SpotShape.FLOOD, "pond"));
        return admin;
    }

    private String drain(PlayerMock player) {
        List<String> lines = new ArrayList<>();
        var message = player.nextComponentMessage();
        while (message != null) {
            lines.add(PlainTextComponentSerializer.plainText().serialize(message));
            message = player.nextComponentMessage();
        }
        return String.join("\n", lines);
    }

    @Test
    void standingInASpotShowsLevelQualityAndConditions() throws Exception {
        PlayerMock player = server.addPlayer("Angler");
        buildSpot(player);
        player.getWorld().setTime(15_000L);
        player.teleport(new Location(player.getWorld(), 1.5, TOP + 1, 1.5));

        player.performCommand("openfish spot");
        String output = drain(player);

        assertTrue(output.contains("pond"), output);
        assertTrue(output.contains("Level 15/15"), output);
        assertTrue(output.contains("Quality"), output);
        assertTrue(output.contains("Fish tiers 1-15"), output);
        assertTrue(output.contains("Current conditions"), output);
        assertTrue(output.contains("Night"), output);
        assertTrue(output.contains("Deep water (3 blocks)"), output);
    }

    @Test
    void aNamedSpotCanBeInspectedFromAnywhere() throws Exception {
        PlayerMock admin = server.addPlayer("Admin");
        buildSpot(admin);
        PlayerMock player = server.addPlayer("Angler");
        player.teleport(new Location(player.getWorld(), 50.5, 70, 50.5));

        player.performCommand("openfish spot pond");
        String output = drain(player);

        assertTrue(output.contains("pond"), output);
        assertTrue(output.contains("Current conditions"), output);
    }

    @Test
    void outsideEverySpotTheCommandExplainsHowToInspectOne() {
        PlayerMock player = server.addPlayer("Angler");

        player.performCommand("openfish spot");
        String output = drain(player);

        assertTrue(output.contains("not standing in a fishing spot"), output);
        assertTrue(output.contains("/openfish spot"), output);
    }
}
