package dev.openfish.fishing;

import dev.openfish.OpenFishPlugin;
import dev.openfish.util.Fmt;
import dev.openfish.util.Text;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

public final class FishItemFactory {
    private final NamespacedKey speciesKey;
    private final NamespacedKey weightKey;
    private final NamespacedKey lengthKey;
    private final NamespacedKey spotKey;
    private final NamespacedKey caughtKey;
    private final NamespacedKey specialKey;

    public FishItemFactory(OpenFishPlugin plugin) {
        this.speciesKey = new NamespacedKey(plugin, "fish-species");
        this.weightKey = new NamespacedKey(plugin, "fish-weight");
        this.lengthKey = new NamespacedKey(plugin, "fish-length");
        this.spotKey = new NamespacedKey(plugin, "fish-spot");
        this.caughtKey = new NamespacedKey(plugin, "fish-caught-at");
        this.specialKey = new NamespacedKey(plugin, "fish-special");
    }

    public ItemStack create(Catch caught) {
        ItemStack stack = new ItemStack(caught.species().material());
        ItemMeta meta = stack.getItemMeta();

        String accent = caught.special() == null ? caught.sizeTier().color() : caught.special().color();
        meta.displayName(Text.parse("<color:" + accent + "><bold>"
                + caught.sizeTier().displayName() + " " + caught.displayName()
                + "</bold></color>"));

        List<String> lines = new ArrayList<>();
        lines.add("<dark_gray><strikethrough>                    </strikethrough>");
        if (caught.legendary()) {
            lines.add("<gold><bold>LEGENDARY FIND</bold></gold>");
        }
        lines.add("<gray>Weight: <aqua>" + Fmt.kg(caught.weightKg()) + "</aqua>");
        lines.add("<gray>Length: <aqua>" + Fmt.cm(caught.lengthCm()) + "</aqua>");
        lines.add("<gray>Caught at: <white>" + caught.spotName() + "</white>");
        lines.add("<gray>Tier: <white>" + caught.species().tier() + "</white> <dark_gray>(1-10)");
        lines.add("<gray>Rating: <color:" + caught.sizeTier().color() + "><bold>"
                + caught.sizeTier().displayName() + "</bold></color>");
        lines.add("<dark_gray><strikethrough>                    </strikethrough>");
        lines.add("<yellow>Right-click to eat it.");
        lines.add("<dark_gray>OpenFish");
        meta.lore(Text.lore(lines));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        // Every fish is unique: stacking two of them would merge the weights,
        // lengths and catch times of two different catches into one item.
        meta.setMaxStackSize(1);

        if (caught.legendary() || caught.sizeTier() == SizeTier.TROPHY) {
            meta.setEnchantmentGlintOverride(true);
        }

        meta.getPersistentDataContainer().set(speciesKey, PersistentDataType.STRING, caught.species().name());
        meta.getPersistentDataContainer().set(weightKey, PersistentDataType.DOUBLE, caught.weightKg());
        meta.getPersistentDataContainer().set(lengthKey, PersistentDataType.DOUBLE, caught.lengthCm());
        meta.getPersistentDataContainer().set(spotKey, PersistentDataType.STRING, caught.spotName());
        meta.getPersistentDataContainer().set(caughtKey, PersistentDataType.LONG, caught.caughtAt());
        if (caught.special() != null) {
            meta.getPersistentDataContainer().set(specialKey, PersistentDataType.STRING,
                    caught.special().name());
        }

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

    /** The legendary variant of an OpenFish fish, or null for an ordinary one. */
    public SpecialFish special(ItemStack stack) {
        if (!isCustomFish(stack)) {
            return null;
        }
        String key = stack.getItemMeta().getPersistentDataContainer()
                .get(specialKey, PersistentDataType.STRING);
        if (key == null) {
            return null;
        }
        try {
            return SpecialFish.valueOf(key);
        } catch (IllegalArgumentException exception) {
            return null;
        }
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

    /** True for a Trophy-sized or legendary fish that a server may choose to keep. */
    public boolean isKeepsake(ItemStack stack) {
        if (!isCustomFish(stack)) {
            return false;
        }
        if (special(stack) != null) {
            return true;
        }
        FishSpecies species = species(stack);
        if (species == null) {
            return false;
        }
        double span = species.maxKg() - species.minKg();
        if (span <= 0) {
            return true;
        }
        double percentile = (weightKg(stack) - species.minKg()) / span;
        return SizeTier.fromPercentile(Math.max(0.0, Math.min(1.0, percentile))) == SizeTier.TROPHY;
    }
}
