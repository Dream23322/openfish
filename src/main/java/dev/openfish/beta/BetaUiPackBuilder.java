package dev.openfish.beta;

import dev.openfish.OpenFishPlugin;
import dev.openfish.beta.scene.UiTheme;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Builds the resource pack zip from bundled font files and generated textures. */
public final class BetaUiPackBuilder {
    private static final String[] STATIC_FILES = {
            "pack.mcmeta",
            "assets/openfish/font/ui.json",
            "assets/openfish/font/inter.ttf",
            "OFL.txt"
    };
    private static final String[] MODELS = {
            "panel", "card", "card_hover", "profile", "row", "row_hover", "button", "button_hover",
            "pill", "slot", "bar_track", "bar_fill", "pedestal", "ripple", "bobber",
            "logo", "icon_close"
    };

    private BetaUiPackBuilder() {
    }

    public static BetaUiPack build(OpenFishPlugin plugin, UiTheme theme) throws IOException {
        Path out = plugin.getDataFolder().toPath().resolve("beta-ui").resolve("openfish-beta-ui.zip");
        Files.createDirectories(out.getParent());
        Map<String, byte[]> entries = new LinkedHashMap<>();
        for (String path : STATIC_FILES) {
            try (InputStream in = plugin.getResource("beta-ui-pack/" + path)) {
                if (in == null) {
                    throw new IOException("Missing bundled beta UI asset: " + path);
                }
                entries.put(path, in.readAllBytes());
            }
        }
        entries.put(texture("panel"), PackTextures.panel(theme));
        entries.put(texture("card"), PackTextures.card(theme, false));
        entries.put(texture("card_hover"), PackTextures.card(theme, true));
        entries.put(texture("profile"), PackTextures.profile(theme));
        entries.put(texture("row"), PackTextures.row(theme, false));
        entries.put(texture("row_hover"), PackTextures.row(theme, true));
        entries.put(texture("button"), PackTextures.button(theme, false));
        entries.put(texture("button_hover"), PackTextures.button(theme, true));
        entries.put(texture("pill"), PackTextures.pill(theme));
        entries.put(texture("slot"), PackTextures.slot(theme));
        entries.put(texture("bar_track"), PackTextures.barTrack(theme));
        entries.put(texture("bar_fill"), PackTextures.barFill(theme));
        entries.put(texture("pedestal"), PackTextures.pedestal(theme));
        entries.put(texture("ripple"), PackTextures.ripple(theme));
        entries.put(texture("bobber"), PackTextures.bobber(theme));
        entries.put(texture("logo"), PackTextures.logo(theme));
        entries.put(texture("icon_close"), PackTextures.closeIcon(theme));
        for (String model : MODELS) {
            entries.put(PackTextures.modelFile(model),
                    PackTextures.modelJsonContent(model).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            entries.put(PackTextures.itemFile(model),
                    PackTextures.itemJsonContent(model).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }

        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(out))) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }
        byte[] bytes = Files.readAllBytes(out);
        return new BetaUiPack(out, bytes, sha1(bytes), System.currentTimeMillis());
    }

    private static String texture(String id) {
        return "assets/openfish/textures/item/ui/" + id + ".png";
    }

    static byte[] sha1(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-1").digest(bytes);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-1 is unavailable", exception);
        }
    }
}
