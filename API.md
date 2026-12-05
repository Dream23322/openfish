# OpenFish API

OpenFish exposes a small Bukkit API for custom fishing-rod progression. The plugin is available as `OpenFishPlugin`; obtain the API after it enables:

```java
OpenFishPlugin openFish = (OpenFishPlugin) Bukkit.getPluginManager().getPlugin("OpenFish");
OpenFishApi api = openFish.api();
```

## External progression control

Set `rods.internal-xp: false` in `config.yml` when another plugin should own XP. OpenFish will no longer award XP from catches, but the API still updates the persisted player record and custom rod.

Useful methods:

```java
long xp = api.getFishingXp(player);
int level = api.getRodLevel(player);
CustomRodView rod = api.getCustomRod(player);

api.addFishingXp(player, 50);       // fires OpenFishXpGainEvent
api.setFishingXp(player, 1250);    // direct external control
api.refreshCustomRod(player);       // re-render after setFishingXp when auto-upgrade is off
api.upgradeRod(player);             // apply a level change on demand
api.hasRodAccess(player);           // false while openfish.nofish blocks fishing
api.canUseRod(player, heldItem);    // owner + permission check for a specific item

long coins = api.getCoins(player);  // junk money
api.addCoins(player, 250);          // grant junk money
api.spendCoins(player, 100);        // false when the balance is too low
api.buyRodLevel(player);            // spend coins on one rod level
```

`buyRodLevel` grants the level as regular XP, so `OpenFishXpGainEvent` and
`OpenFishRodUpgradeEvent` still run. Coins are refunded when a listener cancels
the XP event, and the level price follows `rods.level-cost-base` plus
`rods.level-cost-per-level` for every level above the first.

`rods.auto-upgrade: true` makes `setFishingXp` refresh or upgrade the held custom rod and fire `OpenFishRodUpgradeEvent` when the level increases. With `rods.auto-upgrade: false`, `setFishingXp` only changes stored XP and leaves the item alone; call `refreshCustomRod` or `upgradeRod` when your plugin wants to apply the change.

Custom rods are owner-bound and follow `openfish.nofish`: while it blocks a player's fishing (and they do not hold `openfish.nofish.bypass`), they cannot receive or use a rod. An anvil may apply a safe rename, but it cannot add or replace a custom rod's enchantments; enchanting tables and `/enchant` are denied for custom rods. Use the controlled API/commands for names, lore and enchant points.

## Events

Both events live in `dev.openfish.api.event`:

- `OpenFishXpGainEvent` is cancellable and lets listeners change the XP amount before it is applied.
- `OpenFishRodUpgradeEvent` is cancellable. For an XP-driven upgrade (`addFishingXp` or `setFishingXp` with auto-upgrade), cancelling rejects the XP commit, so the stored level and item stay unchanged. For an explicit `upgradeRod` call the caller already owns the stored XP; cancelling rolls the stored level back to the item's current level and skips the item refresh.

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
- `rods.enchant-point-every` (default 2): every N rod levels grants one point for `addRodEnchant("lure")` or `addRodEnchant("luck")`; six points max, enough for Lure III and Luck of the Sea III
- `rods.max-level`, `rods.xp-per-level`, `rods.xp-per-kg`, `rods.quality-bonus` control progression.

Players spend enchant points, rename their rod and review progression in `/openfish gui`; the old `/openfish rod enchant <lure|luck>` and `/openfish rod name <name>` commands still work.

Names are restricted to plain letters, numbers, spaces, underscores, and dashes. MiniMessage/color codes and names that imitate expensive items are rejected. The same safe rendering is used for lore.

The API exposes the feature nodes through `featurePermission("name" | "lore" | "enchant")`; an unknown feature name throws `IllegalArgumentException`.

## Permissions

- `openfish.admin` (default op) - manage spots, configuration and autorod; the OpenFish GUI is available to every player
- `openfish.nofish` (default false) - blocks fishing and custom rod use when granted; nothing grants it by default
- `openfish.nofish.bypass` (default op) - fish and use custom rods even while `openfish.nofish` is granted; operators and wildcard holders receive this
- `openfish.alerts` (default op) - receive opt-in AutoFish / Subcheck alerts
- `openfish.rod.name`, `openfish.rod.lore`, `openfish.rod.enchant` (default true) - custom rod name, lore and enchant-point features; `openfish.nofish` gates the rod itself

A global wildcard grants restrictive nodes too, including `openfish.nofish`, but it also grants `openfish.nofish.bypass`, so `*` holders are not blocked. To block a wildcard holder deliberately, negate the bypass for that user or group:

```
/lp user <name> permission set openfish.nofish.bypass false
```

## Autorod integration

The autorod area is selected with `/openfish autorod wand`, saved with `/openfish autorod`, and persisted in `autorod.yml`. When a player enters it without a fishing rod, OpenFish gives the player's current custom rod once they have been out of combat for `combat.out-of-combat-seconds`.

Only real combat restarts that window: damage from mobs, players, projectiles and explosions, and damage the player deals. Environmental damage (drowning, falling, cactus, lava, hunger) is ignored so a fisher in the water is never locked out of their rod. Set `autorod.prevent-damage: true` to cancel ordinary damage inside the area.

Leaving the area removes the player's OpenFish custom rod and OpenFish fish from their inventory. A full inventory never causes OpenFish to drop a rod; the player is notified and the rod can be requested again after space is available.

## Junk, coins and catch history

A catch can roll junk instead of a fish (`fishing.junk-chance`). Junk carries its
own coin value in its item data and sells itself the moment it leaves a player's
inventory: the inventory sweep clears it after `fishing.fish-lifetime-seconds`
and pays for it. Players can also right-click junk to sell it immediately, or use
the sell button in `/openfish gui`. Coins buy rod levels.

Every catch is also added to a per-player history capped by
`stats.history-size`, which the GUI shows newest first.

## Leaderboards

`/openfish leaderboard create <best_streak|level|biggest|total>` places a
floating top-ten board above the block you are looking at. Boards are stored in
`leaderboards.yml`, refreshed every `leaderboards.refresh-seconds`, and reuse the
`stats.leaderboard-size` entry count. `/openfish leaderboard list` lists them,
`remove` deletes the closest one and `clear` removes them all.

## Catch pickup

An OpenFish catch that is still on the ground after `fishing.catch-pickup-seconds` (default 3) is removed and added to the catcher's inventory. If the inventory is full the catch stays on the ground and the player receives an inventory-full action bar notice.

## Reloading

OpenFish writes spots and stats when it disables, releases its listeners and scheduled tasks, and closes any OpenFish menu a player has open. Configuration changes and the autorod area are already written when they are made. Its commands are registered again when it enables. This makes it safe to reload with PlugManX:

```
/plugman reload OpenFish
```

Only the plugin instance is restarted; player data and spot definitions are preserved.
