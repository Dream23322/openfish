package dev.openfish.beta;

import dev.openfish.beta.scene.LayoutResult;
import dev.openfish.beta.scene.Region;
import dev.openfish.beta.scene.UiScene;
import org.bukkit.entity.Player;

/** Entity abstraction so layout/session tests can run without a client. */
public interface UiSurface {
    void render(UiScene scene, LayoutResult layout, PanelFrame frame, boolean packActive);

    void setHover(Region region, LayoutResult layout);

    void setFooter(String footer);

    void showMannequin(Player viewer, PanelFrame frame, UiScene scene);

    void tick(long ticks);

    void clear();
}
