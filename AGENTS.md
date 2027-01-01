# AGENTS.md — OpenFish guide for AI agents

OpenFish is a Paper 1.21 fishing plugin (Java 21, Maven) with custom rods, fishing
spots, quests, a prestige outfit, achievements, leaderboards and a supported
developer API. This file is the entry point; read the relevant deep dive before
changing code.

## Start here

- **Build:** `mvn package` (or `build.bat`) → `target/OpenFish-1.3.0.jar`
- **Unit/MockBukkit tests:** `mvn test` (389 tests, about a minute)
- **Packaged-jar + MariaDB integration tests:** `mvn verify` (Windows only while
  the bundled MariaDB binary is `mariaDB4j-db-winx64`)
- **API Javadoc:** `mvn javadoc:javadoc -Dsubpackages=dev.openfish.api` →
  `target/reports/apidocs/index.html`

Deep dives:

- [docs/agents/architecture.md](docs/agents/architecture.md) — bootstrap order,
  managers, fishing flow, storage and config pipeline.
- [docs/agents/systems.md](docs/agents/systems.md) — how each subsystem works
  and which classes own it.
- [docs/agents/playbooks.md](docs/agents/playbooks.md) — where to change things
  when adding a setting, message, command, GUI screen, storage field or feature.
- [docs/agents/testing.md](docs/agents/testing.md) — test patterns, migrations,
  packaging and repository conventions.

## Hard rules

1. **Server thread only.** Fishing, GUI, stats and API mutation paths run on
   the server thread. Async work is limited to stats saves and scheduled timer
   tasks wrapped in `TaskGuard`/`BukkitRunnable` patterns already in place.
2. **The public API is `dev.openfish.api` only.** `OpenFishApi`,
   `CustomRodView` and the two events are the versioned contract
   (`API_VERSION`). `RodManager` is the internal implementation. Add methods and
   Javadoc to the interface, keep `@since` accurate, and bump `API_VERSION` only
   for a breaking change to an existing member.
3. **Config migrations run before `copyDefaults`.** On enable and
   `/openfish reload`, `ConfigMigrations.apply(config)` runs first so migrations
   can see the old value. Never assume a new key is absent. `/openfish reload`
   does not save config (it must preserve the admin's comments/order).
   Every new setting needs: a typed accessor in `OpenFishConfig`, a default in
   `src/main/resources/config.yml`, and a row in `docs/docs/configuration.html`.
   If an existing config value changes meaning/default, add a migration and a
   test in `ConfigMigrationTest`.
4. **Storage goes through `Database`.** Every call opens its own connection; a
   global write lock serializes writes in a transaction. Use `Database.ddl(...)`
   placeholders so SQLite and MySQL/MariaDB both accept the SQL. New columns
   need `CREATE TABLE` + `database.addColumn(...)` + load/save + YAML import/export
   in `StatsStore`, and a `StatsStore.VERSION` bump with a migration test when
   existing rows must be transformed.
5. **Messages are MiniMessage in `config.yml`.** Render through
   `Messages`/`Text.parse`. `Text.flattenGradients` intentionally flattens
   gradient/transition/rainbow tags to a single colour, even from edited configs.
   The shared `messages.prefix` is added once per chat line. Avoid hardcoded
   player-facing strings; add a message key and defaults.
6. **Never edit generated `docs/api/**` by hand.** It is committed Javadoc
   output; regenerate from source when the public API changes. The hand-written
   site pages live in `docs/docs/*.html`, with assets in `docs/assets/`.
7. **Keep docs in sync with behaviour.** A gameplay/config change usually
   touches several of: `README.md`, `API.md`, `docs/docs/gameplay.html`,
   `docs/docs/configuration.html`, `docs/docs/commands.html`,
   `docs/docs/faq.html`, `docs/docs/index.html`. See the playbook checklist.
8. **Every behaviour change needs a regression test.** Tests boot the real
   plugin on MockBukkit via `PluginTestBase`; use the existing test class for
   the subsystem or add one next to it.

## Repository map

| Path | What lives there |
| --- | --- |
| `src/main/java/dev/openfish/OpenFishPlugin.java` | Entry point; wires managers, listeners, command and save task |
| `api/` | Public `OpenFishApi`, `CustomRodView`, events and package docs |
| `config/` | `OpenFishConfig` typed settings + `/openfish config` registry, `Messages`, `ConfigMigrations` |
| `db/` | Shared SQLite / MySQL-MariaDB `Database` wrapper and schema helpers |
| `stats/` | `PlayerStats` model, `StatsManager` dirty/save loop, `StatsStore` SQL + YAML export/import |
| `spot/` | Spot model, flood-fill/shape builder, persistence (`SpotStore`), toxic water |
| `fishing/` | Catch rolling (`CatchRoller`, `FishSpecies`, `Bait`), fishing listener, item factories, expiry |
| `rod/` | Custom rod progression/prestige/enchants (`RodManager`), item rendering, rank, listeners |
| `quest/` | Deterministic rotating daily/weekly contracts, level scaling and per-player rerolls |
| `contest/` | Optional admin-triggered timed fishing contest (`/openfish contest`) |
| `outfit/` | Prestige outfit colors, trim patterns (`OutfitTrim`), materials (`OutfitMaterial`), store/editor logic |
| `gui/` | Chest menus (`GuiManager`), action router (`GuiListener`), `GuiType`, `ItemBuilder` |
| `command/` | Brigadier command tree for `/openfish` and `/of` |
| `achievements/`, `collection/` | Achievement catalog/checks and species log / first-catch rewards |
| `autorod/` | Saved zones, combat timer, item cleanup, rod handout |
| `leaderboard/` | Floating `TextDisplay` top-ten boards stored in SQL |
| `anticheat/` | AutoFish cast/reel timing checks and AFK detection/punishments |
| `feedback/` | Boss-bar progression HUD and pure `ProgressionBarModel` |
| `util/` | Text/MiniMessage (`Text`), formatting (`Fmt`), permissions, sounds, files, task guard |
| `src/main/resources/` | `config.yml` defaults and `plugin.yml` (permissions, main class) |
| `src/test/java/dev/openfish/` | JUnit 5 + MockBukkit suite mirroring main packages; `PluginTestBase` boots the plugin |
| `docs/` | Published GitHub Pages site (`docs/docs/*.html`, assets, generated Javadoc) |

## Fast orientation

- Read `OpenFishPlugin#onEnable()` first. It shows manager construction/load
  order. **Quests load before rods** because rod tooltips render the quest board.
- `PlayerStats` is the single per-player record persisted in the `players` table
  plus child tables; most features mutate it through managers and call
  `plugin.stats().markDirty()`.
- `OpenFishCommand` owns all subcommands; player menus are opened by
  `GuiManager` and clicks are dispatched by `GuiListener` using action strings
  attached in `ItemBuilder`/item PDC.
- `RodManager` implements `OpenFishApi` and is the only place prestige, XP,
  enchants and rod items are calculated.
- `FishingListener` is the main catch pipeline; it calls `CatchRoller`, then
  updates stats, streak, XP/rod, quests, collection, achievements and feedback.
- Existing tests are the best specification of edge cases: check the matching
  `src/test/java/dev/openfish/<package>/` files before changing behavior.

## Platform notes

- The host shell in this workspace is Windows PowerShell 5: `;` separates
  commands (`&&` is not supported). Git may warn about LF→CRLF line endings;
  that is harmless. Keep files LF unless the file already uses CRLF.
- Maven is on PATH with a JDK 25 runtime targeting `--release 21`.
- Do not commit `target/`, `.idea/`, `.freebuff/` or IDE files (see `.gitignore`).
