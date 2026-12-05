package dev.openfish.autorod;

import dev.openfish.OpenFishPlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.EnumSet;
import java.util.Set;

public final class AutorodListener implements Listener {
    /**
     * Only combat keeps a player out of the autorod area. Drowning, falling into
     * water, cactus, hunger or lava while fishing used to lock players out for
     * the whole cooldown, which is why some of them never received their rod.
     */
    private static final Set<EntityDamageEvent.DamageCause> COMBAT_CAUSES = EnumSet.of(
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

    private final OpenFishPlugin plugin;

    public AutorodListener(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onWandClick(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (!plugin.autorod().isWand(event.getItem())) {
            return;
        }
        if (event.getAction() != Action.LEFT_CLICK_BLOCK && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (event.getClickedBlock() == null) {
            return;
        }
        event.setCancelled(true);
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        plugin.autorod().select(event.getPlayer(), event.getClickedBlock(),
                event.getAction() == Action.LEFT_CLICK_BLOCK);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (event.getCause() == EntityDamageEvent.DamageCause.KILL) {
            return;
        }
        if (plugin.autorod().isProtected(player)) {
            event.setCancelled(true);
        }
    }

    /**
     * Records combat in both directions: taking a hit from a mob or player, and
     * landing one yourself. Environmental damage is ignored on purpose.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamageRecorded(EntityDamageEvent event) {
        if (event.getFinalDamage() <= 0) {
            return;
        }
        if (event instanceof EntityDamageByEntityEvent byEntity) {
            if (byEntity.getDamager() instanceof Player attacker
                    && !attacker.getUniqueId().equals(entityId(event))) {
                plugin.autorod().recordCombat(attacker);
            }
        }
        if (event.getEntity() instanceof Player victim && COMBAT_CAUSES.contains(event.getCause())) {
            plugin.autorod().recordCombat(victim);
        }
    }

    private static java.util.UUID entityId(EntityDamageEvent event) {
        return event.getEntity().getUniqueId();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.autorod().cleanup(event.getPlayer());
    }
}
