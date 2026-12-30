# Hackustry Reborn

A modern Java remake and expansion of [Hackustry](https://github.com/QmelZ/hackustry) built for **Mindustry v8 (Build 160.9)** with **11 custom cheat blocks** (including a brand-new place-anywhere **Omega Core**), Nano Banana-generated sprites, explorable UI & settings, reversible cheat toggles, and universal Desktop + Android JAR packaging.

## Special Cheat Blocks (11)

All blocks are visible by default, free to build, invincible against enemy damage/bullets/kills (while still removable via intentional deconstruction/editor erase), and individually toggleable inside **Cheat Blocks Explorer** or **Settings → Hackustry Reborn**:

| Block | Size | Category | Ability |
| --- | --- | --- | --- |
| **Omega Core** | 4×4 | Core | Placeable anywhere (`requiresCoreZone = false`), 1M item cap, +1000 unit cap, optional auto-refill & 40-tile aura heal |
| **Quantum Mender** | 2×2 | Support | 100% instant heal pulse across 40 tiles, 4×/sec, zero power |
| **Hyper Overdrive** | 2×2 | Support | 1000% speed boost across 45 tiles, no phase or power needed |
| **Aegis Force Dome** | 3×3 | Defense | 1B HP octagonal force shield across 35 tiles, instant recharge, no coolant/power |
| **Oblivion Turret** | 3×3 | Turret | 1M damage piercing cyan-magenta orbital laser across 80 tiles (air + ground), zero power |
| **Quantum Drill** | 2×2 | Production | Mines every ore tier (`tier = 99`) instantly, zero power/coolant |
| **Omni Source** | 1×1 | Logistics | Configurable infinite item source (10,000 items/sec) |
| **Unit Portal** | 3×3 | Spawner | Tap/click to spawn any unit for any team (ally, Crux, Malis, Green, Blue) in ×1/×3/×5/×10 batches |
| **Hackusated Conveyor** | 1×1 | Logistics | Ultra-fast invincible conveyor & unit railgun (7×4 animated frames) |
| **Hackusated Wall** | 1×1 | Defense | Indestructible bullet-absorbing armor wall |
| **Large Hackusated Wall** | 2×2 | Defense | Indestructible fortress bulkhead wall |

## Menus, Settings & Tools

- **Central Hub** (`F8` on desktop, **Pause Menu → Hackustry**, **Settings → Hackustry Reborn**, or optional floating **HUD button**)
- **Cheat Blocks Explorer** — search & filter all 11 blocks, toggle individual visibility, inspect native Mindustry stats, edit live stats with reflection, or **Place** directly near your player (SP/Host)
- **Settings → Hackustry Reborn** — quick buttons to open Hub / Cheat Blocks Explorer plus toggles for HUD button, master Cheat Blocks visibility, **Omega Core Auto-Refill**, and **Omega Core Aura Heal**
- **Reversible Toggles** — Instant Free Reconstructors, Infinite Power Source (NaN-safe 60B/sec), Cursed Mode, OP Turrets, Launch Anywhere, Fast Build & Mine, God Mode, Informative Title Bar (desktop)
- **World Options** — quick actions (spawn wave, fill/heal cores, kill enemies, toggle fog/sandbox), team cheats, searchable boolean rules, numeric multipliers
- **Transform Menu** — searchable unit picker with Core Unit reset (SP)
- **Content Inspector** — paginated main-thread browser, category chips, unlock/temp-unlock/lock, block visibility picker, bulk actions, reflection stat editor with reset
- **Config Import / Export** — JSON file chooser or clipboard (also imports classic Hackustry v4 unlock arrays)

## Building

Requires JDK 17+ (plus Android SDK `d8` for the universal `deploy` task; `./gradlew jar` builds Desktop-only).

```bash
./gradlew deploy
```

Outputs:
- `build/libs/hackustry-reborn.jar` (universal Desktop + Android)
- `build/libs/hackustry-rebornDesktop.jar` (Desktop only)

## Installation

Copy `hackustry-reborn.jar` into your Mindustry `mods/` folder and restart Mindustry, or import `https://github.com/GWPx7Pavitra/hackustry-reborn` inside **Mods → Import from GitHub**.
