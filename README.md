# PlaytimeStats

A small Paper/Bukkit plugin that exposes playtime leaderboards from Minecraft's
built-in stat tracking, and separately tracks wolf-taming counts per player.

Built for **Horizons SMP**, a semi-vanilla Paper server — this plugin's
`wolf_tames.json` output is read by the server's Discord bot to power a
wolf-taming leaderboard, and `/playtop` gives players an in-game view of who's
spent the most time on the server.

## What it does

- **Playtime leaderboard** — reads the vanilla `minecraft:custom` /
  `minecraft:play_time` stat straight from each player's stats file
  (`<world>/players/stats/<uuid>.json`). The plugin does not maintain its own
  playtime counters; it's a read-only view over data Minecraft already
  tracks, so numbers stay accurate even if the plugin is removed or was
  offline.
- **Wolf tame tracking** — listens for `EntityTameEvent` and, when a wolf is
  tamed by a player, increments a per-player counter stored in
  `plugins/PlaytimeStats/wolf_tames.json` (UUID → tame count). This file is
  written on every tame and on plugin disable.
- **Name resolution** — player names are resolved from the server's
  `usercache.json` and `whitelist.json` (checked in that order), so
  leaderboards show usernames rather than raw UUIDs.
- **Paper 26.x world layout aware** — Paper 26.x nests the overworld under
  `<level>/dimensions/minecraft/overworld/`, while player stats remain at
  `<level>/players/stats/`. The plugin detects this layout and walks back up
  to the level directory accordingly, falling back to the classic
  `world/players/stats` layout otherwise.

## Commands

| Command | Aliases | Description |
|---|---|---|
| `/playtime [player]` | `/pt` | Show your own (or another player's) total playtime, formatted as `Xd Xh Xm`. |
| `/playtop [count]` | `/ptop` | Show the top playtime leaderboard (default 10, max 20 entries). |

No permission nodes are declared — both commands are usable by any player by
default. Add entries in `plugin.yml` (or via a permissions plugin) if you
want to restrict access.

## Data files

| File | Written by | Format |
|---|---|---|
| `plugins/PlaytimeStats/wolf_tames.json` | This plugin | `{ "<player-uuid>": <tame-count>, ... }` |
| `<world>/players/stats/<uuid>.json` | Vanilla Minecraft | Standard vanilla player stats; the plugin only reads the `minecraft:custom` → `minecraft:play_time` field (in ticks, 20 ticks = 1 second). |

`wolf_tames.json` is runtime-generated data and is gitignored — it does not
ship with the source and will be created automatically on first tame after
the plugin is enabled.

## Building

Requires Java 21 and Maven.

```
mvn package
```

The shaded jar is produced at `target/playtime-1.0.jar`.

## Installing

Drop the built jar into your Paper server's `plugins/` folder and restart
(or `/reload`) the server. No configuration file is required — the plugin
works out of the box, reading directly from the server's existing world and
stats data.

## Requirements

- Paper (or a Paper fork) targeting API version `1.21`
- Java 21

## License

No license specified — all rights reserved by default. Contact the author
before reusing.
