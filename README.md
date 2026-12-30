# Hackustry Reborn

A modern Java remake of [Hackustry](https://github.com/QmelZ/hackustry) built specifically for **Mindustry v8 (Build 160.9)** with zero known errors, full reversible toggles, and universal Desktop + Android JAR packaging.

## Features

- **Central Control Hub** — accessible from:
  - **Settings → Hackustry Reborn**
  - **Pause Menu → Hackustry**
  - **`F8` hotkey** anywhere on desktop
  - Optional floating **HUD button** (enabled by default on mobile; toggleable in Settings / More)
- **Reversible Toggles** (all persisted across restarts and cleanly restored when disabled without restarting):
  - **Instant Free Reconstructors** (zero consumers, NaN-safe `0.01` construct time)
  - **Infinite Power Source** (60B power/sec, finite/NaN-safe)
  - **Cursed Mode** (shrinks non-core blocks by 2, exact restore)
  - **OP Turrets** (ultra fire rate, zero inaccuracy/recoil/charge delay, instant rotation, huge range, air+ground, classic display names)
  - **Hackusated Conveyor** (ultra-fast invincible conveyor & unit railgun with custom 7×4 animated sprites)
  - **Hackusated Walls** (invincible 1×1 & 2×2 walls that absorb bullets and ignore damage/kills, while still allowing intentional player deconstruction/editor erase)
  - **Launch Anywhere** (`PlanetDialog.debugSelect` + sector presets unlocked)
  - **Fast Build & Mine** (10× team build & mine speed in singleplayer/host)
  - **God Mode** (keeps player unit at full HP + shield in singleplayer/host)
  - **Informative Title Bar** (desktop only, throttled)
- **World Options** — quick actions (spawn wave, fill cores, kill enemies, heal cores, toggle fog/sandbox), team cheats, searchable boolean rules, and numeric multipliers.
- **Transform Menu** — searchable unit picker with safe unit swap & "Core Unit" reset (singleplayer only).
- **Content Inspector** — paginated, main-thread-safe browser with category filters, unlock/temp-unlock/lock controls, block build visibility picker, bulk actions, and reflection-based stat editor with per-field reset.
- **Import / Export Config** — JSON export/import via file chooser or clipboard (supports classic Hackustry v4 unlock arrays too).
- **Built-in Console Button** — opens Mindustry v8's `ConsoleFragment`.

## Building

Requires JDK 17+ (and Android SDK with `d8` for the universal `deploy` task; `./gradlew jar` builds the desktop JAR alone).

```bash
./gradlew deploy
```

Output:
- `build/libs/hackustry-reborn.jar` (universal Desktop + Android)
- `build/libs/hackustry-rebornDesktop.jar` (Desktop only)

## Installation

Copy `build/libs/hackustry-reborn.jar` into your Mindustry `mods/` folder and restart Mindustry:
- **macOS:** `~/Library/Application Support/Mindustry/mods/`
- **Windows:** `%AppData%\Mindustry\mods\`
- **Linux:** `~/.local/share/Mindustry/mods/`
- **Android:** Import via **Mods → Import Mod** in-game.
