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

public final class FishItemFactory {
    private final NamespacedKey speciesKey;
    private final NamespacedKey weightKey;
    private final NamespacedKey lengthKey;
    private final NamespacedKey spotKey;
    private final NamespacedKey caughtKey;

    public FishItemFactory(OpenFishPlugin plugin) {
        this.speciesKey = new NamespacedKey(plugin, "fish-species");
        this.weightKey = new NamespacedKey(plugin, "fish-weight");
        this.lengthKey = new NamespacedKey(plugin, "fish-length");
        this.spotKey = new NamespacedKey(plugin, "fish-spot");
        this.caughtKey = new NamespacedKey(plugin, "fish-caught-at");
    }

    public ItemStack create(Catch caught) {
        ItemStack stack = new ItemStack(caught.species().material());
        ItemMeta meta = stack.getItemMeta();

        meta.displayName(Text.parse("<color:" + caught.sizeTier().color() + "><bold>"
                + caught.sizeTier().displayName() + " " + caught.species().displayName()
                + "</bold></color>"));

        List<Component> lore = Text.lore(
                "<dark_gray><strikethrough>                    </strikethrough>",
                "<gray>Weight: <aqua>" + Fmt.kg(caught.weightKg()) + "</aqua>",
                "<gray>Length: <aqua>" + Fmt.cm(caught.lengthCm()) + "</aqua>",
                "<gray>Caught at: <white>" + caught.spotName() + "</white>",
                "<gray>Rating: <color:" + caught.sizeTier().color() + "><bold>"
                        + caught.sizeTier().displayName() + "</bold></color>",
                "<dark_gray><strikethrough>                    </strikethrough>",
                "<yellow>Right-click to eat it.",
                "<dark_gray>OpenFish"
        );
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        // Every fish is unique: stacking two of them would merge the weights,
        // lengths and catch times of two different catches into one item.
        meta.setMaxStackSize(1);

        if (caught.sizeTier() == SizeTier.TROPHY) {
            meta.setEnchantmentGlintOverride(true);
        }

        meta.getPersistentDataContainer().set(speciesKey, PersistentDataType.STRING, caught.species().name());
        meta.getPersistentDataContainer().set(weightKey, PersistentDataType.DOUBLE, caught.weightKg());
        meta.getPersistentDataContainer().set(lengthKey, PersistentDataType.DOUBLE, caught.lengthCm());
        meta.getPersistentDataContainer().set(spotKey, PersistentDataType.STRING, caught.spotName());
        meta.getPersistentDataContainer().set(caughtKey, PersistentDataType.LONG, caught.caughtAt());

        stack.setItemMeta(meta);
        return stack;
    }

    public boolean isCustomFish(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || stack.getItemMeta() == null) {
            return false;
        }
        return stack.getItemMeta().getPersistentDataContainer()
                .has(speciesKey, PersistentDataType.STRING);
    }

    /** Species of an OpenFish fish, or null for anything else. */
    public FishSpecies species(ItemStack stack) {
        if (!isCustomFish(stack)) {
            return null;
        }
        return FishSpecies.byKey(stack.getItemMeta().getPersistentDataContainer()
                .get(speciesKey, PersistentDataType.STRING));
    }

    /** Weight in kilograms of an OpenFish fish, or 0 for anything else. */
    public double weightKg(ItemStack stack) {
        if (!isCustomFish(stack)) {
            return 0;
        }
        Double weight = stack.getItemMeta().getPersistentDataContainer()
                .get(weightKey, PersistentDataType.DOUBLE);
        return weight == null ? 0 : weight;
    }

    /**
     * Catch time in epoch milliseconds, or -1 when the stack is not an
     * OpenFish fish.
     */
    public long caughtAt(ItemStack stack) {
        if (!isCustomFish(stack)) {
            return -1L;
        }
        Long caughtAt = stack.getItemMeta().getPersistentDataContainer()
                .get(caughtKey, PersistentDataType.LONG);
        return caughtAt == null ? -1L : caughtAt;
    }
}
