package dev.openfish.fishing;

import dev.openfish.OpenFishPlugin;
import dev.openfish.api.event.OpenFishCatchEvent;
import dev.openfish.collection.CollectionManager;
import dev.openfish.rod.RodRank;
import dev.openfish.spot.Spot;
import dev.openfish.stats.CatchRecord;
import dev.openfish.stats.PlayerStats;
import dev.openfish.util.Fmt;
import dev.openfish.util.Perms;
import dev.openfish.util.UiSound;
import net.kyori.adventure.text.Component;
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
import org.bukkit.event.player.PlayerDropItemEvent;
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
    /** Extra coin value per Weight level on a junk catch. */
    private static final double WEIGHT_JUNK_BONUS = 0.01;
    /** Extra junk chance per Weight level while the player is sneaking. */
    private static final double WEIGHT_SNEAK_JUNK_BONUS = 0.01;

    private final OpenFishPlugin plugin;
    private final CatchRoller roller;
    private final FishItemFactory itemFactory;
    /** Hook UUID of each active custom-rod cast, so the bobber can be blocked
     *  from latching onto any entity. */
    private final Map<UUID, UUID> customHooks = new ConcurrentHashMap<>();
    private final Map<UUID, Long> blockedNotified = new ConcurrentHashMap<>();
    private final Map<UUID, Long> rodDeniedNotified = new ConcurrentHashMap<>();
    private final Map<String, Long> lastErrors = new ConcurrentHashMap<>();
    /** Server tick of each player's last main-hand eat or sell; see onOffHandFollowUp. */
    private final Map<UUID, Integer> mainHandActionTick = new ConcurrentHashMap<>();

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
            notifyBlocked(player);
            return;
        }
        if (rejectUnusableRod(player, event.getHand())) {
            denyEvent(event, player);
            return;
        }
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
     * keeps the bobber from latching onto any entity (mobs, item entities,
     * boats, armour stands, players), so it can never drag one; a normal rod
     * keeps vanilla behaviour.
     *
     * <p>The bobber is not removed: a cancelled entity hit means no collision,
     * so the cast flies on. Removing it made the rod reel itself in whenever
     * the bobber brushed a squid, a neighbour or a catch flying back to its
     * fisher.</p>
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof FishHook hook)) {
            return;
        }
        if (event.getHitEntity() == null) {
            return;
        }
        if (!(hook.getShooter() instanceof Player shooter)) {
            return;
        }
        if (!hook.getUniqueId().equals(customHooks.get(shooter.getUniqueId()))) {
            return;
        }
        event.setCancelled(true);
    }

    /**
     * An OpenFish fish is one player's recorded catch, not a world item:
     * dropping it removes it instead of leaving it for someone else to pick up.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        Item drop = event.getItemDrop();
        if (!itemFactory.isCustomFish(drop.getItemStack())) {
            return;
        }
        event.setCancelled(true);
        drop.remove();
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
            return;
        }
        if (rejectUnusableRod(player, event.getHand())) {
            denyEvent(event, player);
            return;
        }
        plugin.autoFish().recordCatch(player);

        Entity caughtEntity = event.getCaught();
        if (!(caughtEntity instanceof Item itemEntity)) {
            return;
        }

        Location hookLocation = event.getHook().getLocation();
        Spot spot = plugin.spots().findAtBobber(hookLocation);

        if (spot == null && plugin.config().requireSpot()) {
            event.setCancelled(true);
            event.setExpToDrop(0);
            itemEntity.remove();
            plugin.messages().actionBar(player, "no-spot", Map.of());
            plugin.sounds().play(player, UiSound.ERROR);
            return;
        }

        // Outside a registered spot, OpenFish deliberately leaves vanilla fishing alone.
        if (spot == null) {
            return;
        }

        // Vanilla still rolls junk and treasure for a bobber in spot water. What
        // it rolled is ignored: inside a spot the player always gets an
        // OpenFish catch, so no non-fish item can reach them from fishing.
        ItemStack rod = rodOf(player, event.getHand());
        boolean openWater = event.getHook().isInOpenWater();
        // Weight and Lure belong to the player's OpenFish stats, not to a copy
        // on the item: a rod pulled from a container, or one whose item data is
        // stale after a refund, must not grant a level the stats no longer own.
        // A normal fishing rod never gets the custom-rod bonus.
        boolean customRod = rod != null && plugin.rods().items().isCustomRod(rod);
        int weightLevel = customRod ? plugin.stats().weightLevel(player.getUniqueId()) : 0;
        int lureLevel = customRod ? plugin.stats().lureLevel(player.getUniqueId()) : 0;
        int baitLevel = plugin.stats().baitLevel(player.getUniqueId());

        PlayerStats sessionStats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        int luckLevel = customRod ? sessionStats.luckLevel() : 0;
        int streak = sessionStats.currentStreak();
        // Lure slowly optimises the RNG as the streak grows: better species,
        // catch tiers and legendary finds, and less junk that would break it.
        double lureTuning = plugin.rods().lureTuning(lureLevel, streak);
        Junk junk = roller.rollJunk(spot, junkValueMultiplier(weightLevel, streak),
                junkChanceBonus(weightLevel, player.isSneaking()), lureTuning);
        if (junk != null) {
            setCatchItem(event, player, itemEntity, plugin.junkItems().create(junk), hookLocation);
            plugin.messages().actionBar(player, "junk-catch", Map.of(
                    "item", junk.type().displayName(),
                    "value", Fmt.coins(junk.value())
            ));
            plugin.sounds().play(player, UiSound.JUNK);
            // Junk is the one result that ends a run. The value above still
            // carries the streak bonus the run had earned.
            sessionStats.breakStreak();
            plugin.stats().markDirty();
            plugin.rods().refreshLureTooltip(player);
            plugin.progressionBars().update(player);
            return;
        }

        // Kelp or seagrass anywhere at or below the bobber makes the size roll
        // 20% larger by default (sizes.kelp-bonus). The same column supplies the
        // water depth, and the world supplies night and biome climate.
        WaterWeeds.Measure water = WaterWeeds.measure(hookLocation);
        FishingConditions conditions = FishingConditions.at(hookLocation, openWater,
                isRainingAt(hookLocation), water);
        Catch caught = roller.roll(rod, spot, baitLevel, lureTuning, conditions);
        if (fireCatchEvent(player, caught, false)) {
            event.setCancelled(true);
            event.setExpToDrop(0);
            itemEntity.remove();
            return;
        }
        plugin.contests().recordCatch(player, caught);
        ItemStack custom = itemFactory.create(caught);
        setCatchItem(event, player, itemEntity, custom, hookLocation);

        PlayerStats.RecordUpdate update = plugin.stats().record(player, caught);
        CollectionManager.Result collection = plugin.collection().record(player, caught);
        var reward = plugin.rods().awardCatch(player, caught, luckLevel);
        int maxLevel = plugin.rods().maxLevel();
        boolean rankUp = RodRank.forLevel(reward.oldLevel(), maxLevel)
                != RodRank.forLevel(reward.newLevel(), maxLevel);
        boolean titleShown = present(player, caught, hookLocation, update,
                reward.xpGained(), collection, rankUp);
        plugin.achievements().checkCatch(player, caught);
        plugin.rods().notifyCatchReward(player, reward, titleShown);
        // Quests count the recorded streak, not the pre-catch value, because
        // this catch is already included in it.
        plugin.quests().trackCatch(player, caught, update.currentStreak());
        if (plugin.rods().multiHookUnlocked(sessionStats.prestige())
                && plugin.rods().multiHookProc(sessionStats)) {
            catchMultiHookFish(player, hookLocation, spot, rod, baitLevel,
                    conditions, lureTuning, luckLevel);
        }
        // With internal XP off, awardCatch skips the rod refresh. Keep the
        // streak-dependent Lure tuning line current after the catch.
        if (!plugin.config().rodsInternalXp()) {
            plugin.rods().refreshLureTooltip(player);
        }
        if (plugin.stats().isReadOnly()) {
            if (plugin.config().compactCatches()) {
                plugin.messages().send(player, "stats-readonly", Map.of());
            } else {
                plugin.messages().actionBar(player, "stats-readonly", Map.of());
            }
        }

        int baseExp = event.getExpToDrop();
        if (baseExp > 0 && plugin.config().expMultiplier() > 0) {
            event.setExpToDrop(Math.max(1, (int) Math.round(baseExp * plugin.config().expMultiplier())));
        }
    }

    /**
     * Multi-Hook adds one more fish to a catch. The extra fish is recorded and
     * rewarded like any other catch, but it does not replace the first catch's
     * feedback or title. If the inventory is full it drops at the player and
     * uses the normal delayed pickup.
     */
    private void catchMultiHookFish(Player player, Location hookLocation, Spot spot,
                                    ItemStack rod, int baitLevel, FishingConditions conditions,
                                    double lureTuning, int luckLevel) {
        Catch second = roller.roll(rod, spot, baitLevel, lureTuning, conditions);
        if (fireCatchEvent(player, second, true)) {
            return;
        }
        plugin.contests().recordCatch(player, second);
        ItemStack item = itemFactory.create(second);
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(item);
        if (!leftovers.isEmpty()) {
            World world = hookLocation.getWorld();
            if (world != null) {
                for (ItemStack leftover : leftovers.values()) {
                    Item dropped = world.dropItemNaturally(player.getLocation(), leftover);
                    schedulePickup(player, dropped, hookLocation);
                }
            }
            plugin.messages().actionBar(player, "inventory-full", Map.of());
        }

        PlayerStats.RecordUpdate update = plugin.stats().record(player, second);
        plugin.collection().record(player, second);
        var reward = plugin.rods().awardCatch(player, second, luckLevel);
        plugin.achievements().checkCatch(player, second);
        plugin.rods().notifyCatchReward(player, reward, true);
        plugin.quests().trackCatch(player, second, update.currentStreak());
        plugin.messages().actionBar(player, "multi-hook-catch", Map.of(
                "fish", second.displayName(),
                "weight", Fmt.kg(second.weightKg())
        ));
        plugin.sounds().play(player, UiSound.CATCH, 1.25f);
    }

    /** Fires the public catch event and reports whether a listener cancelled it. */
    private boolean fireCatchEvent(Player player, Catch caught, boolean multiHook) {
        OpenFishCatchEvent event = new OpenFishCatchEvent(
                player,
                caught.species().name(),
                caught.displayName(),
                caught.weightKg(),
                caught.lengthCm(),
                caught.spotId(),
                caught.spotName(),
                caught.species().tier(),
                caught.sizeTier().name(),
                caught.catchTier().name(),
                caught.legendary(),
                multiHook
        );
        Bukkit.getPluginManager().callEvent(event);
        return event.isCancelled();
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
     * more saturation and, inside the autorod area, grant a short Regeneration
     * burst.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onRightClick(PlayerInteractEvent event) {
        // isCancelled() is the block result, and a right-click in air reports
        // it as DENY by default. Only a denied item use or a cancelled block
        // click may skip the OpenFish hand actions; otherwise eating a fish
        // and selling junk in air would never run.
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (event.useItemInHand() == org.bukkit.event.Event.Result.DENY) {
            return;
        }
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK
                && event.useInteractedBlock() == org.bukkit.event.Event.Result.DENY) {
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
            mainHandActionTick.put(player.getUniqueId(), Bukkit.getCurrentTick());
            sellHeldJunk(player, held);
            return;
        }
        if (!itemFactory.isCustomFish(held) || player.isSneaking()) {
            return;
        }
        event.setCancelled(true);
        mainHandActionTick.put(player.getUniqueId(), Bukkit.getCurrentTick());
        eat(player, held);
    }

    /**
     * One right-click is one action. The client tries the off hand whenever
     * it predicts the main-hand item does nothing, which it does for a fish at
     * full hunger and for most junk (nuggets, sticks, a compass), but not for
     * a fish while hungry or for junk boots. Without this, eating or selling
     * also cast or reeled in an off-hand rod, depending on the hunger bar and
     * the junk type, which looked random to the player.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onOffHandFollowUp(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.OFF_HAND) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Integer handledAt = mainHandActionTick.get(event.getPlayer().getUniqueId());
        // Both packets are sent in the same client tick; one tick of slack
        // covers them landing on either side of a server tick boundary. A
        // real second click is at least four ticks later.
        if (handledAt == null || Bukkit.getCurrentTick() - handledAt > 1) {
            return;
        }
        event.setCancelled(true);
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
        boolean regeneration = regenerationAllowed(player);
        player.setFoodLevel(Math.min(20, player.getFoodLevel() + food));
        player.setSaturation((float) Math.min(20.0, player.getSaturation() + food * 0.6));
        if (regeneration) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION,
                    seconds * 20, 0, true, true, true));
        }

        consumeOne(player, held);

        SpecialFish special = itemFactory.special(held);
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("fish", special == null ? species.displayName() : special.displayName());
        placeholders.put("seconds", Integer.toString(seconds));
        plugin.messages().actionBar(player, regeneration ? "fish-eaten" : "fish-eaten-no-regen",
                placeholders);
        plugin.sounds().play(player, UiSound.EAT);
        World world = player.getWorld();
        world.spawnParticle(Particle.HEART, player.getLocation().add(0, 1.4, 0), 4, 0.3, 0.2, 0.3, 0.0);
    }

    /**
     * Regeneration is an autorod area perk. Once an area is saved, a fish eaten
     * outside it only restores food, so a catch cannot carry healing out of the
     * area as a second way past the inventory cleanup. With no area saved there
     * is no zone to enforce, so every fish keeps its Regeneration.
     */
    private boolean regenerationAllowed(Player player) {
        if (!plugin.config().regenOnlyInAutorod()) {
            return true;
        }
        return !plugin.autorod().hasAreas()
                || plugin.autorod().contains(player.getLocation());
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

    /**
     * Shows one catch and returns true when a title was used. The caller passes
     * that flag on to the rank-up feedback, so one catch never stacks two
     * titles: legendary beats record, record beats a new species, and a new
     * species beats the ordinary trophy title.
     */
    boolean present(Player player, Catch caught, Location hookLocation,
                            PlayerStats.RecordUpdate update, long xpGained,
                            CollectionManager.Result collection, boolean rankUp) {
        boolean compact = plugin.config().compactCatches();
        PlayerStats stats = plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        int streak = stats.currentStreak();
        int bonus = (int) Math.round(Math.min(streak, plugin.config().streakMaxSteps())
                * plugin.config().streakXpBonus() * 100.0);
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("fish", caught.displayName());
        placeholders.put("fish-tier", Integer.toString(caught.species().tier()));
        placeholders.put("weight", Fmt.kg(caught.weightKg()));
        placeholders.put("length", Fmt.cm(caught.lengthCm()));
        placeholders.put("spot", caught.spotName());
        placeholders.put("size-tier", caught.sizeTier().displayName());
        placeholders.put("catch-tier", caught.catchTier().displayName());
        placeholders.put("tier-color", caught.catchTier().color());
        placeholders.put("xp", Long.toString(Math.max(0, xpGained)));
        placeholders.put("length-compact", Fmt.compactCm(caught.lengthCm()));
        placeholders.put("weight-compact", Fmt.compactKg(caught.weightKg()));
        placeholders.put("fish-key", fishKey(caught));
        placeholders.put("streak", Integer.toString(streak));
        placeholders.put("bonus", Integer.toString(bonus));

        Component actionBar;
        if (compact) {
            String compactKey = plugin.config().rodsInternalXp()
                    ? "catch-compact" : "catch-compact-no-xp";
            actionBar = plugin.messages().component(compactKey, placeholders);
        } else {
            plugin.messages().send(player, "catch", placeholders);
            plugin.messages().send(player, "catch-details", placeholders);
            actionBar = plugin.messages().component("catch-actionbar", placeholders);
        }
        if (collection.firstCatch()) {
            actionBar = actionBar.append(plugin.messages().component("catch-new-species", placeholders));
        }
        if (streak > 1) {
            actionBar = actionBar.append(plugin.messages().component("catch-streak-badge", placeholders));
        }
        player.sendActionBar(actionBar);

        plugin.sounds().play(player, UiSound.CATCH);
        if (caught.catchTier() == CatchTier.GREAT) {
            plugin.sounds().play(player, UiSound.GREAT);
        } else if (caught.catchTier() == CatchTier.OUTSTANDING) {
            plugin.sounds().play(player, UiSound.OUTSTANDING);
        }
        // Every fifth catch in a run raises the pling one step, so the streak
        // is audible before the player reads the badge.
        if (streak > 0 && streak % 5 == 0) {
            float pitch = Math.min(2.0f, 1.2f + 0.1f * Math.min(8, streak / 5));
            plugin.sounds().play(player, UiSound.GREAT, pitch);
        }

        World world = hookLocation.getWorld();
        if (world != null) {
            Location splash = hookLocation.clone().add(0, 0.25, 0);
            world.spawnParticle(Particle.SPLASH, splash, 14, 0.4, 0.3, 0.4, 0.0);
            world.spawnParticle(Particle.BUBBLE, splash, 8, 0.3, 0.2, 0.3, 0.0);
            if (caught.catchTier() == CatchTier.GREAT) {
                world.spawnParticle(Particle.CLOUD, player.getLocation().add(0, 1.0, 0),
                        6, 0.25, 0.25, 0.25, 0.01);
            } else if (caught.catchTier() == CatchTier.OUTSTANDING) {
                world.spawnParticle(Particle.FIREWORK, player.getLocation().add(0, 1.0, 0),
                        18, 0.4, 0.5, 0.4, 0.05);
            }
            if (caught.sizeTier() == SizeTier.HUGE || caught.sizeTier() == SizeTier.TROPHY) {
                world.spawnParticle(Particle.CRIT, player.getLocation().add(0, 1.0, 0),
                        caught.sizeTier() == SizeTier.TROPHY ? 20 : 10,
                        0.35, 0.45, 0.35, 0.05);
            }
            if (caught.legendary()) {
                world.spawnParticle(Particle.HEART, player.getLocation().add(0, 1.4, 0),
                        8, 0.35, 0.25, 0.35, 0.0);
            }
        }

        boolean titleShown = false;
        if (caught.legendary()) {
            plugin.messages().send(player, "legendary-catch", placeholders);
            showTitle(player, "title-legendary", "subtitle-legendary", placeholders);
            plugin.sounds().play(player, UiSound.RECORD);
            titleShown = true;
        } else if (update.newBiggest() && update.previousBiggest() != null) {
            Map<String, String> recordPlaceholders = new HashMap<>(placeholders);
            recordPlaceholders.put("previous", recordText(update.previousBiggest()));
            showTitle(player, "title-record-biggest", "subtitle-record-biggest", recordPlaceholders);
            if (!compact) {
                plugin.messages().send(player, "record-chat-biggest", recordPlaceholders);
            }
            plugin.sounds().play(player, UiSound.RECORD);
            titleShown = true;
        } else if (update.newSmallest() && update.previousSmallest() != null) {
            Map<String, String> recordPlaceholders = new HashMap<>(placeholders);
            recordPlaceholders.put("previous", recordText(update.previousSmallest()));
            showTitle(player, "title-record-smallest", "subtitle-record-smallest", recordPlaceholders);
            if (!compact) {
                plugin.messages().send(player, "record-chat-smallest", recordPlaceholders);
            }
            plugin.sounds().play(player, UiSound.SUCCESS);
            titleShown = true;
        } else if (collection.firstCatch()) {
            showTitle(player, "title-new-species", "subtitle-new-species", placeholders);
            titleShown = true;
        } else if (trophyTitleAllowed(rankUp, titleShown)
                && (caught.sizeTier() == SizeTier.TROPHY || caught.catchTier() == CatchTier.OUTSTANDING)) {
            // A rank-up owns the rare title slot on this catch; it is shown by
            // notifyCatchReward after this method returns.
            showTitle(player, "title-big", "subtitle-big", placeholders);
            plugin.sounds().play(player, UiSound.OUTSTANDING);
            titleShown = true;
        }

        if (isStreakMilestone(streak)) {
            long coins = Math.max(0L, plugin.config().streakMilestoneCoins());
            if (coins > 0) {
                stats.addCoins(coins);
                plugin.stats().markDirty();
            }
            Map<String, String> streakPlaceholders = new HashMap<>(placeholders);
            streakPlaceholders.put("coins", Fmt.coins(coins));
            streakPlaceholders.put("best", Integer.toString(update.bestStreak()));
            plugin.messages().send(player, "streak-milestone", streakPlaceholders);
            plugin.sounds().play(player, UiSound.RECORD);
        }

        return titleShown;
    }

    private static boolean isStreakMilestone(int streak) {
        return streak == 10 || streak == 25 || streak == 50;
    }

    /**
     * The trophy title is the lowest priority slot. A rank-up always wins it,
     * and a legendary, record or new-species title has already claimed it.
     */
    static boolean trophyTitleAllowed(boolean rankUp, boolean higherTitleShown) {
        return !rankUp && !higherTitleShown;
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

    /** Compact catch line key: NEMO/DORY for a legendary, otherwise the species. */
    static String fishKey(Catch caught) {
        return caught.special() == null ? caught.species().name() : caught.special().name();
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
            plugin.rods().reconcileCustomRod(player);
        }
    }

    private void denyEvent(PlayerFishEvent event, Player player) {
        event.setCancelled(true);
        event.setExpToDrop(0);
        if (event.getCaught() instanceof Item item) {
            item.remove();
        }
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
        return FishingConditions.isRainingAt(location);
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
        customHooks.remove(uuid);
        blockedNotified.remove(uuid);
        rodDeniedNotified.remove(uuid);
        mainHandActionTick.remove(uuid);
    }

    /** One Weight level adds 1% to the coin value of a junk catch. */
    double junkValueMultiplier(int weightLevel, int streakSteps) {
        int steps = Math.max(0, Math.min(streakSteps, plugin.config().streakMaxSteps()));
        return (1.0 + WEIGHT_JUNK_BONUS * Math.max(0, weightLevel))
                * (1.0 + plugin.config().streakCoinBonus() * steps);
    }

    /** Sneaking with Weight adds 1 junk-chance point per level. */
    double junkChanceBonus(int weightLevel, boolean sneaking) {
        return sneaking ? WEIGHT_SNEAK_JUNK_BONUS * Math.max(0, weightLevel) : 0;
    }
}
