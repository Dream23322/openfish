package dev.openfish.util;

import dev.openfish.OpenFishPlugin;
import org.bukkit.entity.Player;

public final class Sounds {
    private final OpenFishPlugin plugin;

    public Sounds(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    public void play(Player player, UiSound cue) {
        if (!plugin.config().soundsEnabled()) {
            return;
        }
        player.playSound(player.getLocation(), cue.sound(), (float) plugin.config().soundVolume(), cue.pitch());
    }
}
