# Timed World Reset (Minecraft 1.16.1 Fabric)

Resets the entire world (Overworld, Nether, and End) to a fresh copy of the **same seed** every **X minutes**, while keeping **all player progress**:

- Inventory, armor, and offhand
- Ender Chest contents
- Experience (levels & points)
- Health, hunger, and saturation
- Advancements & unlocked recipes
- Status effects, abilities, and statistics

No Fabric API required — only **Fabric Loader** for Minecraft **1.16.1**.

## Installation

1. Install **Fabric Loader** for Minecraft **1.16.1** (`>= 0.14.0`).
2. Drop `world-reset-1.0.0.jar` into your `.minecraft/mods/` folder.
3. Launch Minecraft 1.16.1 and load a world.

## Commands

The mod stays completely idle (no countdown, no HUD, no files written) until you run `/worldreset start` or `/worldreset now`.

Works in Singleplayer (even with cheats disabled) and for operators (`permission level >= 2`) on servers:

- `/worldreset start` — Start the reset countdown timer (and show the HUD)
- `/worldreset stop` — Stop and reset the countdown timer (and hide the HUD)
- `/worldreset` or `/worldreset status` — Show timer status, remaining time, interval, and reset count
- `/worldreset interval <minutes>` — Set the reset interval in minutes (supports decimals, e.g. `0.5` for 30s, `5` for 5m)
- `/worldreset settime <seconds>` — Set the remaining countdown time
- `/worldreset pause` — Pause the countdown timer
- `/worldreset resume` — Resume the countdown timer
- `/worldreset now` — Trigger an immediate world reset
- `/worldreset hud <on|off>` — Toggle the countdown timer HUD overlay

## Configuration (`config/worldreset.json`)

Auto-generated on first launch:

```json
{
  "intervalMinutes": 10.0,
  "showHud": true,
  "hudPosition": "TOP_LEFT",
  "warnAtSeconds": [60, 10, 3, 2, 1],
  "playWarningSounds": true,
  "resetWorldTimeAndWeather": true,
  "resetEndDragon": true,
  "teleportToSpawnOnReset": true,
  "postResetInvulnerabilityTicks": 60,
  "broadcastMessages": true
}
```

Valid `hudPosition` values: `TOP_LEFT`, `TOP_RIGHT`, `BOTTOM_LEFT`, `BOTTOM_RIGHT`.

Per-world timer progress is persisted in `<world>/worldreset_state.json`, so saving and quitting preserves your remaining time.

## Notes

- **Singleplayer / LAN host**: The world cleanly disconnects, deletes generated dimension files (`region/`, `poi/`, `DIM-1/`, `DIM1/`, raids, maps), resets time/weather/Ender Dragon state, moves players safely to Overworld spawn, and reopens the world automatically.
- **Dedicated Server**: Saves all player data, disconnects players, stops the server, and wipes the world dimensions in a shutdown hook so a restart script brings the server right back up on a fresh world with all players keeping their progress.
- The mod resets `Dimension`, `Pos`, `Motion`, `FallDistance`, `Fire`, `Air`, bed spawn (`Spawn*`), and `RootVehicle` on reset so you never suffocate, drown, burn, or get stuck in old terrain/vehicles.

## Building from Source

Requires JDK 25 (compiles bytecode targeting Java 8 for Minecraft 1.16.1) and Gradle 9.x:

```powershell
gradle build
```

Output JAR: `build/libs/world-reset-1.0.0.jar`.
