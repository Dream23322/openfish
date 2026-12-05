package dev.openfish.gui;

import dev.openfish.util.Text;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

public final class ItemBuilder {
    private final NamespacedKey actionKey;
    private final NamespacedKey argKey;

    public ItemBuilder(NamespacedKey actionKey, NamespacedKey argKey) {
        this.actionKey = actionKey;
        this.argKey = argKey;
    }

    public ItemStack build(Material material, String name, List<String> lore,
                           String action, String arg, boolean glint) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Text.parse(name));
        if (lore != null && !lore.isEmpty()) {
            meta.lore(Text.lore(lore));
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        if (glint) {
            meta.setEnchantmentGlintOverride(true);
        }
        if (action != null) {
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        }
        if (arg != null) {
            meta.getPersistentDataContainer().set(argKey, PersistentDataType.STRING, arg);
        }
        stack.setItemMeta(meta);
        return stack;
    }

    public ItemStack filler(Material material) {
        return build(material, "<dark_gray> </dark_gray>", List.of(), null, null, false);
    }
}
