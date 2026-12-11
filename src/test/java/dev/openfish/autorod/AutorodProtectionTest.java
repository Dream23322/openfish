package dev.openfish.autorod;

import dev.openfish.PluginTestBase;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.event.entity.EntityDamageEvent;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code autorod.prevent-damage} is a fisher's safe zone, not a combat bunker:
 * only a player who may receive the area's custom rod and is out of combat is
 * shielded. Everyone else has to take damage like anywhere else.
 */
class AutorodProtectionTest extends PluginTestBase {
    private PlayerMock player;

    private void area(boolean preventDamage) {
        player = server.addPlayer("Angler");
        World world = player.getWorld();
        player.teleport(new Location(world, 5.5, 64, 5.5));
        plugin.autorod().select(player, world.getBlockAt(0, 60, 0), true);
        plugin.autorod().select(player, world.getBlockAt(10, 70, 10), false);
        assertTrue(plugin.autorod().saveSelection(player), "the area has to be saved");
        plugin.getConfig().set("autorod.prevent-damage", preventDamage);
        plugin.getConfig().set("combat.out-of-combat-seconds", 60);
    }

    /** Fires an ordinary hit and reports whether it was allowed through. */
    private boolean damageGetsThrough() {
        EntityDamageEvent event = new EntityDamageEvent(player,
                EntityDamageEvent.DamageCause.ENTITY_ATTACK,
                DamageSource.builder(DamageType.MOB_ATTACK).build(), 4.0);
        server.getPluginManager().callEvent(event);
        return !event.isCancelled();
    }

    @Test
    void anOutOfCombatFisherInsideTheAreaIsProtected() {
        area(true);

        assertFalse(damageGetsThrough(), "a fisher who is not fighting keeps the safe zone");
    }

    @Test
    void aPlayerStillInCombatTakesDamage() {
        area(true);
        plugin.autorod().recordCombat(player.getUniqueId());

        assertTrue(damageGetsThrough(), "the safe zone must not shield a player who is still in combat");
    }

    @Test
    void aPlayerWhoCannotReceiveARodTakesDamage() {
        area(true);
        player.addAttachment(plugin, "openfish.nofish", true);

        assertFalse(plugin.rods().hasRodAccess(player), "openfish.nofish must block the custom rod");
        assertTrue(damageGetsThrough(), "a player who is not eligible for a rod must take damage");
    }

    @Test
    void theSettingOffNeverProtects() {
        area(false);

        assertTrue(damageGetsThrough());
    }

    @Test
    void aPlayerOutsideTheAreaTakesDamage() {
        area(true);
        player.teleport(new Location(player.getWorld(), 200.5, 64, 200.5));

        assertTrue(damageGetsThrough());
    }
}
