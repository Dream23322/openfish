package dev.openfish.autorod;

import org.bukkit.NamespacedKey;
import org.bukkit.event.entity.EntityDamageEvent;

import java.util.EnumSet;
import java.util.Set;

/**
 * Which damage counts as combat.
 *
 * <p>Only real combat restarts the out-of-combat window. Drowning, falling,
 * cactus, lava, freezing and hunger used to count too, which kept players who
 * were standing in the water out of the autorod area for the whole cooldown.</p>
 *
 * <p>OpenFish's own toxic water is a hazard rather than a fight: it hits once
 * per second for as long as a player stands in spot water, so counting it would
 * keep that player out of the rod window for good.</p>
 */
public final class Combat {
    /** The damage type behind {@code /kill}; the toxic water hazard uses it too. */
    private static final NamespacedKey GENERIC_KILL = NamespacedKey.minecraft("generic_kill");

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

    /**
     * True for the toxic water hazard and {@code /kill}. The damage type is
     * checked as well as the cause, so the hazard stays out of combat even when
     * a server reports a different cause for generic kill damage.
     */
    public static boolean isHazard(EntityDamageEvent event) {
        return event != null
                && (event.getCause() == EntityDamageEvent.DamageCause.KILL
                || GENERIC_KILL.equals(event.getDamageSource().getDamageType().getKey()));
    }
}
