package dev.openfish.autorod;

import org.bukkit.event.entity.EntityDamageEvent;

import java.util.EnumSet;
import java.util.Set;

/**
 * Which damage counts as combat.
 *
 * <p>Only real combat restarts the out-of-combat window. Drowning, falling,
 * cactus, lava, freezing and hunger used to count too, which kept players who
 * were standing in the water out of the autorod area for the whole cooldown.</p>
 */
public final class Combat {
    private static final Set<EntityDamageEvent.DamageCause> CAUSES = EnumSet.of(
            EntityDamageEvent.DamageCause.ENTITY_ATTACK,
            EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK,
            EntityDamageEvent.DamageCause.PROJECTILE,
            EntityDamageEvent.DamageCause.ENTITY_EXPLOSION,
            EntityDamageEvent.DamageCause.BLOCK_EXPLOSION,
            EntityDamageEvent.DamageCause.MAGIC,
            EntityDamageEvent.DamageCause.THORNS,
            EntityDamageEvent.DamageCause.DRAGON_BREATH,
            EntityDamageEvent.DamageCause.WITHER,
            EntityDamageEvent.DamageCause.SONIC_BOOM
    );

    private Combat() {
    }

    public static boolean isCombat(EntityDamageEvent.DamageCause cause) {
        return cause != null && CAUSES.contains(cause);
    }
}
