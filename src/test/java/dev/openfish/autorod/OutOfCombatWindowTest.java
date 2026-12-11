package dev.openfish.autorod;

import dev.openfish.PluginTestBase;
import dev.openfish.spot.ToxicWater;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The out-of-combat window is what gates rod delivery in the autorod area. The
 * window is checked on the wall clock by the task, with an explicit clock for
 * the expiry assertions so the test does not have to sleep.
 */
class OutOfCombatWindowTest extends PluginTestBase {
    private void windowSeconds(int seconds) {
        plugin.getConfig().set("combat.out-of-combat-seconds", seconds);
    }

    @Test
    void aPlayerWithoutCombatIsOutOfCombat() {
        assertFalse(plugin.autorod().inCombat(UUID.randomUUID()));
    }

    @Test
    void combatStartsTheWindowAndTheWindowExpires() {
        UUID id = UUID.randomUUID();
        windowSeconds(60);

        plugin.autorod().recordCombat(id);
        long now = System.currentTimeMillis();

        assertTrue(plugin.autorod().inCombat(id));
        assertTrue(plugin.autorod().inCombat(id, now + 59_000L), "still inside a 60s window");
        assertFalse(plugin.autorod().inCombat(id, now + 60_000L), "window is over at exactly 60s");
        assertFalse(plugin.autorod().inCombat(id, now + 600_000L));
    }

    @Test
    void zeroSecondsDisablesTheGate() {
        UUID id = UUID.randomUUID();
        windowSeconds(0);

        plugin.autorod().recordCombat(id);

        assertFalse(plugin.autorod().inCombat(id), "0 must disable the gate, not lock the player out");
    }

    @Test
    void theWindowFollowsTheConfiguredLength() {
        UUID id = UUID.randomUUID();
        windowSeconds(5);
        plugin.autorod().recordCombat(id);
        long now = System.currentTimeMillis();

        assertTrue(plugin.autorod().inCombat(id, now + 4_000L));
        assertFalse(plugin.autorod().inCombat(id, now + 6_000L));
    }

    @Test
    void environmentalDamageDoesNotStartTheWindow() {
        PlayerMock player = server.addPlayer("Angler");

        server.getPluginManager().callEvent(new EntityDamageEvent(player,
                EntityDamageEvent.DamageCause.DROWNING,
                DamageSource.builder(DamageType.DROWN).build(), 2.0));

        assertFalse(plugin.autorod().inCombat(player.getUniqueId()),
                "drowning while fishing must not block rod delivery");
    }

    @Test
    void toxicWaterDamageDoesNotStartTheWindow() {
        PlayerMock player = server.addPlayer("Angler");

        server.getPluginManager().callEvent(new EntityDamageEvent(player,
                EntityDamageEvent.DamageCause.KILL,
                ToxicWater.damageSource(player.getLocation()), 2.0));

        assertFalse(plugin.autorod().inCombat(player.getUniqueId()),
                "the toxic water hazard must never count as combat");
    }

    @Test
    void theDamageSourceTheToxicWaterDealsIsAHazard() {
        PlayerMock player = server.addPlayer("Angler");

        // The hazard has to be recognised from the exact source production
        // damage uses, not only from the cause the server happens to report.
        EntityDamageEvent event = new EntityDamageEvent(player,
                EntityDamageEvent.DamageCause.MAGIC,
                ToxicWater.damageSource(player.getLocation()), 2.0);

        assertTrue(Combat.isHazard(event),
                "generic kill damage from the toxic water is a hazard, not combat");
    }

    @Test
    void toxicWaterDamageDoesNotRestartTheWindow() throws InterruptedException {
        PlayerMock player = server.addPlayer("Angler");
        windowSeconds(1);
        plugin.autorod().recordCombat(player.getUniqueId());
        Thread.sleep(1_100L);
        assertFalse(plugin.autorod().inCombat(player.getUniqueId()), "the window has expired");

        server.getPluginManager().callEvent(new EntityDamageEvent(player,
                EntityDamageEvent.DamageCause.KILL,
                ToxicWater.damageSource(player.getLocation()), 2.0));

        assertFalse(plugin.autorod().inCombat(player.getUniqueId()),
                "the toxic water hazard must not reopen the window");
    }

    @Test
    void theToxicWaterDamageTypeStaysOutOfCombatWhateverCauseIsReported() {
        PlayerMock player = server.addPlayer("Angler");

        // Paper maps generic_kill to KILL today, but the hazard has to stay
        // non-combat even on a server that reports a combat-looking cause.
        server.getPluginManager().callEvent(new EntityDamageEvent(player,
                EntityDamageEvent.DamageCause.MAGIC,
                ToxicWater.damageSource(player.getLocation()), 2.0));

        assertFalse(plugin.autorod().inCombat(player.getUniqueId()));
    }

    @Test
    void mobDamageStartsTheWindow() {
        PlayerMock player = server.addPlayer("Fighter");

        server.getPluginManager().callEvent(new EntityDamageEvent(player,
                EntityDamageEvent.DamageCause.ENTITY_ATTACK,
                DamageSource.builder(DamageType.MOB_ATTACK).build(), 4.0));

        assertTrue(plugin.autorod().inCombat(player.getUniqueId()));
    }

    @Test
    void hittingAnotherPlayerStartsBothWindows() {
        PlayerMock attacker = server.addPlayer("Attacker");
        PlayerMock victim = server.addPlayer("Victim");

        server.getPluginManager().callEvent(new EntityDamageByEntityEvent(attacker, victim,
                EntityDamageEvent.DamageCause.ENTITY_ATTACK,
                DamageSource.builder(DamageType.PLAYER_ATTACK).build(), 3.0));

        assertTrue(plugin.autorod().inCombat(attacker.getUniqueId()));
        assertTrue(plugin.autorod().inCombat(victim.getUniqueId()));
    }
}
