package dev.openfish.rod;

import dev.openfish.OpenFishPlugin;
import dev.openfish.api.CustomRodView;
import dev.openfish.util.Text;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class CustomRodItemFactory {
    private final OpenFishPlugin plugin;
    private final NamespacedKey ownerKey;
    private final NamespacedKey levelKey;

    public CustomRodItemFactory(OpenFishPlugin plugin) {
        this.plugin = plugin;
        this.ownerKey = new NamespacedKey(plugin, "custom-rod-owner");
        this.levelKey = new NamespacedKey(plugin, "custom-rod-level");
    }

    public ItemStack create(CustomRodView view) {
        ItemStack stack = new ItemStack(org.bukkit.Material.FISHING_ROD);
        ItemMeta meta = stack.getItemMeta();

        if (view.customName().isBlank()) {
            meta.displayName(Text.parse("<aqua><bold>Custom Fishing Rod</bold></aqua>"));
        } else {
            meta.displayName(Component.text(view.customName(), NamedTextColor.WHITE, TextDecoration.BOLD)
                    .decoration(TextDecoration.ITALIC, false));
        }

        List<Component> lore = new ArrayList<>();
        lore.add(Text.parse("<dark_gray><strikethrough>                    </strikethrough>"));
        lore.add(Text.parse("<gray>Level <aqua>" + view.level() + "</aqua> <dark_gray>| <gray>Fishing rod"));
        if (view.level() >= view.maxLevel()) {
            lore.add(Text.parse("<gray>XP: <aqua>" + view.xp() + "</aqua> <dark_gray>(max level)"));
        } else {
            lore.add(Text.parse("<gray>XP: <aqua>" + view.xp() + "</aqua><dark_gray>/</dark_gray><white>"
                    + view.xpForNextLevel()));
        }
        if (!view.customLore().isBlank()) {
            lore.add(Component.text(view.customLore(), NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false));
        }

        if (view.lureLevel() > 0) {
            lore.add(Text.parse("<gray>Lure <white>" + view.lureLevel()));
        }
        if (view.luckLevel() > 0) {
            lore.add(Text.parse("<gray>Luck of the Sea <white>" + view.luckLevel()));
        }

        int loreLevel = plugin.config().rodLoreLevel();
        int nameLevel = plugin.config().rodNameLevel();
        if (view.level() < loreLevel) {
            lore.add(Text.parse("<dark_gray>Level " + loreLevel + ": custom lore"));
        }
        if (view.level() < nameLevel) {
            lore.add(Text.parse("<dark_gray>Level " + nameLevel + ": custom name"));
        }
        if (view.enchantPointsAvailable() > 0) {
            lore.add(Text.parse("<yellow>" + view.enchantPointsAvailable()
                    + " enchant point(s) available"));
            lore.add(Text.parse("<yellow>Spend them in <white>/openfish gui"));
        } else if (view.enchantPoints() > 0) {
            lore.add(Text.parse("<dark_gray>Enchant points used: " + view.enchantPointsUsed()
                    + "/" + view.enchantPoints()));
        }

        lore.add(Text.parse("<dark_gray><strikethrough>                    </strikethrough>"));
        lore.add(Text.parse("<dark_gray>OpenFish"));
        meta.lore(lore);

        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE);
        meta.setUnbreakable(true);
        if (view.lureLevel() > 0) {
            meta.addEnchant(Enchantment.LURE, view.lureLevel(), true);
        }
        if (view.luckLevel() > 0) {
            meta.addEnchant(Enchantment.LUCK_OF_THE_SEA, view.luckLevel(), true);
        }

        meta.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING, view.owner().toString());
        meta.getPersistentDataContainer().set(levelKey, PersistentDataType.LONG, (long) view.level());
        stack.setItemMeta(meta);
        return stack;
    }

    public boolean isCustomRod(ItemStack stack) {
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

    public int level(ItemStack stack) {
        if (stack == null || stack.getItemMeta() == null) {
            return 0;
        }
        Long level = stack.getItemMeta().getPersistentDataContainer()
                .get(levelKey, PersistentDataType.LONG);
        return level == null ? 0 : level.intValue();
    }

}
