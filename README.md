# OpenFish

Fishing, but worth doing. OpenFish is a Paper 1.21 fishing plugin built around fishing
spots, sized catches, fifteen fish tiers, owner-bound leveling rods, junk coins, bait,
autorod areas and floating leaderboards.

**[Read the documentation](https://dream23322.github.io/openfish/)** ·
**[Developer API guide](https://dream23322.github.io/openfish/docs/api.html)** ·
**[Javadoc](https://dream23322.github.io/openfish/api/index.html)**

## What is in the box

- **Fishing spots** — flood-fill a water body or carve a circle, square, sphere or cube.
  Each spot stores its own level, quality, volume and enabled state. Admins can edit the
  level (which caps fish tiers 1-15 alongside bait) and quality from the spot screen
  in the OpenFish GUI.
- **Catches with size** — every fish rolls a weight and length inside its species range,
  biased by spot quality, Luck of the Sea, rain, kelp, cold biomes, depth, night and warm
  biomes. `/openfish spot` shows a spot's level, quality and live conditions.
- **Fifteen fish tiers** — ten regular tiers whose rarity comes from spawn weight,
  unlocked two tiers at a time with junk coins, plus five abyssal tiers (11-15).
- **Abyssal Depths** — past level 100, abyssal bait (levels 6-8) opens ten new abyssal
  species, the level track can go to 200 with four new ranks (Admiral, Corsair,
  Leviathan, Titan), and three new achievements track the deep.
- **Custom rods** — owner-bound rods that gain XP, follow a widening level curve, award
  enchant points and carry their own name, lore, Lure, Luck, Weight and, after prestige,
  Multi-Hook. Lure also slowly tunes the RNG as the catch streak grows, Luck raises the
  minimum catch XP floor, and the **Progression Tree** in `/openfish gui` maps levels,
  unlocks, ranks, enchants, prestige, bait and the Fishing Log in one chest.
- **Prestige** — at the level cap, start the track again with a star. Prestige resets XP,
  enchants and coins, then pays the configured coin reward. Every prestige pays a bigger
  catch XP bonus, adds bonus enchant points and raises the enchant level cap. The catch
  bonus outpaces the longer XP curve at the defaults, so each run is faster and stronger.
  The first prestige also unlocks the fishing outfit and Multi-Hook.
- **Fishing outfit** — a four-piece leather set with ten colors, twelve trim patterns and
  eleven trim materials. One more color unlocks at every prestige, ending with white, black
  and purple; trims and materials cost 600 junk coins each in the outfit store.
- **Daily and weekly quests** — rotating contracts (catch N fish, a tier, a weight, a
  streak, a species or GREAT-or-better catches) that count every catch, scale their
  targets and coin/XP rewards with your rod level, keep per-player progress and allow a
  daily reroll with `/openfish quests reroll`.
- **Fishing contests** — admins can run a timed `/openfish contest start [seconds]`
  event; the angler with the most fish wins coins and XP. Optional and in-memory.
- **Collection depth** — every species also tracks Large, Huge and Trophy size records
  that pay once each and show in the Fishing Log; Trophy and legendary catches can be
  kept from expiring with `fishing.keep-trophy-catches`.
- **A junk economy** — junk sells itself when it leaves an inventory; coins buy rod levels,
  bait, outfit trims and trim materials.
- **Catch history and records** — biggest, smallest, averages and a per-player history in
  the OpenFish menu.
- **Autorod areas** — saved fishing zones that hand out a rod after combat, keep fish
  Regeneration inside the zones, and clean up OpenFish items when the player leaves.
- **Leaderboards** — placeable top-ten boards for level, biggest catch, total fish or best
  streak, refreshed on a timer.
- **Anticheat** — cast/reel timing checks with opt-in alerts, strike bars and optional
  console punish commands.
- **A documented API** — a versioned interface with cancellable XP, rod-upgrade and
  catch events, offline reads, external-XP mode and full Javadoc.
- **Optional beta in-world UI** — off by default; set `gui.beta-ui.enabled: true` to
  replace chest menus with a deep-teal panel in front of the player styled after the
  OpenFish website, with sharp cards, hover details, a solid pier pad for your outfit
  mannequin and a custom progress bar.

## Requirements

- Paper 1.21.x (built against Paper 1.21.11)
- Java 21+
- Maven 3.9+ to build from source

## Database

OpenFish keeps stats, spots and leaderboards in SQLite by default: the file
`openfish.db` in the plugin folder, created on first start. To use MySQL or MariaDB
instead, set the `database` section in `config.yml` and restart:

```yaml
database:
  type: mysql
  mysql:
    host: 127.0.0.1
    port: 3306
    database: openfish
    user: openfish
    password: "change-me"
    ssl-mode: disable
```

Use `mariadb` or `mysql` for `type`; one bundled driver (MariaDB Connector/J) covers
both servers. The user needs CREATE, ALTER, SELECT, INSERT, UPDATE and DELETE on that
one database. Existing data is not copied: a new server starts empty, so switch before
the first start, or copy the rows across yourself. Leave `type: sqlite` for a single
server with no database host.

The MySQL path is verified against a real MariaDB server, both through the plugin and
through the packaged jar alone (`mvn verify`).

## Build and install

```bash
git clone https://github.com/Dream23322/openfish.git
cd openfish
mvn package
cp target/OpenFish-1.3.0.jar /path/to/server/plugins/
```

`mvn verify` also runs the database checks. A test-scoped MariaDB binary is started, the
plugin is booted with `database.type: mysql`, and the packaged
`target/OpenFish-1.3.0.jar` is loaded in a separate JVM whose classpath holds no loose
driver jar: `org.mariadb.jdbc.Driver` has to register from the jar through
`META-INF/services/java.sql.Driver`, `DriverManager` has to open a session, and the
storage path has to create its table and take the meta update branch. The MySQL checks
need Windows because the bundled server binary is `mariaDB4j-db-winx64`; on another
system add `mariaDB4j-db-<platform>` as a test dependency to run them.

Restart the server. Then create a spot and claim a rod:

```text
/openfish create radius=8 name=pond
/openfish rod
/openfish gui
```

See the [getting started guide](https://dream23322.github.io/openfish/docs/index.html)
for first-run detail and the [configuration reference](https://dream23322.github.io/openfish/docs/configuration.html)
for every setting.

## Commands

The root command is `/openfish`, with the alias `/of`. Run it with no arguments for the
help that matches your permissions. A few common commands:

```text
/openfish gui
/openfish stats
/openfish rod
/openfish create [radius=8] [shape=circle|sphere|square|cube] [name=slug]
/openfish leaderboard create <best_streak|level|biggest|total>
/openfish reload
```

The full list, including admin and console commands, is in the
[commands reference](https://dream23322.github.io/openfish/docs/commands.html).

## Developer API

Add OpenFish as a dependency, install it into your local Maven repository, and code against
`OpenFishApi`:

```bash
mvn install
```

```yaml
# plugin.yml
depend: [OpenFish]
```

```java
OpenFishPlugin openFish =
        (OpenFishPlugin) Bukkit.getPluginManager().getPlugin("OpenFish");
OpenFishApi api = openFish.api();

api.addFishingXp(player, 250);
CustomRodView rod = api.getCustomRod(player);
long nextLevel = api.getNextRodLevelCost(player);
```

Set `rods.internal-xp: false` when your plugin should own progression. The
[developer guide](https://dream23322.github.io/openfish/docs/api.html) covers events,
external XP, rods, coins, bait and threading. The source-level contract is in
[API.md](API.md).

## Repository layout

- `src/main/java/dev/openfish` — plugin and API implementation
- `src/main/java/dev/openfish/api` — supported API surface
- `src/test/java` — JUnit and MockBukkit regression suite
- `docs/` — the published GitHub Pages site and generated API reference

## License

No license file is included in this repository yet. Check with the repository owner before
redistributing or using the code outside the project.
