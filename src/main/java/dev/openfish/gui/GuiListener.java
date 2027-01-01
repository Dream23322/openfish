package dev.openfish.gui;

import dev.openfish.OpenFishPlugin;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * Bukkit event adapter for chest menus. Every click and chat reply is routed
 * through {@link GuiActions}, which the beta in-world panel also uses.
 */
public final class GuiListener implements Listener {
    private final OpenFishPlugin plugin;

    public GuiListener(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof GuiHolder)) {
            return;
        }
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        // Clicking in any OpenFish menu moves the player on from an old spot
        // chat prompt, so the next chat line must go back to normal chat.
        plugin.guiActions().clearPendingInput(player);
        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(top)) {
            return;
        }

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) {
            return;
        }
        ItemMeta meta = clicked.getItemMeta();
        if (meta == null) {
            return;
        }
        String action = meta.getPersistentDataContainer()
                .get(plugin.gui().actionKey(), PersistentDataType.STRING);
        if (action == null) {
            return;
        }
        String arg = meta.getPersistentDataContainer()
                .get(plugin.gui().argKey(), PersistentDataType.STRING);
        plugin.guiActions().click(player, action, arg, ClickKind.from(event));
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        String text = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        if (plugin.guiActions().handleChat(event.getPlayer(), text)) {
            event.setCancelled(true);
            event.viewers().clear();
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof GuiHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.guiActions().forget(event.getPlayer().getUniqueId());
    }
}
