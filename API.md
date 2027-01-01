# OpenFish API

OpenFish exposes a small Bukkit API for custom fishing-rod progression. The plugin is available as `OpenFishPlugin`; obtain the API after it enables:

```java
OpenFishPlugin openFish = (OpenFishPlugin) Bukkit.getPluginManager().getPlugin("OpenFish");
OpenFishApi api = openFish.api();
```

The contract is versioned with `OpenFishApi.API_VERSION` (currently `1`). Every public method, record component and event is documented in the source and in the generated Javadoc; code against the interface, not the internal `RodManager` implementation.

## Threading and lifecycle

Call every API method from the server thread. The API touches player inventories, the synchronous Bukkit event bus and the server-thread stats store. From an asynchronous task, schedule the call with `Bukkit.getScheduler().runTask(plugin, ...)`.

Resolve the API after OpenFish is enabled and do not cache it across a PlugManX reload: the reloaded plugin uses a new classloader. Add `depend: [OpenFish]` (or `softdepend`) to your `plugin.yml` so the enable order is predictable.

Reads do not create a stats record. `getCustomRod(UUID)`, XP, level, coin and bait reads return safe defaults for a player who has never fished.

## External progression control

Set `rods.internal-xp: false` in `config.yml` when another plugin should own XP. OpenFish will no longer award XP from catches, but the API still updates the persisted player record and custom rod.

Useful methods:

```java
long xp = api.getFishingXp(player);
int level = api.getRodLevel(player);
int maxLevel = api.getMaxRodLevel();
CustomRodView rod = api.getCustomRod(player);
CustomRodView offlineRod = api.getCustomRod(player.getUniqueId());

api.addFishingXp(player, 50);       // fires OpenFishXpGainEvent
api.setFishingXp(player, 1250);    // direct external control
api.refreshCustomRod(player);       // re-render after setFishingXp when auto-upgrade is off
api.upgradeRod(player);             // apply a level change on demand
api.hasRodAccess(player);           // false while openfish.nofish blocks fishing
api.canUseRod(player, heldItem);    // owner + permission check for a specific item

long coins = api.getCoins(player);  // junk money
api.addCoins(player, 250);          // grant junk money
api.spendCoins(player, 100);        // false when the balance is too low
long nextLevel = api.getNextRodLevelCost(player); // 0 at the level cap
api.buyRodLevel(player);            // spend coins on one rod level

int bait = api.getBaitLevel(player);
long baitCost = api.getBaitUpgradeCost(player);    // 0 at max bait (level 8)
api.upgradeBait(player);            // spend coins on the next bait level
```

`buyRodLevel` grants the level as regular XP, so `OpenFishXpGainEvent` and
`OpenFishRodUpgradeEvent` still run. Coins and any partial XP are rolled back
when a listener cancels the XP event or reduces it below the next level, so a
blocked purchase is atomic. The level price follows `rods.level-cost-base` plus
`rods.level-cost-per-level` for every level above the first.

`rods.auto-upgrade: true` makes `setFishingXp` refresh or upgrade the held custom rod and fire `OpenFishRodUpgradeEvent` when the level increases. With `rods.auto-upgrade: false`, `setFishingXp` only changes stored XP and leaves the item alone; call `refreshCustomRod` or `upgradeRod` when your plugin wants to apply the change.

Custom rods are owner-bound and follow `openfish.nofish`: while it blocks a player's fishing (and they do not hold `openfish.nofish.bypass`), they cannot receive or use a rod. An anvil may apply a safe rename, but it cannot add or replace a custom rod's enchantments; enchanting tables and `/enchant` are denied for custom rods. Use the controlled API/commands for names, lore and enchant points.

`CustomRodView.xpForNextLevel` is the absolute XP threshold for the next level, not the remaining amount. Use `xpRemaining()` for the gap, `atMaxLevel()` for the cap and `enchantPointsAvailable()` for the unspent point pool. `enchantPoints()` includes the bonus points earned from prestiges. `prestige()` is the number of completed runs at the cap and `prestigeStars()` is its display string; a prestige resets stored XP, the four enchant levels and the coin balance, then pays `rods.prestige-reward-coins`, raises the threshold that `xpForNextLevel` returns, adds enchant points and raises the effective enchant level cap.

## Javadoc

Generate the reference for the supported packages:

```
mvn javadoc:javadoc -Dsubpackages=dev.openfish.api
```

The HTML lands in `target/reports/apidocs/index.html`. The project website also
publishes the generated reference alongside a developer guide.

## Events

The events live in `dev.openfish.api.event`:

- `OpenFishXpGainEvent` is cancellable and lets listeners change the XP amount before it is applied.
- `OpenFishRodUpgradeEvent` is cancellable. For an XP-driven upgrade (`addFishingXp` or `setFishingXp` with auto-upgrade), cancelling rejects the XP commit, so the stored level and item stay unchanged. For an explicit `upgradeRod` call the caller already owns the stored XP; cancelling rolls the stored level back to the item's current level and skips the item refresh.
- `OpenFishCatchEvent` fires after a fish is rolled and before it is recorded, rewarded or given to the player. It exposes species key/name, weight, length, spot, fish tier, size tier, catch rating, legendary flag and Multi-Hook flag. Cancelling removes the caught item and skips stats, rewards, quests, achievements and contest score. Junk does not fire this event; legendary finds and Multi-Hook fish do.

```java
@EventHandler
public void onXp(OpenFishXpGainEvent event) {
    event.setAmount(event.getAmount() * 2);
}
```

## Custom rod customization

The level requirements and permissions are configurable:

- `rods.lore-level` (default 5): `setCustomLore`
- `rods.name-level` (default 10): `setCustomName`
- `rods.max-enchant-level` (default 10, up to 50): base highest Lure, Luck of the Sea, Weight and Multi-Hook level a custom rod can reach before prestige bonuses
- `rods.enchant-point-every` (default 2): every N rod levels grants one point for `addRodEnchant("lure")`, `addRodEnchant("luck")`, `addRodEnchant("weight")` or, after prestige 1, `addRodEnchant("multi")`; a rod can earn three points per effective enchant level cap before prestige and four after Multi-Hook unlocks
- `rods.multi-hook-max-level` (default 20): highest Multi-Hook level; 0 disables it. Multi-Hook unlocks after prestige 1 and its effective cap is limited by the enchant cap
- `rods.multi-hook-chance-per-level` (default 0.05): chance for a second fish per Multi-Hook level; at 1.0 every catch brings two fish
- `rods.prestige-xp-step` (default 0.10) and `rods.prestige-xp-bonus` (default 0.25): per prestige, each level needs this much more XP while each catch pays this much more XP. At the defaults the catch bonus outpaces the curve, so each run is faster and stronger
- `rods.prestige-enchant-points` (default 5): bonus enchant points added to the pool for each prestige; the points are available right away and last through the run
- `rods.prestige-enchant-level` (default 2, up to 10): extra maximum level for each enchant per prestige, capped at 50, so the bonus points have room to be spent
- `rods.prestige-reward-coins` (default 10000): coins paid after a prestige clears the old coin balance
- a rod can never keep more enchant levels than the player's XP level and prestiges pay for, or more than the effective per-enchant cap. If the stored total is above the pool or one enchant is above the cap (after the XP curve cut, an API call that lowers XP, or a config change), the rod's Lure, Luck of the Sea, Weight and Multi-Hook are reset and the rod's whole pool is available again, with a chat notice. The check runs on login, on the periodic rod refresh, whenever a rod is used, and when a container is opened; a rod found in a container is re-rendered so its old tooltip disappears too
- the budget is always calculated from the stored XP that `getRodLevel` and `addRodEnchant` use, including with `rods.internal-xp: false`. An external plugin that drives progression through `setFishingXp` therefore gets the same repair when it lowers a level
- `weight` is an OpenFish enchantment stored in the player's stats (the rod item carries a copy for its tooltip): every level adds 1% to the coin value of junk, so junk sells for 1.1x at Weight 10 and 1.2x at Weight 20; while the player is sneaking it also adds 1 junk-chance point per level
- `rods.lure-rng-per-step` (default 0.0025): RNG tuning gained per Lure level per catch streak step, capped at 1.0 (`Lure level × streak × step`). At full tuning, species weights rise by 15% per tier above 1, catch tiers improve to 3% OUTSTANDING and 18% GREAT, legendary chance doubles, and junk chance drops by 25%. Lure level 0, streak 0, or a step of 0 turns tuning off, so all rolls use the base odds.
- Upgrading from an earlier release replaces the old level-up wording in `messages.rod-level-up` and `messages.rod-level-up-compact` with the bundled text, including a legacy `&`-coded copy in any colour; a message written without the old wording is kept. A stock `messages.prestige-ready` also gains the coin-reset warning and a stock `messages.prestige-done` gains the boost wording, while edited wording is kept. Untouched stock prestige settings (0.25 step, 0.10 bonus, 3 points, 1 enchant level, 5000 coins) move to the boosted defaults; tuned values are kept. Stock messages that still use a gradient heading move to flat Hypixel-style colours, and gradient, transition or rainbow tags in any rendered text are flattened to one colour
- `rods.max-level` (1-200), `rods.xp-per-level`, `rods.xp-step-per-level`, `rods.xp-per-kg`, `rods.quality-bonus` control progression; the gap to the next level starts at `rods.xp-per-level` and widens by `rods.xp-step-per-level` (default 75) at every level. Levels 101-200 use the four abyssal ranks (Admiral, Corsair, Leviathan, Titan).
- `rods.min-catch-xp` (default 2) is the lowest XP one fish pays. Each Luck of the Sea level on the active custom rod adds `rods.luck-min-xp-per-level` (default 0.5) to that floor; a normal rod does not get the custom-rod floor. The floor ignores streak and prestige bonuses, so normal catch XP scales faster and higher levels still take longer.
- `rods.abyssal-unlock-level` (default 100) is the rod level needed to buy abyssal bait (bait levels 6-8) for fish tiers 11-15; set it above `rods.max-level` to keep abyssal bait locked.
- Upgrading a server that used the old flat curve runs one migration: the stats are exported to `stats-before-xp-curve-<timestamp>.yml` first, every player keeps 75% of their stored XP, and each owned custom rod is re-rendered at the level the new curve grants, so a level 71 rod comes back at level 17 (with the defaults and `rods.max-level` at least 71; a server capped at 30 reports the highest player as level 30). The stored stats `version` in `openfish.db` records the migration, so a restart, `/openfish reload`, or a later stats-format bump never takes another 25%. The cut runs whenever OpenFish's stored XP drives progression; with `rods.internal-xp: false` another plugin owns XP and the migration is skipped. Rod item levels are only rewritten when `rods.auto-upgrade` is true, because that setting hands item progression to the external plugin.

Players spend enchant points, rename their rod and review progression in `/openfish gui`; the **Progression Tree** button opens a single menu with nodes for level progress, level unlocks, ranks, enchant points, fishing enchants, prestige, bait, abyssal depths and the Fishing Log. The old `/openfish rod enchant <lure|luck|weight|multi>` and `/openfish rod name <name>` commands still work. Multi-Hook is the fourth enchant and unlocks after the first prestige. `/openfish rod` and `/openfish rod claim` hand a player their custom rod; set `rods.claim-command: false` to turn that self-claim off, or `rods.claim-only-in-autorod: true` to allow it only inside a saved autorod area. With either off, rods come only from autorod zones, `/openfish rod give` and the API.

Names are restricted to plain letters, numbers, spaces, underscores, and dashes. MiniMessage/color codes and names that imitate expensive items are rejected. The same safe rendering is used for lore.

The API exposes the feature nodes through `featurePermission("name" | "lore" | "enchant")`; an unknown feature name throws `IllegalArgumentException`.

## Permissions

- `openfish.admin` (default op) - manage spots, configuration and autorod; the OpenFish GUI is available to every player
- `openfish.nofish` (default false) - blocks fishing and custom rod use when granted; nothing grants it by default
- `openfish.nofish.bypass` (default op) - fish and use custom rods even while `openfish.nofish` is granted; operators and wildcard holders receive this
- `openfish.alerts` (default op) - receive opt-in AutoFish/Cast and AutoFish/Reel alerts
- `openfish.rod.name`, `openfish.rod.lore`, `openfish.rod.enchant` (default true) - custom rod name, lore and enchant-point features; `openfish.nofish` gates the rod itself

A global wildcard grants restrictive nodes too, including `openfish.nofish`, but it also grants `openfish.nofish.bypass`, so `*` holders are not blocked. To block a wildcard holder deliberately, negate the bypass for that user or group:

```
/lp user <name> permission set openfish.nofish.bypass false
```

## Autorod integration

Autorod zones are selected with `/openfish autorod wand` and saved with `/openfish autorod` (or `/openfish autorod add`); each save adds a new zone. `/openfish autorod info` lists every zone with its number, `/openfish autorod remove <index>` deletes one zone, and `/openfish autorod clear` deletes all of them. The zones are persisted as an `areas` list in `autorod.yml`; a file from the earlier single-zone format still loads. When a player enters any zone without a fishing rod, OpenFish gives the player's current custom rod once they have been out of combat for `combat.out-of-combat-seconds`.

Only real combat restarts that window: damage from mobs, players, projectiles and explosions, and damage the player deals. Environmental damage (drowning, falling, cactus, lava, hunger) is ignored so a fisher in the water is never locked out of their rod, and the `spots.toxic-water` hazard never counts as combat. Set `autorod.prevent-damage: true` to cancel ordinary damage inside the area, but only for out-of-combat players who may receive a custom rod; a player who is still in combat, or who is blocked by `openfish.nofish`, still takes damage.

Leaving the area removes the player's OpenFish custom rod and OpenFish fish from their inventory. A full inventory never causes OpenFish to drop a rod; the player is notified and the rod can be requested again after space is available.

Eating a fish grants its Regeneration burst only inside a saved autorod area (`fishing.regen-only-in-autorod`, default `true`). Outside the area the fish still restores hunger, and with no area saved every fish keeps its Regeneration.

## Catch size

Every catch rolls a percentile inside its species' weight and length range.
Spot quality, Luck of the Sea, rain and open water bias that roll; tune them
with `sizes.quality-min`, `sizes.quality-max`, `sizes.luck-bonus` and
`sizes.rain-bonus`. Spot level (1-15) caps fish tiers, including the abyssal
tiers, alongside bait; legendary Nemo and Dory finds keep their own chance. Admins can edit spot level
and quality from the spot screen in the GUI. If the bobber's water column contains kelp (`KELP`,
`KELP_PLANT`) or seagrass (`SEAGRASS`, `TALL_SEAGRASS`) at or below the bobber,
the size-roll bias is multiplied by `1 + sizes.kelp-bonus` (default 0.20). The
search follows the column down through water and air and stops at the first
block that is neither; any number of plants still gives one flat bonus per
catch.

## Achievements and legendary finds

`/openfish achievements` (and the Achievements button in `/openfish gui`) opens
a persistent badge menu. Unlocks are stored in each player's `openfish.db` row
and are checked after catches, when a rod level or bait
upgrade finishes, when XP is set through the API, and when the menu opens. The
catalog covers the first catch, 10/100/1,000 fish, a Trophy catch, a 10-catch
streak, rod level 10, fully upgraded bait, the two legendary finds, rod level
100, the first abyssal catch and every abyssal species.

Every fish catch has `fishing.legendary-chance` (default `0.00001`, or 0.001%)
to become the legendary Nemo or Dory instead of a normal species. The two are
equally likely. The catch keeps the Clownfish or Blue Tang material and size
range, gets an OUTSTANDING rating and an enchantment glint, and unlocks Finding
Nemo or Finding Dory. The chance is per fish catch after the junk roll, not per
matching base species.

## Junk, coins and catch history

A catch can roll junk instead of a fish (`fishing.junk-chance`). Junk carries its
own coin value in its item data and sells itself the moment it leaves a player's
inventory: the inventory sweep clears it after `fishing.fish-lifetime-seconds`
and pays for it. Players can also right-click junk to sell it immediately, or use
the sell button in `/openfish gui`. Coins buy rod levels and bait.

## Fish tiers and bait

Every species has a rarity tier from 1 (everyday pond fish) to 15 (the abyssal
monsters). Regular species derive the tier from their spawn weight; the ten
abyssal species (tiers 11-15) declare theirs. A player's bait level gates which
tiers can be hooked: bait 1 catches tiers 1-2, each upgrade unlocks two more
tiers, and bait 5 reaches all ten regular tiers. Bait levels 6-8 are abyssal
bait: they unlock tiers 11-15 and need the rod to reach
`rods.abyssal-unlock-level` (100 by default). The upgrades cost 100, 150, 200,
250, 400, 650 and 900 junk coins; the bait button in `/openfish gui` buys them.
The fish item and the catch-details line show the caught species' tier.

Every catch is also added to a per-player history capped by
`stats.history-size`, which the GUI shows newest first.

## Leaderboards

`/openfish leaderboard create <best_streak|level|biggest|total>` places a
floating top-ten board above the block you are looking at. Boards are stored in
`openfish.db`, refreshed every `leaderboards.refresh-seconds`, and reuse the
`stats.leaderboard-size` entry count. `/openfish leaderboard list` lists them,
`remove` deletes the closest one and `clear` removes them all.

Each player can read a different ranking from the same board: looking at a board
within a few blocks and swinging (left-click) cycles that player through
`best streak`, `level`, `biggest` and `total`. The toggle is per player and per
board, it is not saved, and the board's configured type is still what everyone
else sees.

## Catch pickup

An OpenFish catch that is still on the ground after `fishing.catch-pickup-seconds` (default 3) is removed and added to the catcher's inventory. If the inventory is full the catch stays on the ground and the player receives an inventory-full action bar notice.

## Anticheat

Two checks run on completed cast/reel cycles inside a rolling window:

- `AutoFish/Cast` compares the recast delay (reel to next cast).
- `AutoFish/Reel` compares the cast-to-reel time.

Either check flags when at least `anticheat.min-catches` cycles (default 8) exist
in the window of at most `anticheat.sample-size` cycles (default 15) and every
sampled interval spans no more than `anticheat.tolerance-ticks` (default 3
ticks, 150 ms). Alerts go to players who hold `openfish.alerts` and enabled them
with `/openfish alerts`, and always to the console; `anticheat.alert-cooldown-seconds`
(default 300) spaces one player's alerts out. There is no separate server-wide
enable switch.

A manual reel less than 1.5 seconds after the cast is an early cancel (rod
spam) and never enters the sample window. An actual catch is always sampled,
however short the bite was, so a fast Lure bite still counts.

Each alert fills one segment of a strike bar and is styled as
`OPENFISH » <player> failed AutoFish (Cast) [|||||]`; hovering the check name
shows that check's standard deviation. The alert line itself is fixed in code —
the wording, check names, hover and bar cannot be configured — and it uses the
shared `messages.prefix` exactly once. A leftover `messages.anticheat-alert` key
is ignored, dropped in memory by `/openfish reload`, and removed from the file on
the next enable. When the bar fills
(`anticheat.strikes`, default 5) it resets and `anticheat.punish-command` runs
from the console with `%player%` replaced:

```yaml
anticheat:
  punishments: false
  punish-command: "ban %player% 3h Automated Fishing"
  afk-kicks-before-punish: 2
  afk-punish-command: "ban %player% 10m Automated Fishing"
```

Punishments are off by default: the bar still fills and the command that would
have run is logged instead. AFK kicks are counted the same way, and
`afk-punish-command` runs after `afk-kicks-before-punish` kicks (default 2).

## Reloading

OpenFish writes spots and stats when it disables, releases its listeners and scheduled tasks, and closes any OpenFish menu a player has open. Configuration changes and the autorod area are already written when they are made. Its commands are registered again when it enables. This makes it safe to reload with PlugManX:

```
/plugman reload OpenFish
```

Only the plugin instance is restarted; player data and spot definitions are preserved.
