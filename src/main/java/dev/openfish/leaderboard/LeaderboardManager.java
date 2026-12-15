package dev.openfish.leaderboard;

import dev.openfish.OpenFishPlugin;
import dev.openfish.db.Database;
import dev.openfish.stats.StatsManager;
import dev.openfish.util.TaskGuard;
import dev.openfish.util.Text;
import dev.openfish.util.UiSound;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Placeable floating leaderboards.
 *
 * <p>Each board is a {@link TextDisplay} entity holding the whole top ten as one
 * multi-line component, so it costs a single entity per board and reads exactly
 * like the hologram boards players expect. Boards are stored in
 * the {@code leaderboards} table and refreshed on a timer; a display that was
 * removed (chunk edits, world tools) is respawned the next time its chunk is
 * loaded.</p>
 */
public final class LeaderboardManager {
    private static final int MAX_BOARDS = 50;
    private static final double REMOVE_RADIUS = 10.0;
    private static final int SEPARATOR_LENGTH = 30;
    /** How far a player may stand from a board and still hit it with a swing. */
    private static final double SWING_DISTANCE = 5.0;
    /** Half the clickable width of a board, in blocks. */
    private static final double BOARD_HALF_WIDTH = 1.5;
    /** Clickable height of a board, in blocks; a full top ten is about 3.25 tall. */
    private static final double BOARD_HEIGHT = 3.5;
    private static final String META_IMPORTED = "leaderboards_imported";
    private static final String[] SCHEMA = {
            Database.metaTable(),
            """
            CREATE TABLE IF NOT EXISTS leaderboards (
                id {{text:64}} PRIMARY KEY,
                type {{text:32}} NOT NULL,
                world {{text:128}} NOT NULL,
                x REAL NOT NULL DEFAULT 0,
                y REAL NOT NULL DEFAULT 0,
                z REAL NOT NULL DEFAULT 0,
                entity {{text:36}}
            ){{suffix}}
            """
    };

    private final OpenFishPlugin plugin;
    private final Database database;
    private final Path legacyFile;
    private final NamespacedKey boardKey;
    private final TaskGuard guard;
    private final Map<String, Board> boards = new LinkedHashMap<>();
    private int taskId = -1;

    public LeaderboardManager(OpenFishPlugin plugin) {
        this.plugin = plugin;
        this.database = new Database(plugin);
        this.legacyFile = plugin.getDataFolder().toPath().resolve("leaderboards.yml");
        this.boardKey = new NamespacedKey(plugin, "leaderboard-id");
        this.guard = new TaskGuard("leaderboard refresh", plugin.getLogger());
    }

    public void load() {
        boards.clear();
        try {
            database.createSchema(SCHEMA);
            boards.putAll(readAll());
            if (boards.isEmpty() && Files.exists(legacyFile) && !legacyImported()) {
                importLegacy();
            }
        } catch (Database.StorageException exception) {
            plugin.getLogger().log(Level.WARNING,
                    "Could not read leaderboards from " + database.describe()
                            + "; no boards are active", exception);
        }
        plugin.getLogger().info("Loaded " + boards.size() + " leaderboard(s)");
    }

    private java.util.Map<String, Board> readAll() {
        return database.read(connection -> {
            java.util.Map<String, Board> loaded = new LinkedHashMap<>();
            try (Statement statement = connection.createStatement();
                 ResultSet result = statement.executeQuery("SELECT * FROM leaderboards")) {
                while (result.next()) {
                    String id = result.getString("id");
                    LeaderboardType type = LeaderboardType.parse(result.getString("type"));
                    String world = result.getString("world");
                    if (type == null || world == null || world.isBlank()) {
                        plugin.getLogger().warning("Skipping incomplete leaderboard entry " + id);
                        continue;
                    }
                    loaded.put(id, new Board(id, type, world, result.getDouble("x"),
                            result.getDouble("y"), result.getDouble("z"),
                            parseEntity(result.getString("entity"))));
                }
            }
            return loaded;
        });
    }

    private static UUID parseEntity(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private boolean legacyImported() {
        return "1".equals(database.read(connection -> database.meta(connection, META_IMPORTED)));
    }

    /** Reads a leaderboards.yml from an older release once and keeps the file. */
    private void importLegacy() {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(legacyFile.toFile());
        } catch (IOException | InvalidConfigurationException exception) {
            plugin.getLogger().log(Level.WARNING,
                    "Could not read leaderboards.yml; no boards are active", exception);
            return;
        }
        ConfigurationSection section = yaml.getConfigurationSection("boards");
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            ConfigurationSection entry = section.getConfigurationSection(key);
            if (entry == null) {
                continue;
            }
            LeaderboardType type = LeaderboardType.parse(entry.getString("type"));
            String world = entry.getString("world");
            if (type == null || world == null || world.isBlank()) {
                plugin.getLogger().warning("Skipping incomplete leaderboard entry " + key);
                continue;
            }
            boards.put(key, new Board(key, type, world, entry.getDouble("x"),
                    entry.getDouble("y"), entry.getDouble("z"),
                    parseEntity(entry.getString("entity"))));
        }
        if (save()) {
            plugin.getLogger().info("Imported " + boards.size()
                    + " leaderboard(s) from leaderboards.yml into " + database.describe());
        }
    }

    public void startTask() {
        stopTask();
        long ticks = Math.max(20L, plugin.config().leaderboardRefreshSeconds() * 20L);
        taskId = Bukkit.getScheduler().runTaskTimer(plugin, guard.wrap(this::refreshAll), ticks, ticks).getTaskId();
        refreshAll();
    }

    public TaskGuard health() {
        return guard;
    }

    public void stopTask() {
        if (taskId != -1) {
            Bukkit.getScheduler().cancelTask(taskId);
            taskId = -1;
        }
    }

    public void shutdown() {
        stopTask();
        for (Board board : boards.values()) {
            removePrivateDisplays(board);
        }
    }

    public int count() {
        return boards.size();
    }

    /** Creates a board above the block the player is looking at. */
    public boolean create(Player player, LeaderboardType type) {
        if (boards.size() >= MAX_BOARDS) {
            plugin.messages().send(player, "leaderboard-limit", Map.of(
                    "max", Integer.toString(MAX_BOARDS)));
            return false;
        }
        Block target = player.getTargetBlockExact(6);
        Location location;
        if (target != null) {
            location = target.getLocation().add(0.5, 1.25, 0.5);
        } else {
            location = player.getLocation().add(0, 2.5, 0);
            location.setYaw(0);
            location.setPitch(0);
        }
        String id = createAt(location, type);
        if (id == null) {
            plugin.messages().send(player, "leaderboard-failed", Map.of());
            return false;
        }
        reportCreated(player, type, id, location);
        return true;
    }

    /**
     * Places a board at an exact location. This is the path console and command
     * blocks use: they cannot look at a block, so they pass coordinates.
     * Returns the board id, or null when the board could not be created.
     */
    public String createAt(Location location, LeaderboardType type) {
        if (location == null || type == null || location.getWorld() == null
                || boards.size() >= MAX_BOARDS) {
            return null;
        }
        // An explicit placement may name a chunk nobody has visited yet, for
        // example from the console. Load it once so the display can spawn; the
        // periodic refresh deliberately never force-loads chunks.
        World world = location.getWorld();
        if (!world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) {
            world.getChunkAt(location.getBlockX() >> 4, location.getBlockZ() >> 4);
        }
        String id = UUID.randomUUID().toString().substring(0, 8);
        Board board = new Board(id, type, location.getWorld().getName(),
                location.getX(), location.getY(), location.getZ(), null);
        boards.put(id, board);
        if (render(board) == null) {
            boards.remove(id);
            return null;
        }
        save();
        return id;
    }

    private void reportCreated(CommandSender sender, LeaderboardType type, String id, Location location) {
        plugin.messages().send(sender, "leaderboard-created", Map.of(
                "type", type.title(),
                "id", id,
                "x", Integer.toString(location.getBlockX()),
                "y", Integer.toString(location.getBlockY()),
                "z", Integer.toString(location.getBlockZ())
        ));
    }

    /** Sender-facing helper for the console path, which already has a location. */
    public boolean createAt(CommandSender sender, Location location, LeaderboardType type) {
        if (boards.size() >= MAX_BOARDS) {
            plugin.messages().send(sender, "leaderboard-limit", Map.of(
                    "max", Integer.toString(MAX_BOARDS)));
            return false;
        }
        String id = createAt(location, type);
        if (id == null) {
            plugin.messages().send(sender, "leaderboard-failed", Map.of());
            return false;
        }
        reportCreated(sender, type, id, location);
        return true;
    }

    /** Ids of the placed boards, for command completion and console use. */
    public List<String> ids() {
        return List.copyOf(boards.keySet());
    }

    /** Removes one board by id, which is the path console and command blocks use. */
    public boolean removeById(CommandSender sender, String id) {
        Board board = boards.get(id);
        if (board == null) {
            plugin.messages().send(sender, "leaderboard-unknown", Map.of("id", String.valueOf(id)));
            return false;
        }
        String type = board.type().title();
        remove(board);
        plugin.messages().send(sender, "leaderboard-removed", Map.of("id", id, "type", type));
        return true;
    }

    /** Removes the board closest to the player, within a small radius. */
    public boolean removeNearest(Player player) {
        Location location = player.getLocation();
        Board nearest = null;
        double best = Double.MAX_VALUE;
        for (Board board : boards.values()) {
            Location boardLocation = board.location();
            if (boardLocation == null || location.getWorld() == null
                    || !location.getWorld().getName().equals(board.world())) {
                continue;
            }
            double distance = boardLocation.distanceSquared(location);
            if (distance < best && Math.sqrt(distance) <= REMOVE_RADIUS) {
                best = distance;
                nearest = board;
            }
        }
        if (nearest == null) {
            plugin.messages().send(player, "leaderboard-none", Map.of());
            return false;
        }
        remove(nearest);
        plugin.messages().send(player, "leaderboard-removed", Map.of("id", nearest.id(),
                "type", nearest.type().title()));
        return true;
    }

    public int clear() {
        int removed = boards.size();
        if (removed == 0) {
            return 0;
        }
        for (Board board : new ArrayList<>(boards.values())) {
            boards.remove(board.id());
            despawn(board);
        }
        save();
        return removed;
    }

    private void remove(Board board) {
        boards.remove(board.id());
        despawn(board);
        save();
    }

    /** Removes the display that belongs to a board, when one is loaded. */
    private void despawn(Board board) {
        Entity entity = liveEntity(board);
        if (entity != null) {
            entity.remove();
        }
        removePrivateDisplays(board);
    }

    private void removePrivateDisplays(Board board) {
        for (TextDisplay display : board.privateDisplays.values()) {
            if (display != null && display.isValid()) {
                display.remove();
            }
        }
        board.privateDisplays.clear();
        board.views.clear();
    }

    /**
     * Resolves the display that belongs to a board and removes the reason it can
     * go missing: the entity id only resolves while its chunk is loaded, so a
     * board placed in a chunk nobody has visited since the restart would be
     * deleted from the file but leave its display floating in the world.
     */
    private Entity liveEntity(Board board) {
        Entity entity = board.entityId() == null ? null : Bukkit.getEntity(board.entityId());
        if (entity != null) {
            return entity;
        }
        World world = Bukkit.getWorld(board.world());
        Location location = board.location();
        if (world == null || location == null) {
            return null;
        }
        if (!world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) {
            world.getChunkAt(location.getBlockX() >> 4, location.getBlockZ() >> 4);
            entity = board.entityId() == null ? null : Bukkit.getEntity(board.entityId());
            if (entity != null) {
                return entity;
            }
        }
        for (Entity nearby : world.getNearbyEntities(location, 1.5, 4.0, 1.5)) {
            if (nearby instanceof TextDisplay display
                    && board.id().equals(display.getPersistentDataContainer()
                    .get(boardKey, PersistentDataType.STRING))) {
                return display;
            }
        }
        return null;
    }

    public void list(CommandSender sender) {
        if (boards.isEmpty()) {
            plugin.messages().send(sender, "leaderboard-list-empty", Map.of());
            return;
        }
        plugin.messages().send(sender, "leaderboard-list-header", Map.of(
                "count", Integer.toString(boards.size())));
        for (Board board : boards.values()) {
            plugin.messages().send(sender, "leaderboard-list-entry", Map.of(
                    "id", board.id(),
                    "type", board.type().title(),
                    "world", board.world(),
                    "x", Integer.toString((int) Math.floor(board.x())),
                    "y", Integer.toString((int) Math.floor(board.y())),
                    "z", Integer.toString((int) Math.floor(board.z()))
            ));
        }
    }

    /** Rewrites every board whose chunk is loaded. */
    public void refreshAll() {
        for (Board board : new ArrayList<>(boards.values())) {
            try {
                render(board);
            } catch (RuntimeException exception) {
                plugin.getLogger().log(Level.WARNING,
                        "Could not refresh leaderboard " + board.id(), exception);
            }
        }
    }

    private TextDisplay render(Board board) {
        World world = Bukkit.getWorld(board.world());
        if (world == null) {
            return null;
        }
        Location location = board.location();
        if (location == null) {
            return null;
        }
        TextDisplay display = existing(world, location, board);
        if (display == null) {
            if (!world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) {
                return null;
            }
            String id = board.id();
            try {
                display = world.spawn(location, TextDisplay.class, spawned -> {
                    style(spawned);
                    spawned.getPersistentDataContainer().set(boardKey, PersistentDataType.STRING, id);
                });
            } catch (RuntimeException exception) {
                plugin.getLogger().log(Level.WARNING, "Could not place leaderboard " + id
                        + " at " + world.getName() + " " + location.getBlockX() + ","
                        + location.getBlockY() + "," + location.getBlockZ(), exception);
                return null;
            }
            board.setEntityId(display.getUniqueId());
            save();
        }
        display.text(text(board.type()));
        renderViews(board, display);
        return display;
    }

    /**
     * Renders the boards a player has swung to a different ranking. Each such
     * viewer reads a private display: it is spawned hidden from everyone and
     * shown to its owner only, while the shared display is hidden from them.
     * The server therefore sends one ranking to one player at a time.
     */
    private void renderViews(Board board, TextDisplay shared) {
        if (shared == null) {
            return;
        }
        board.privateDisplays.entrySet().removeIf(entry -> {
            if (board.views.containsKey(entry.getKey())) {
                return false;
            }
            TextDisplay display = entry.getValue();
            if (display != null && display.isValid()) {
                display.remove();
            }
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null) {
                player.showEntity(plugin, shared);
            }
            return true;
        });
        for (Map.Entry<UUID, LeaderboardType> view : board.views.entrySet()) {
            Player player = Bukkit.getPlayer(view.getKey());
            if (player == null) {
                continue;
            }
            player.hideEntity(plugin, shared);
            TextDisplay display = board.privateDisplays.get(view.getKey());
            if (display == null || !display.isValid()) {
                display = spawnPrivate(board);
                if (display == null) {
                    continue;
                }
                board.privateDisplays.put(view.getKey(), display);
            }
            display.text(text(view.getValue()));
            player.showEntity(plugin, display);
        }
    }

    /** A display only its owner sees, so two players can read two rankings. */
    private TextDisplay spawnPrivate(Board board) {
        World world = Bukkit.getWorld(board.world());
        Location location = board.location();
        if (world == null || location == null
                || !world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) {
            return null;
        }
        try {
            return world.spawn(location, TextDisplay.class, spawned -> {
                style(spawned);
                spawned.setVisibleByDefault(false);
                // Recreated by the next refresh; never saved, so it cannot be
                // left behind in the world as an invisible orphan.
                spawned.setPersistent(false);
            });
        } catch (RuntimeException exception) {
            plugin.getLogger().log(Level.WARNING,
                    "Could not show leaderboard " + board.id() + " to one player", exception);
            return null;
        }
    }

    /**
     * Finds the display belonging to this board. The stored UUID only resolves
     * while its chunk is loaded, so a nearby scan catches a display whose entity
     * id changed after a world copy or a server crash.
     */
    private TextDisplay existing(World world, Location location, Board board) {
        if (board.entityId() != null) {
            Entity entity = Bukkit.getEntity(board.entityId());
            if (entity instanceof TextDisplay display && display.isValid()) {
                style(display);
                return display;
            }
        }
        for (Entity nearby : world.getNearbyEntities(location, 1.5, 4.0, 1.5)) {
            if (nearby instanceof TextDisplay display
                    && board.id().equals(display.getPersistentDataContainer()
                    .get(boardKey, PersistentDataType.STRING))) {
                style(display);
                board.setEntityId(display.getUniqueId());
                return display;
            }
        }
        return null;
    }

    private void style(TextDisplay display) {
        // Pivot around the vertical axis only: the board turns left and right
        // to face the viewer but stays upright at every eye height.
        display.setBillboard(Display.Billboard.VERTICAL);
        display.setAlignment(TextDisplay.TextAlignment.CENTER);
        display.setSeeThrough(false);
        display.setShadowed(true);
        display.setDefaultBackground(false);
        display.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
        display.setLineWidth(240);
        display.setPersistent(true);
        display.setInvulnerable(true);
        display.setGravity(false);
    }

    private Component text(LeaderboardType type) {
        List<StatsManager.LeaderboardEntry> entries = entries(type);
        List<Component> lines = new ArrayList<>();
        lines.add(Text.parse("<aqua><bold>" + type.title() + "</bold></aqua>"));
        lines.add(Text.parse("<dark_gray>" + "-".repeat(SEPARATOR_LENGTH) + "</dark_gray>"));
        if (entries.isEmpty()) {
            lines.add(Text.parse("<gray>No catches yet"));
        } else {
            for (int index = 0; index < entries.size(); index++) {
                StatsManager.LeaderboardEntry entry = entries.get(index);
                lines.add(Text.parse("<white>" + (index + 1) + ". <aqua>" + entry.name()
                        + " <dark_gray>- <white>" + entry.value()));
            }
        }
        lines.add(Text.parse("<dark_gray>" + "-".repeat(SEPARATOR_LENGTH) + "</dark_gray>"));
        Component result = Component.empty();
        for (int index = 0; index < lines.size(); index++) {
            if (index > 0) {
                result = result.append(Component.newline());
            }
            result = result.append(lines.get(index));
        }
        return result;
    }

    private List<StatsManager.LeaderboardEntry> entries(LeaderboardType type) {
        int limit = plugin.config().leaderboardSize();
        return switch (type) {
            case BEST_STREAK -> plugin.stats().topByStreak(limit);
            case FISHING_LEVEL -> plugin.stats().topByLevel(limit);
            case BIGGEST -> plugin.stats().topByBiggest(limit);
            case TOTAL_FISH -> plugin.stats().topByTotal(limit);
            case SPECIES -> plugin.stats().topBySpecies(limit);
        };
    }

    private boolean save() {
        try {
            database.write(connection -> {
                try (Statement statement = connection.createStatement()) {
                    statement.executeUpdate("DELETE FROM leaderboards");
                }
                try (PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO leaderboards (id, type, world, x, y, z, entity) "
                                + "VALUES (?,?,?,?,?,?,?)")) {
                    for (Board board : boards.values()) {
                        insert.setString(1, board.id());
                        insert.setString(2, board.type().name());
                        insert.setString(3, board.world());
                        insert.setDouble(4, board.x());
                        insert.setDouble(5, board.y());
                        insert.setDouble(6, board.z());
                        insert.setString(7, board.entityId() == null
                                ? null : board.entityId().toString());
                        insert.addBatch();
                    }
                    insert.executeBatch();
                }
                database.setMeta(connection, META_IMPORTED, "1");
                return null;
            });
            return true;
        } catch (RuntimeException exception) {
            plugin.getLogger().log(Level.SEVERE,
                    "Could not write leaderboards to " + database.describe(), exception);
            return false;
        }
    }

    /**
     * Handles an arm swing: when the player is looking at a board within reach,
     * that board cycles to its next ranking for this player only.
     *
     * <p>Display entities have no hitbox of their own, so the look-and-reach
     * test is done here against the box the text occupies.</p>
     */
    public void swing(Player player) {
        if (player == null) {
            return;
        }
        Board board = boardInSight(player);
        if (board == null) {
            return;
        }
        LeaderboardType next = viewType(board, player.getUniqueId()).next();
        if (next == board.type()) {
            board.views.remove(player.getUniqueId());
        } else {
            board.views.put(player.getUniqueId(), next);
        }
        render(board);
        plugin.messages().actionBar(player, "leaderboard-toggle", Map.of("type", next.title()));
        plugin.sounds().play(player, UiSound.TOGGLE);
    }

    /** The ranking one player sees on a board, which defaults to its own. */
    private LeaderboardType viewType(Board board, UUID playerId) {
        return board.views.getOrDefault(playerId, board.type());
    }

    /** The board closest to the player's crosshair, if one is close enough. */
    private Board boardInSight(Player player) {
        Location eyes = player.getEyeLocation();
        World world = eyes.getWorld();
        if (world == null) {
            return null;
        }
        Vector origin = eyes.toVector();
        Vector direction = eyes.getDirection().normalize();
        Board closest = null;
        double closestDistance = SWING_DISTANCE;
        for (Board board : boards.values()) {
            if (!world.getName().equals(board.world())) {
                continue;
            }
            double distance = origin.distance(new Vector(board.x(), board.y(), board.z()));
            if (distance > closestDistance || !looksAt(board, origin, direction)) {
                continue;
            }
            closest = board;
            closestDistance = distance;
        }
        return closest;
    }

    /** Slab test between the player's look ray and the box a board's text fills. */
    private boolean looksAt(Board board, Vector origin, Vector direction) {
        double halfHeight = BOARD_HEIGHT / 2.0;
        double[] min = {board.x() - BOARD_HALF_WIDTH, board.y() - halfHeight,
                board.z() - BOARD_HALF_WIDTH};
        double[] max = {board.x() + BOARD_HALF_WIDTH, board.y() + halfHeight,
                board.z() + BOARD_HALF_WIDTH};
        double[] from = {origin.getX(), origin.getY(), origin.getZ()};
        double[] delta = {direction.getX(), direction.getY(), direction.getZ()};
        double nearest = 0.0;
        double farthest = SWING_DISTANCE;
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(delta[axis]) < 1.0E-8) {
                if (from[axis] < min[axis] || from[axis] > max[axis]) {
                    return false;
                }
                continue;
            }
            double first = (min[axis] - from[axis]) / delta[axis];
            double second = (max[axis] - from[axis]) / delta[axis];
            if (first > second) {
                double swap = first;
                first = second;
                second = swap;
            }
            nearest = Math.max(nearest, first);
            farthest = Math.min(farthest, second);
            if (nearest > farthest) {
                return false;
            }
        }
        return true;
    }

    /** Drops a player's per-board view when they leave, and its private display. */
    public void forget(Player player) {
        for (Board board : boards.values()) {
            if (board.views.remove(player.getUniqueId()) == null) {
                continue;
            }
            TextDisplay display = board.privateDisplays.remove(player.getUniqueId());
            if (display != null && display.isValid()) {
                display.remove();
            }
        }
    }

    private static final class Board {
        private final String id;
        private final LeaderboardType type;
        private final String world;
        private final double x;
        private final double y;
        private final double z;
        /** Rankings this player has swung to, keyed by viewer. */
        private final Map<UUID, LeaderboardType> views = new HashMap<>();
        private final Map<UUID, TextDisplay> privateDisplays = new HashMap<>();
        private UUID entityId;

        private Board(String id, LeaderboardType type, String world,
                      double x, double y, double z, UUID entityId) {
            this.id = id;
            this.type = type;
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.entityId = entityId;
        }

        String id() {
            return id;
        }

        LeaderboardType type() {
            return type;
        }

        String world() {
            return world;
        }

        double x() {
            return x;
        }

        double y() {
            return y;
        }

        double z() {
            return z;
        }

        UUID entityId() {
            return entityId;
        }

        void setEntityId(UUID entityId) {
            this.entityId = entityId;
        }

        Location location() {
            World bukkitWorld = Bukkit.getWorld(world);
            return bukkitWorld == null ? null : new Location(bukkitWorld, x, y, z);
        }

        @Override
        public String toString() {
            return type.name().toLowerCase(Locale.ROOT) + "@" + world + " " + x + "," + y + "," + z;
        }
    }
}
