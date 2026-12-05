package dev.openfish.util;

import org.bukkit.entity.Player;

/**
 * The restrictive nodes that block fishing. A custom rod is a fishing tool, so
 * rod delivery and rod use follow the same gate as a vanilla cast.
 *
 * <p>A global wildcard such as {@code *} grants {@code openfish.nofish} too,
 * which is why {@code openfish.nofish.bypass} exists as an explicit escape
 * hatch for staff and for holders of an OpenFish wildcard.</p>
 */
public final class Perms {
    public static final String NOFISH = "openfish.nofish";
    public static final String NOFISH_BYPASS = "openfish.nofish.bypass";

    private Perms() {
    }

    public static boolean fishingBlocked(Player player) {
        return player.hasPermission(NOFISH) && !player.hasPermission(NOFISH_BYPASS);
    }
}
