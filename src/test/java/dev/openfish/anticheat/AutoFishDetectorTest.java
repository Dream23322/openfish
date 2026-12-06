package dev.openfish.anticheat;

import dev.openfish.PluginTestBase;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The two checks compare how tightly one timing repeats. A macro replays the
 * same recast or reel delay; a human drifts by more than three ticks.
 */
class AutoFishDetectorTest extends PluginTestBase {
    private final AtomicLong now = new AtomicLong(1_000_000L);

    private AutoFishDetector detector() {
        return new AutoFishDetector(plugin, now::get);
    }

    /** One completed catch cycle: cast, catch after reelMs, next cast after recastMs. */
    private void cycle(AutoFishDetector detector, Player player, long reelMs, long recastMs) {
        detector.recordCast(player);
        now.addAndGet(reelMs);
        detector.recordCatch(player);
        now.addAndGet(recastMs);
        detector.recordCast(player);
    }

    /** One completed manual reel, the cycle a player mashing the rod produces. */
    private void manualCycle(AutoFishDetector detector, Player player, long reelMs, long recastMs) {
        detector.recordCast(player);
        now.addAndGet(reelMs);
        detector.recordReel(player);
        now.addAndGet(recastMs);
        detector.recordCast(player);
    }

    @Test
    void identicalRecastDelaysFlagTheCastCheck() {
        PlayerMock player = server.addPlayer();
        AutoFishDetector detector = detector();
        long[] reels = {1200, 1900, 900, 2200, 1500, 1100, 2000, 1300};
        for (long reel : reels) {
            cycle(detector, player, reel, 3000);
        }

        AutoFishDetector.AlertRecord alert = detector.evaluate(player.getUniqueId()).lastAlert();

        assertNotNull(alert, "8 identical recasts must raise an alert");
        assertEquals("AutoFish (Cast)", alert.checks(),
                "the reels vary by more than 3 ticks, so only the cast check matches");
    }

    @Test
    void identicalReelTimesFlagTheReelCheck() {
        PlayerMock player = server.addPlayer();
        AutoFishDetector detector = detector();
        long[] recasts = {2000, 2600, 1800, 3000, 2200, 1700, 2800, 2100};
        for (long recast : recasts) {
            cycle(detector, player, 1500, recast);
        }

        AutoFishDetector.AlertRecord alert = detector.evaluate(player.getUniqueId()).lastAlert();

        assertNotNull(alert, "8 identical reels must raise an alert");
        assertEquals("AutoFish (Reel)", alert.checks(),
                "the recasts vary by more than 3 ticks, so only the reel check matches");
    }

    @Test
    void sevenSamplesAreNotEnough() {
        PlayerMock player = server.addPlayer();
        AutoFishDetector detector = detector();
        for (int i = 0; i < 7; i++) {
            cycle(detector, player, 1500, 3000);
        }

        assertEquals(AutoFishDetector.Verdict.NOT_ENOUGH_SAMPLES,
                detector.evaluate(player.getUniqueId()).verdict());
    }

    @Test
    void aSpreadOfThreeTicksStillFlags() {
        PlayerMock player = server.addPlayer();
        AutoFishDetector detector = detector();
        for (int i = 0; i < 8; i++) {
            cycle(detector, player, i % 2 == 0 ? 1500 : 1650, 3000);
        }

        AutoFishDetector.AlertRecord alert = detector.evaluate(player.getUniqueId()).lastAlert();

        assertNotNull(alert, "a 150ms spread is exactly the 3 tick window");
        assertTrue(alert.checks().contains("AutoFish (Reel)"), alert.checks());
    }

    @Test
    void aWiderSpreadDoesNotFlag() {
        PlayerMock player = server.addPlayer();
        AutoFishDetector detector = detector();
        for (int i = 0; i < 8; i++) {
            cycle(detector, player, i % 2 == 0 ? 1500 : 1700, 3000);
        }

        AutoFishDetector.AlertRecord alert = detector.evaluate(player.getUniqueId()).lastAlert();

        assertNotNull(alert, "the identical recasts still raise the cast check");
        assertEquals("AutoFish (Cast)", alert.checks(),
                "200ms is wider than the 3 tick window, so the reel check must not match");
    }

    @Test
    void anOptedInPlayerReceivesTheAlert() {
        PlayerMock player = server.addPlayer();
        player.addAttachment(plugin, "openfish.alerts", true);
        plugin.stats().getOrCreate(player.getUniqueId(), player.getName()).setAlertsEnabled(true);
        // A configured copy must not be used now that the line is fixed;
        // the migration would normally have deleted this key already.
        plugin.getConfig().set("messages.anticheat-alert",
                "CUSTOM-ALERT <player> <checks>");
        AutoFishDetector detector = detector();
        for (int i = 0; i < 8; i++) {
            cycle(detector, player, 1500, 3000);
        }

        String alert = null;
        for (int i = 0; i < 10 && alert == null; i++) {
            String next = player.nextMessage();
            if (next == null) {
                break;
            }
            if (next.contains("AutoFish (")) {
                alert = next;
            }
        }
        assertNotNull(alert, "the alert must reach an opted-in holder of openfish.alerts");
        String text = ChatColor.stripColor(alert);
        assertTrue(text.contains("OPENFISH »"), text);
        assertFalse(text.contains("OPENFISH » OPENFISH"),
                "the prefix is placed by the message and must not be added twice: " + text);
        assertTrue(text.contains("failed AutoFish (Cast) + AutoFish (Reel) [|||||]"), text);
        assertFalse(text.contains("CUSTOM-ALERT"),
                "the hardcoded alert must ignore a config copy: " + text);
        assertTrue(alert.contains("§x§3§8§b§d§f§8|"),
                "a filled segment must be openfish blue: " + alert);
        assertTrue(alert.contains("§8|"),
                "the empty segments must be dark grey: " + alert);
    }

    @Test
    void eachCheckReportsItsStandardDeviation() {
        PlayerMock player = server.addPlayer();
        AutoFishDetector detector = detector();
        long[] reels = {1500, 1600, 1500, 1600, 1500, 1600, 1500};
        for (long reel : reels) {
            cycle(detector, player, reel, 3000);
        }

        AutoFishDetector.Evaluation evaluation = detector.evaluate(player.getUniqueId());

        assertTrue(evaluation.reel().deviationMs() > 0, "the reels vary");
        assertEquals(0, evaluation.cast().deviationMs(), "the recasts do not");
        assertEquals("Std dev 0ms over 7 samples", evaluation.cast().hoverText(),
                "the alert hover reports the standard deviation");
    }

    @Test
    void theAlertCopyWrapsEachFlaggedCheckInItsHover() {
        // Seven samples are below the alert threshold, so the formatting is
        // checked on the flagged checks directly rather than through a send.
        AutoFishDetector.Check cast = new AutoFishDetector.Check(
                AutoFishDetector.CAST_CHECK, 7, 0, 13, 150, true);
        AutoFishDetector.Check reel = new AutoFishDetector.Check(
                AutoFishDetector.REEL_CHECK, 7, 100, 53, 150, true);
        AutoFishDetector.Evaluation evaluation = new AutoFishDetector.Evaluation(
                AutoFishDetector.Analysis.empty(), AutoFishDetector.Verdict.ALERT,
                7, 15, 150, 0L, null, cast, reel);

        String checks = evaluation.checksMiniMessage();

        assertTrue(checks.contains("hover:show_text:'Std dev 13ms over 7 samples'"), checks);
        assertTrue(checks.contains("hover:show_text:'Std dev 53ms over 7 samples'"), checks);
        assertTrue(checks.contains("<color:#38bdf8>AutoFish (Cast)</color>"), checks);
        assertTrue(checks.contains("<color:#38bdf8>AutoFish (Reel)</color>"), checks);
    }

    @Test
    void fillingTheBarRunsThePunishCommand() {
        PlayerMock player = server.addPlayer();
        List<String> runs = new ArrayList<>();
        server.getCommandMap().register("openfish", new RecordingCommand("openfish-test-punish", runs));
        plugin.getConfig().set("anticheat.punishments", true);
        plugin.getConfig().set("anticheat.punish-command",
                "openfish-test-punish %player% 3h Automated Fishing");
        AutoFishDetector detector = detector();

        for (int round = 0; round < 5; round++) {
            for (int i = 0; i < 8; i++) {
                cycle(detector, player, 1500, 3000);
            }
            assertEquals(round == 4 ? 0 : round + 1, detector.strikes(player.getUniqueId()),
                    "every alert fills one segment and a full bar resets");
            now.addAndGet(301_000L);
        }

        assertEquals(List.of(player.getName() + " 3h Automated Fishing"), runs);
    }

    @Test
    void aFullBarRunsNothingWhilePunishmentsAreOff() {
        PlayerMock player = server.addPlayer();
        List<String> runs = new ArrayList<>();
        server.getCommandMap().register("openfish", new RecordingCommand("openfish-test-off", runs));
        plugin.getConfig().set("anticheat.punish-command",
                "openfish-test-off %player% 3h Automated Fishing");
        AutoFishDetector detector = detector();

        for (int round = 0; round < 5; round++) {
            for (int i = 0; i < 8; i++) {
                cycle(detector, player, 1500, 3000);
            }
            now.addAndGet(301_000L);
        }

        assertTrue(runs.isEmpty(), "punishments are off by default");
        assertEquals(0, detector.strikes(player.getUniqueId()), "the bar still resets when it fills");
    }

    @Test
    void rapidRodSpamNeverBecomesACycle() {
        PlayerMock player = server.addPlayer();
        AutoFishDetector detector = detector();
        for (int i = 0; i < 20; i++) {
            manualCycle(detector, player, 200, 200);
        }

        AutoFishDetector.Evaluation evaluation = detector.evaluate(player.getUniqueId());

        assertEquals(0, evaluation.analysis().cycles(),
                "a cast reeled in before a bite is rod spam, not a fishing cycle");
        assertEquals(AutoFishDetector.Verdict.NOT_ENOUGH_SAMPLES, evaluation.verdict());
        assertNull(evaluation.lastAlert(), "spamming must not raise an AutoFish alert");
        assertEquals(0, detector.strikes(player.getUniqueId()), "spam must not fill the strike bar");
    }

    @Test
    void aSpamBurstDoesNotJoinTheRealSamples() {
        PlayerMock player = server.addPlayer();
        AutoFishDetector detector = detector();
        cycle(detector, player, 2500, 3000);
        for (int i = 0; i < 12; i++) {
            manualCycle(detector, player, 200, 200);
        }

        AutoFishDetector.Analysis analysis = detector.analyze(player.getUniqueId());

        assertEquals(1, analysis.cycles(), "the spam burst must not add samples");
        assertEquals(List.of(2500L), analysis.reelValues());
        assertEquals(List.of(3000L), analysis.recastValues());
    }

    @Test
    void onlyManualReelsUnderTheSpamCutoffAreIgnored() {
        PlayerMock player = server.addPlayer();
        AutoFishDetector detector = detector();
        manualCycle(detector, player, AutoFishDetector.MIN_MANUAL_REEL_MILLIS - 1L, 3000);
        assertEquals(0, detector.analyze(player.getUniqueId()).cycles(),
                "an early manual reel is rod spam");

        manualCycle(detector, player, AutoFishDetector.MIN_MANUAL_REEL_MILLIS, 3000);
        assertEquals(1, detector.analyze(player.getUniqueId()).cycles(),
                "a manual reel at the cutoff is kept as a possible fishing cycle");
    }

    @Test
    void aCatchIsNeverTreatedAsSpam() {
        PlayerMock player = server.addPlayer();
        AutoFishDetector detector = detector();
        cycle(detector, player, 900, 3000);

        AutoFishDetector.Analysis analysis = detector.analyze(player.getUniqueId());

        assertEquals(1, analysis.cycles(), "a catch is a fishing cycle however fast the bite was");
        assertEquals(List.of(900L), analysis.reelValues());
    }

    @Test
    void theFishingListenerIgnoresSpamAndRecordsAnEarlyCatch() {
        PlayerMock player = server.addPlayer();
        player.getInventory().setItemInMainHand(new ItemStack(Material.FISHING_ROD));
        World world = player.getWorld();
        FishHook hook = world.spawn(player.getLocation(), FishHook.class);

        for (int i = 0; i < 10; i++) {
            fireFish(player, hook, PlayerFishEvent.State.FISHING);
            fireFish(player, hook, PlayerFishEvent.State.REEL_IN);
        }
        assertEquals(0, plugin.autoFish().analyze(player.getUniqueId()).cycles(),
                "the listener must not turn rod spam into samples");

        // The real listener path: a catch is recorded even when it arrives
        // faster than the manual cutoff that drops spam.
        fireFish(player, hook, PlayerFishEvent.State.FISHING);
        fireFish(player, hook, PlayerFishEvent.State.CAUGHT_FISH);
        fireFish(player, hook, PlayerFishEvent.State.FISHING);
        assertEquals(1, plugin.autoFish().analyze(player.getUniqueId()).cycles(),
                "a catch is sampled even when it beats the manual cutoff");
    }

    private void fireFish(PlayerMock player, FishHook hook, PlayerFishEvent.State state) {
        server.getPluginManager().callEvent(
                new PlayerFishEvent(player, null, hook, EquipmentSlot.HAND, state));
    }
}
