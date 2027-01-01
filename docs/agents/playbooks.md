# Change playbooks

Use these checklists to avoid missing a touch point. Boundary: only
`src/main/java/dev/openfish/api/**` is public API; other packages are internal.

## Add or change a config setting

1. Add/update typed accessor (with clamp) in `config/OpenFishConfig.java`,
   registering name/default/min/max/description in `register()`.
2. Add the key with comments to `src/main/resources/config.yml` under the right
   section.
3. If an existing server's value meaning/default changes, add a migration in
   `config/ConfigMigrations.java` (match old stock value/marker, keep tuned
   values) and a test in `config/ConfigMigrationTest.java`.
4. Update `docs/docs/configuration.html`.
5. Read it through `plugin.config()` where used; add/extend tests covering the
   behaviour and clamping.
6. Remember `/openfish config` reads the registry in `OpenFishConfig`.

## Add or change a message

1. Add key to `messages:` in `config.yml` (MiniMessage, placeholders `<name>`).
2. Use `plugin.messages().send(player, "key", Map.of(...))` (chat) or
   `component`/`plain` as appropriate. Prefix is added automatically once for
   chat; do not embed `messages.prefix`.
3. If replacing stock wording, add migration logic (match distinctive old text,
   avoid overwriting edited copies) and test it.
4. Do not reintroduce gradient/rainbow tags for stock text: `Text.parse` flattens
   them anyway and stock visuals are flat Hypixel-style colours.

## Change rod progression / prestige / enchants

- Formulas and caps live in `rod/RodManager.java`; item rendering in
  `rod/CustomRodItemFactory.java`; ranks in `rod/RodRank.java`.
- Check impacts in `API.md`, `docs/docs/gameplay.html`,
  `docs/docs/configuration.html`, and tests under `src/test/java/dev/openfish/rod/`
  plus `PacingTest`, `Abyssal*Test`, `QuestManagerTest` (prestige bonus line).
- Rod tooltips include quest progress: `CustomRodItemFactory` uses stat-aware
  `QuestManager` methods.
- If lowering the curve makes stale rod items show a higher level,
  `reconcileRodLevel` handles it when `rods.auto-upgrade` is true.

## Change quests

- Generation/period logic, progress, payout and display scaling live in
  `quest/QuestManager.java`; command output in `command/OpenFishCommand.java`
  (`quests`), menu/rod tooltip display in `gui/GuiManager.java` and
  `rod/CustomRodItemFactory.java`.
- Preserve the snapshot rule in `trackCatch`: all quests from one catch use the
  level multipliers captured before payouts; completion message uses the
  pre-payout target/description; completed stays completed.
- Tests: `quest/QuestManagerTest`, `QuestCommandTest`, `QuestCatchTest`,
  `QuestPersistenceTest`.

## Change the outfit

- Enums: `OutfitColor` (10 colors), `OutfitTrim` (patterns), `OutfitMaterial`
  (materials, 600 coins each). Logic: `OutfitManager`, `OutfitItemFactory`.
- Player data: `PlayerStats` outfit fields + `StatsStore` columns/load/save/YAML.
  Bump `StatsStore.VERSION` and add migration/`OutfitMigrationTest` if stored
  shape changes.
- Menus/actions: `GuiManager#openOutfit*` and `GuiListener` action strings
  (`outfit-colors`, `outfit-trims`, `outfit-materials`, `outfit-store`,
  `outfit-material`, `outfit-buy-material`, etc.).
- Messages: `config.yml` `outfit-*` keys + `ConfigMigrations` cleanup/update.
- Tests: `outfit/OutfitTest`, `stats/OutfitMigrationTest`.

## Add a storage field / schema change

1. Add column to `CREATE TABLE` in `StatsStore` (or relevant store) using
   `Database.ddl` type placeholders.
2. Add `database.addColumn("table", "column", "SQL type DEFAULT ...")` for
   existing databases.
3. Update `readAll`/`writeAll` (and `toYaml`/legacy import if stats).
4. If existing data must be transformed, bump `StatsStore.VERSION`, compare
   stored version on load, migrate in memory, ensure `markSchemaCurrent` works,
   and add a migration test that builds an old DB or YAML.
5. Remember MySQL vs SQLite DDL differences: use placeholders, not raw SQL types.

## Add a command / GUI screen

- Commands: `command/OpenFishCommand.java` Brigadier tree + permissions in
  `plugin.yml`; help text and root suggestions live there. Update
  `docs/docs/commands.html` and `API.md` if player-facing contract changes.
- Menus: add `GuiType` value if new screen family; build in `GuiManager` with
  `GuiHolder`/`ItemBuilder`, dispatch action strings in `GuiListener`, keep
  inventory clicks cancelled. Add `gui/*Test` coverage.

## Add a fish / bait / spot / achievement

- Fish: `fishing/FishSpecies.java` (weight determines tier for regular fish;
  abyssal declare tier) and docs site species tables if present. Check
  `Bait` tier mapping.
- Achievements: `achievements/Achievement.java` + check logic in
  `AchievementManager`, menu rendering in `GuiManager#openAchievements`.
- Collection tiers map to species; `CollectionManager`.

## Touch the public API

1. Change `api/OpenFishApi.java`, `CustomRodView.java`, or events with full
   Javadoc (`@param`, `@return`, `@since`) and update `API.md`.
2. Bump `API_VERSION` only if an existing member breaks.
3. Implement in `RodManager` (or adapters) and cover with
   `api/OpenFishApiTest`. Update generated Javadoc under `docs/api/` by
   regenerating, never hand-edit.

## Finish any feature

- [ ] `mvn test` passes.
- [ ] If you touched SQL/packaging/API: `mvn verify` (Windows) passes.
- [ ] Update `README.md` / `API.md` / relevant `docs/docs/*.html` pages.
- [ ] Check config migration and `/openfish reload` path if config/messages
      changed.
- [ ] Add or update tests for happy path and edge cases (clamps, permissions,
      missing records, reload/migration, rollback).
