package dev.openfish.beta;

import dev.openfish.OpenFishPlugin;
import dev.openfish.beta.scene.LayoutResult;
import dev.openfish.beta.scene.PlacedButton;
import dev.openfish.beta.scene.PlacedEntry;
import dev.openfish.beta.scene.PlacedTab;
import dev.openfish.beta.scene.Region;
import dev.openfish.beta.scene.UiEntry;
import dev.openfish.beta.scene.UiLayout;
import dev.openfish.beta.scene.UiLayoutKind;
import dev.openfish.beta.scene.UiProfile;
import dev.openfish.beta.scene.UiRect;
import dev.openfish.beta.scene.UiScene;
import dev.openfish.beta.scene.UiTheme;
import dev.openfish.util.Text;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Spawns the real Display entities and Mannequin for one viewer. Everything is
 * non-persistent and hidden by default, then shown to its owner only.
 */
public final class PaperUiSurface implements UiSurface {
    private static final Key UI_FONT = Key.key("openfish", "ui");
    /** Font size configured in beta-ui-pack/assets/openfish/font/ui.json. */
    private static final double TTF_SIZE = 40.0;
    /** Inter cap height as a share of the em square (H outline / em). */
    private static final double CAP_RATIO = 0.7275;
    /** World height of one Minecraft font pixel at transformation scale 1. */
    private static final double FONT_PIXEL_BLOCK = 0.025;
    /** Cap height in blocks at scale 1 for the bundled 40px TTF and vanilla font. */
    private static final double PACK_CAP_BLOCK = TTF_SIZE * CAP_RATIO * FONT_PIXEL_BLOCK;
    private static final double VANILLA_CAP_BLOCK = 8.0 * FONT_PIXEL_BLOCK;
    /** TextDisplay pivots at the bottom-centre of the text block. */
    private static final double TEXT_VERTICAL_FACTOR = 0.84;

    private static final double LAYER_BASE = 0.010;
    private static final double LAYER_HOVER = 0.020;
    private static final double LAYER_DETAIL = 0.030;
    private static final double LAYER_FILL = 0.040;
    private static final double LAYER_TEXT = 0.050;

    private final OpenFishPlugin plugin;
    private final Player viewer;
    private final List<Entity> content = new ArrayList<>();
    private final List<Entity> statics = new ArrayList<>();
    private PanelFrame frame;
    private UiScene scene;
    private LayoutResult layout;
    private boolean packActive;
    private TextDisplay footerDisplay;
    private String footerText = "";
    private double footerMaxWidth = 1000;
    private ItemDisplay highlight;
    private Mannequin mannequin;
    private BlockDisplay platform;

    public PaperUiSurface(OpenFishPlugin plugin, Player viewer) {
        this.plugin = plugin;
        this.viewer = viewer;
    }

    @Override
    public void render(UiScene scene, LayoutResult layout, PanelFrame frame, boolean packActive) {
        removeContent();
        this.scene = scene;
        this.layout = layout;
        this.frame = frame;
        this.packActive = packActive;
        UiTheme theme = scene.theme();

        // Opaque panel backdrop.
        if (packActive) {
            placeModel("panel", layout.panelRect(), 0.0);
        } else {
            rect(layout.panelRect(), theme.panelArgb(), 0.0);
        }

        drawHeader(scene, layout, theme);

        if (scene.profile() != null && layout.profileRect() != null) {
            drawProfile(scene.profile(), layout.profileRect(), theme);
        }

        for (PlacedEntry placed : layout.entries()) {
            drawEntry(placed, theme);
        }

        for (PlacedButton placed : layout.buttons()) {
            drawButton(placed, theme);
        }

        footerText = scene.footer() == null ? "" : scene.footer();
        footerMaxWidth = Math.max(200, layout.footerRect().w() - 40);
        footerDisplay = text(footerText, layout.footerRect().centerX(),
                UiMetrics.FOOTER_Y + 15, TextMetrics.fittedHeight(footerText, 12.2, footerMaxWidth, false),
                TextDisplay.TextAlignment.CENTER, theme.muted(), false, LAYER_TEXT);

        highlight = spawn(frame.centerLocation(LAYER_HOVER), ItemDisplay.class, d -> {
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setBillboard(Display.Billboard.FIXED);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setShadowRadius(0f);
            d.setShadowStrength(0f);
            d.setViewRange(4f);
            d.setItemStack(null);
        });
    }

    private void drawHeader(UiScene scene, LayoutResult layout, UiTheme theme) {
        UiRect logoRect = new UiRect(UiMetrics.MARGIN, 20, 30, 30);
        if (packActive) {
            placeModel("logo", logoRect, LAYER_DETAIL);
        } else {
            rect(logoRect, theme.accentArgb(), LAYER_DETAIL);
        }

        double headerY = 35;
        double brandX = UiLayout.brandStart();
        text("OPENFISH", brandX, headerY, 18.0, TextDisplay.TextAlignment.LEFT,
                theme.heading(), true, LAYER_TEXT);
        double brandWidth = TextMetrics.width("OPENFISH", 18.0, true);
        double dotX = brandX + brandWidth + 17;
        text("\u00b7", dotX, headerY, 15, TextDisplay.TextAlignment.CENTER,
                theme.gold(), true, LAYER_TEXT);
        String section = scene.section() == null ? "" : scene.section();
        if (!section.isBlank()) {
            double sectionX = dotX + 17;
            double maxWidth = Math.max(120, UiLayout.sectionMaxWidth(layout) - (sectionX - UiLayout.sectionStart()));
            double sectionSize = TextMetrics.fittedHeight(section, 18.0, maxWidth, true);
            text(section, sectionX, headerY, sectionSize, TextDisplay.TextAlignment.LEFT,
                    theme.accentBright(), true, LAYER_TEXT);
        }

        for (PlacedTab tab : layout.tabs()) {
            if (tab.active()) {
                if (packActive) {
                    placeModel("pill", tab.rect(), LAYER_BASE);
                } else {
                    rect(tab.rect(), theme.accentArgb(), LAYER_BASE);
                }
            }
            text(tab.tab().label(), tab.rect().centerX(), tab.rect().centerY(), 12.5,
                    TextDisplay.TextAlignment.CENTER,
                    tab.active() ? theme.heading() : theme.muted(), tab.active(), LAYER_TEXT);
        }

        UiRect close = layout.close().rect();
        if (packActive) {
            double icon = 26;
            placeModel("icon_close", new UiRect(close.centerX() - icon / 2,
                    close.centerY() - icon / 2, icon, icon), LAYER_DETAIL);
        } else {
            text("X", close.centerX(), close.centerY(), 13,
                    TextDisplay.TextAlignment.CENTER, theme.muted(), true, LAYER_TEXT);
        }
    }

    private void drawProfile(UiProfile profile, UiRect rect, UiTheme theme) {
        if (packActive) {
            placeModel("profile", rect, LAYER_BASE);
        } else {
            rect(rect, theme.cardArgb(), LAYER_BASE);
        }

        // Identity block on the left.
        double pad = 28;
        double nameX = rect.x() + pad;
        double nameSize = TextMetrics.fittedHeight(profile.name(), 24, 350, true);
        text(profile.name(), nameX, rect.y() + 36, nameSize,
                TextDisplay.TextAlignment.LEFT, theme.heading(), true, LAYER_TEXT);

        String badge = profile.badge() == null ? "" : profile.badge().toUpperCase();
        double badgeSize = 12.0;
        if (!badge.isBlank()) {
            String badgeColor = normalizeHex(profile.badgeColor(), theme.gold());
            text(badge, nameX, rect.y() + 70, badgeSize,
                    TextDisplay.TextAlignment.LEFT, badgeColor, true, LAYER_TEXT);
        }
        String model = profile.modelLine();
        if (model != null && !model.isBlank()) {
            double modelX = nameX + TextMetrics.width(badge, badgeSize, true) + 16;
            double modelMax = rect.x() + 430 - modelX;
            if (modelMax > 40) {
                double modelSize = TextMetrics.fittedHeight(model, 11.5, modelMax, false);
                text(model, modelX, rect.y() + 70, modelSize,
                        TextDisplay.TextAlignment.LEFT, theme.lede(), false, LAYER_TEXT);
            }
        }

        // Level, meter and meta on the right.
        double x0 = rect.x() + 452;
        double x1 = rect.right() - 30;
        double blockWidth = Math.max(120, x1 - x0);
        double levelY = rect.y() + 34;
        text(profile.levelLine(), x0, levelY, 15.5,
                TextDisplay.TextAlignment.LEFT, theme.heading(), true, LAYER_TEXT);
        String progressLabel = profile.progressLabel() == null ? "" : profile.progressLabel();
        if (!progressLabel.isBlank()) {
            text(progressLabel, x1, levelY, 13.0,
                    TextDisplay.TextAlignment.RIGHT, theme.accent(), true, LAYER_TEXT);
        }

        double progress = Math.max(0, Math.min(1, profile.progress()));
        double trackX = x0;
        double trackY = rect.y() + 52;
        double trackW = blockWidth;
        double trackH = 14;
        UiRect track = new UiRect(trackX, trackY, trackW, trackH);
        if (packActive) {
            placeModel("bar_track", track, LAYER_DETAIL);
        } else {
            rect(track, 0xFF020E13, LAYER_DETAIL);
        }
        if (progress > 0.002) {
            double inner = 3.0;
            double innerW = trackW - inner * 2;
            double fillW = Math.max(9, Math.min(innerW, innerW * progress));
            UiRect fill = new UiRect(trackX + inner, trackY + inner, fillW, trackH - inner * 2);
            if (packActive) {
                placeModel("bar_fill", fill, LAYER_FILL);
            } else {
                rect(fill, theme.accentArgb(), LAYER_FILL);
            }
        }

        String meta = profile.metaLine() == null ? "" : profile.metaLine();
        if (!meta.isBlank()) {
            double metaSize = TextMetrics.fittedHeight(meta, 11.8, blockWidth, false);
            text(meta, x0, rect.y() + 87, metaSize,
                    TextDisplay.TextAlignment.LEFT, theme.lede(), false, LAYER_TEXT);
        }
    }

    private void drawEntry(PlacedEntry placed, UiTheme theme) {
        UiEntry entry = placed.entry();
        UiRect rect = placed.rect();
        boolean list = layout.layoutKind() == UiLayoutKind.LIST;
        String accent = normalizeHex(entry.accent(), theme.text());

        if (packActive) {
            placeModel(list ? "row" : "card", rect, LAYER_BASE);
        } else {
            rect(rect, theme.cardArgb(), LAYER_BASE);
        }

        boolean hasIcon = iconAvailable(entry.icon());
        if (hasIcon) {
            if (list) {
                UiRect slot = new UiRect(rect.x() + 13, rect.centerY() - 19, 38, 38);
                drawSlot(slot, entry.icon(), 36, theme);
            } else {
                UiRect slot = new UiRect(rect.right() - 18 - 36, rect.y() + 15, 36, 36);
                drawSlot(slot, entry.icon(), 36, theme);
            }
        }

        if (list) {
            drawListEntry(entry, rect, hasIcon, accent, theme);
        } else {
            drawGridEntry(entry, rect, hasIcon, accent, theme);
        }
    }

    private void drawSlot(UiRect slot, String icon, double iconSize, UiTheme theme) {
        if (packActive) {
            placeModel("slot", slot, LAYER_DETAIL);
        } else {
            rect(slot, theme.cardArgb(), LAYER_DETAIL);
        }
        icon(icon, slot.centerX(), slot.centerY(), iconSize, LAYER_FILL);
    }

    private void drawGridEntry(UiEntry entry, UiRect rect, boolean hasIcon, String accent, UiTheme theme) {
        double pad = 20;
        double labelMax = rect.w() - pad * 2 - (hasIcon ? 44 : 0);
        String label = entry.label() == null ? "" : entry.label();
        if (!label.isBlank()) {
            double labelSize = TextMetrics.fittedHeight(label, 12.2, Math.max(40, labelMax), true);
            text(label, rect.x() + pad, rect.y() + 28, labelSize,
                    TextDisplay.TextAlignment.LEFT, theme.muted(), true, LAYER_TEXT);
        }
        if (entry.value() != null && !entry.value().isBlank()) {
            double valueMax = Math.max(40, rect.w() - pad * 2);
            double valueSize = TextMetrics.fittedHeight(entry.value(), 23, valueMax, true);
            text(entry.value(), rect.x() + pad, rect.y() + rect.h() * 0.5, valueSize,
                    TextDisplay.TextAlignment.LEFT, accent, true, LAYER_TEXT);
        }
        if (entry.sublabel() != null && !entry.sublabel().isBlank()) {
            double subMax = Math.max(40, rect.w() - pad * 2);
            double subSize = TextMetrics.fittedHeight(entry.sublabel(), 11.8, subMax, false);
            text(entry.sublabel(), rect.x() + pad, rect.bottom() - 26, subSize,
                    TextDisplay.TextAlignment.LEFT, theme.lede(), false, LAYER_TEXT);
        }
    }

    private void drawListEntry(UiEntry entry, UiRect rect, boolean hasIcon, String accent, UiTheme theme) {
        double left = rect.x() + (hasIcon ? 64 : 22);
        double right = rect.right() - 22;
        double valueSize = 16.5;
        double valueWidth = entry.value() == null || entry.value().isBlank()
                ? 0 : TextMetrics.width(entry.value(), valueSize, true);
        double labelMax = Math.max(40, right - left - valueWidth - 16);
        boolean progress = entry.hasProgress();

        double topY = progress ? rect.y() + rect.h() * 0.30 : rect.y() + rect.h() * 0.36;
        if (entry.value() != null && !entry.value().isBlank()) {
            text(entry.value(), right, topY, valueSize,
                    TextDisplay.TextAlignment.RIGHT, accent, true, LAYER_TEXT);
        }
        if (entry.label() != null && !entry.label().isBlank()) {
            double labelSize = TextMetrics.fittedHeight(entry.label(), 14.0, labelMax, true);
            text(entry.label(), left, topY, labelSize,
                    TextDisplay.TextAlignment.LEFT, theme.heading(), true, LAYER_TEXT);
        }

        if (progress) {
            double barW = Math.min(260, Math.max(140, rect.w() * 0.24));
            double barH = 10;
            double barY = rect.y() + rect.h() * 0.54;
            UiRect track = new UiRect(left, barY, barW, barH);
            if (packActive) {
                placeModel("bar_track", track, LAYER_DETAIL);
            } else {
                rect(track, 0xFF020E13, LAYER_DETAIL);
            }
            double progressValue = Math.max(0, Math.min(1, entry.progress()));
            if (progressValue > 0.002) {
                double inner = 2.0;
                double fillW = Math.max(7, Math.min(barW - inner * 2, (barW - inner * 2) * progressValue));
                UiRect fill = new UiRect(left + inner, barY + inner, fillW, barH - inner * 2);
                if (packActive) {
                    placeModel("bar_fill", fill, LAYER_FILL);
                } else {
                    rect(fill, theme.accentArgb(), LAYER_FILL);
                }
            }
            if (entry.sublabel() != null && !entry.sublabel().isBlank()) {
                double subX = left + barW + 14;
                double subMax = Math.max(40, right - subX);
                double subSize = TextMetrics.fittedHeight(entry.sublabel(), 11.8, subMax, false);
                text(entry.sublabel(), subX, barY + barH / 2.0, subSize,
                        TextDisplay.TextAlignment.LEFT, theme.lede(), false, LAYER_TEXT);
            }
        } else if (entry.sublabel() != null && !entry.sublabel().isBlank()) {
            double subMax = Math.max(40, right - left);
            double subSize = TextMetrics.fittedHeight(entry.sublabel(), 11.8, subMax, false);
            text(entry.sublabel(), left, rect.y() + rect.h() * 0.72, subSize,
                    TextDisplay.TextAlignment.LEFT, theme.lede(), false, LAYER_TEXT);
        }
    }

    private void drawButton(PlacedButton placed, UiTheme theme) {
        UiRect rect = placed.rect();
        if (packActive) {
            placeModel("button", rect, LAYER_BASE);
        } else {
            rect(rect, theme.cardArgb(), LAYER_BASE);
        }
        double size = TextMetrics.fittedHeight(placed.button().label(), 13.0,
                Math.max(40, rect.w() - 22), true);
        text(placed.button().label(), rect.centerX(), rect.centerY(), size,
                TextDisplay.TextAlignment.CENTER, theme.ctaText(), true, LAYER_TEXT);
    }

    @Override
    public void setHover(Region region, LayoutResult layout) {
        if (highlight == null || !highlight.isValid()) {
            return;
        }
        if (region == null) {
            highlight.setItemStack(null);
            return;
        }
        UiRect rect = region.rect();
        if (packActive) {
            String model = switch (region.kind()) {
                case ENTRY -> layout.layoutKind() == UiLayoutKind.LIST ? "row_hover" : "card_hover";
                case TAB, BUTTON, CLOSE -> "button_hover";
            };
            highlight.setItemStack(modelStack(model));
        } else {
            highlight.setItemStack(ItemStack.of(Material.LIGHT_BLUE_STAINED_GLASS_PANE));
        }
        highlight.teleport(frame.locationAt(rect.centerX(), rect.centerY(), LAYER_HOVER));
        double w = rect.w() * frame.unitsPerPixel();
        double h = rect.h() * frame.unitsPerPixel();
        highlight.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                new Vector3f((float) w, (float) h, 1f), new AxisAngle4f()));
    }

    @Override
    public void setFooter(String footer) {
        if (footerDisplay == null || !footerDisplay.isValid() || scene == null) {
            return;
        }
        footerText = footer == null ? "" : footer;
        double height = TextMetrics.fittedHeight(footerText, 12.2, footerMaxWidth, false);
        footerDisplay.text(component(footerText, scene.theme().muted(), false));
        double scale = (float) (height * frame.unitsPerPixel()
                / (packActive ? PACK_CAP_BLOCK : VANILLA_CAP_BLOCK));
        footerDisplay.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                new Vector3f((float) scale, (float) scale, (float) scale), new AxisAngle4f()));
        footerDisplay.teleport(frame.locationAt(layout.footerRect().centerX(),
                UiMetrics.FOOTER_Y + 15 + height * TEXT_VERTICAL_FACTOR, LAYER_TEXT));
    }

    @Override
    public void showMannequin(Player viewer, PanelFrame frame, UiScene scene) {
        if (!statics.isEmpty()) {
            return;
        }
        if (!plugin.config().betaUiPlayerModel()) {
            return;
        }
        // Stand the model on solid ground just outside the panel's left edge.
        double canvasX = -12;
        Location base = frame.locationAt(canvasX, UiMetrics.CANVAS_H - 10, 0.45);
        double feetY = base.getY();
        for (double dy = 0.0; dy <= 2.0; dy += 0.1) {
            Location probe = base.clone().subtract(0, dy, 0);
            if (probe.getBlock().getType().isSolid()) {
                feetY = probe.getBlock().getY() + 1.0;
                break;
            }
        }
        Location feet = new Location(frame.world(), base.getX(), feetY, base.getZ(),
                frame.yaw() - 12f, 0f);

        // Solid stone pier pad under the model instead of a see-through ring.
        float padSize = 1.06f;
        float padThickness = 0.10f;
        Location padAt = new Location(frame.world(),
                feet.getX() - padSize / 2.0, feet.getY() - padThickness, feet.getZ() - padSize / 2.0, 0f, 0f);
        platform = spawnStatic(padAt, BlockDisplay.class, d -> {
            d.setBlock(Material.DARK_PRISMARINE.createBlockData());
            d.setBillboard(Display.Billboard.FIXED);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setShadowRadius(0f);
            d.setShadowStrength(0f);
            d.setViewRange(4f);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                    new Vector3f(padSize, padThickness, padSize), new AxisAngle4f()));
        });

        List<ItemStack> armor = new ArrayList<>();
        ItemStack[] playerArmor = viewer.getInventory().getArmorContents();
        for (int i = 0; i < 4; i++) {
            ItemStack piece = i < playerArmor.length ? playerArmor[i] : null;
            armor.add(piece == null || piece.getType().isAir() ? null : piece.clone());
        }
        ItemStack hand = viewer.getInventory().getItemInMainHand();
        ItemStack rod = hand != null && hand.getType() == Material.FISHING_ROD
                ? hand.clone() : ItemStack.of(Material.FISHING_ROD);
        mannequin = spawnStatic(feet, Mannequin.class, m -> {
            m.setProfile(ResolvableProfile.resolvableProfile(viewer.getPlayerProfile()));
            m.setDescription(null);
            m.setCustomNameVisible(false);
            m.setSilent(true);
            m.setAI(false);
            m.setGravity(false);
            m.setImmovable(true);
            m.setCollidable(false);
            var scale = m.getAttribute(Attribute.SCALE);
            if (scale != null) {
                scale.setBaseValue(0.64);
            }
            m.getEquipment().setArmorContents(armor.toArray(new ItemStack[0]));
            m.getEquipment().setItemInMainHand(rod);
        });
    }

    @Override
    public void tick(long ticks) {
        // Character animations are intentionally on ice until the UI pass is done.
    }

    @Override
    public void clear() {
        removeContent();
        for (Entity entity : statics) {
            if (entity != null && entity.isValid()) {
                entity.remove();
            }
        }
        statics.clear();
        mannequin = null;
        platform = null;
        footerDisplay = null;
        highlight = null;
    }

    private void removeContent() {
        for (Entity entity : content) {
            if (entity != null && entity.isValid()) {
                entity.remove();
            }
        }
        content.clear();
        footerDisplay = null;
        highlight = null;
    }

    private void placeModel(String modelId, UiRect rect, double layer) {
        double w = rect.w() * frame.unitsPerPixel();
        double h = rect.h() * frame.unitsPerPixel();
        Location at = frame.locationAt(rect.centerX(), rect.centerY(), layer);
        spawn(at, ItemDisplay.class, d -> {
            d.setItemStack(modelStack(modelId));
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setBillboard(Display.Billboard.FIXED);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setShadowRadius(0f);
            d.setShadowStrength(0f);
            d.setViewRange(4f);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                    new Vector3f((float) w, (float) h, 1f), new AxisAngle4f()));
        });
    }

    private void rect(UiRect rect, int argb, double layer) {
        double w = rect.w() * frame.unitsPerPixel();
        double h = rect.h() * frame.unitsPerPixel();
        float sx = (float) (w / (4.0 * 0.025));
        float sy = (float) (h / (9.0 * 0.025));
        Location at = frame.locationAt(rect.centerX(), rect.centerY() + rect.h() / 2.0, layer);
        spawn(at, TextDisplay.class, d -> {
            d.text(Component.text(" "));
            d.setTextOpacity((byte) 0);
            d.setDefaultBackground(false);
            d.setBackgroundColor(Color.fromARGB(argb));
            d.setAlignment(TextDisplay.TextAlignment.LEFT);
            d.setShadowed(false);
            d.setSeeThrough(false);
            d.setBillboard(Display.Billboard.FIXED);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(4f);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                    new Vector3f(sx, sy, 1f), new AxisAngle4f()));
        });
    }

    private boolean iconAvailable(String id) {
        if (id == null || id.isBlank()) {
            return false;
        }
        if (id.startsWith("model:")) {
            return true;
        }
        Material material = Material.matchMaterial(id);
        return material != null && !material.isAir() && material.isItem();
    }

    private void icon(String iconId, double centerX, double centerY, double pixels, double layer) {
        if (iconId == null || iconId.isBlank()) {
            return;
        }
        Material material;
        String customModel = null;
        if (iconId.startsWith("model:")) {
            material = Material.PAPER;
            customModel = iconId.substring("model:".length());
        } else {
            material = Material.matchMaterial(iconId);
            if (material == null || material.isAir() || !material.isItem()) {
                return;
            }
        }
        final Material finalMaterial = material;
        final String finalModel = customModel;
        double blocks = pixels * frame.unitsPerPixel();
        Location at = frame.locationAt(centerX, centerY, layer);
        spawn(at, ItemDisplay.class, d -> {
            ItemStack stack = ItemStack.of(finalMaterial);
            if (finalModel != null && packActive) {
                stack.setData(DataComponentTypes.ITEM_MODEL, Key.key("openfish", finalModel));
            }
            d.setItemStack(stack);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setBillboard(Display.Billboard.FIXED);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setShadowRadius(0f);
            d.setShadowStrength(0f);
            d.setViewRange(4f);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                    new Vector3f((float) blocks, (float) blocks, (float) blocks), new AxisAngle4f()));
        });
    }

    private TextDisplay text(String value, double anchorX, double centerY, double heightPx,
                             TextDisplay.TextAlignment align, String colorHex, boolean bold,
                             double layer) {
        if (value == null || value.isEmpty() || TextMetrics.plain(value).isEmpty()) {
            return null;
        }
        double nativeCap = packActive ? PACK_CAP_BLOCK : VANILLA_CAP_BLOCK;
        double scale = heightPx * frame.unitsPerPixel() / nativeCap;
        double width = packActive
                ? TextMetrics.width(value, heightPx, bold)
                : TextMetrics.plain(value).length() * heightPx * 0.62;
        // Single-line TextDisplay text is centred on the entity origin even
        // when alignment is LEFT/RIGHT, so shift the origin by half the line.
        double originX = switch (align) {
            case LEFT -> anchorX + width / 2.0;
            case RIGHT -> anchorX - width / 2.0;
            default -> anchorX;
        };
        Location at = frame.locationAt(originX, centerY + heightPx * TEXT_VERTICAL_FACTOR, layer);
        return spawn(at, TextDisplay.class, d -> {
            d.text(component(value, colorHex, bold));
            d.setAlignment(align);
            d.setLineWidth(10_000);
            d.setDefaultBackground(false);
            d.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            d.setShadowed(false);
            d.setSeeThrough(false);
            d.setBillboard(Display.Billboard.FIXED);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(4f);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                    new Vector3f((float) scale, (float) scale, (float) scale), new AxisAngle4f()));
        });
    }

    private Component component(String value, String colorHex, boolean bold) {
        Component component = Text.parse(value)
                .color(TextColor.fromHexString(normalizeHex(colorHex, "#E6F4F3")))
                .decoration(TextDecoration.ITALIC, false);
        if (bold) {
            component = component.decorate(TextDecoration.BOLD);
        }
        if (packActive) {
            component = component.font(UI_FONT);
        }
        return component;
    }

    private ItemStack modelStack(String modelId) {
        ItemStack stack = ItemStack.of(Material.PAPER);
        stack.setData(DataComponentTypes.ITEM_MODEL, Key.key("openfish", modelId));
        return stack;
    }

    private static String normalizeHex(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.startsWith("#") ? value : "#" + value;
    }

    private <T extends Entity> T spawn(Location at, Class<T> type, Consumer<T> setup) {
        T entity = normalSpawn(at, type, setup);
        content.add(entity);
        return entity;
    }

    private <T extends Entity> T spawnStatic(Location at, Class<T> type, Consumer<T> setup) {
        T entity = normalSpawn(at, type, setup);
        statics.add(entity);
        return entity;
    }

    private <T extends Entity> T normalSpawn(Location at, Class<T> type, Consumer<T> setup) {
        T entity = at.getWorld().spawn(at, type, spawned -> {
            spawned.setPersistent(false);
            spawned.setVisibleByDefault(false);
            spawned.setGravity(false);
            spawned.setInvulnerable(true);
            setup.accept(spawned);
        });
        viewer.showEntity(plugin, entity);
        return entity;
    }
}
