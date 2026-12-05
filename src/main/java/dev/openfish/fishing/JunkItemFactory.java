package dev.openfish.fishing;

import dev.openfish.OpenFishPlugin;
import dev.openfish.util.Fmt;
import dev.openfish.util.Text;
import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/**
 * Junk items carry their own sell value so the price is fixed at the moment it
 * was fished up, even if the server changes the junk table afterwards.
 */
public final class JunkItemFactory {
    private final NamespacedKey typeKey;
    private final NamespacedKey valueKey;
    private final NamespacedKey caughtKey;

    public JunkItemFactory(OpenFishPlugin plugin) {
        this.typeKey = new NamespacedKey(plugin, "junk-type");
        this.valueKey = new NamespacedKey(plugin, "junk-value");
        this.caughtKey = new NamespacedKey(plugin, "fish-caught-at");
    }

    public ItemStack create(Junk junk) {
        ItemStack stack = new ItemStack(junk.type().material());
        ItemMeta meta = stack.getItemMeta();

        meta.displayName(Text.parse("<gray><bold>" + junk.type().displayName() + "</bold></gray>"));
        List<Component> lore = Text.lore(
                "<dark_gray><strikethrough>                    </strikethrough>",
                "<gray>Fished up at: <white>" + junk.spotName() + "</white>",
                "<gray>Sells for: <gold>" + Fmt.coins(junk.value()) + "</gold>",
                "<dark_gray><strikethrough>                    </strikethrough>",
                "<yellow>Right-click to sell now.",
                "<dark_gray>Sells itself when it leaves your inventory.",
                "<dark_gray>OpenFish"
        );
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        // Each piece of junk carries its own price, so it must not stack.
        meta.setMaxStackSize(1);

        meta.getPersistentDataContainer().set(typeKey, PersistentDataType.STRING, junk.type().name());
        meta.getPersistentDataContainer().set(valueKey, PersistentDataType.INTEGER, junk.value());
        meta.getPersistentDataContainer().set(caughtKey, PersistentDataType.LONG, junk.caughtAt());

        stack.setItemMeta(meta);
        return stack;
    }

    public boolean isJunk(ItemStack stack) {
        return type(stack) != null;
    }

    public JunkType type(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || stack.getItemMeta() == null) {
            return null;
        }
        String key = stack.getItemMeta().getPersistentDataContainer()
                .get(typeKey, PersistentDataType.STRING);
        return JunkType.byKey(key);
    }

    public int value(ItemStack stack) {
        if (!isJunk(stack)) {
            return 0;
        }
        Integer value = stack.getItemMeta().getPersistentDataContainer()
                .get(valueKey, PersistentDataType.INTEGER);
        if (value != null && value > 0) {
            return value;
        }
        JunkType type = type(stack);
        return type == null ? 0 : type.minValue();
    }

    /** Catch time in epoch milliseconds, or -1 when the stack is not junk. */
    public long caughtAt(ItemStack stack) {
        if (!isJunk(stack)) {
            return -1L;
        }
        Long caughtAt = stack.getItemMeta().getPersistentDataContainer()
                .get(caughtKey, PersistentDataType.LONG);
        return caughtAt == null ? -1L : caughtAt;
    }
}
