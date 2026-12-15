package dev.openfish.outfit;

import dev.openfish.OpenFishPlugin;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.Text;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ColorableArmorMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Creates and refreshes the personal leather outfit pieces. */
public final class OutfitItemFactory {
    private final NamespacedKey ownerKey;
    private final NamespacedKey pieceKey;

    public OutfitItemFactory(OpenFishPlugin plugin) {
        this.ownerKey = new NamespacedKey(plugin, "outfit-owner");
        this.pieceKey = new NamespacedKey(plugin, "outfit-piece");
    }

    public ItemStack create(PlayerStats stats, OutfitPiece piece) {
        OutfitColor color = OutfitColor.byIndex(stats.outfitColor());
        OutfitStyle style = OutfitStyle.byId(stats.outfitStyle());
        if (style == null) {
            style = OutfitStyle.CLASSIC;
        }
        OutfitTrim trim = OutfitTrim.byId(stats.outfitTrim());

        ItemStack stack = new ItemStack(piece.material());
        ColorableArmorMeta meta = (ColorableArmorMeta) stack.getItemMeta();
        meta.displayName(Text.parse("<color:" + color.hex() + "><bold>"
                + style.displayName() + " " + piece.displayName() + "</bold></color>"));

        List<String> lore = new ArrayList<>();
        lore.add("<dark_gray><strikethrough>                    </strikethrough>");
        lore.add("<gray>Fishing outfit <dark_gray>| <gray>Prestige cosmetic");
        lore.add("<gray>Color: <color:" + color.hex() + ">" + color.displayName() + "</color>");
        lore.add("<gray>Trim: <white>" + (trim == null ? "None" : trim.displayName()));
        lore.add("<gray>Style: <white>" + style.displayName());
        lore.add("<dark_gray><strikethrough>                    </strikethrough>");
        lore.add("<yellow>Edit with <white>/openfish outfit");
        lore.add("<dark_gray>OpenFish");
        meta.lore(Text.lore(lore));

        meta.setColor(color.bukkitColor());
        if (trim != null) {
            meta.setTrim(trim.armorTrim());
        }
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE);
        meta.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING,
                stats.uuid().toString());
        meta.getPersistentDataContainer().set(pieceKey, PersistentDataType.STRING, piece.name());
        stack.setItemMeta(meta);
        return stack;
    }

    public boolean isOutfit(ItemStack stack) {
        return owner(stack) != null;
    }

    public UUID owner(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || stack.getItemMeta() == null) {
            return null;
        }
        String owner = stack.getItemMeta().getPersistentDataContainer()
                .get(ownerKey, PersistentDataType.STRING);
        if (owner == null) {
            return null;
        }
        try {
            return UUID.fromString(owner);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    public OutfitPiece piece(ItemStack stack) {
        if (stack == null || stack.getItemMeta() == null) {
            return null;
        }
        String piece = stack.getItemMeta().getPersistentDataContainer()
                .get(pieceKey, PersistentDataType.STRING);
        if (piece == null) {
            return null;
        }
        try {
            return OutfitPiece.valueOf(piece);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    public boolean isOwnedBy(ItemStack stack, UUID owner) {
        return owner != null && owner.equals(owner(stack));
    }

    public boolean hasPiece(Player player, OutfitPiece piece) {
        for (ItemStack stack : player.getInventory().getContents()) {
            if (piece == piece(stack) && isOwnedBy(stack, player.getUniqueId())) {
                return true;
            }
        }
        return false;
    }

    public boolean hasFullSet(Player player) {
        for (OutfitPiece piece : OutfitPiece.values()) {
            if (!hasPiece(player, piece)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Adds every missing piece to the player's inventory. Returns false when
     * the inventory cannot hold the whole set; pieces already added stay.
     */
    public boolean giveSet(Player player, PlayerStats stats) {
        for (OutfitPiece piece : OutfitPiece.values()) {
            if (hasPiece(player, piece)) {
                continue;
            }
            Map<Integer, ItemStack> leftovers = player.getInventory().addItem(create(stats, piece));
            if (!leftovers.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Re-renders every owned outfit piece in the inventory, including pieces
     * that are currently worn in the armor slots.
     */
    public boolean refresh(Player player, PlayerStats stats) {
        ItemStack[] contents = player.getInventory().getContents();
        boolean changed = false;
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (!isOwnedBy(item, player.getUniqueId())) {
                continue;
            }
            OutfitPiece piece = piece(item);
            if (piece == null) {
                continue;
            }
            contents[slot] = create(stats, piece);
            changed = true;
        }
        if (changed) {
            player.getInventory().setContents(contents);
        }
        return changed;
    }
}
