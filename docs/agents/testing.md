# Testing, build and repo conventions

## Commands

| Goal | Command |
| --- | --- |
| Build shaded jar | `mvn package` → `target/OpenFish-1.3.0.jar` |
| Windows helper | `build.bat [extra maven args]` |
| Unit/MockBukkit tests | `mvn test` |
| Full verify incl. packaged jar + MariaDB IT | `mvn verify` |
| Single test class | `mvn test -Dtest=OutfitTest` |
| API Javadoc | `mvn javadoc:javadoc -Dsubpackages=dev.openfish.api` |

`mvn verify` runs `ShadedDriverIT` (failsafe) which boots a real MariaDB via
`mariaDB4j` and loads the packaged jar in a separate JVM to prove the bundled
driver registers through `META-INF/services/java.sql.Driver`. It needs Windows
as configured because the test dependency is `mariaDB4j-db-winx64`; on other
OSes add the matching binary test dependency.

## Test conventions

- Tests are JUnit 5; most plugin tests extend `PluginTestBase`, which calls
  `MockBukkit.mock()`, loads `OpenFishPlugin`, and unmarshals in `@AfterEach`.
  A fresh plugin data folder is created per test.
- Tests live under `src/test/java/dev/openfish/` mirroring main packages.
  `PluginTestBase` provides `server`, `plugin`, `junk(...)`, `agedJunk()`.
- Prefer real behaviour over mocks: call managers/menus, dispatch commands via
  `Bukkit.dispatchCommand(player, "openfish ...")`, inspect `player.nextMessage()`
  / `nextComponentMessage()` and inventory items, advance MockBukkit scheduler
  ticks for timers.
- GUI tests: set `gui.click-cooldown` to `0` in test when clicking rapidly; open
  a menu through `plugin.gui()`, build an `InventoryClickEvent` or call click
  helpers, assert on lore/materials/selected state.
- Beta UI tests: `beta/BetaUiCoreTest` stubs `UiSurface` via
  `BetaUiManager#setSurfaceFactory` + `setSupportedCheck`, with `gui.beta-ui.enabled`
  true and `resource-pack: off`; `BetaUiLayoutTest` covers pure layout/raycast.
  Real Display/Mannequin spawning is verified in-game; keep new geometry/layout in
  pure methods so MockBukkit covers it.
- DB tests create old schema manually in SQLite or write old `stats.yml`/
  `spots.yml` into `server.getPluginsFolder()/OpenFish-<version>/` before
  `MockBukkit.load` to exercise migrations; see `OutfitMigrationTest`,
  `XpCurveMigrationTest`, `QuestSchemaMigrationTest`, `SpotLevelMigrationTest`.
- Config migration tests apply `ConfigMigrations.apply` directly to a
  `YamlConfiguration` loaded with bundled defaults; no server needed.
- Keep tests deterministic: inject clocks (`LongSupplier`) where managers allow
  it; avoid sleeping; use fixed UUIDs for migration fixtures.
- Tests assert concrete values (caps, messages, balances, persistence round
  trips), not just `true`.

## Build details

- `pom.xml`: Java release 21; Paper API 1.21.11 provided; SQLite JDBC and
  MariaDB Connector/J shaded into jar (with `ServicesResourceTransformer` and
  signature files excluded); test scope JUnit 5, MockBukkit 4.116.3, MariaDB4j.
- `plugin.yml` version comes from Maven filtering (`${project.version}`).
- Main class `OpenFishPlugin` is deliberately not `final` for MockBukkit.
- `build.bat` wraps `mvn -B clean package %*` and prints the produced jar path.

## Docs site

- `docs/` is the GitHub Pages site served from `main` → `/docs`.
- Hand-written pages: `docs/index.html`, `docs/docs/index.html`,
  `gameplay.html`, `commands.html`, `configuration.html`, `api.html`, `faq.html`;
  styles/scripts/assets in `docs/assets/`.
- `docs/api/**` is committed javadoc output for `dev.openfish.api` and
  `dev.openfish.api.event`; regenerate it rather than editing HTML. Generate
  with `mvn javadoc:javadoc -Dsubpackages=dev.openfish.api` and copy the output
  if the public API or its Javadoc changed.
- When game/config/commands change, update the matching hand-written pages and
  `README.md` / `API.md`. Soft checks: no gradient tags in stock message
  examples; config defaults and comments match `src/main/resources/config.yml`.

## Repository and commit style

- Recent history uses Conventional Commits with scopes: `feat(rod):`,
  `fix(site):`, `test(abyssal):`, `chore(site):`, `feat(release):`. Keep
  commits layered by concern with a clear subject; run tests before committing.
- Do not commit build output (`target/`), IDE files (`.idea/`, `*.iml`), agent
  workspace (`.freebuff/`), or OS files; see `.gitignore`.
- Remote: `origin` → `https://github.com/Dream23322/openfish.git`, branch `main`.
- Preserve existing code style: 4-space Java indent, ~100-column wrapping,
  Javadoc on non-trivial public/internal classes and tricky invariants,
  MiniMessage strings in double quotes escaped where needed, `Record` patterns
  and switch expressions used freely on Java 21.
- LF line endings are canonical in the repo even though Git for Windows warns
  about CRLF conversion; don't reformat unrelated lines.

## Agent docs maintenance

If you change behaviour described in `AGENTS.md` or `docs/agents/*.md`, update
those files in the same change so future agents get the current map.
