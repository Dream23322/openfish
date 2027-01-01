package dev.openfish.beta;

import dev.openfish.OpenFishPlugin;
import dev.openfish.gui.ClickKind;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;

/** Bukkit events for the beta panel: crosshair clicks, closing and pack status. */
public final class BetaUiListener implements Listener {
    private final OpenFishPlugin plugin;

    public BetaUiListener(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        BetaUiSession session = plugin.betaUi().sessionOf(event.getPlayer());
        if (session == null) {
            return;
        }
        event.setCancelled(true);
        if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) {
            return;
        }
        switch (event.getAction()) {
            case RIGHT_CLICK_AIR, RIGHT_CLICK_BLOCK -> session.click(ClickKind.SECONDARY);
            default -> {
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = false)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (plugin.betaUi().isOpen(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = false)
    public void onSwing(PlayerAnimationEvent event) {
        if (event.getAnimationType() != PlayerAnimationType.ARM_SWING) {
            return;
        }
        BetaUiSession session = plugin.betaUi().sessionOf(event.getPlayer());
        if (session == null) {
            return;
        }
        event.setCancelled(true);
        session.click(ClickKind.PRIMARY);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = false)
    public void onBreak(BlockBreakEvent event) {
        if (plugin.betaUi().isOpen(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = false)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof org.bukkit.entity.Player player
                && plugin.betaUi().isOpen(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof org.bukkit.entity.Player player
                && plugin.betaUi().isOpen(player)) {
            plugin.betaUi().close(player);
        }
    }

    @EventHandler
    public void onSneak(PlayerToggleSneakEvent event) {
        if (event.isSneaking() && plugin.betaUi().isOpen(event.getPlayer())) {
            plugin.betaUi().close(event.getPlayer());
        }
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        plugin.betaUi().close(event.getPlayer());
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent event) {
        if (event.getFrom().getWorld() != null && event.getTo().getWorld() != null
                && event.getFrom().getWorld() != event.getTo().getWorld()) {
            plugin.betaUi().close(event.getPlayer());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.betaUi().forget(event.getPlayer());
    }

    @EventHandler
    public void onPackStatus(PlayerResourcePackStatusEvent event) {
        if (Bukkit.isPrimaryThread()) {
            plugin.betaUi().handlePackStatus(event.getPlayer(), event.getStatus());
        } else {
            Bukkit.getScheduler().runTask(plugin,
                    () -> plugin.betaUi().handlePackStatus(event.getPlayer(), event.getStatus()));
        }
    }
}
