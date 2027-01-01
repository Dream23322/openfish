# Subsystem reference

Short map of ownership and invariants. When details matter, read the class
Javadoc and its tests — they are kept current with the code.

## Rods and progression (`rod/`)

- `RodManager` owns XP curve, levels 1–200 (ranks via `RodRank`), level caps,
  bait gates, enchant points/caps, prestige, custom name/lore, rod items and
  all `OpenFishApi` methods.
- XP needed per level starts at `rods.xp-per-level` and widens by
  `rods.xp-step-per-level`. Prestige multiplies both the curve per level
  (`rods.prestige-xp-step`, default 0.10) and catch XP
  (`rods.prestige-xp-bonus`, default 0.25), plus grants bonus enchant points
  (`rods.prestige-enchant-points`, default 5), raises effective enchant cap
  (`rods.prestige-enchant-level`, default 2), and pays `rods.prestige-reward-coins`
  (default 10000) after clearing coins. Defaults are intentionally tuned so the
  catch bonus outpaces the longer curve.
- `reconcileRodLevel` re-renders owned rods whenever their item level differs
  from the level stored XP grants (in either direction) when `rods.auto-upgrade`
  is on.
- Four enchants: Lure, Luck of the Sea, Weight and Multi-Hook (unlocks after
  prestige 1). Enchant budget is validated against stored XP and prestige; excess
  enchants are repaired/reset (`repairExcessEnchants`).
- Bait levels 1–8: 1–5 cover regular tiers 1–10 (two tiers per level); 6–8 are
  abyssal bait for tiers 11–15, gated by `rods.abyssal-unlock-level` (100).
- `CustomRodItemFactory` renders rod items from `CustomRodView`; ownership is in
  PDC and enforced in listeners/API.
- `RodManager#load()` also runs the one-time XP-curve migration for stored
  version 1.

## Fishing and catches (`fishing/`)

- `FishSpecies`: definitions, spawn weights, size ranges, tiers (1–15 including
  abyssal species); `SpecialFish` covers legendary Nemo/Dory; `Bait` maps bait
  to tiers.
- `CatchRoller`: percentile size roll biased by quality, Luck, rain, open water,
  kelp/seagrass and cold biomes; species rarity nudged by night, depth and warm
  biomes (`FishingConditions`, `fishing.night-rare-bonus`, `depth-rare-bonus`,
  `warm-rare-bonus`, `cold-size-bonus`); catch rating tiers; Lure tuning from
  streak/lure level; junk rolls; legendary chance. `FishingListener` fires the
  public `OpenFishCatchEvent` after rolling and records the contest score only
  when it is not cancelled.
- `FishingListener`: all Bukkit event handling for casting/reeling, catch
  delivery, item expiration/pickup, junk selling, fish eating, GUI item guards.
  `/openfish spot [name]` prints spot level/quality and live conditions.
- `FishItemFactory` / `JunkItemFactory`: build PDC-tagged items.
  `fishing.keep-trophy-catches: true` makes `FishExpiry` skip Trophy-sized and
  legendary fish via `FishItemFactory#isKeepsake`.
- `CatchRecord`, `SpeciesRecord`, `PlayerStats` hold history/records/species.

## Quests (`quest/`)

- Deterministic daily/weekly boards derive from UTC epoch date/week; quest id
  includes the period. Stored per player in `PlayerStats` / `quest_progress`.
- Targets and rewards scale by rod level for each player:
  `quests.target-scale-per-level` (default 0.025) and
  `quests.reward-scale-per-level` (default 0.05). Tier and weight thresholds
  stay fixed.
- `QuestManager.trackCatch` snapshots both multipliers once at the start of a
  catch so all quests completed by that catch use the same level, and the
  completion message/target uses the pre-payout description even if quest XP
  levels the player up. A completed quest stays completed at the new target.
- Quest types: fish count, tier, weight, streak, specific common species and
  GREAT-or-better rating. `/openfish quests reroll` replaces one unfinished
  daily quest per player (`quests.daily-rerolls`, default 1) with a deterministic
  alternate; the marker lives in the player's quest map under `reroll:d<period>`
  and is retained by `prune`. Use `active(stats)` for player-specific boards.
- `progressCount` caps display progress at the current target and shows full
  when completed; `description`, `target`, `rewardCoins`, `rewardXp` each have
  stat-aware overloads. The no-stats overloads return level-1 base values.

## Prestige outfit (`outfit/`)

- Unlocks at prestige 1 (four leather pieces). Every prestige unlocks one color
  from `OutfitColor` (10 colors, index `prestige - 1`) and announces it.
- `OutfitTrim`: 12 vanilla trim patterns, 600 coins each.
- `OutfitMaterial`: 11 vanilla trim materials, 600 coins each.
- Keeping a trim and material are separate purchases; armor shows a trim only
  when both are selected. `OutfitItemFactory` renders color/name/lore/trim.
- `OutfitTrim.legacyMaterial()` preserves pre-v4 value mapping for
  `StatsStore` migration only.
- `OutfitManager` handles buying/selecting, `GuiManager` builds the outfit
  editor/store/menus, `GuiListener` dispatches `outfit-*` actions.
- Per-player fields on `PlayerStats`: `outfitColor`, `outfitTrim`,
  `outfitMaterial`, `ownedTrims`, `ownedMaterials`.

## Spots (`spot/`)

- `SpotBuilder` flood-fills water or builds radius/shape volumes, enforcing
  `maxVolume`/config bounds; `Spot` stores level (caps fish tiers alongside
  bait) and quality (biases size roll), enabled state and cells.
- `SpotManager` commands/lookup/persistence; `SpotStore` SQL or legacy YAML
  import. `ToxicWater` applies hazard inside toxic spots.
- Admins edit level/quality from the spot GUI screen (`GuiListener` chat input).

## Autorod (`autorod/`)

- Zones saved as `areas` in `autorod.yml` (legacy single-zone supported).
- `Combat` timestamps only real combat damage; environmental damage and toxic
  water do not count. After `combat.out-of-combat-seconds` out of combat,
  `AutorodManager` gives the player's custom rod in a zone.
- Leaving a zone strips OpenFish rods/fish from inventory; full inventory never
  drops items. `fishing.regen-only-in-autorod` gates fish Regeneration.

## Achievements & collection (`achievements/`, `collection/`)

- `Achievement` enum catalog; `AchievementManager.check` idempotent, called on
  catches, upgrades/API XP changes, and when opening the menu.
- `CollectionManager.record` updates species records/bests, pays first-catch,
  tier-completion and per-species size record coins, respects
  `collection.enabled`. `SizeMilestone` (Large/Huge/Trophy) IDs are stored in
  the unlocked-achievement set as `size:<SPECIES>:<MILESTONE>` so no schema
  migration is needed; `collection.size-milestone-coins` scales x1/x2/x4 and a
  larger catch unlocks skipped lower milestones.

## Leaderboards (`leaderboard/`)

- `LeaderboardManager` stores boards in SQL, renders a `TextDisplay` entity per
  board plus per-viewer copies for cycling types on left-click; refreshed on
  timer (`leaderboards.refresh-seconds`), entries `stats.leaderboard-size`.
- Types: best streak, level, biggest, total (`LeaderboardType`).

## Fishing contest (`contest/`)

- `ContestManager` is an optional admin-run, in-memory timed contest:
  `/openfish contest [status|start [seconds]|stop]`. It counts fish catches
  (including Multi-Hook, not junk), shows top three standings, breaks ties by
  total weight, and pays `contest.reward-coins` + `contest.reward-xp` to the
  winner if online. `contest.enabled` gates it; `shutdown()` cancels the timer
  on disable.

## Anticheat (`anticheat/`)

- `AutoFishDetector`: rolling window of cast/reel cycles; flags thin timing
  variance; alerts go to console and opted-in `openfish.alerts` players; strike
  bar; optional `punish-command` after `anticheat.strikes`.
- `AfkDetector`: counts kicks, optional `afk-punish-command`.
- The alert line is fixed in code (not configurable); retired
  `messages.anticheat-alert` is removed by migration.

## Feedback (`feedback/`)

- `ProgressionBarModel` pure calculations; `ProgressionBarManager` draws a boss
  bar per player, disables rendering safely if unsupported.

## Text, sounds, formatting (`util/`)

- `Text.parse` wraps MiniMessage and removes italics; `Text.flattenGradients`
  collapses `gradient`/`transition` to first colour and `rainbow` to gold.
- `Messages` loads `messages.*` keys, substitutes `<placeholder>` strings and
  adds shared prefix for chat.
- `Fmt` formats coins/numbers/weights; `Perms` defines/checks permission nodes;
  `Sounds`/`UiSound` play feedback.

## Beta in-world UI (`beta/`)

- Opt-in via `gui.beta-ui.enabled` (default `false`). Every `GuiManager#openX` calls
  `GuiManager#route`: when enabled and Paper 1.21.9+ is detected, `BetaUiManager`
  opens a per-player private panel (`UiSurface`/`PaperUiSurface`) 3 blocks in front
  of the player; otherwise the chest inventory opens.
- Screens are pure `UiScene` records built by `BetaScenes` (cards/rows, tabs, profile,
  buttons, footer); `UiLayout` produces clickable `Region`s and `PanelFrame` does
  canvas↔world and eye-ray hit testing. Hovering updates the footer/highlight, left
  or right click calls `GuiActions`.
- `PaperUiSurface` spawns non-persistent, hidden-by-default `TextDisplay`,
  `ItemDisplay`, `BlockDisplay` and `Mannequin` entities shown only to the viewer.
  The mannequin mirrors equipped armor (including the fishing outfit) and main-hand
  rod and stands on a solid dark-prismarine pier pad; character animations are
  intentionally deferred to a later pass. Typography uses the bundled Inter face at
  40px (`font/ui.json`, cap-height calibrated in `PaperUiSurface`), measured with
  `TextMetrics` so text centres/anchors accurately and fits each card.
- Resource pack: `BetaUiPackBuilder` zips bundled Inter TTF + generated Java2D
  textures/models; `auto` serves it over JDK `HttpServer` on `gui.beta-ui.pack-port`
  using the client's virtual host, `url` uses `resource-pack-url`, `off` uses a
  vanilla-only renderer. Pack status failures/declines open the chest fallback.
- Lifecycle: one 1-tick task while panels are open (20 ticks/s, stops when no
  sessions), cleanup on sneak, walk beyond `gui.beta-ui.max-distance`, world change,
  damage, quit, disable and `/openfish reload`; `BetaUiListener` handles input and
  `PlayerResourcePackStatusEvent`.
- Tests: `beta/BetaUiGeometryTest` (frame basis + generated pack layout),
  `beta/BetaUiLayoutTest` (pure layout/hit/raycast), `beta/BetaUiCoreTest`
  (routing/fallback/shared actions on MockBukkit).

## Config sections (`src/main/resources/config.yml`)

`database`, `combat`, `fishing`, `sizes`, `spots`, `gui`, `stats`,
`leaderboards`, `sounds`, `anticheat`, `autorod`, `rods`, `outfit`, `feedback`,
`collection`, `quests`, `messages`. Typed accessors and clamps live in
`OpenFishConfig`; `/openfish config` exposes registered keys with validation.
