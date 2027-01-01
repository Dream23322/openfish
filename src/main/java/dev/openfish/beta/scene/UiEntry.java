package dev.openfish.beta.scene;

/**
 * A card or list row. {@code icon} is a Bukkit Material name or a custom
 * {@code openfish:<model>} id (prefixed with {@code model:}). {@code progress}
 * is 0..1 for an optional row meter, or negative when absent.
 */
public record UiEntry(
        String id,
        String label,
        String value,
        String sublabel,
        String detail,
        String icon,
        String accent,
        String action,
        String arg,
        double progress
) {
    public UiEntry(String id, String label, String value, String sublabel, String detail,
                   String icon, String accent, String action, String arg) {
        this(id, label, value, sublabel, detail, icon, accent, action, arg, -1);
    }

    public boolean hasProgress() {
        return progress >= 0;
    }
}
