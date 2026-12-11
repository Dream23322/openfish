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

public final class AutorodListener implements Listener {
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
        // Toxic water and /kill are hazards, not ordinary damage, so they land.
        if (Combat.isHazard(event)) {
            return;
        }
        if (plugin.autorod().isProtected(player)) {
            event.setCancelled(true);
        }
    }

    /**
     * Records combat in both directions: taking a hit from a mob or player, and
     * landing one yourself. Environmental damage is ignored on purpose; see
     * {@link Combat}.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamageRecorded(EntityDamageEvent event) {
        // A hazard is not a fight: toxic water lands every second, so counting
        // it would keep a fisher in it out of the rod window for good.
        if (event.getFinalDamage() <= 0 || Combat.isHazard(event)) {
            return;
        }
        if (event instanceof EntityDamageByEntityEvent byEntity
                && byEntity.getDamager() instanceof Player attacker
                && !attacker.getUniqueId().equals(event.getEntity().getUniqueId())) {
            plugin.autorod().recordCombat(attacker.getUniqueId());
        }
        if (event.getEntity() instanceof Player victim && Combat.isCombat(event.getCause())) {
            plugin.autorod().recordCombat(victim.getUniqueId());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.autorod().cleanup(event.getPlayer());
    }
}
