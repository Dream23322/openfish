package dev.openfish.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.openfish.OpenFishPlugin;
import dev.openfish.anticheat.AfkDetector;
import dev.openfish.anticheat.AutoFishDetector;
import dev.openfish.api.CustomRodView;
import dev.openfish.config.OpenFishConfig;
import dev.openfish.fishing.FishingConditions;
import dev.openfish.leaderboard.LeaderboardType;
import dev.openfish.quest.Quest;
import dev.openfish.quest.QuestManager;
import dev.openfish.rod.RodManager;
import dev.openfish.spot.CreateRequest;
import dev.openfish.spot.Spot;
import dev.openfish.spot.SpotException;
import dev.openfish.spot.SpotManager;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.Fmt;
import dev.openfish.util.UiSound;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.stream.Collectors;

public final class OpenFishCommand {
    private static final String ROOT = "openfish";
    private static final String DESCRIPTION = "OpenFish fishing spots, stats and configuration";
    private static final List<String> ALIASES = List.of("of");

    private final OpenFishPlugin plugin;

    public OpenFishCommand(OpenFishPlugin plugin) {
        this.plugin = plugin;
    }

    public void register() {
        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            // Paper can replay COMMANDS after a resource reload. Never publish
            // a tree for an instance that is no longer enabled.
            if (!plugin.isEnabled()) {
                return;
            }
            event.registrar().register(build().build(), DESCRIPTION, ALIASES);
        });
    }

    /**
     * Plugin managers such as PlugManX can enable a Bukkit plugin after the
     * server has started without replaying Paper's COMMANDS lifecycle event.
     * During normal startup Paper's registrar is still open, so the lifecycle
     * registration above publishes the tree. Once startup is complete Paper
     * invalidates that registrar; this method then publishes the tree
     * synchronously, before the plugin manager syncs commands to clients.
     */
    public void ensureRegistered() {
        Class<?> paperCommands;
        try {
            paperCommands = Class.forName("io.papermc.paper.command.brigadier.PaperCommands");
        } catch (ClassNotFoundException notPaper) {
            // Not a Paper server (a test harness, or a fork without the
            // Brigadier bridge): the lifecycle registration is the only path.
            return;
        }
        try {
            Object instance = paperCommands.getField("INSTANCE").get(null);
            if (!(instance instanceof Commands commands)) {
                return;
            }
            try {
                // During normal startup the dispatcher is still open and the
                // COMMANDS lifecycle event publishes this tree. After startup
                // Paper invalidates the registrar, which only happens when a
                // plugin manager enables us at runtime.
                commands.getDispatcher();
                return;
            } catch (IllegalStateException runtimeEnable) {
                // Fall through and publish the tree now, synchronously, before
                // the plugin manager syncs commands to clients.
            }
            paperCommands.getMethod("setValid").invoke(instance);
            try {
                commands.register(plugin.getPluginMeta(), build().build(), DESCRIPTION, ALIASES);
                for (Player player : Bukkit.getOnlinePlayers()) {
                    player.updateCommands();
                }
            } finally {
                paperCommands.getMethod("invalidate").invoke(instance);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            plugin.getLogger().log(Level.WARNING,
                    "Could not publish the OpenFish command after a runtime enable", exception);
        }
    }

    private LiteralArgumentBuilder<CommandSourceStack> build() {
        return build(ROOT);
    }

    private LiteralArgumentBuilder<CommandSourceStack> build(String root) {
        return Commands.literal(root)
                .requires(source -> plugin.isEnabled())
                .executes(context -> {
                    help(context.getSource().getSender());
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.literal("create").requires(this::isAdmin)
                        .executes(context -> create(context, ""))
                        .then(Commands.argument("args", StringArgumentType.greedyString())
                                .suggests(createSuggestions())
                                .executes(context -> create(context, StringArgumentType.getString(context, "args")))))
                .then(Commands.literal("config").requires(this::isAdmin)
                        .executes(this::configList)
                        .then(Commands.argument("key", StringArgumentType.word())
                                .suggests(configSuggestions())
                                .executes(this::configShow)
                                .then(Commands.argument("value", StringArgumentType.greedyString())
                                        .suggests(valueSuggestions())
                                        .executes(this::configSet))))
                .then(Commands.literal("gui").executes(this::gui))
                .then(Commands.literal("outfit").executes(this::outfit))
                .then(Commands.literal("achievements").executes(this::achievements))
                .then(Commands.literal("quests")
                        .executes(this::quests)
                        .then(Commands.literal("reroll").executes(this::questsReroll)))
                .then(Commands.literal("contest").requires(this::isAdmin)
                        .executes(this::contestStatus)
                        .then(Commands.literal("start")
                                .executes(this::contestStartDefault)
                                .then(Commands.argument("seconds", IntegerArgumentType.integer(10, 3600))
                                        .executes(this::contestStartSeconds)))
                        .then(Commands.literal("stop").executes(this::contestStop))
                        .then(Commands.literal("status").executes(this::contestStatus)))
                .then(Commands.literal("spot")
                        .executes(this::spotInfoHere)
                        .then(Commands.argument("spot", StringArgumentType.word())
                                .suggests(spotSuggestions())
                                .executes(this::spotInfoNamed)))
                .then(Commands.literal("list").requires(this::isAdmin)
                        .executes(context -> list(context, 1))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(context -> list(context, IntegerArgumentType.getInteger(context, "page")))))
                .then(Commands.literal("tp").requires(this::isAdmin)
                        .then(Commands.argument("spot", StringArgumentType.word())
                                .suggests(spotSuggestions())
                                .executes(this::teleport)))
                .then(Commands.literal("delete").requires(this::isAdmin)
                        .then(Commands.argument("spot", StringArgumentType.word())
                                .suggests(spotSuggestions())
                                .executes(this::deleteAsk)
                                .then(Commands.literal("confirm").executes(this::deleteConfirm))))
                .then(Commands.literal("rename").requires(this::isAdmin)
                        .then(Commands.argument("spot", StringArgumentType.word())
                                .suggests(spotSuggestions())
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .executes(this::rename))))
                .then(Commands.literal("toggle").requires(this::isAdmin)
                        .then(Commands.argument("spot", StringArgumentType.word())
                                .suggests(spotSuggestions())
                                .executes(this::toggle)))
                .then(Commands.literal("stats")
                        .executes(this::statsSelf)
                        .then(Commands.argument("player", StringArgumentType.word())
                                .requires(this::isAdmin)
                                .suggests(playerSuggestions())
                                .executes(this::statsOther)))
                .then(Commands.literal("alerts")
                        .requires(this::hasAlertsPermission)
                        .executes(this::toggleAlerts))
                .then(Commands.literal("debug").requires(this::isAdmin)
                        .executes(this::debugOverview)
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(playerSuggestions())
                                .executes(this::debugPlayer)))
                .then(Commands.literal("autorod").requires(this::isAdmin)
                        .executes(this::autorodSave)
                        .then(Commands.literal("add").executes(this::autorodSave))
                        .then(Commands.literal("wand").executes(this::autorodWand))
                        .then(Commands.literal("info").executes(this::autorodInfo))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("index", IntegerArgumentType.integer(1))
                                        .executes(this::autorodRemove)))
                        .then(Commands.literal("clear").executes(this::autorodClear)))
                .then(Commands.literal("leaderboard").requires(this::isAdmin)
                        .executes(this::leaderboardList)
                        .then(Commands.literal("create")
                                .then(Commands.argument("type", StringArgumentType.word())
                                        .suggests(leaderboardSuggestions())
                                        .executes(this::leaderboardCreate)
                                        .then(Commands.argument("world", StringArgumentType.word())
                                                .suggests(worldSuggestions())
                                                .then(Commands.argument("x", IntegerArgumentType.integer())
                                                        .then(Commands.argument("y", IntegerArgumentType.integer(-512, 2048))
                                                                .then(Commands.argument("z", IntegerArgumentType.integer())
                                                                        .executes(this::leaderboardCreateAt)))))))
                        .then(Commands.literal("remove")
                                .executes(this::leaderboardRemove)
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .suggests(leaderboardIdSuggestions())
                                        .executes(this::leaderboardRemoveById)))
                        .then(Commands.literal("list").executes(this::leaderboardList))
                        .then(Commands.literal("refresh").executes(this::leaderboardRefresh))
                        .then(Commands.literal("clear").executes(this::leaderboardClear)))
                .then(Commands.literal("rod")
                        .executes(this::rodClaim)
                        .then(Commands.literal("claim")
                                .executes(this::rodClaim))
                        .then(Commands.literal("info")
                                .executes(this::rodInfo))
                        .then(Commands.literal("name")
                                .requires(source -> source.getSender().hasPermission("openfish.rod.name"))
                                .then(Commands.argument("name", StringArgumentType.greedyString())
                                        .executes(this::rodName)))
                        .then(Commands.literal("lore")
                                .requires(source -> source.getSender().hasPermission("openfish.rod.lore"))
                                .then(Commands.argument("lore", StringArgumentType.greedyString())
                                        .executes(this::rodLore)))
                        .then(Commands.literal("enchant")
                                .requires(source -> source.getSender().hasPermission("openfish.rod.enchant"))
                                .then(Commands.argument("enchant", StringArgumentType.word())
                                        .suggests(rodEnchantSuggestions())
                                        .executes(this::rodEnchant)))
                        .then(Commands.literal("respec")
                                .requires(source -> source.getSender().hasPermission("openfish.rod.enchant"))
                                .executes(this::rodRespec))
                        .then(Commands.literal("list").requires(this::isAdmin).executes(this::rodList))
                        .then(Commands.literal("give").requires(this::isAdmin)
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests(playerSuggestions())
                                        .executes(this::rodGive)))
                        .then(Commands.literal("xp").requires(this::isAdmin)
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests(playerSuggestions())
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 1000000))
                                                .executes(this::rodXpGive))))
                        .then(Commands.literal("setxp").requires(this::isAdmin)
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests(playerOrStoredSuggestions())
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(0, 100000000))
                                                .executes(this::rodXpSet)))))
                .then(Commands.literal("prestige")
                        .executes(this::prestige))
                .then(Commands.literal("reload").requires(this::isAdmin).executes(this::reload))
                .then(Commands.literal("help").executes(context -> {
                    help(context.getSource().getSender());
                    return Command.SINGLE_SUCCESS;
                }));
    }

    private int create(CommandContext<CommandSourceStack> context, String args) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }

        CreateRequest request;
        try {
            request = CreateRequest.parse(args, plugin.config().maxRadius());
        } catch (IllegalArgumentException exception) {
            plugin.messages().send(sender, "invalid-args", Map.of("error", safe(exception.getMessage())));
            play(sender, UiSound.ERROR);
            return 0;
        }

        try {
            SpotManager.CreateResult result = plugin.spots().create(player, request);
            Spot spot = result.spot();
            Map<String, String> placeholders = Map.of(
                    "id", spot.id(),
                    "name", spot.name(),
                    "volume", Fmt.number(spot.volume()),
                    "dims", spot.dimensions(),
                    "level", Integer.toString(spot.level()),
                    "max-level", Integer.toString(Spot.MAX_LEVEL),
                    "quality", Integer.toString(spot.quality()),
                    "quality-label", Spot.qualityLabel(spot.quality()),
                    "quality-color", Spot.qualityColor(spot.quality()),
                    "ms", Long.toString(result.elapsedMs())
            );
            plugin.messages().send(sender, "created", placeholders);
            sender.sendMessage(plugin.messages().component("created-tp", placeholders));
            play(sender, UiSound.SUCCESS);
            return Command.SINGLE_SUCCESS;
        } catch (SpotException exception) {
            plugin.messages().send(sender, exception.messageKey(), exception.placeholders());
            play(sender, UiSound.ERROR);
            return 0;
        }
    }

    private int configList(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }

        List<OpenFishConfig.Setting> settings = new ArrayList<>(plugin.config().settings());
        LinkedHashMap<String, List<String>> groups = new LinkedHashMap<>();
        for (OpenFishConfig.Setting setting : settings) {
            groups.computeIfAbsent(groupOf(setting.path()), ignored -> new ArrayList<>()).add(setting.path());
        }
        List<String> messageKeys = new ArrayList<>(plugin.config().messageKeys());
        for (int index = 0; index < messageKeys.size(); index += 8) {
            groups.put("messages " + (index / 8 + 1),
                    messageKeys.subList(index, Math.min(messageKeys.size(), index + 8)));
        }

        int count = settings.size() + messageKeys.size();
        plugin.messages().send(sender, "config-header", Map.of("count", Integer.toString(count)));
        for (Map.Entry<String, List<String>> entry : groups.entrySet()) {
            String keys = entry.getValue().stream()
                    .map(key -> "<click:suggest_command:'/openfish config " + key + " '><aqua>" + key + "</aqua></click>")
                    .collect(Collectors.joining("<gray>, "));
            plugin.messages().send(sender, "config-group", Map.of("group", entry.getKey(), "keys", keys));
        }
        plugin.messages().send(sender, "config-hint", Map.of());
        return Command.SINGLE_SUCCESS;
    }

    private static String groupOf(String path) {
        int dot = path.lastIndexOf('.');
        return dot < 0 ? "general" : path.substring(0, dot);
    }

    private int configShow(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        String key = StringArgumentType.getString(context, "key");
        OpenFishConfig.Setting setting = plugin.config().setting(key);
        if (setting == null) {
            plugin.messages().send(sender, "config-unknown", Map.of("key", key));
            play(sender, UiSound.ERROR);
            return 0;
        }
        plugin.messages().send(sender, "config-value", Map.of(
                "key", setting.path(),
                "value", setting.current(plugin.config().raw()),
                "type", setting.type(),
                "default", setting.defaultValue()
        ));
        plugin.messages().send(sender, "config-description", Map.of("description", setting.description()));
        return Command.SINGLE_SUCCESS;
    }

    private int configSet(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        String key = StringArgumentType.getString(context, "key");
        String value = StringArgumentType.getString(context, "value");
        if (plugin.config().setting(key) == null) {
            plugin.messages().send(sender, "config-unknown", Map.of("key", key));
            play(sender, UiSound.ERROR);
            return 0;
        }
        try {
            String applied = plugin.config().set(key, value);
            plugin.messages().send(sender, "config-set", Map.of("key", key, "value", applied));
            play(sender, UiSound.SUCCESS);
            return Command.SINGLE_SUCCESS;
        } catch (IllegalArgumentException exception) {
            plugin.messages().send(sender, "config-invalid", Map.of("error", safe(exception.getMessage())));
            play(sender, UiSound.ERROR);
            return 0;
        }
    }

    private int gui(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        plugin.gui().openMain(player);
        return Command.SINGLE_SUCCESS;
    }

    private int outfit(CommandContext<CommandSourceStack> context) {
        Player player = playerOf(context.getSource().getSender());
        if (player == null) {
            return 0;
        }
        plugin.gui().openOutfit(player);
        return Command.SINGLE_SUCCESS;
    }

    private int achievements(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        plugin.gui().openAchievements(player);
        return Command.SINGLE_SUCCESS;
    }

    private int spotInfoHere(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        Spot spot = plugin.spots().findAt(player.getLocation());
        if (spot == null) {
            spot = plugin.spots().findAt(player.getLocation().clone().subtract(0, 1, 0));
        }
        if (spot == null) {
            spot = plugin.spots().findAt(player.getEyeLocation());
        }
        if (spot == null) {
            plugin.messages().send(sender, "spot-info-none", Map.of());
            play(sender, UiSound.ERROR);
            return 0;
        }
        return showSpotInfo(player, spot);
    }

    private int spotInfoNamed(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        String name = StringArgumentType.getString(context, "spot");
        Spot spot = plugin.spots().find(name);
        if (spot == null) {
            plugin.messages().send(sender, "spot-not-found", Map.of("spot", name));
            play(sender, UiSound.ERROR);
            return 0;
        }
        return showSpotInfo(player, spot);
    }

    private int showSpotInfo(Player player, Spot spot) {
        Location reference = spot.contains(player.getLocation())
                ? player.getLocation()
                : (spot.home() == null ? player.getLocation() : spot.home());
        FishingConditions conditions = FishingConditions.survey(reference, false);
        plugin.messages().send(player, "spot-info-header", Map.of(
                "spot", spot.name(),
                "level", Integer.toString(spot.level()),
                "max-level", Integer.toString(Spot.MAX_LEVEL),
                "quality", Integer.toString(spot.quality()),
                "quality-label", Spot.qualityLabel(spot.quality()),
                "quality-color", Spot.qualityColor(spot.quality())
        ));
        plugin.messages().send(player, "spot-info-detail", Map.of(
                "world", spot.worldName(),
                "level", Integer.toString(spot.level()),
                "state", spot.enabled() ? "<green>Enabled" : "<red>Disabled"
        ));
        plugin.messages().send(player, "spot-info-conditions-header", Map.of());
        for (String line : conditionLines(conditions)) {
            plugin.messages().send(player, "spot-info-condition",
                    Map.of("condition", line));
        }
        play(player, UiSound.PAGE);
        return Command.SINGLE_SUCCESS;
    }

    private List<String> conditionLines(FishingConditions conditions) {
        List<String> lines = new ArrayList<>();
        if (conditions.night()) {
            lines.add("<green>Night: rarer fish +" + percent(plugin.config().nightRareBonus())
                    + "% weight per tier");
        } else {
            lines.add("<gray>Day: no night rarity bonus");
        }
        if (conditions.depth() > 0) {
            double depth = conditions.depth() * plugin.config().depthRareBonus();
            lines.add("<aqua>Deep water (" + conditions.depth() + " blocks): rarer fish +"
                    + percent(depth) + "% weight per tier");
        } else {
            lines.add("<gray>Shallow or unknown depth: no depth bonus");
        }
        switch (conditions.climate()) {
            case COLD -> lines.add("<aqua>Cold biome: bigger fish +"
                    + percent(plugin.config().coldSizeBonus()) + "% size");
            case WARM -> lines.add("<gold>Warm biome: rarer fish +"
                    + percent(plugin.config().warmRareBonus()) + "% weight per tier");
            case TEMPERATE -> lines.add("<gray>Temperate biome: no climate bonus");
        }
        if (conditions.raining()) {
            lines.add("<blue>Rain: bigger fish +" + percent(plugin.config().rainBonus()) + "% size");
        }
        if (conditions.weedy()) {
            lines.add("<green>Kelp or seagrass below: bigger fish +"
                    + percent(plugin.config().kelpBonus()) + "% size");
        }
        return lines;
    }

    private static String percent(double fraction) {
        return Long.toString(Math.round(Math.max(0.0, fraction) * 100.0));
    }

    private int list(CommandContext<CommandSourceStack> context, int requestedPage) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        List<Spot> spots = new ArrayList<>(plugin.spots().all());
        int perPage = 10;
        int pages = Math.max(1, (spots.size() + perPage - 1) / perPage);
        int page = Math.max(1, Math.min(pages, requestedPage));
        plugin.messages().send(sender, "list-header", Map.of("count", Integer.toString(spots.size())));

        int start = (page - 1) * perPage;
        for (int index = 0; index < perPage; index++) {
            int spotIndex = start + index;
            if (spotIndex >= spots.size()) {
                break;
            }
            Spot spot = spots.get(spotIndex);
            plugin.messages().send(sender, "list-entry", Map.of(
                    "id", spot.id(),
                    "name", spot.name(),
                    "world", spot.worldName(),
                    "volume", Fmt.number(spot.volume()),
                    "level", Integer.toString(spot.level()),
                    "max-level", Integer.toString(Spot.MAX_LEVEL),
                    "quality-color", Spot.qualityColor(spot.quality()),
                    "quality-label", Spot.qualityLabel(spot.quality()),
                    "state", spot.enabled() ? "<green>Enabled" : "<red>Disabled"
            ));
        }
        if (pages > 1) {
            plugin.messages().send(sender, "list-footer", Map.of(
                    "page", Integer.toString(page),
                    "pages", Integer.toString(pages)
            ));
        }
        play(sender, UiSound.PAGE);
        return Command.SINGLE_SUCCESS;
    }

    private int teleport(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        Spot spot = plugin.spots().find(StringArgumentType.getString(context, "spot"));
        if (spot == null) {
            plugin.messages().send(sender, "spot-not-found", Map.of("spot", StringArgumentType.getString(context, "spot")));
            play(sender, UiSound.ERROR);
            return 0;
        }
        try {
            plugin.spots().teleport(player, spot);
            plugin.messages().send(sender, "teleported", Map.of("id", spot.id()));
            play(sender, UiSound.TELEPORT);
            return Command.SINGLE_SUCCESS;
        } catch (SpotException exception) {
            plugin.messages().send(sender, exception.messageKey(), exception.placeholders());
            play(sender, UiSound.ERROR);
            return 0;
        }
    }

    private int deleteAsk(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        String id = StringArgumentType.getString(context, "spot");
        Spot spot = plugin.spots().find(id);
        if (spot == null) {
            plugin.messages().send(sender, "spot-not-found", Map.of("spot", id));
            play(sender, UiSound.ERROR);
            return 0;
        }
        plugin.messages().send(sender, "delete-confirm", Map.of("id", spot.id()));
        return Command.SINGLE_SUCCESS;
    }

    private int deleteConfirm(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        if (plugin.spots().isReadOnly()) {
            plugin.messages().send(sender, "storage-readonly", Map.of());
            play(sender, UiSound.ERROR);
            return 0;
        }
        String id = StringArgumentType.getString(context, "spot");
        Spot spot = plugin.spots().find(id);
        if (spot == null) {
            plugin.messages().send(sender, "spot-not-found", Map.of("spot", id));
            play(sender, UiSound.ERROR);
            return 0;
        }
        plugin.spots().delete(spot);
        plugin.messages().send(sender, "deleted", Map.of("id", spot.id()));
        play(sender, UiSound.DELETE);
        return Command.SINGLE_SUCCESS;
    }

    private int rename(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        String id = StringArgumentType.getString(context, "spot");
        String name = StringArgumentType.getString(context, "name");
        Spot spot = plugin.spots().find(id);
        if (spot == null) {
            plugin.messages().send(sender, "spot-not-found", Map.of("spot", id));
            play(sender, UiSound.ERROR);
            return 0;
        }
        try {
            plugin.spots().rename(spot, name);
            plugin.messages().send(sender, "renamed", Map.of("id", spot.id(), "name", name));
            play(sender, UiSound.SUCCESS);
            return Command.SINGLE_SUCCESS;
        } catch (SpotException exception) {
            plugin.messages().send(sender, exception.messageKey(), exception.placeholders());
            play(sender, UiSound.ERROR);
            return 0;
        }
    }

    private int toggle(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        if (plugin.spots().isReadOnly()) {
            plugin.messages().send(sender, "storage-readonly", Map.of());
            play(sender, UiSound.ERROR);
            return 0;
        }
        String id = StringArgumentType.getString(context, "spot");
        Spot spot = plugin.spots().find(id);
        if (spot == null) {
            plugin.messages().send(sender, "spot-not-found", Map.of("spot", id));
            play(sender, UiSound.ERROR);
            return 0;
        }
        plugin.spots().toggle(spot);
        plugin.messages().send(sender, "toggled", Map.of(
                "id", spot.id(),
                "state", spot.enabled() ? "enabled" : "disabled"
        ));
        play(sender, UiSound.TOGGLE);
        return Command.SINGLE_SUCCESS;
    }

    private int statsSelf(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        showStats(sender, plugin.stats().getOrCreate(player.getUniqueId(), player.getName()));
        return Command.SINGLE_SUCCESS;
    }

    private int statsOther(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        String name = StringArgumentType.getString(context, "player");
        Player online = Bukkit.getPlayerExact(name);
        PlayerStats stats = online != null
                ? plugin.stats().getOrCreate(online.getUniqueId(), online.getName())
                : plugin.stats().findByName(name);
        if (stats == null) {
            plugin.messages().send(sender, "stats-not-found", Map.of("player", name));
            play(sender, UiSound.ERROR);
            return 0;
        }
        showStats(sender, stats);
        return Command.SINGLE_SUCCESS;
    }

    private int toggleAlerts(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!sender.hasPermission("openfish.alerts")) {
            plugin.messages().send(sender, "no-permission", Map.of());
            play(sender, UiSound.ERROR);
            return 0;
        }
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        boolean enabled = !stats.alertsEnabled();
        stats.setAlertsEnabled(enabled);
        plugin.stats().markDirty();
        plugin.stats().saveAsync();
        plugin.messages().send(player, enabled ? "alerts-enabled" : "alerts-disabled", Map.of());
        play(player, UiSound.TOGGLE);
        return Command.SINGLE_SUCCESS;
    }

    private int debugOverview(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        online.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
        List<DebugEntry> tracked = new ArrayList<>();
        for (Player player : online) {
            AutoFishDetector.Evaluation evaluation = plugin.autoFish().evaluate(player.getUniqueId());
            AfkDetector.Status status = plugin.afk().status(player);
            if (evaluation.analysis().cycles() > 0 || status.session()) {
                tracked.add(new DebugEntry(player, evaluation, status));
            }
        }

        plugin.messages().send(sender, "debug-header", Map.of(
                "players", Integer.toString(online.size()),
                "tracked", Integer.toString(tracked.size())
        ));
        plugin.messages().send(sender, "debug-settings-autofish", Map.of(
                "debug", onOff(plugin.config().autoFishDebug()),
                "min-catches", Integer.toString(plugin.config().autoFishMinCatches()),
                "limit", Integer.toString(plugin.autoFish().sampleLimit()),
                "window", Long.toString(AutoFishDetector.SAMPLE_WINDOW_MILLIS / 1000L)
        ));
        plugin.messages().send(sender, "debug-settings-timing", Map.of(
                "ticks", Integer.toString(plugin.config().autoFishToleranceTicks()),
                "tolerance", Long.toString(plugin.autoFish().toleranceMs()),
                "cooldown", Integer.toString(plugin.config().autoFishAlertCooldownSeconds())
        ));
        plugin.messages().send(sender, "debug-settings-afk", Map.of(
                "minutes", Integer.toString(plugin.config().afkMinutes()),
                "grace", Integer.toString(plugin.config().afkGraceSeconds())
        ));
        plugin.messages().send(sender, "debug-tasks", Map.of(
                "sweep", plugin.fishExpiry().health().describe(5_000L),
                "autorod", plugin.autorod().health().describe(
                        Math.max(10_000L, plugin.config().autorodCheckIntervalTicks() * 1_000L)),
                "leaderboards", plugin.leaderboards().health().describe(
                        Math.max(20_000L, plugin.config().leaderboardRefreshSeconds() * 2_000L))
        ));
        if (tracked.isEmpty()) {
            plugin.messages().send(sender, "debug-empty", Map.of());
            return Command.SINGLE_SUCCESS;
        }
        for (DebugEntry entry : tracked) {
            AutoFishDetector.Analysis analysis = entry.evaluation().analysis();
            String spread = analysis.cycles() == 0
                    ? "<dark_gray>—</dark_gray>"
                    : "<white>" + analysis.castSpreadMs() + "ms</white><dark_gray>/</dark_gray><white>"
                            + analysis.reelSpreadMs() + "ms</white>";
            if (entry.evaluation().verdict() == AutoFishDetector.Verdict.STALE_WINDOW) {
                spread += " <red>(stale)";
            }
            plugin.messages().send(sender, "debug-entry", Map.of(
                    "player", entry.player().getName(),
                    "cycles", Integer.toString(analysis.cycles()),
                    "spread", spread,
                    "afk", afkSummary(entry.status())
            ));
        }
        int untracked = online.size() - tracked.size();
        if (untracked > 0) {
            plugin.messages().send(sender, "debug-untracked", Map.of("count", Integer.toString(untracked)));
        }
        return Command.SINGLE_SUCCESS;
    }

    private int debugPlayer(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        String name = StringArgumentType.getString(context, "player");
        Player target = Bukkit.getPlayerExact(name);
        if (target == null) {
            plugin.messages().send(sender, "debug-player-offline", Map.of("player", name));
            play(sender, UiSound.ERROR);
            return 0;
        }

        long now = System.currentTimeMillis();
        AutoFishDetector.Evaluation evaluation = plugin.autoFish().evaluate(target.getUniqueId());
        AutoFishDetector.Analysis analysis = evaluation.analysis();
        long lastAlertAt = evaluation.lastAlertAt();
        AfkDetector.Status afk = plugin.afk().status(target);

        plugin.messages().send(sender, "debug-player-header", Map.of("player", target.getName()));
        // The personal toggle is what /openfish alerts sets; the global setting
        // only gates whether any alert can be sent at all, so both are shown.
        plugin.messages().send(sender, "debug-autofish-state", Map.of(
                "alerts", onOff(plugin.stats().alertsEnabled(target.getUniqueId())),
                "debug", onOff(plugin.config().autoFishDebug()),
                "limit", Integer.toString(evaluation.sampleLimit()),
                "window", Long.toString(AutoFishDetector.SAMPLE_WINDOW_MILLIS / 1000L),
                "strikes", Integer.toString(plugin.autoFish().strikes(target.getUniqueId())),
                "max-strikes", Integer.toString(plugin.autoFish().maxStrikes())
        ));
        if (analysis.cycles() == 0) {
            plugin.messages().send(sender, "debug-no-catches", Map.of());
        } else {
            long sinceEvent = Math.max(0L, now - analysis.lastEventAt());
            String lastEvent = "<white>" + duration(sinceEvent) + " ago</white>";
            if (evaluation.verdict() == AutoFishDetector.Verdict.STALE_WINDOW) {
                lastEvent += " <red>(stale, cleared on the next cycle)";
            }
            plugin.messages().send(sender, "debug-catches", Map.of(
                    "cycles", Integer.toString(analysis.cycles()),
                    "max", Integer.toString(evaluation.sampleLimit()),
                    "cast-mean", Long.toString(analysis.castMeanMs()),
                    "reel-mean", Long.toString(analysis.reelMeanMs())
            ));
            plugin.messages().send(sender, "debug-window", Map.of("ago", lastEvent));
            sendCheck(sender, evaluation.cast(), evaluation);
            sendCheck(sender, evaluation.reel(), evaluation);
            plugin.messages().send(sender, "debug-samples", Map.of(
                    "recasts", analysis.recastValues().stream()
                            .map(value -> Long.toString(value))
                            .collect(Collectors.joining("<dark_gray>, </dark_gray>"))
            ));
            plugin.messages().send(sender, "debug-reels", Map.of(
                    "reels", analysis.reelValues().stream()
                            .map(value -> Long.toString(value))
                            .collect(Collectors.joining("<dark_gray>, </dark_gray>"))
            ));
            plugin.messages().send(sender, "debug-verdict", Map.of(
                    "verdict", verdictText(evaluation)));
        }
        // An alert clears the sample window, so this line must stay outside
        // the branch above or the newest alert would disappear from the view.
        plugin.messages().send(sender, "debug-last-alert", Map.of(
                "ago", lastAlertAt == 0
                        ? "<dark_gray>never</dark_gray>"
                        : "<white>" + duration(Math.max(0L, now - lastAlertAt)) + " ago</white>",
                "cooldown", Integer.toString(plugin.config().autoFishAlertCooldownSeconds())
        ));
        AutoFishDetector.AlertRecord lastAlert = evaluation.lastAlert();
        if (lastAlert != null) {
            plugin.messages().send(sender, "debug-last-alert-stats", Map.of(
                    "checks", lastAlert.checks(),
                    "cycles", Integer.toString(lastAlert.cycles()),
                    "cast-spread", Long.toString(lastAlert.castSpreadMs()),
                    "reel-spread", Long.toString(lastAlert.reelSpreadMs())
            ));
        }

        plugin.messages().send(sender, "debug-afk", Map.of(
                "state", afk.session() ? "<green>tracking</green>" : "<gray>not fishing</gray>",
                "idle", afk.session() ? duration(afk.idleMillis()) : "—",
                "minutes", Integer.toString(plugin.config().afkMinutes()),
                "kicks", Integer.toString(plugin.afk().kicks(target.getUniqueId())),
                "max-kicks", Integer.toString(plugin.config().afkKicksBeforePunish())
        ));
        if (afk.warned()) {
            plugin.messages().send(sender, "debug-afk-warning", Map.of(
                    "state", "<red>active</red>",
                    "remaining", duration(afk.graceRemainingMillis())
            ));
        }
        plugin.messages().send(sender, "debug-afk-spots", Map.of(
                "hook-spot", afk.hookSpot() == null
                        ? "<dark_gray>none</dark_gray>" : "<white>" + afk.hookSpot() + "</white>",
                "player-spot", afk.playerSpot() == null
                        ? "<dark_gray>none</dark_gray>" : "<white>" + afk.playerSpot() + "</white>",
                "hook", afk.hookValid()
                        ? "<green>valid</green>"
                        : "<red>" + (afk.session() ? "invalid" : "none") + "</red>",
                "world", afk.worldDisabled()
                        ? "<red>" + target.getWorld().getName() + " (disabled)</red>"
                        : "<white>" + target.getWorld().getName() + "</white>"
        ));
        if (afk.session() && !afk.inFishingArea() && !afk.worldDisabled()) {
            plugin.messages().send(sender, "debug-afk-outside", Map.of());
        }
        return Command.SINGLE_SUCCESS;
    }

    /** The detector owns the verdict; this only renders it. */
    private String verdictText(AutoFishDetector.Evaluation evaluation) {
        AutoFishDetector.Analysis analysis = evaluation.analysis();
        return switch (evaluation.verdict()) {
            case STALE_WINDOW -> "<red>stale window; the next catch starts fresh";
            case NOT_ENOUGH_SAMPLES -> {
                int missing = evaluation.requiredSamples() - analysis.cycles();
                yield "<yellow>needs " + missing + " more cast/reel cycle"
                        + (missing == 1 ? "" : "s");
            }
            case NO_MATCH -> "<green>no consistent timing</green> <dark_gray>(spread is wider than the window or samples are short)";
            case ALERT_COOLDOWN -> "<yellow>a check matches; alert cooldown is active";
            case ALERT -> "<green>would alert on this sample";
        };
    }

    private record DebugEntry(
            Player player,
            AutoFishDetector.Evaluation evaluation,
            AfkDetector.Status status
    ) {
    }

    private void sendCheck(CommandSender sender, AutoFishDetector.Check check,
                           AutoFishDetector.Evaluation evaluation) {
        String status;
        if (check.samples() < evaluation.requiredSamples()) {
            status = "<gray>needs " + (evaluation.requiredSamples() - check.samples())
                    + " more samples</gray>";
        } else if (check.flagged()) {
            status = "<red>inside the window</red>";
        } else {
            status = "<gray>varies</gray>";
        }
        plugin.messages().send(sender, "debug-check", Map.of(
                "check", check.name(),
                "status", status,
                "spread", Long.toString(check.spreadMs()),
                "deviation", Long.toString(check.deviationMs()),
                "tolerance", Long.toString(check.toleranceMs()),
                "samples", Integer.toString(check.samples())
        ));
    }

    private static String afkSummary(AfkDetector.Status status) {
        if (status.warned()) {
            return "<red>AFK warned, " + duration(status.graceRemainingMillis()) + " left";
        }
        if (status.session()) {
            return "<gray>idle <white>" + duration(status.idleMillis()) + "</white>";
        }
        return "<dark_gray>not fishing</dark_gray>";
    }

    private static String onOff(boolean enabled) {
        return enabled ? "<green>on</green>" : "<red>off</red>";
    }

    private static String duration(long millis) {
        long seconds = Math.max(0L, millis) / 1000L;
        if (seconds < 60) {
            return seconds + "s";
        }
        long minutes = seconds / 60;
        if (minutes < 60) {
            long rest = seconds % 60;
            return rest == 0 ? minutes + "m" : minutes + "m " + rest + "s";
        }
        long hours = minutes / 60;
        long rest = minutes % 60;
        return rest == 0 ? hours + "h" : hours + "h " + rest + "m";
    }

    private void showStats(CommandSender sender, PlayerStats stats) {
        plugin.messages().send(sender, "stats-header", Map.of("player", stats.name()));
        plugin.messages().send(sender, "stats-total", Map.of("total", Fmt.number(stats.totalFish())));
        plugin.messages().send(sender, "stats-rod", Map.of(
                "level", Integer.toString(plugin.rods().getRodLevel(stats.uuid())),
                "max", Integer.toString(plugin.config().rodMaxLevel()),
                "xp", Long.toString(stats.xp()),
                "stars", plugin.rods().prestigeStars(stats.prestige()),
                "prestige", Integer.toString(stats.prestige())
        ));
        plugin.messages().send(sender, "stats-species", Map.of(
                "unique", Integer.toString(plugin.collection().uniqueCount(stats)),
                "total", Integer.toString(plugin.collection().totalSpecies())
        ));
        // A stored row can be missing one of these records: an imported file
        // may carry a biggest or a last catch without a smallest one. Show the
        // records that exist instead of calling the whole history empty.
        if (stats.biggest() == null && stats.smallest() == null && stats.last() == null) {
            plugin.messages().send(sender, "stats-empty", Map.of());
            return;
        }
        if (stats.biggest() != null) {
            plugin.messages().send(sender, "stats-biggest", Map.of(
                    "fish", stats.biggest().speciesName(),
                    "weight", Fmt.kg(stats.biggest().weightKg()),
                    "spot", stats.biggest().spotName()
            ));
        }
        if (stats.smallest() != null) {
            plugin.messages().send(sender, "stats-smallest", Map.of(
                    "fish", stats.smallest().speciesName(),
                    "weight", Fmt.kg(stats.smallest().weightKg()),
                    "spot", stats.smallest().spotName()
            ));
        }
        if (stats.last() != null) {
            plugin.messages().send(sender, "stats-last", Map.of(
                    "fish", stats.last().speciesName(),
                    "weight", Fmt.kg(stats.last().weightKg()),
                    "spot", stats.last().spotName()
            ));
        }
        plugin.messages().send(sender, "stats-average", Map.of(
                "weight", Fmt.average(stats.averageWeight())
        ));
    }

    private int autorodSave(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        return plugin.autorod().saveSelection(player) ? Command.SINGLE_SUCCESS : 0;
    }

    private int autorodWand(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        plugin.autorod().giveWand(player);
        return Command.SINGLE_SUCCESS;
    }

    private int autorodInfo(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        plugin.autorod().status(player);
        return Command.SINGLE_SUCCESS;
    }

    private int autorodRemove(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        int index = IntegerArgumentType.getInteger(context, "index");
        return plugin.autorod().remove(player, index) ? Command.SINGLE_SUCCESS : 0;
    }

    private int autorodClear(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        return plugin.autorod().clear(player) ? Command.SINGLE_SUCCESS : 0;
    }

    private int leaderboardCreate(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        LeaderboardType type = LeaderboardType.parse(
                StringArgumentType.getString(context, "type"));
        if (type == null) {
            plugin.messages().send(sender, "leaderboard-invalid-type", Map.of(
                    "types", "best_streak, level, biggest, total, species"));
            play(sender, UiSound.ERROR);
            return 0;
        }
        return plugin.leaderboards().create(player, type) ? Command.SINGLE_SUCCESS : 0;
    }

    /**
     * Console and command-block path: the sender has no location, so the board
     * is placed at the coordinates it passes instead of the block it looks at.
     */
    private int leaderboardCreateAt(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        LeaderboardType type = LeaderboardType.parse(
                StringArgumentType.getString(context, "type"));
        if (type == null) {
            plugin.messages().send(sender, "leaderboard-invalid-type", Map.of(
                    "types", "best_streak, level, biggest, total, species"));
            play(sender, UiSound.ERROR);
            return 0;
        }
        String worldName = StringArgumentType.getString(context, "world");
        org.bukkit.World world = Bukkit.getWorld(worldName);
        if (world == null) {
            plugin.messages().send(sender, "leaderboard-no-world", Map.of("world", worldName));
            play(sender, UiSound.ERROR);
            return 0;
        }
        Location location = new Location(world,
                IntegerArgumentType.getInteger(context, "x") + 0.5,
                IntegerArgumentType.getInteger(context, "y"),
                IntegerArgumentType.getInteger(context, "z") + 0.5);
        return plugin.leaderboards().createAt(sender, location, type)
                ? Command.SINGLE_SUCCESS : 0;
    }

    private int leaderboardRemove(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        if (!(sender instanceof Player player)) {
            // The console has no position, so it must name the board instead.
            plugin.messages().send(sender, "leaderboard-remove-hint", Map.of());
            return 0;
        }
        return plugin.leaderboards().removeNearest(player) ? Command.SINGLE_SUCCESS : 0;
    }

    private int leaderboardRemoveById(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        return plugin.leaderboards().removeById(sender,
                StringArgumentType.getString(context, "id")) ? Command.SINGLE_SUCCESS : 0;
    }

    private int leaderboardClear(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        int removed = plugin.leaderboards().clear();
        plugin.messages().send(sender, "leaderboard-cleared", Map.of(
                "count", Integer.toString(removed)));
        play(sender, removed > 0 ? UiSound.DELETE : UiSound.ERROR);
        return Command.SINGLE_SUCCESS;
    }

    private int leaderboardList(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        plugin.leaderboards().list(sender);
        return Command.SINGLE_SUCCESS;
    }

    private int leaderboardRefresh(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        plugin.leaderboards().refreshAll();
        plugin.messages().send(sender, "leaderboard-refreshed", Map.of(
                "count", Integer.toString(plugin.leaderboards().count())));
        play(sender, UiSound.SUCCESS);
        return Command.SINGLE_SUCCESS;
    }

    /**
     * `/openfish rod` is the self-service claim path for ordinary players.
     * It gives the player their custom rod when eligible, and falls back to
     * the normal rod overview when they already own one.
     */
    private int rodClaim(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        if (plugin.rods().hasCustomRod(player)) {
            return rodInfo(context);
        }
        if (!plugin.config().rodClaimCommand()) {
            plugin.messages().send(sender, "rod-claim-disabled", Map.of());
            play(sender, UiSound.ERROR);
            return 0;
        }
        if (plugin.config().rodClaimOnlyInAutorod()
                && !plugin.autorod().contains(player.getLocation())) {
            plugin.messages().send(sender, "rod-claim-outside-autorod", Map.of());
            play(sender, UiSound.ERROR);
            return 0;
        }
        if (!plugin.rods().hasRodAccess(player)) {
            plugin.messages().send(sender, "rod-nofish-denied", Map.of());
            play(sender, UiSound.ERROR);
            return 0;
        }
        if (plugin.rods().hasCustomRod(player)) {
            return rodInfo(context);
        }
        if (!plugin.rods().giveCustomRod(player)) {
            plugin.messages().send(sender, "inventory-full", Map.of());
            play(sender, UiSound.ERROR);
            return 0;
        }
        plugin.messages().send(sender, "rod-given", Map.of());
        play(sender, UiSound.SUCCESS);
        return Command.SINGLE_SUCCESS;
    }

    private int rodInfo(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        if (!plugin.rods().hasRodAccess(player)) {
            plugin.messages().send(sender, "rod-nofish-denied", Map.of());
            play(sender, UiSound.ERROR);
            return 0;
        }
        // The info line must not advertise an enchant allocation the level no
        // longer pays for; repair before reading the view.
        plugin.rods().reconcileCustomRod(player);
        CustomRodView view = plugin.rods().getCustomRod(player);
        boolean owned = plugin.rods().hasCustomRod(player);
        plugin.messages().send(sender, "rod-info-header", Map.of("player", player.getName()));
        if (!owned) {
            plugin.messages().send(sender, "rod-info-not-owned", Map.of());
        }
        if (view.level() >= view.maxLevel()) {
            plugin.messages().send(sender, "rod-info-level-max", Map.of(
                    "level", Integer.toString(view.level()),
                    "max", Integer.toString(view.maxLevel()),
                    "xp", Long.toString(view.xp())
            ));
        } else {
            plugin.messages().send(sender, "rod-info-level", Map.of(
                    "level", Integer.toString(view.level()),
                    "max", Integer.toString(view.maxLevel()),
                    "xp", Long.toString(view.xp()),
                    "next", Long.toString(view.xpForNextLevel())
            ));
        }
        if (view.level() >= plugin.config().rodNameLevel()) {
            plugin.messages().send(sender, "rod-info-name", Map.of(
                    "name", view.customName().isBlank() ? "<dark_gray>—" : view.customName()));
        } else {
            plugin.messages().send(sender, "rod-info-name-locked", Map.of(
                    "level", Integer.toString(plugin.config().rodNameLevel())));
        }
        if (view.level() >= plugin.config().rodLoreLevel()) {
            plugin.messages().send(sender, "rod-info-lore", Map.of(
                    "lore", view.customLore().isBlank() ? "<dark_gray>—" : view.customLore()));
        } else {
            plugin.messages().send(sender, "rod-info-lore-locked", Map.of(
                    "level", Integer.toString(plugin.config().rodLoreLevel())));
        }
        plugin.messages().send(sender, "rod-info-enchants", Map.of(
                "lure", Integer.toString(view.lureLevel()),
                "luck", Integer.toString(view.luckLevel()),
                "weight", Integer.toString(view.weightLevel()),
                "used", Integer.toString(view.enchantPointsUsed()),
                "points", Integer.toString(view.enchantPoints())
        ));
        if (plugin.rods().multiHookUnlocked(view.prestige())) {
            PlayerStats rodStats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
            plugin.messages().send(sender, "rod-info-multi", Map.of(
                    "level", Integer.toString(rodStats.multiHookLevel()),
                    "max", Integer.toString(plugin.rods().multiHookMaxLevel(view.prestige())),
                    "chance", Integer.toString((int) Math.round(
                            plugin.rods().multiHookChance(rodStats) * 100))
            ));
        }
        if (view.prestige() > 0) {
            plugin.messages().send(sender, "rod-info-prestige", Map.of(
                    "prestige", Integer.toString(view.prestige()),
                    "stars", view.prestigeStars(),
                    "bonus", Integer.toString((int) Math.round(
                            plugin.config().rodPrestigeXpBonus() * 100 * view.prestige())),
                    "step", Integer.toString((int) Math.round(
                            plugin.config().rodPrestigeXpStep() * 100 * view.prestige())),
                    "enchant-points", Integer.toString(plugin.rods().prestigeEnchantPointBonus(view.prestige())),
                    "max-enchant", Integer.toString(plugin.rods().maxEnchantLevel(view.prestige()))
            ));
        }
        if (view.level() >= view.maxLevel() && plugin.rods().maxPrestige() > 0
                && view.prestige() < plugin.rods().maxPrestige()) {
            plugin.messages().send(sender, "prestige-ready", Map.of(
                    "prestige", Integer.toString(view.prestige()),
                    "max", Integer.toString(plugin.rods().maxPrestige())
            ));
        }
        return Command.SINGLE_SUCCESS;
    }

    private int rodName(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        String value = StringArgumentType.getString(context, "name").trim();
        if (value.equalsIgnoreCase("reset")) {
            value = "";
        }
        return plugin.rods().setCustomName(player, value) ? Command.SINGLE_SUCCESS : 0;
    }

    private int rodLore(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        String value = StringArgumentType.getString(context, "lore").trim();
        if (value.equalsIgnoreCase("reset")) {
            value = "";
        }
        return plugin.rods().setCustomLore(player, value) ? Command.SINGLE_SUCCESS : 0;
    }

    private int rodEnchant(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        return plugin.rods().addRodEnchant(player, StringArgumentType.getString(context, "enchant"))
                ? Command.SINGLE_SUCCESS : 0;
    }

    private int rodRespec(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        return plugin.rods().respecEnchants(player) ? Command.SINGLE_SUCCESS : 0;
    }

    private int prestige(CommandContext<CommandSourceStack> context) {
        Player player = playerOf(context.getSource().getSender());
        if (player == null) {
            return 0;
        }
        return plugin.rods().prestige(player) == RodManager.PrestigeResult.DONE
                ? Command.SINGLE_SUCCESS : 0;
    }

    /** `/openfish quests`: the current daily and weekly contracts. */
    private int quests(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        if (!plugin.quests().enabled()) {
            plugin.messages().send(sender, "quests-disabled", Map.of());
            return 0;
        }
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        plugin.quests().prune(stats);
        List<Quest> active = plugin.quests().active(stats);
        CustomRodView rod = plugin.rods().getCustomRod(player);
        plugin.messages().send(sender, "quests-header", Map.of(
                "completed", Integer.toString(plugin.quests().completedCount(stats)),
                "total", Integer.toString(active.size()),
                "reset", QuestManager.formatDuration(plugin.quests().secondsToRotation()),
                "lifetime", Integer.toString(stats.questsCompleted()),
                "stars", rod.prestigeStars()
        ));
        if (active.isEmpty()) {
            plugin.messages().send(sender, "quests-empty", Map.of());
            return Command.SINGLE_SUCCESS;
        }
        for (Quest quest : active) {
            PlayerStats.QuestState state = plugin.quests().progress(stats, quest);
            int target = plugin.quests().target(quest, stats);
            plugin.messages().send(sender, "quest-line", Map.of(
                    "quest", plugin.quests().description(quest, stats),
                    "progress", Integer.toString(plugin.quests().progressCount(stats, quest)),
                    "target", Integer.toString(target),
                    "coins", Fmt.coins(plugin.quests().rewardCoins(quest, stats)),
                    "xp", Fmt.number(plugin.quests().rewardXp(quest, stats)),
                    "kind", quest.weekly() ? "weekly" : "daily",
                    "done", state.completed() ? plugin.messages().plain("quest-done-badge") : ""
            ));
        }
        plugin.messages().send(sender, "quests-footer", Map.of());
        return Command.SINGLE_SUCCESS;
    }

    private int questsReroll(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Player player = playerOf(sender);
        if (player == null) {
            return 0;
        }
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        QuestManager.RerollResult result = plugin.quests().rerollDaily(stats);
        switch (result.outcome()) {
            case REROLLED -> {
                plugin.messages().send(sender, "quest-rerolled", Map.of(
                        "quest", plugin.quests().description(result.quest(), stats),
                        "remaining", Integer.toString(result.remaining())
                ));
                play(sender, UiSound.SUCCESS);
                return Command.SINGLE_SUCCESS;
            }
            case LIMIT -> plugin.messages().send(sender, "quest-reroll-limit", Map.of());
            case NO_QUEST -> plugin.messages().send(sender, "quest-reroll-none", Map.of());
            case DISABLED -> plugin.messages().send(sender, "quest-reroll-disabled", Map.of());
        }
        play(sender, UiSound.ERROR);
        return 0;
    }

    private int contestStartDefault(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        return plugin.contests().start(sender) ? Command.SINGLE_SUCCESS : 0;
    }

    private int contestStartSeconds(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        int seconds = IntegerArgumentType.getInteger(context, "seconds");
        return plugin.contests().start(sender, seconds) ? Command.SINGLE_SUCCESS : 0;
    }

    private int contestStop(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        return plugin.contests().stop(sender) ? Command.SINGLE_SUCCESS : 0;
    }

    private int contestStatus(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        plugin.contests().sendStatus(sender);
        if (plugin.contests().isRunning()) {
            plugin.messages().send(sender, "contest-status-footer", Map.of());
        }
        return Command.SINGLE_SUCCESS;
    }

    private int rodList(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        plugin.messages().send(sender, "rod-list-header", Map.of());
        plugin.messages().send(sender, "rod-list-entry", Map.of(
                "level", Integer.toString(plugin.config().rodLoreLevel()),
                "feature", "custom lore"));
        plugin.messages().send(sender, "rod-list-entry", Map.of(
                "level", Integer.toString(plugin.config().rodNameLevel()),
                "feature", "custom name (safe names only)"));
        int every = plugin.config().rodEnchantPointEvery();
        String enchantFeature = "one fishing-enchant point, then one every " + every
                + " levels: " + plugin.rods().enchantPointsFor(plugin.rods().maxLevel())
                + " points at the level cap; all three base enchants need "
                + plugin.rods().maxEnchantPoints();
        int prestigePoints = plugin.config().rodPrestigeEnchantPoints();
        int prestigeLevels = plugin.config().rodPrestigeEnchantLevel();
        if (plugin.rods().maxPrestige() > 0 && (prestigePoints > 0 || prestigeLevels > 0)) {
            enchantFeature += "; each prestige adds " + prestigePoints + " points and +"
                    + prestigeLevels + " max enchant level";
        }
        plugin.messages().send(sender, "rod-list-entry", Map.of(
                "level", Integer.toString(every),
                "feature", enchantFeature));
        plugin.messages().send(sender, "rod-list-entry", Map.of(
                "level", "—",
                "feature", "/openfish rod respec resets the three base enchants and Multi-Hook for "
                        + plugin.config().rodRespecCost() + " coins"));
        if (plugin.rods().maxPrestige() > 0) {
            plugin.messages().send(sender, "rod-list-entry", Map.of(
                    "level", "Prestige 1",
                    "feature", "Fishing Outfit and the Multi-Hook enchant"));
        }
        return Command.SINGLE_SUCCESS;
    }

    private int rodGive(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        Player target = Bukkit.getPlayerExact(StringArgumentType.getString(context, "player"));
        if (target == null) {
            plugin.messages().send(sender, "stats-not-found", Map.of(
                    "player", StringArgumentType.getString(context, "player")));
            play(sender, UiSound.ERROR);
            return 0;
        }
        if (!plugin.rods().hasRodAccess(target)) {
            plugin.messages().send(sender, "rod-target-nofish-denied", Map.of("player", target.getName()));
            plugin.messages().send(target, "rod-nofish-denied", Map.of());
            play(sender, UiSound.ERROR);
            return 0;
        }
        if (plugin.rods().hasCustomRod(target)) {
            plugin.messages().send(sender, "rod-already", Map.of("player", target.getName()));
            play(sender, UiSound.ERROR);
            return 0;
        }
        if (!plugin.rods().giveCustomRod(target)) {
            plugin.messages().send(sender, "rod-inventory-full", Map.of("player", target.getName()));
            plugin.messages().actionBar(target, "inventory-full", Map.of());
            play(sender, UiSound.ERROR);
            return 0;
        }
        plugin.messages().send(sender, "rod-given-other", Map.of("player", target.getName()));
        plugin.messages().send(target, "rod-given", Map.of());
        play(sender, UiSound.SUCCESS);
        return Command.SINGLE_SUCCESS;
    }

    private int rodXpGive(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        Player target = Bukkit.getPlayerExact(StringArgumentType.getString(context, "player"));
        if (target == null) {
            plugin.messages().send(sender, "stats-not-found", Map.of(
                    "player", StringArgumentType.getString(context, "player")));
            play(sender, UiSound.ERROR);
            return 0;
        }
        long amount = IntegerArgumentType.getInteger(context, "amount");
        long xp = plugin.rods().addFishingXp(target, amount);
        plugin.messages().send(sender, "rod-xp-given", Map.of(
                "player", target.getName(), "amount", Long.toString(amount), "xp", Long.toString(xp)));
        play(sender, UiSound.SUCCESS);
        return Command.SINGLE_SUCCESS;
    }

    private int rodXpSet(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        String name = StringArgumentType.getString(context, "player");
        long amount = IntegerArgumentType.getInteger(context, "amount");
        Player target = Bukkit.getPlayerExact(name);
        if (target == null) {
            PlayerStats offline = plugin.stats().findByName(name);
            if (offline == null) {
                plugin.messages().send(sender, "stats-not-found", Map.of("player", name));
                play(sender, UiSound.ERROR);
                return 0;
            }
            long xp = plugin.rods().setStoredFishingXp(offline, amount);
            plugin.messages().send(sender, "rod-xp-set", Map.of(
                    "player", offline.name(), "xp", Long.toString(xp)));
            play(sender, UiSound.SUCCESS);
            return Command.SINGLE_SUCCESS;
        }
        long xp = plugin.rods().setFishingXp(target, amount);
        plugin.messages().send(sender, "rod-xp-set", Map.of(
                "player", target.getName(), "xp", Long.toString(xp)));
        play(sender, UiSound.SUCCESS);
        return Command.SINGLE_SUCCESS;
    }

    private SuggestionProvider<CommandSourceStack> leaderboardIdSuggestions() {
        return (context, builder) -> {
            String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
            for (String id : plugin.leaderboards().ids()) {
                if (id.startsWith(remaining)) {
                    builder.suggest(id);
                }
            }
            return builder.buildFuture();
        };
    }

    private SuggestionProvider<CommandSourceStack> worldSuggestions() {
        return (context, builder) -> {
            String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
            for (org.bukkit.World world : Bukkit.getWorlds()) {
                if (world.getName().toLowerCase(Locale.ROOT).startsWith(remaining)) {
                    builder.suggest(world.getName());
                }
            }
            return builder.buildFuture();
        };
    }

    private SuggestionProvider<CommandSourceStack> leaderboardSuggestions() {
        return (context, builder) -> {
            String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
            for (LeaderboardType type : LeaderboardType.values()) {
                if (type.commandName().startsWith(remaining)) {
                    builder.suggest(type.commandName());
                }
            }
            return builder.buildFuture();
        };
    }

    private SuggestionProvider<CommandSourceStack> rodEnchantSuggestions() {
        return (context, builder) -> {
            builder.suggest("lure");
            builder.suggest("luck");
            builder.suggest("weight");
            builder.suggest("multi");
            return builder.buildFuture();
        };
    }

    private int reload(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!requireAdmin(sender)) {
            return 0;
        }
        plugin.reloadRuntimeConfig();
        plugin.messages().send(sender, "reloaded", Map.of());
        play(sender, UiSound.SUCCESS);
        return Command.SINGLE_SUCCESS;
    }

    private void help(CommandSender sender) {
        plugin.gui().sendHelp(sender);
    }

    private boolean requireAdmin(CommandSender sender) {
        if (sender.hasPermission("openfish.admin")) {
            return true;
        }
        plugin.messages().send(sender, "no-permission", Map.of());
        play(sender, UiSound.ERROR);
        return false;
    }

    private boolean isAdmin(CommandSourceStack source) {
        return source.getSender().hasPermission("openfish.admin");
    }

    private boolean hasAlertsPermission(CommandSourceStack source) {
        return source.getSender().hasPermission("openfish.alerts");
    }

    private Player playerOf(CommandSender sender) {
        if (sender instanceof Player player) {
            return player;
        }
        plugin.messages().send(sender, "players-only", Map.of());
        return null;
    }

    private void play(CommandSender sender, UiSound sound) {
        if (sender instanceof Player player) {
            plugin.sounds().play(player, sound);
        }
    }

    private static String safe(String value) {
        return value == null ? "invalid input" : value;
    }

    private SuggestionProvider<CommandSourceStack> createSuggestions() {
        return (context, builder) -> {
            String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
            String prefix = remaining.startsWith("--") ? "--" : "";
            String body = remaining.substring(prefix.length());
            if (body.startsWith("shape=")) {
                builder.suggest(prefix + "shape=circle");
                builder.suggest(prefix + "shape=sphere");
                builder.suggest(prefix + "shape=square");
                builder.suggest(prefix + "shape=cube");
            } else if (body.startsWith("radius=") || body.startsWith("name=")) {
                return builder.buildFuture();
            } else {
                builder.suggest(prefix + "radius=");
                builder.suggest(prefix + "shape=circle");
                builder.suggest(prefix + "shape=sphere");
                builder.suggest(prefix + "shape=square");
                builder.suggest(prefix + "shape=cube");
                builder.suggest(prefix + "name=");
            }
            return builder.buildFuture();
        };
    }

    private SuggestionProvider<CommandSourceStack> configSuggestions() {
        return (context, builder) -> {
            String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
            for (String key : plugin.config().allKeys()) {
                if (key.toLowerCase(Locale.ROOT).startsWith(remaining)) {
                    builder.suggest(key);
                }
            }
            return builder.buildFuture();
        };
    }

    private SuggestionProvider<CommandSourceStack> valueSuggestions() {
        return (context, builder) -> {
            String key;
            try {
                key = StringArgumentType.getString(context, "key");
            } catch (IllegalArgumentException exception) {
                return builder.buildFuture();
            }
            OpenFishConfig.Setting setting = plugin.config().setting(key);
            if (setting == null) {
                return builder.buildFuture();
            }
            if (setting.type().equals("boolean")) {
                builder.suggest("true");
                builder.suggest("false");
            } else if (setting.path().equals("fishing.disabled-worlds")) {
                Bukkit.getWorlds().forEach(world -> builder.suggest(world.getName()));
            }
            return builder.buildFuture();
        };
    }

    private SuggestionProvider<CommandSourceStack> spotSuggestions() {
        return (context, builder) -> {
            String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
            for (Spot spot : plugin.spots().all()) {
                if (spot.id().toLowerCase(Locale.ROOT).startsWith(remaining)) {
                    builder.suggest(spot.id());
                }
                if (spot.name().toLowerCase(Locale.ROOT).startsWith(remaining) && !spot.name().equals(spot.id())) {
                    builder.suggest(spot.name());
                }
            }
            return builder.buildFuture();
        };
    }

    /** Online players plus stored names, so offline players can be picked too. */
    private SuggestionProvider<CommandSourceStack> playerOrStoredSuggestions() {
        return (context, builder) -> {
            String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
            Set<String> seen = new HashSet<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(remaining)) {
                    seen.add(player.getName().toLowerCase(Locale.ROOT));
                    builder.suggest(player.getName());
                }
            }
            for (PlayerStats stats : plugin.stats().snapshot()) {
                String stored = stats.name();
                if (stored == null || stored.isBlank()) {
                    continue;
                }
                String lower = stored.toLowerCase(Locale.ROOT);
                if (lower.startsWith(remaining) && seen.add(lower)) {
                    builder.suggest(stored);
                }
            }
            return builder.buildFuture();
        };
    }

    private SuggestionProvider<CommandSourceStack> playerSuggestions() {
        return (context, builder) -> {
            String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(remaining)) {
                    builder.suggest(player.getName());
                }
            }
            return builder.buildFuture();
        };
    }
}
