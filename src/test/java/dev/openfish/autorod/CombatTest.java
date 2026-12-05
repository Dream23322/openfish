package dev.openfish.autorod;

import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Environmental damage used to count as combat, which kept players fishing in
 * water inside the out-of-combat window forever.
 */
class CombatTest {
    @Test
    void realCombatCounts() {
        assertTrue(Combat.isCombat(DamageCause.ENTITY_ATTACK));
        assertTrue(Combat.isCombat(DamageCause.ENTITY_SWEEP_ATTACK));
        assertTrue(Combat.isCombat(DamageCause.PROJECTILE));
        assertTrue(Combat.isCombat(DamageCause.ENTITY_EXPLOSION));
        assertTrue(Combat.isCombat(DamageCause.BLOCK_EXPLOSION));
        assertTrue(Combat.isCombat(DamageCause.MAGIC));
        assertTrue(Combat.isCombat(DamageCause.THORNS));
        assertTrue(Combat.isCombat(DamageCause.DRAGON_BREATH));
        assertTrue(Combat.isCombat(DamageCause.WITHER));
    }

    @Test
    void environmentalDamageDoesNot() {
        assertFalse(Combat.isCombat(DamageCause.DROWNING));
        assertFalse(Combat.isCombat(DamageCause.FALL));
        assertFalse(Combat.isCombat(DamageCause.CONTACT));
        assertFalse(Combat.isCombat(DamageCause.STARVATION));
        assertFalse(Combat.isCombat(DamageCause.FIRE));
        assertFalse(Combat.isCombat(DamageCause.FIRE_TICK));
        assertFalse(Combat.isCombat(DamageCause.LAVA));
        assertFalse(Combat.isCombat(DamageCause.SUFFOCATION));
        assertFalse(Combat.isCombat(DamageCause.FREEZE));
        assertFalse(Combat.isCombat(DamageCause.VOID));
        assertFalse(Combat.isCombat(DamageCause.CUSTOM));
    }

    @Test
    void missingCauseIsNotCombat() {
        assertFalse(Combat.isCombat(null));
    }
}
