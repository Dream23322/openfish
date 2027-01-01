# Architecture

## Boot sequence (`OpenFishPlugin#onEnable`)

1. `saveDefaultConfig()`; `ConfigMigrations.apply(config)` runs **before**
   `options().copyDefaults(true)` and `saveConfig()`. Migrations need to see old
   values before defaults fill in new keys.
2. Construct `OpenFishConfig`, `Messages`, `Sounds`.
3. Log the storage backend (`new Database(this).describe()`).
4. Load `SpotManager`, then `StatsManager`, construct `AchievementManager` and
   `CollectionManager`.
5. Construct and load `QuestManager` before `RodManager`: a rod render reads the
   quest board for its tooltip. Construct `OutfitManager`, then `RodManager`
   (which also runs the one-time XP-curve migration), then start quest timers.
6. Construct feedback, item factories, `FishExpiry`, `LeaderboardManager`,
   `AutorodManager`, `ToxicWater`, `AutoFishDetector`, `AfkDetector`.
7. Construct `GuiManager`, register listeners (fishing, progression bars, GUI,
   autorod, rod, leaderboard, anticheat), register the Brigadier command tree
   and publish it immediately (`ensureRegistered()`).
8. Schedule async stats save every 5 minutes.

`onDisable()` hides boss bars, closes OpenFish menus, cancels tasks, unregisters
listeners, shuts down leaderboards and saves stats/spots synchronously. This is
what makes PlugManX reloads safe.

`reloadRuntimeConfig()` (`/openfish reload`) re-reads config, re-runs migrations
in memory without saving, copies defaults in memory, restarts timer-driven work
(autorod, leaderboards, feedback bar) and reloads quests + rod tooltips.

## Merchant/main managers

| Manager | Responsibility |
| --- | --- |
| `OpenFishConfig` | Typed accessors and registry for `/openfish config`; clamps ranges |
| `Messages` + `util.Text` | MiniMessage rendering with placeholders, prefixing, flattening |
| `Database` | SQLite/MySQL connection factory, write lock, schema DDL templating |
| `SpotManager` / `SpotStore` | Fishing volumes, spot levels/quality, YAML import legacy |
| `StatsManager` / `StatsStore` | In-memory `PlayerStats` map, dirty flag, async/sync SQL saves, YAML import/export |
| `RodManager` | Implements `OpenFishApi`; XP curve, levels, enchants, prestige, rod items, migrations |
| `QuestManager` | Deterministic board from UTC day/week period; per-player progress; level-scaled targets/rewards |
| `OutfitManager` | Prestige outfit unlock, colors, trim/material purchases and rendering |
| `CollectionManager` | Species discovery log, first-catch and tier rewards |
| `AchievementManager` | Idempotent achievement unlock checks |
| `ProgressionBarManager` | Per-player boss bar built from `ProgressionBarModel` |
| `LeaderboardManager` | `TextDisplay` leaderboards in SQL; per-viewer cycling |
| `AutorodManager` + `Combat` | Saved zones, combat window, auto rod handout, inventory cleanup |
| `AutoFishDetector`, `AfkDetector` | Timing/FK checks, alerts, optional punish commands |
| `GuiManager`, `GuiListener` | Menu construction and click/action routing |
| `OpenFishCommand` | All `/openfish` (alias `/of`) subcommands via Paper Brigadier |

## Main catch pipeline (`fishing/FishingListener`)

- Cast/reel events track timing for anticheat and detect catches.
- `CatchRoller` rolls species/junk/legendary, size (weight/length), catch tier
  (GREAT/OUTSTANDING), using spot level/quality, bait, rod enchants (Luck/Lure),
  weather, open water and kelp/seagrass.
- Catch updates `PlayerStats` (counts, records, streak, history, species log),
  rewards coins/XP through `RodManager`, advances quests, checks achievements,
  sends messages/titles/sounds/boss bar and builds fish/junk items.
- Junk is value-stamped PDC and sells itself when swept/right-clicked. Fish
  expire after `fishing.fish-lifetime-seconds`; dropped catches are picked up
  after `fishing.catch-pickup-seconds`.
- Eating a fish gives Regeneration only in autorod areas when configured.

## Storage model

`Database` opens a connection per operation. Reads run directly; writes take
one process-wide lock and a transaction. `database.ddl(template)` replaces
`{{id}}`, `{{text:n}}`, `{{big}}`, `{{long}}`, `{{suffix}}` for SQLite vs
MariaDB.

Store schemas:

- `spots` (SpotStore), `leaderboards` (LeaderboardManager)
- Stats: `players`, `player_records`, `catch_history`, `species_records`,
  `achievements`, `quest_progress` plus shared `meta` table
  (`stats_version`, `stats_imported`).

Legacy YAML (`stats.yml`, `spots.yml`, `leaderboards.yml`, `autorod.yml` for
zones) is still imported where supported; docs/comments in those stores define
exact behaviour.

`StatsStore.VERSION` is the stored data format version. Current pipeline:

- `loadedVersion()` records what was read; `markSchemaCurrent()` advances
  versions whose changes were applied in memory on load (currently 2 and 3), but
  leaves version 1 alone for the pending XP-curve migration.
- The XP-curve migration (`RodManager#migrateXpCurve`) checks version 1, writes
  a YAML backup, keeps 75% XP, and calls `markXpCurveMigrated()`.
- Version 4 split outfit styles into trim materials; `migrateLegacyOutfit`
  grants materials implied by old trim purchases and backfills the selected
  material.
- New columns must also be added to existing DBs using `database.addColumn`.

## Config & message migration

`ConfigMigrations` is pure (no plugin boot needed) and tested by
`ConfigMigrationTest` against the bundled `config.yml`. Migration style:

- Match old bundled values/markers, never overwrite server-edited text.
- Return human-readable notes logged on enable; idempotent on repeated runs.
- Runs before `copyDefaults`, and is called again on reload in memory.
- Stock message rewrites match distinctive old wording (after stripping legacy
  `&` colour codes where implemented); gradient headings are replaced exactly.

## UI and commands

- `GuiManager` builds every chest menu with `ItemBuilder` and `GuiHolder`
  carrying a `GuiType` + context string.
- `GuiListener` cancels clicks in OpenFish menus, checks click cooldown and
  dispatches on the item's action PDC tag (e.g. `outfit-materials`,
  `outfit-buy-material`, `rod-enchant`). `GuiType` defines screen families.
- The main menu/progression tree, quests, outfit editor/store, fishing log,
  achievements, stats, history, spot management and config editor all live here.
- `OpenFishCommand` registers a Paper Brigadier tree under `openfish` with alias
  `of`. Most subcommands call managers directly; player-level commands check
  permissions and `plugin.rods().hasRodAccess(player)`.
- `GuiActions` is the single action/chat-prompt router; chest clicks (`GuiListener`)
  and beta panel regions (`BetaUiManager`/`BetaUiSession`) both call it.
- `GuiManager#openX` routes through `BetaScreen` to `BetaUiManager#tryOpen` when
  `gui.beta-ui.enabled` is on, falling back to the classic chest builder.
- `beta/` renders a private world-space panel: `BetaScenes` builds pure `UiScene`
  models, `UiLayout` lays out canvas regions, `PanelFrame` maps canvas ↔ world,
  `PaperUiSurface` spawns TextDisplay/ItemDisplay/BlockDisplay/Mannequin entities
  (the mannequin stands on a solid pier pad; character animations are deferred).
  `BetaUiPackBuilder` generates the resource pack served by `BetaUiPackServer`
  (`auto`), with `url` and `off` modes. `TextMetrics` measures Inter text so every
  label lines up on the canvas; the pack font is rendered at 40px and aliased onto
  the item atlas. `BetaUiListener` handles clicks, sneak/world/quit cleanup and pack
  status. Defaults to off; disabled, unsupported (<1.21.9) and declined-pack paths
  fall back to chests.

## Public API

`api/OpenFishApi` is the supported surface, obtained from
`OpenFishPlugin#api()` (returns `RodManager`). `CustomRodView` is the immutable
read model. Events in `api.event`:

- `OpenFishXpGainEvent` — cancellable, amount mutable.
- `OpenFishRodUpgradeEvent` — cancellable; rollback semantics documented in
  `API.md` and Javadoc.
- `OpenFishCatchEvent` — fired after a fish is rolled and before recording,
  rewards or hand-off; cancellable, read-only catch details. Junk does not fire
  it; Multi-Hook and legendary fish do. Contest scoring and all catch stats run
  only after it is not cancelled.

Reads never create a stats record and return safe defaults. API calls must run
on the server thread. `rods.internal-xp: false` lets another plugin own XP while
OpenFish still persists records and rods.
