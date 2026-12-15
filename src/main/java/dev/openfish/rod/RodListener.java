package dev.openfish.rod;

import dev.openfish.OpenFishPlugin;
import dev.openfish.api.CustomRodView;
import dev.openfish.util.UiSound;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Locale;
import java.util.List;
import java.util.Map;

/**
 * Custom-rod items keep their PDC owner/level tags through vanilla item paths.
 * Those paths therefore have to enforce the same owner, permission, level and
 * safe-name rules as the command/API path. A safe anvil rename is allowed and
 * synchronized into stats by this listener; changes that would add or replace
 * enchantments, or use a blocked name, are rejected with a player-visible
 * reason.
 */
public final class RodListener implements Listener {
    private static final String DEFAULT_ROD_NAME = "Custom Fishing Rod";
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final OpenFishPlugin plugin;

    public RodListener(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        ItemStack result = event.getResult();
        if (result == null || !plugin.rods().items().isCustomRod(result)) {
            return;
        }
        if (!(event.getView().getPlayer() instanceof Player player)) {
            event.setResult(null);
            return;
        }

        if (!plugin.rods().canUseRod(player, result)) {
            deny(player, "rod-unusable");
            event.setResult(null);
            return;
        }

        ItemStack base = event.getInventory().getItem(0);
        if (base == null || !plugin.rods().items().isCustomRod(base)) {
            deny(player, "rod-unusable");
            event.setResult(null);
            return;
        }

        // An anvil may repair or rename, but it must not add or replace the
        // custom rod's Lure/Luck (or any other enchantment) without spending
        // OpenFish rod points.
        if (!result.getEnchantments().equals(base.getEnchantments())) {
            deny(player, "rod-anvil-enchant-denied");
            event.setResult(null);
            return;
        }

        CustomRodView current;
        try {
            current = plugin.rods().getCustomRod(player);
        } catch (IllegalStateException exception) {
            deny(player, "rod-unusable");
            event.setResult(null);
            return;
        }

        String rename = event.getView().getRenameText();
        String display = plainDisplayName(result);
        String proposed = rename == null ? "" : rename.trim();
        if (proposed.isEmpty() && !display.isEmpty() && !display.equals(DEFAULT_ROD_NAME)) {
            proposed = display;
        }

        // The result's display can come from the anvil result item even when
        // the view has no rename text (for example an event fired by another
        // plugin), so validate both sources. A blank name is a reset.
        String nameError = nameError(rename, current.customName());
        if (nameError == null) {
            nameError = nameError(display, current.customName());
        }
        if (nameError != null) {
            deny(player, nameError);
            event.setResult(null);
            return;
        }

        if (!proposed.equals(current.customName()) && !plugin.rods().applyAnvilName(player, proposed)) {
            event.setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent event) {
        if (!plugin.rods().items().isCustomRod(event.getItem())) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getEnchanter();
        if (player != null) {
            deny(player, "rod-enchant-table-denied");
        }
    }

    /**
     * Joining is the first moment the stored stats and the player's inventory
     * are both present. Checking here means an over-budget rod is reset before
     * the player can fish with it, with a chat notice explaining the refund.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        plugin.rods().reconcileCustomRod(event.getPlayer());
        plugin.outfits().refresh(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        // Check the point budget before any container item is read, so a rod
        // whose owner has been reset cannot still show or keep old enchants.
        plugin.rods().reconcileCustomRod(player);
        plugin.rods().normalizeCustomRodEnchantments(player, event.getInventory());
    }

    /**
     * Paper's /enchant command applies directly to the held item and does not
     * fire EnchantItemEvent. It is a vanilla item path, so custom rods are
     * denied here as well; normal fishing rods are not touched.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player target = targetHoldingCustomRod(event.getPlayer(), event.getMessage());
        if (target == null) {
            return;
        }
        event.setCancelled(true);
        deny(event.getPlayer(), "rod-enchant-command-denied");
    }

    /**
     * Console /enchant and /execute as ... run enchant do not pass through
     * PlayerCommandPreprocessEvent. Cancel them when their actual target holds
     * a custom rod; normal rods still go through. The periodic item refresher
     * is the backstop for any other command-based item writer.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onServerCommand(ServerCommandEvent event) {
        Player target = targetHoldingCustomRod(event.getSender(), event.getCommand());
        if (target == null) {
            return;
        }
        event.setCancelled(true);
        plugin.messages().send(event.getSender(), "rod-enchant-command-denied", Map.of());
    }

    private Player targetHoldingCustomRod(CommandSender sender, String rawCommand) {
        if (rawCommand == null) {
            return null;
        }
        String command = rawCommand.trim();
        while (command.startsWith("/")) {
            command = command.substring(1).trim();
        }
        String[] tokens = command.split("\\s+");
        if (tokens.length == 0) {
            return null;
        }
        String first = tokens[0].toLowerCase(Locale.ROOT);
        if (first.equals("execute")) {
            int run = indexOf(tokens, "run");
            if (run < 0 || run + 1 >= tokens.length) {
                return null;
            }
            String nested = tokens[run + 1].toLowerCase(Locale.ROOT);
            if (!nested.equals("enchant") && !nested.equals("minecraft:enchant")) {
                return null;
            }
            int as = indexOf(tokens, "as");
            if (as >= 0 && as + 1 < run) {
                Player target = firstCustomRodPlayer(sender, tokens[as + 1], true);
                if (target != null) {
                    return target;
                }
            }
            if (run + 2 < tokens.length) {
                return firstCustomRodPlayer(sender, tokens[run + 2], true);
            }
            return sender instanceof Player player && holdsCustomRod(player) ? player : null;
        }
        if (first.equals("enchant") || first.equals("minecraft:enchant")) {
            if (tokens.length >= 2) {
                Player target = firstCustomRodPlayer(sender, tokens[1], true);
                if (target != null) {
                    return target;
                }
            }
            return sender instanceof Player player && holdsCustomRod(player) ? player : null;
        }
        // /item modify entity <targets> ... can write enchantments directly.
        if (first.equals("item") && tokens.length >= 4
                && tokens[1].equalsIgnoreCase("modify")
                && tokens[2].equalsIgnoreCase("entity")) {
            return firstCustomRodPlayer(sender, tokens[3], false);
        }
        return null;
    }

    private Player firstCustomRodPlayer(CommandSender sender, String selector, boolean heldOnly) {
        List<Entity> entities;
        try {
            entities = Bukkit.selectEntities(sender, selector);
        } catch (RuntimeException exception) {
            entities = List.of();
        }
        if (entities.isEmpty()) {
            Player exact = Bukkit.getPlayerExact(selector);
            if (exact != null) {
                entities = List.of(exact);
            }
        }
        for (Entity entity : entities) {
            if (entity instanceof Player player && (heldOnly ? holdsCustomRod(player) : hasCustomRod(player))) {
                return player;
            }
        }
        return null;
    }

    private boolean holdsCustomRod(Player player) {
        return plugin.rods().items().isCustomRod(player.getInventory().getItemInMainHand());
    }

    private boolean hasCustomRod(Player player) {
        for (ItemStack stack : player.getInventory().getContents()) {
            if (plugin.rods().items().isCustomRod(stack)) {
                return true;
            }
        }
        return false;
    }

    private int indexOf(String[] tokens, String needle) {
        for (int i = 0; i < tokens.length; i++) {
            if (tokens[i].equalsIgnoreCase(needle)) {
                return i;
            }
        }
        return -1;
    }

    private String nameError(String candidate, String current) {
        if (candidate == null || candidate.isBlank()) {
            return null;
        }
        String value = candidate.trim();
        if (value.equals(DEFAULT_ROD_NAME) || value.equals(current)) {
            return null;
        }
        return plugin.rods().validateCustomName(value);
    }

    private String plainDisplayName(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null || meta.displayName() == null) {
            return "";
        }
        return PLAIN.serialize(meta.displayName()).trim();
    }

    private void deny(Player player, String messageKey) {
        plugin.messages().send(player, messageKey, Map.of());
        plugin.sounds().play(player, UiSound.ERROR);
    }
}
