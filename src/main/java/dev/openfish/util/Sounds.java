package dev.openfish.util;

import dev.openfish.OpenFishPlugin;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

public final class Sounds {
    private final OpenFishPlugin plugin;

    public Sounds(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    public void play(Player player, UiSound cue) {
        play(player, cue.sound(), cue.pitch());
    }

    /** A cue at a different pitch, used for rising streak milestones. */
    public void play(Player player, UiSound cue, float pitch) {
        play(player, cue.sound(), pitch);
    }

    private void play(Player player, Sound sound, float pitch) {
        if (!plugin.config().soundsEnabled()) {
            return;
        }
        player.playSound(player.getLocation(), sound, (float) plugin.config().soundVolume(), pitch);
    }
}
