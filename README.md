# Hackustry Reborn

A mega-scale Java remake & expansion of [Hackustry](https://github.com/QmelZ/hackustry) (with features inspired by `abomb4/super-cheat`, `namds666/item-liquid-teleport`, `MEEPofFaith/testing-utilities-java`, `sk7725/timecontrol`, and `ElectricGun/cheat-codes-mod`) built for **Mindustry v8 (Build 160.9)**.

## Mega Content Pack — 92 Custom Entries!

- **60 Special Functional Cheat Blocks** (free, invincible, removable via deconstruct/erase, individually toggleable in Explorer & Settings!)
  - **Cores & Storage (6):** **Omega Core** (4×4, spawns *Omega Prime*), **Chrono Micro Core** (1×1, spawns *Chrono Sprite*), **Hyperion Nexus Core** (5×5, spawns *Hyperion Sovereign*), **Chrono Vault** (100K), **Singularity Vault** (10M), **Smart Core Filler**
  - **Defense, Walls & DPS Testing (11):** 1×1 / 2×2 / 3×3 / 4×4 indestructible walls, **Phase Mirror Wall** (100% deflect + lightning), **Nano Regen Wall**, **DPS Test Walls (1×1, 2×2, 3×3)** with live floating DPS readout, **Aegis Force Dome** (1B HP), **Planetary Force Dome** (10B HP)
  - **Support, Healing, Overdrive & Builders (9):** **Quantum Mender**, **Global Chrono Mender** (map-wide), **Global Repair Spire** (all ally units map-wide), **Hyper Overdrive**, **Adjustable Overdrive** (0.1×–50×), **Allied Status Buffer**, **Enemy Status Debuffer**, **Global Build Tower**, **Global Omniscience Radar**
  - **Enemy Control & Chaos (9):** **Chrono Stasis Tower**, **EMP Nullifier**, **Void Eraser**, **Mind-Control Beacon** (converts enemies to your team!), **Team Changer Pad**, **Wave Skipper Switch**, **Doomsday Kill Switch**, **Gravity Well**, **Shock Repulsor**
  - **OP Turrets & Super-Weapons (8):** **Oblivion Turret** (1M laser), **One-Shot Delete Cannon** (100M beam), **Annihilator Artillery** (5M homing flak), **Omega Point Defense** (bullet eraser), **Cryo-Stasis Cannon**, **Tempest Tesla Spire**, **Sanctuary Beam Turret** (full-heal laser), **Omega Meltdown** (50M screen-crossing beam)
  - **Logistics, Teleporters & Sources (11):** **Hackusated Conveyor** (7×4 animated unit railgun), **Omni Source**, **Hyper Item Source** (360K/sec), **Hyper Liquid Source**, **Singularity Power Source** (600B/sec finite NaN-safe), **Omega Battery** (100B), **Supernova Heat Source** (10K heat), **Chrono Global Unloader**, **Chrono Global Pusher**, **Omni Void**, **Chrono Item Transmuter**
  - **Production & Spawners (6):** **Quantum Drill** (tier 99), **Planet-Cracker Drill** (4×4 tier 99), **Ore Tiler** (paints 5×5 ore), **Liquid Floor Tiler** (paints 5×5 liquid pool), **Unit Portal**, **Enemy Wave Tester Pad**
- **10 Custom OP Ships & Units:** **Omega Prime** (Omega Core ship), **Hyperion Sovereign** (Nexus Core dreadnought), **Chrono Sprite** (Micro Core drone), **Void Reaper**, **Aegis Guardian**, **Tempest Angel**, **Glitch Seraph**, **Singularity Titan**, **Nano Fabricator**, **DPS Test Dummy**
- **8 Custom Cheat Items:** Hackium, Voidite, Chronos Shard, Omega Alloy, Quantum Matrix, Glitch Dust, Aether Crystal, Null Ingot
- **6 Custom Cheat Liquids:** Hyper Coolant, Chrono Fluid, Molten Hackium, Void Plasma, Omega Serum, Null Sludge
- **8 Custom Cheat Status Effects:** Omega Overdrive, God Blessing, Chrono Freeze, Null Drain, Hyper Haste, Glass Cannon, Pacified, Glitch Warp

## Mega Tools, Settings & UI

- **Cheat Blocks Explorer (60)** — filter across 8 categories, toggle individual visibility, inspect stats, live reflection edit, or **Place** near player
- **Toolbox & Cheat Studio** —
  - **Time Control** (0× Pause to 16× Turbo slider & presets)
  - **Team Switcher** & **Player Actions** (Clone, Heal & Shield, Self-Destruct, Kill/Freeze/Pacify Enemies, Thanos Snap 50%, Bless Allies, Clear Units)
  - **Cheat Codes Console** (`godmode`, `fillcore`, `unlockall`, `nuke`, `thanossnap`, `rumbling`, `corvusarmy`, `omegaprime`, `hyperion`, `omega`, `maxspeed`, `healall`, `freezethem`, `pacify`, `resettime`, `clearstatuses`)
  - **Status Effects Studio** (apply any vanilla or custom effect to You, Allies, or Enemies)
  - **Terrain Painter** (brush radius 1×1 to 17×17 for ores & floors)
  - **Environment & Weather** (trigger/clear weather, toggle lighting & fog)
  - **Sound Room** (preview Mindustry effects)
- **Alt + Click Teleport** (desktop SP/host) & **Extended Camera Zoom** (`0.25×`–`32×`)
- **World Options**, **Content Inspector** (reflection stat editor), **Transform Unit**, **Import/Export JSON**, **Settings → Hackustry Reborn**, **`F8` hotkey**, **Pause Menu button**, and optional **floating HUD button**.

## Building

```bash
./gradlew deploy
```

Outputs `build/libs/hackustry-reborn.jar` (universal Desktop + Android) and `build/libs/hackustry-rebornDesktop.jar`.
