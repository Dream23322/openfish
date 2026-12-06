# OpenFish

Fishing, but worth doing. OpenFish is a Paper 1.21 fishing plugin built around fishing
spots, sized catches, ten fish tiers, owner-bound leveling rods, junk coins, bait,
autorod areas and floating leaderboards.

**[Read the documentation](https://dream23322.github.io/openfish/)** ·
**[Developer API guide](https://dream23322.github.io/openfish/docs/api.html)** ·
**[Javadoc](https://dream23322.github.io/openfish/api/index.html)**

## What is in the box

- **Fishing spots** — flood-fill a water body or carve a circle, square, sphere or cube.
  Each spot stores its own quality, volume and enabled state.
- **Catches with size** — every fish rolls a weight and length inside its species range,
  biased by spot quality, Luck of the Sea, rain and kelp.
- **Ten fish tiers** — rarity derived from spawn weight, unlocked two tiers at a time by
  buying bait with junk coins.
- **Custom rods** — owner-bound rods that gain XP, follow a widening level curve, award
  enchant points and carry their own name, lore, Lure, Luck and Weight.
- **A junk economy** — junk sells itself when it leaves an inventory; coins buy rod levels
  and bait.
- **Catch history and records** — biggest, smallest, averages and a per-player history in
  the OpenFish menu.
- **Autorod areas** — a saved fishing zone that hands out a rod after combat and cleans up
  OpenFish items when the player leaves.
- **Leaderboards** — placeable top-ten boards for level, biggest catch, total fish or best
  streak, refreshed on a timer.
- **Anticheat** — cast/reel timing checks with opt-in alerts, strike bars and optional
  console punish commands.
- **A documented API** — a versioned interface with cancellable events, offline reads,
  external-XP mode and full Javadoc.

## Requirements

- Paper 1.21.x (built against Paper 1.21.11)
- Java 21+
- Maven 3.9+ to build from source

## Build and install

```bash
git clone https://github.com/Dream23322/openfish.git
cd openfish
mvn package
cp target/OpenFish-1.0.0.jar /path/to/server/plugins/
```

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

## Website

The GitHub Pages site lives in `docs/` and is served from `main` → `/docs`. The centered
card and backdrop are adapted from [isolate.roraaaa.dev](https://isolate.roraaaa.dev).

## License

No license file is included in this repository yet. Check with the repository owner before
redistributing or using the code outside the project.
