package dev.openfish;

import dev.openfish.achievements.Achievement;
import dev.openfish.fishing.Bait;
import dev.openfish.fishing.Catch;
import dev.openfish.fishing.CatchRoller;
import dev.openfish.fishing.CatchTier;
import dev.openfish.fishing.FishSpecies;
import dev.openfish.fishing.SizeTier;
import dev.openfish.rod.RodRank;
import dev.openfish.spot.CreateRequest;
import dev.openfish.spot.Spot;
import dev.openfish.spot.SpotShape;
import dev.openfish.stats.PlayerStats;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.FishHookMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Abyssal Depths proved end to end on the real plugin: the level 100 to 200
 * XP path, the rank bands, abyssal bait locked in the rod menu and sold from
 * the rod menu, real fishing catches with abyssal bait, every abyssal species
 * in the table, the three new achievements, and the unlock message, boss-bar
 * flash and rod tooltip lines.
 */
class AbyssalEndToEndTest extends PluginTestBase {
    private static final int TOP = 101;

    private PlayerMock angler() {
        PlayerMock player = server.addPlayer("Angler");
        plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
        return player;
    }

    private PlayerStats statsOf(PlayerMock player) {
        return plugin.stats().getOrCreate(player.getUniqueId(), player.getName());
    }

    private ItemStack findRod(PlayerMock player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && plugin.rods().items().isCustomRod(item)) {
                return item;
            }
        }
        return null;
    }

    private String loreOf(ItemStack item) {
        List<Component> lore = item.lore();
        if (lore == null) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        for (Component line : lore) {
            text.append(PlainTextComponentSerializer.plainText().serialize(line)).append('\n');
        }
        return text.toString();
    }

    private String plainName(ItemStack item) {
        return item.getItemMeta() == null || item.getItemMeta().displayName() == null
                ? "" : PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());
    }

    private String drainMessages(PlayerMock player) {
        StringBuilder text = new StringBuilder();
        String message;
        while ((message = player.nextMessage()) != null) {
            text.append(ChatColor.stripColor(message)).append('\n');
        }
        return text.toString();
    }

    private void click(PlayerMock player, int slot) {
        InventoryView view = player.getOpenInventory();
        InventoryClickEvent event = new InventoryClickEvent(view,
                InventoryType.SlotType.CONTAINER, slot, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(event);
    }

    private Spot floodSpot(PlayerMock player) throws Exception {
        World world = player.getWorld();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                for (int y = TOP - 1; y <= TOP; y++) {
                    world.getBlockAt(x, y, z).setType(Material.WATER);
                }
            }
        }
        player.teleport(new Location(world, 1.5, TOP + 1, 1.5));
        return plugin.spots().create(player, new CreateRequest(null, SpotShape.FLOOD, "abyss")).spot();
    }

    /** MockBukkit throws for the open-water flag; OpenFish only uses it to bias a roll. */
    private static final class Hook extends FishHookMock {
        private Hook(ServerMock server) {
            super(server, UUID.randomUUID());
        }

        @Override
        public boolean isInOpenWater() {
            return false;
        }
    }

    private PlayerFishEvent bite(PlayerMock player, World world) {
        FishHookMock hook = new Hook(server);
        hook.setLocation(new Location(world, 1.5, TOP + 0.5, 1.5));
        Item caught = world.dropItem(new Location(world, 1.5, TOP + 0.5, 1.5),
                new ItemStack(Material.COD));
        PlayerFishEvent event = new PlayerFishEvent(player, caught, hook, EquipmentSlot.HAND,
                PlayerFishEvent.State.CAUGHT_FISH);
        server.getPluginManager().callEvent(event);
        return event;
    }

    private FishSpecies caughtSpecies(PlayerFishEvent event) {
        if (!(event.getCaught() instanceof Item item)) {
            return null;
        }
        return plugin.fishItems().species(item.getItemStack());
    }

    private Catch catchOf(FishSpecies species) {
        return new Catch(species,
                species.minKg() + 0.5 * (species.maxKg() - species.minKg()),
                species.minCm() + 0.5 * (species.maxCm() - species.minCm()),
                SizeTier.AVERAGE, CatchTier.GOOD, "test", "Test Spot", 50,
                System.currentTimeMillis());
    }

    @Test
    void aLevelOneHundredPlayerAdvancesToTwoHundredThroughNormalXp() {
        plugin.getConfig().set("rods.max-level", 200);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(100));
        assertTrue(plugin.rods().giveCustomRod(player));
        assertEquals(100, plugin.rods().getRodLevel(player));

        List<Integer> rankChanges = new ArrayList<>();
        for (int level = 100; level < 200; level++) {
            long need = plugin.rods().xpForLevel(level + 1) - stats.xp();
            assertTrue(need > 0, "level " + (level + 1) + " needs more XP than level " + level);
            long coinsBefore = stats.coins();
            RodRank before = RodRank.forLevel(level, 200);

            plugin.rods().addFishingXp(player, need);

            assertEquals(level + 1, plugin.rods().getRodLevel(player),
                    "normal XP must advance level " + level + " -> " + (level + 1));
            RodRank after = RodRank.forLevel(level + 1, 200);
            if (after != before) {
                rankChanges.add(level + 1);
                assertEquals(coinsBefore + 150L, stats.coins(),
                        "the rank-up to " + after + " at level " + (level + 1)
                                + " has to pay the rank reward");
            } else {
                assertEquals(coinsBefore, stats.coins(),
                        "level " + (level + 1) + " must not pay a rank reward");
            }
        }

        assertEquals(200, plugin.rods().getRodLevel(player));
        assertEquals(List.of(101, 126, 151, 176), rankChanges,
                "the four abyssal ranks have to start at those levels");
        assertEquals(600, stats.coins(), "four rank-ups at 150 coins each");
        assertEquals(200, plugin.rods().getCustomRod(player).level());
        ItemStack rod = findRod(player);
        assertNotNull(rod);
        assertEquals(200, plugin.rods().items().level(rod),
                "the rod item has to follow every level up to 200");

        // The cap is the configured maximum: more XP, buying and raw config cannot pass it.
        plugin.rods().addFishingXp(player, 10_000_000L);
        assertEquals(200, plugin.rods().getRodLevel(player), "XP past level 200 must not level up");
        assertEquals(0, plugin.rods().getNextRodLevelCost(player), "a maxed rod has no next cost");
        assertFalse(plugin.rods().buyRodLevel(player), "a maxed rod cannot buy a level");
        plugin.getConfig().set("rods.max-level", 500);
        assertEquals(200, plugin.rods().maxLevel(), "rods.max-level has to clamp at 200");
    }

    @Test
    void theRankBandsAreExactFromOneToTwoHundred() {
        assertEquals(10, RodRank.values().length);
        for (int level = 1; level <= 100; level++) {
            RodRank rank = RodRank.forLevel(level, 200);
            assertEquals(RodRank.forLevel(level, 100), rank,
                    "level " + level + " has to keep its regular-track rank");
            assertTrue(rank.ordinal() < RodRank.ADMIRAL.ordinal(),
                    "level " + level + " must not use an abyssal rank");
        }
        for (int level = 101; level <= 200; level++) {
            RodRank expected = switch ((level - 101) * 4 / 100) {
                case 0 -> RodRank.ADMIRAL;
                case 1 -> RodRank.CORSAIR;
                case 2 -> RodRank.LEVIATHAN;
                default -> RodRank.TITAN;
            };
            assertEquals(expected, RodRank.forLevel(level, 200),
                    "level " + level + " has to resolve to " + expected);
        }
        assertEquals("Admiral", RodRank.ADMIRAL.displayName());
        assertEquals("Corsair", RodRank.CORSAIR.displayName());
        assertEquals("Leviathan", RodRank.LEVIATHAN.displayName());
        assertEquals("Titan", RodRank.TITAN.displayName());
        assertEquals(RodRank.TITAN, RodRank.forLevel(200, 200), "Titan is the top rank");
        assertEquals(RodRank.LEGEND, RodRank.forLevel(100, 100), "the default 100 cap keeps Legend");
    }

    @Test
    void theRodMenuLocksAbyssalBaitBelowTheUnlockAndSellsItAtOneHundred() {
        plugin.getConfig().set("rods.max-level", 200);
        plugin.getConfig().set("gui.click-cooldown", 0);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setBaitLevel(5);
        plugin.rods().addCoins(player, 1_000);
        assertTrue(plugin.rods().giveCustomRod(player));

        plugin.gui().openRod(player);
        ItemStack button = player.getOpenInventory().getTopInventory().getItem(23);
        assertNotNull(button);
        assertEquals(Material.SLIME_BALL, button.getType());
        assertTrue(plainName(button).contains("Bait » 5/8"), plainName(button));
        String lockedLore = loreOf(button);
        assertTrue(lockedLore.contains("Abyssal bait unlocks at level 100."), lockedLore);
        assertTrue(lockedLore.contains("Your level: 1"), lockedLore);
        assertTrue(lockedLore.contains("Now catches: tiers 1-10"), lockedLore);
        assertFalse(button.getItemMeta().hasEnchantmentGlintOverride(),
                "locked bait must not look clickable");

        drainMessages(player);
        click(player, 23);
        assertEquals(5, stats.baitLevel(), "a locked bait button must not upgrade");
        assertEquals(1_000, stats.coins(), "a locked bait button must not take coins");
        String refusal = drainMessages(player);
        assertTrue(refusal.contains("Abyssal bait unlocks at fishing level 100"), refusal);
        assertTrue(refusal.contains("you are level 1"), refusal);

        // At level 100 the same button shows the first abyssal upgrade and sells it.
        stats.setXp(plugin.rods().xpForLevel(100));
        plugin.gui().openRod(player);
        button = player.getOpenInventory().getTopInventory().getItem(23);
        String openLore = loreOf(button);
        assertTrue(openLore.contains("Next: tiers 1-12"), openLore);
        assertTrue(openLore.contains("Cost: 400 coins"), openLore);
        assertFalse(openLore.contains("Abyssal bait unlocks at level"), openLore);
        assertTrue(button.getItemMeta().hasEnchantmentGlintOverride(),
                "unlocked bait has to look clickable");
        assertEquals(Boolean.TRUE, button.getItemMeta().getEnchantmentGlintOverride());

        click(player, 23);
        assertEquals(6, stats.baitLevel(), "clicking bait at level 100 has to buy level 6");
        assertEquals(600, stats.coins(), "bait 6 costs 400 coins");

        // The reopened menu now shows the abyssal marker and the next abyssal tier.
        button = player.getOpenInventory().getTopInventory().getItem(23);
        String abyssalLore = loreOf(button);
        assertTrue(plainName(button).contains("Bait » 6/8"), plainName(button));
        assertTrue(abyssalLore.contains("Bait: 6/8 (abyssal)"), abyssalLore);
        assertTrue(abyssalLore.contains("Now catches: tiers 1-12"), abyssalLore);
        assertTrue(abyssalLore.contains("Next: tiers 1-14"), abyssalLore);
        assertTrue(abyssalLore.contains("Cost: 650 coins"), abyssalLore);
    }

    @Test
    void abyssalBaitFollowsTheConfiguredUnlockLevel() {
        plugin.getConfig().set("rods.max-level", 200);
        plugin.getConfig().set("rods.abyssal-unlock-level", 120);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setBaitLevel(5);
        plugin.rods().addCoins(player, 1_000);
        assertTrue(plugin.rods().giveCustomRod(player));
        assertEquals(120, plugin.rods().abyssalUnlockLevel());

        stats.setXp(plugin.rods().xpForLevel(119));
        drainMessages(player);
        assertFalse(plugin.rods().upgradeBait(player), "bait 6 must stay locked at level 119");
        assertEquals(5, stats.baitLevel());
        assertEquals(1_000, stats.coins());
        String refusal = drainMessages(player);
        assertTrue(refusal.contains("level 120"), refusal);
        assertTrue(refusal.contains("you are level 119"), refusal);

        stats.setXp(plugin.rods().xpForLevel(120));
        assertTrue(plugin.rods().upgradeBait(player), "bait 6 opens at the configured level 120");
        assertEquals(6, stats.baitLevel());
        assertEquals(600, stats.coins());
    }

    @Test
    void realCatchesWithAbyssalBaitEarnXpAndUnlockIntoTheAbyss() throws Exception {
        plugin.getConfig().set("rods.max-level", 200);
        plugin.getConfig().set("fishing.junk-chance", 0.0);
        plugin.getConfig().set("fishing.legendary-chance", 0.0);
        PlayerMock player = angler();
        World world = player.getWorld();
        Spot spot = floodSpot(player);
        assertEquals(15, spot.level(), "a new spot has to be able to yield every tier");

        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(100));
        stats.setBaitLevel(5);
        assertTrue(plugin.rods().giveCustomRod(player));
        ItemStack rod = findRod(player);
        assertNotNull(rod);
        player.getInventory().setItemInMainHand(rod);

        long xpAtStart = stats.xp();
        for (int catchNumber = 0; catchNumber < 150; catchNumber++) {
            PlayerFishEvent event = bite(player, world);
            FishSpecies species = caughtSpecies(event);
            assertNotNull(species, "a bite inside the spot has to be an OpenFish catch");
            assertTrue(species.tier() <= 10,
                    "bait 5 must never hook an abyssal fish, got " + species + " tier " + species.tier());
        }
        assertTrue(stats.xp() > xpAtStart, "catches at level 100 have to earn XP");
        assertTrue(plugin.rods().getRodLevel(player) >= 100,
                "a level 100 player has to keep progressing normally");
        assertTrue(stats.totalFish() >= 150);
        assertFalse(stats.hasAchievement(Achievement.ABYSSAL_CATCH.id()),
                "regular bait must not unlock Into the Abyss");

        stats.setBaitLevel(8);
        long xpAtAbyssalBait = stats.xp();
        FishSpecies abyssal = null;
        for (int attempt = 0; attempt < 3_000 && abyssal == null; attempt++) {
            FishSpecies species = caughtSpecies(bite(player, world));
            assertNotNull(species);
            assertTrue(species.tier() <= 15, "bait 8 cannot hook above tier 15");
            if (species.tier() >= 11) {
                abyssal = species;
            }
        }
        assertNotNull(abyssal, "bait 8 inside a level 15 spot has to hook a tier 11-15 fish");
        assertTrue(stats.xp() > xpAtAbyssalBait, "the abyssal catch has to earn XP");
        assertTrue(stats.hasAchievement(Achievement.ABYSSAL_CATCH.id()),
                "the first real abyssal catch has to unlock Into the Abyss");
        assertNotNull(stats.speciesRecord(abyssal.name()),
                "the abyssal catch has to enter the collection log");
        assertEquals(abyssal.name(), stats.speciesRecord(abyssal.name()).speciesKey(),
                "the collection log has to store the caught abyssal species");
    }

    @Test
    void everyAbyssalSpeciesHasItsTierAndIsHookableWithTheMatchingBait() throws Exception {
        Map<FishSpecies, Integer> expected = new EnumMap<>(FishSpecies.class);
        expected.put(FishSpecies.VAMPIRE_SQUID, 11);
        expected.put(FishSpecies.BARRELEYE, 11);
        expected.put(FishSpecies.GIANT_ISOPOD, 12);
        expected.put(FishSpecies.FRILLED_SHARK, 12);
        expected.put(FishSpecies.GIANT_SQUID, 13);
        expected.put(FishSpecies.DUMBO_OCTOPUS, 13);
        expected.put(FishSpecies.COLOSSAL_SQUID, 14);
        expected.put(FishSpecies.SIXGILL_SHARK, 14);
        expected.put(FishSpecies.MEGALODON, 15);
        expected.put(FishSpecies.KRAKEN, 15);

        assertEquals(10, expected.size());
        assertEquals(10, FishSpecies.abyssalCount());
        for (FishSpecies species : FishSpecies.values()) {
            Integer tier = expected.get(species);
            if (tier == null) {
                assertFalse(species.abyssal(), () -> species + " must not be abyssal");
                assertTrue(species.regular(), () -> species + " must be regular");
                assertTrue(species.tier() <= 10, () -> species + " must stay in tiers 1-10");
            } else {
                assertEquals(tier.intValue(), species.tier(), () -> species + " has the wrong tier");
                assertTrue(species.abyssal(), () -> species + " must be abyssal");
                assertFalse(species.regular(), () -> species + " must not be regular");
            }
        }

        plugin.getConfig().set("fishing.legendary-chance", 0.0);
        PlayerMock player = angler();
        Spot spot = floodSpot(player);
        CatchRoller roller = new CatchRoller(plugin.config());

        for (int bait = 5; bait <= 8; bait++) {
            int cap = Bait.maxFishTier(bait);
            Set<FishSpecies> seen = EnumSet.noneOf(FishSpecies.class);
            for (int roll = 0; roll < 20_000; roll++) {
                Catch caught = roller.roll(null, false, false, spot, bait);
                assertTrue(caught.species().tier() <= cap,
                        "bait " + bait + " rolled " + caught.species() + " at tier "
                                + caught.species().tier() + " above its cap " + cap);
                seen.add(caught.species());
            }
            for (Map.Entry<FishSpecies, Integer> entry : expected.entrySet()) {
                if (entry.getValue() <= cap) {
                    assertTrue(seen.contains(entry.getKey()),
                            "bait " + bait + " (cap " + cap + ") has to be able to hook "
                                    + entry.getKey() + " at tier " + entry.getValue());
                } else {
                    assertFalse(seen.contains(entry.getKey()),
                            "bait " + bait + " (cap " + cap + ") must not hook "
                                    + entry.getKey() + " at tier " + entry.getValue());
                }
            }
            if (bait == 5) {
                for (FishSpecies species : expected.keySet()) {
                    assertFalse(seen.contains(species), "bait 5 must never hook " + species);
                }
            }
        }

        // A spot below a tier still caps the catch, even with maxed abyssal bait.
        plugin.spots().setLevel(spot, 10);
        for (int roll = 0; roll < 2_000; roll++) {
            Catch caught = roller.roll(null, false, false, spot, 8);
            assertTrue(caught.species().tier() <= 10,
                    "a level 10 spot must not yield an abyssal fish");
        }
    }

    @Test
    void theThreeAbyssalAchievementsFireAndAnnounceTheirNames() {
        plugin.getConfig().set("rods.max-level", 200);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(99));
        assertTrue(plugin.rods().giveCustomRod(player));
        drainMessages(player);

        plugin.rods().addFishingXp(player, plugin.rods().xpForLevel(100) - stats.xp());
        assertTrue(stats.hasAchievement(Achievement.ROD_LEVEL_100.id()),
                "reaching level 100 has to unlock Century Angler");
        String levelMessages = drainMessages(player);
        assertTrue(levelMessages.contains("Century Angler"), levelMessages);

        Catch first = catchOf(FishSpecies.KRAKEN);
        plugin.collection().record(player, first);
        plugin.achievements().checkCatch(player, first);
        assertTrue(stats.hasAchievement(Achievement.ABYSSAL_CATCH.id()),
                "the first abyssal catch has to unlock Into the Abyss");
        assertTrue(drainMessages(player).contains("Into the Abyss"));

        String lastMessages = "";
        for (FishSpecies species : FishSpecies.values()) {
            if (!species.abyssal() || species == FishSpecies.KRAKEN) {
                continue;
            }
            Catch caught = catchOf(species);
            plugin.collection().record(player, caught);
            plugin.achievements().checkCatch(player, caught);
            lastMessages = drainMessages(player);
        }
        assertTrue(stats.hasAchievement(Achievement.ABYSSAL_MASTER.id()),
                "logging every abyssal species has to unlock Lord of the Abyss");
        assertTrue(lastMessages.contains("Lord of the Abyss"), lastMessages);
    }

    @Test
    void levelOneHundredRendersTheUnlockMessageFlashTooltipAndFirstAbyssalRank() {
        plugin.getConfig().set("rods.max-level", 200);
        PlayerMock player = angler();
        PlayerStats stats = statsOf(player);
        stats.setXp(plugin.rods().xpForLevel(99));
        assertTrue(plugin.rods().giveCustomRod(player));

        ItemStack at99 = findRod(player);
        assertNotNull(at99);
        String tooltip99 = loreOf(at99);
        assertTrue(tooltip99.contains("Level 99"), tooltip99);
        assertTrue(tooltip99.contains("Rank Legend"), tooltip99);
        assertTrue(tooltip99.contains("Next: Level 100 — abyssal bait"), tooltip99);

        drainMessages(player);
        plugin.rods().addFishingXp(player, plugin.rods().xpForLevel(100) - stats.xp());

        assertEquals(100, plugin.rods().getRodLevel(player));
        String messages = drainMessages(player);
        assertTrue(messages.contains("ABYSSAL DEPTHS UNLOCKED"), messages);
        assertTrue(messages.contains("/openfish gui"), messages);
        assertTrue(messages.contains("hook fish tiers 11-15"), messages);
        assertFalse(player.getBossBars().isEmpty(), "the level-up flash has to show the bar");
        BossBar flash = player.getBossBars().iterator().next();
        String flashName = PlainTextComponentSerializer.plainText().serialize(flash.name());
        assertTrue(flashName.contains("LEVEL 100!"), flashName);
        assertTrue(flashName.contains("abyssal bait unlocked"), flashName);

        ItemStack at100 = findRod(player);
        assertNotNull(at100);
        String tooltip100 = loreOf(at100);
        assertTrue(tooltip100.contains("Level 100"), tooltip100);
        assertTrue(tooltip100.contains("Rank Legend"), tooltip100);
        assertTrue(tooltip100.contains("Next: Level 101 — Admiral rank"), tooltip100);

        // One more level crosses into the first abyssal rank, with its message,
        // tooltip line, boss-bar colour and rank coins.
        long coinsBefore = stats.coins();
        drainMessages(player);
        plugin.rods().addFishingXp(player, plugin.rods().xpForLevel(101) - stats.xp());

        assertEquals(101, plugin.rods().getRodLevel(player));
        assertEquals(coinsBefore + 150L, stats.coins(), "Admiral has to pay the rank reward");
        String rankMessages = drainMessages(player);
        assertTrue(rankMessages.contains("Admiral"), rankMessages);
        ItemStack at101 = findRod(player);
        assertNotNull(at101);
        String tooltip101 = loreOf(at101);
        assertTrue(tooltip101.contains("Level 101"), tooltip101);
        assertTrue(tooltip101.contains("Rank Admiral"), tooltip101);
        BossBar rankFlash = player.getBossBars().iterator().next();
        String rankFlashName = PlainTextComponentSerializer.plainText().serialize(rankFlash.name());
        assertTrue(rankFlashName.contains("Admiral"), rankFlashName);
        assertTrue(rankFlashName.contains("LEVEL 101"), rankFlashName);
        assertEquals(BossBar.Color.BLUE, rankFlash.color(),
                "the boss bar has to take the Admiral rank colour");
    }
}
