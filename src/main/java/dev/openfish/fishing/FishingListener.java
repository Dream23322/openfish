package dev.openfish.fishing;

import dev.openfish.OpenFishPlugin;
import dev.openfish.spot.Spot;
import dev.openfish.stats.CatchRecord;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.Fmt;
import dev.openfish.util.Perms;
import dev.openfish.util.UiSound;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

public final class FishingListener implements Listener {
    private final OpenFishPlugin plugin;
    private final CatchRoller roller;
    private final FishItemFactory itemFactory;
    private final Map<UUID, Location> castLocations = new ConcurrentHashMap<>();
    /** Hook UUID of each active custom-rod cast, so the bobber can be blocked
     *  from latching onto another player. */
    private final Map<UUID, UUID> customHooks = new ConcurrentHashMap<>();
    private final Map<UUID, Long> blockedNotified = new ConcurrentHashMap<>();
    private final Map<UUID, Long> rodDeniedNotified = new ConcurrentHashMap<>();
    private final Map<String, Long> lastErrors = new ConcurrentHashMap<>();

    public FishingListener(OpenFishPlugin plugin, FishItemFactory itemFactory) {
        this.plugin = plugin;
        this.roller = new CatchRoller(plugin.config());
        this.itemFactory = itemFactory;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        try {
            handle(event);
        } catch (RuntimeException exception) {
            logRateLimited("PlayerFishEvent " + event.getState(), exception);
        }
    }

    private void handle(PlayerFishEvent event) {
        Player player = event.getPlayer();
        if (plugin.config().isWorldDisabled(player.getWorld().getName())) {
            return;
        }

        switch (event.getState()) {
            case FISHING -> handleCast(event, player);
            case CAUGHT_FISH -> handleCatch(event, player);
            case REEL_IN, IN_GROUND, FAILED_ATTEMPT -> {
                plugin.autoFish().recordReel(player);
                castLocations.remove(player.getUniqueId());
                customHooks.remove(player.getUniqueId());
            }
            default -> {
            }
        }
    }

    private void handleCast(PlayerFishEvent event, Player player) {
        refreshOwnRod(player);
        // nofish is the rod gate too, so report it before the rod ownership
        // message; a blocked player should hear that fishing is disabled.
        if (Perms.fishingBlocked(player)) {
            event.setCancelled(true);
            castLocations.remove(player.getUniqueId());
            notifyBlocked(player);
            return;
        }
        if (rejectUnusableRod(player, event.getHand())) {
            denyEvent(event, player);
            return;
        }
        castLocations.put(player.getUniqueId(), event.getHook().getLocation().clone());
        plugin.autoFish().recordCast(player);
        ItemStack castRod = rodOf(player, event.getHand());
        if (castRod != null && plugin.rods().items().isCustomRod(castRod)) {
            customHooks.put(player.getUniqueId(), event.getHook().getUniqueId());
        } else {
            customHooks.remove(player.getUniqueId());
        }
    }

    /**
     * A custom rod is a fishing tool, not a grapple. Cancelling the collision
     * keeps the bobber from latching onto another player, so it can never drag
     * them; a normal rod keeps vanilla behaviour.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof FishHook hook)) {
            return;
        }
        if (!(event.getHitEntity() instanceof Player)) {
            return;
        }
        if (!(hook.getShooter() instanceof Player shooter)) {
            return;
        }
        if (!hook.getUniqueId().equals(customHooks.get(shooter.getUniqueId()))) {
            return;
        }
        event.setCancelled(true);
        hook.remove();
        customHooks.remove(shooter.getUniqueId());
    }

    private void handleCatch(PlayerFishEvent event, Player player) {
        refreshOwnRod(player);
        if (Perms.fishingBlocked(player)) {
            event.setCancelled(true);
            event.setExpToDrop(0);
            if (event.getCaught() instanceof Item item) {
                item.remove();
            }
            notifyBlocked(player);
            castLocations.remove(player.getUniqueId());
            return;
        }
        if (rejectUnusableRod(player, event.getHand())) {
            denyEvent(event, player);
            return;
        }
        plugin.autoFish().recordReel(player);

        Entity caughtEntity = event.getCaught();
        if (!(caughtEntity instanceof Item itemEntity)) {
            castLocations.remove(player.getUniqueId());
            return;
        }

        Location hookLocation = event.getHook().getLocation();
        Location castLocation = castLocations.get(player.getUniqueId());
        Spot spot = plugin.spots().findAt(hookLocation);
        if (spot == null && castLocation != null) {
            spot = plugin.spots().findAt(castLocation);
        }

        if (spot == null && plugin.config().requireSpot()) {
            event.setCancelled(true);
            event.setExpToDrop(0);
            itemEntity.remove();
            plugin.messages().actionBar(player, "no-spot", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            castLocations.remove(player.getUniqueId());
            return;
        }

        // Outside a registered spot, OpenFish deliberately leaves vanilla fishing alone.
        if (spot == null) {
            castLocations.remove(player.getUniqueId());
            return;
        }

        // Vanilla still rolls junk and treasure for a bobber in spot water. What
        // it rolled is ignored: inside a spot the player always gets an
        // OpenFish catch, so no non-fish item can reach them from fishing.
        ItemStack rod = rodOf(player, event.getHand());
        boolean openWater = event.getHook().isInOpenWater();

        Junk junk = roller.rollJunk(spot);
        if (junk != null) {
            setCatchItem(event, player, itemEntity, plugin.junkItems().create(junk), hookLocation);
            plugin.messages().actionBar(player, "junk-catch", Map.of(
                    "item", junk.type().displayName(),
                    "value", Fmt.coins(junk.value())
            ));
            plugin.sounds().play(player, UiSound.JUNK);
            castLocations.remove(player.getUniqueId());
            return;
        }

        Catch caught = roller.roll(rod, openWater, isRainingAt(hookLocation), spot);
        ItemStack custom = itemFactory.create(caught);
        setCatchItem(event, player, itemEntity, custom, hookLocation);

        PlayerStats.RecordUpdate update = plugin.stats().record(player, caught);
        var reward = plugin.rods().awardCatch(player, caught);
        present(player, caught, hookLocation, update, reward.xpGained());
        plugin.rods().notifyCatchReward(player, reward);
        if (plugin.stats().isReadOnly()) {
            if (plugin.config().compactCatches()) {
                plugin.messages().send(player, "stats-readonly", Map.of());
            } else {
                plugin.messages().actionBar(player, "stats-readonly", Map.of());
            }
        }
        castLocations.remove(player.getUniqueId());

        int baseExp = event.getExpToDrop();
        if (baseExp > 0 && plugin.config().expMultiplier() > 0) {
            event.setExpToDrop(Math.max(1, (int) Math.round(baseExp * plugin.config().expMultiplier())));
        }
    }

    /**
     * Puts the rolled item on the vanilla bobber, falling back to a natural drop
     * when the entity rejects the swap.
     */
    private void setCatchItem(PlayerFishEvent event, Player player, Item itemEntity,
                              ItemStack custom, Location hookLocation) {
        try {
            itemEntity.setItemStack(custom);
            schedulePickup(player, itemEntity, hookLocation);
        } catch (RuntimeException exception) {
            event.setCancelled(true);
            itemEntity.remove();
            World world = hookLocation.getWorld();
            if (world != null) {
                Item dropped = world.dropItemNaturally(player.getLocation(), custom);
                schedulePickup(player, dropped, hookLocation);
            }
        }
    }

    /**
     * Eating is handled here instead of through vanilla so a fish can always be
     * eaten, even at a full hunger bar and full saturation. Bigger fish restore
     * more saturation and grant a short Regeneration burst.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onRightClick(PlayerInteractEvent event) {
        if (event.isCancelled() || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.useItemInHand() == org.bukkit.event.Event.Result.DENY) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        if (plugin.config().isWorldDisabled(player.getWorld().getName())) {
            return;
        }
        // Right-clicking a chest or a crafting table must still open it.
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK
                && event.getClickedBlock() != null
                && event.getClickedBlock().getType().isInteractable()) {
            return;
        }
        ItemStack held = player.getInventory().getItemInMainHand();
        if (plugin.junkItems().isJunk(held)) {
            event.setCancelled(true);
            sellHeldJunk(player, held);
            return;
        }
        if (!itemFactory.isCustomFish(held) || player.isSneaking()) {
            return;
        }
        event.setCancelled(true);
        eat(player, held);
    }

    private void eat(Player player, ItemStack held) {
        FishSpecies species = itemFactory.species(held);
        if (species == null) {
            return;
        }
        double weight = itemFactory.weightKg(held);
        double span = species.maxKg() - species.minKg();
        double percentile = span <= 0 ? 0.5 : Math.max(0, Math.min(1, (weight - species.minKg()) / span));

        int food = 2 + (int) Math.round(percentile * 4);
        int seconds = 2 + (int) Math.round(percentile * 6);
        player.setFoodLevel(Math.min(20, player.getFoodLevel() + food));
        player.setSaturation((float) Math.min(20.0, player.getSaturation() + food * 0.6));
        player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION,
                seconds * 20, 0, true, true, true));

        consumeOne(player, held);

        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("fish", species.displayName());
        placeholders.put("seconds", Integer.toString(seconds));
        plugin.messages().actionBar(player, "fish-eaten", placeholders);
        plugin.sounds().play(player, UiSound.EAT);
        World world = player.getWorld();
        world.spawnParticle(Particle.HEART, player.getLocation().add(0, 1.4, 0), 4, 0.3, 0.2, 0.3, 0.0);
    }

    private void consumeOne(Player player, ItemStack held) {
        int amount = held.getAmount();
        if (amount > 1) {
            held.setAmount(amount - 1);
            player.getInventory().setItemInMainHand(held);
        } else {
            player.getInventory().setItemInMainHand(null);
        }
    }

    private void sellHeldJunk(Player player, ItemStack held) {
        int value = plugin.fishExpiry().sell(player, held);
        if (value <= 0) {
            return;
        }
        consumeOne(player, held);
    }

    private void present(Player player, Catch caught, Location hookLocation,
                         PlayerStats.RecordUpdate update, long xpGained) {
        boolean compact = plugin.config().compactCatches();
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("fish", caught.species().displayName());
        placeholders.put("weight", Fmt.kg(caught.weightKg()));
        placeholders.put("length", Fmt.cm(caught.lengthCm()));
        placeholders.put("spot", caught.spotName());
        placeholders.put("size-tier", caught.sizeTier().displayName());
        placeholders.put("catch-tier", caught.catchTier().displayName());
        placeholders.put("tier-color", caught.catchTier().color());
        placeholders.put("xp", Long.toString(Math.max(0, xpGained)));
        placeholders.put("length-compact", Fmt.compactCm(caught.lengthCm()));
        placeholders.put("weight-compact", Fmt.compactKg(caught.weightKg()));
        placeholders.put("fish-key", caught.species().name());

        if (compact) {
            String compactKey = plugin.config().rodsInternalXp()
                    ? "catch-compact" : "catch-compact-no-xp";
            plugin.messages().actionBar(player, compactKey, placeholders);
        } else {
            plugin.messages().send(player, "catch", placeholders);
            plugin.messages().send(player, "catch-details", placeholders);
            plugin.messages().actionBar(player, "catch-actionbar", placeholders);
        }

        plugin.sounds().play(player, UiSound.CATCH);
        if (caught.catchTier() == CatchTier.GREAT) {
            plugin.sounds().play(player, UiSound.GREAT);
        } else if (caught.catchTier() == CatchTier.OUTSTANDING) {
            plugin.sounds().play(player, UiSound.OUTSTANDING);
        }

        World world = hookLocation.getWorld();
        if (world != null) {
            Location splash = hookLocation.clone().add(0, 0.25, 0);
            world.spawnParticle(Particle.SPLASH, splash, 14, 0.4, 0.3, 0.4, 0.0);
            world.spawnParticle(Particle.BUBBLE, splash, 8, 0.3, 0.2, 0.3, 0.0);
            if (caught.catchTier() == CatchTier.OUTSTANDING) {
                world.spawnParticle(Particle.FIREWORK, player.getLocation().add(0, 1.0, 0),
                        18, 0.4, 0.5, 0.4, 0.05);
            }
        }

        boolean recordShown = false;
        if (update.newBiggest() && update.previousBiggest() != null) {
            Map<String, String> recordPlaceholders = new HashMap<>(placeholders);
            recordPlaceholders.put("previous", recordText(update.previousBiggest()));
            showTitle(player, "title-record-biggest", "subtitle-record-biggest", recordPlaceholders);
            if (!compact) {
                plugin.messages().send(player, "record-chat-biggest", recordPlaceholders);
            }
            plugin.sounds().play(player, UiSound.RECORD);
            recordShown = true;
        } else if (caught.sizeTier() == SizeTier.TROPHY || caught.catchTier() == CatchTier.OUTSTANDING) {
            showTitle(player, "title-big", "subtitle-big", placeholders);
            plugin.sounds().play(player, UiSound.OUTSTANDING);
            recordShown = true;
        }

        if (update.streakHit() && update.currentStreak() >= 3 && update.currentStreak() % 3 == 0) {
            Map<String, String> streakPlaceholders = new HashMap<>(placeholders);
            streakPlaceholders.put("streak", Integer.toString(update.currentStreak()));
            streakPlaceholders.put("best", Integer.toString(update.bestStreak()));
            plugin.messages().actionBar(player, "catch-streak", streakPlaceholders);
            plugin.sounds().play(player, UiSound.GREAT);
        }

        if (update.newSmallest() && update.previousSmallest() != null) {
            Map<String, String> recordPlaceholders = new HashMap<>(placeholders);
            recordPlaceholders.put("previous", recordText(update.previousSmallest()));
            if (!recordShown) {
                showTitle(player, "title-record-smallest", "subtitle-record-smallest", recordPlaceholders);
            }
            if (!compact) {
                plugin.messages().send(player, "record-chat-smallest", recordPlaceholders);
            }
            plugin.sounds().play(player, UiSound.SUCCESS);
        }
    }

    private void showTitle(Player player, String titleKey, String subtitleKey, Map<String, String> placeholders) {
        player.showTitle(Title.title(
                plugin.messages().component(titleKey, placeholders),
                plugin.messages().component(subtitleKey, placeholders),
                Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(400))
        ));
    }

    private String recordText(CatchRecord record) {
        return record.speciesName() + " " + Fmt.kg(record.weightKg());
    }

    private ItemStack rodOf(Player player, EquipmentSlot hand) {
        if (hand == EquipmentSlot.OFF_HAND) {
            return player.getInventory().getItemInOffHand();
        }
        return player.getInventory().getItemInMainHand();
    }

    /**
     * Keep a catch from being lost when it is not collected. The vanilla fish
     * entity is left alone until the timeout so a nearby player still gets the
     * normal pickup; after that it is consumed and added to the catcher's
     * inventory. A fish caught in the autorod area is discarded when the
     * catcher has already left that area.
     */
    private void schedulePickup(Player player, Item itemEntity, Location catchLocation) {
        long delay = Math.max(20L, plugin.config().catchPickupSeconds() * 20L);
        boolean autorodCatch = plugin.autorod().contains(catchLocation);
        Bukkit.getScheduler().runTaskLater(plugin,
                () -> collectDroppedCatch(player, itemEntity, autorodCatch), delay);
    }

    private void collectDroppedCatch(Player player, Item itemEntity, boolean autorodCatch) {
        if (!itemEntity.isValid()) {
            // The catch may have been picked up after the player left the
            // area. The area transition has already passed, so remove the
            // carried OpenFish items here as well.
            if (autorodCatch && player.isOnline()
                    && !plugin.autorod().contains(player.getLocation())) {
                plugin.autorod().clearAreaItems(player);
            }
            return;
        }
        ItemStack stack = itemEntity.getItemStack();
        if (!player.isOnline()) {
            return;
        }
        if (!itemFactory.isCustomFish(stack) && !plugin.junkItems().isJunk(stack)) {
            return;
        }
        if (autorodCatch && !plugin.autorod().contains(player.getLocation())) {
            itemEntity.remove();
            return;
        }
        if (player.getInventory().firstEmpty() == -1) {
            plugin.messages().actionBar(player, "inventory-full", Map.of());
            return;
        }
        itemEntity.remove();
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(stack);
        if (!leftovers.isEmpty()) {
            World world = player.getWorld();
            for (ItemStack leftover : leftovers.values()) {
                world.dropItemNaturally(player.getLocation(), leftover);
            }
            plugin.messages().actionBar(player, "inventory-full", Map.of());
        }
    }

    private void refreshOwnRod(Player player) {
        if (plugin.rods().hasCustomRod(player)) {
            plugin.rods().normalizeCustomRodEnchantments(player);
        }
    }

    private void denyEvent(PlayerFishEvent event, Player player) {
        event.setCancelled(true);
        event.setExpToDrop(0);
        if (event.getCaught() instanceof Item item) {
            item.remove();
        }
        castLocations.remove(player.getUniqueId());
    }

    private boolean rejectUnusableRod(Player player, EquipmentSlot hand) {
        ItemStack rod = rodOf(player, hand);
        if (rod == null || !plugin.rods().items().isCustomRod(rod)
                || plugin.rods().canUseRod(player, rod)) {
            return false;
        }
        long now = System.currentTimeMillis();
        long previous = rodDeniedNotified.getOrDefault(player.getUniqueId(), 0L);
        if (now - previous >= 3000L) {
            rodDeniedNotified.put(player.getUniqueId(), now);
            plugin.messages().send(player, "rod-unusable", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
        }
        return true;
    }

    private boolean isRainingAt(Location location) {
        World world = location.getWorld();
        if (world == null || !world.hasStorm()) {
            return false;
        }
        int highest = world.getHighestBlockYAt(location.getBlockX(), location.getBlockZ());
        return highest <= location.getBlockY();
    }

    private void notifyBlocked(Player player) {
        long now = System.currentTimeMillis();
        long cooldown = plugin.config().nofishCooldown() * 1000L;
        long previous = blockedNotified.getOrDefault(player.getUniqueId(), 0L);
        if (now - previous < cooldown) {
            return;
        }
        blockedNotified.put(player.getUniqueId(), now);
        plugin.messages().actionBar(player, "blocked", Map.of());
        plugin.sounds().play(player, UiSound.ERROR);
    }

    private void logRateLimited(String where, RuntimeException exception) {
        long now = System.currentTimeMillis();
        long previous = lastErrors.getOrDefault(where, 0L);
        if (now - previous < 60_000L) {
            return;
        }
        lastErrors.put(where, now);
        plugin.getLogger().log(Level.SEVERE, "OpenFish error in " + where, exception);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        plugin.rods().cancelPendingCompactLevelUp(event.getPlayer());
        castLocations.remove(uuid);
        customHooks.remove(uuid);
        blockedNotified.remove(uuid);
        rodDeniedNotified.remove(uuid);
    }
}
