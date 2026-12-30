# Hackustry Reborn v5.0.0

The complete **Mindustry v8 (Build 160.9)** Hackustry mega-expansion — combining a **custom playable planet (`Hackusis Prime`)**, **5 escalating campaign sectors**, a **360×360 exploration map (`Hackusis Archipelago`) with expedition roads & ruins**, **real ore/liquid worldgen**, **3 ore refineries & ship fabricator**, **3 mega-bosses with live Boss HP Bar & wave alerts**, **breachable Sentinel fortresses**, **107-node branched TechTree**, **67 cheat/factory/security blocks with full save/load persistence**, **13 glowing-trail ships & bosses**, **Time Control HUD**, **Campaign & Boss Guide**, **Rule Presets**, and the all-in-one **Toolbox & Cheat Studio**.

## Highlights in v5.0.0
- **Live Boss Health Bar HUD** — glowing crimson HP bar + shield readout auto-appears when any boss (`Warden Prime`, `Abyssal Archon`, `Singularity Overlord`) spawns!
- **Boss Wave & Sector Capture Alerts** — toast + audio warning on incoming boss waves and conquest celebrations.
- **Floating Time Control Mini-Bar** (`|| | 0.5× | 1× | 2× | 4× | 8×`, toggleable in Settings) + **fixed pause responsiveness** so menus and toasts never freeze at `0×`.
- **4 New Progression Factory & Refinery Blocks (67 total!):**
  - **Hackium Crucible** (`Hackium + Aether Crystal → Omega Alloy`)
  - **Chronos Synthesizer** (`Chronos Shard + Glitch Dust → Quantum Matrix`)
  - **Singularity Forge** (`Voidite + Omega Alloy → Null Ingot`)
  - **Omega Ship Fabricator** (constructs `Chrono Sprite`, `Omega Prime`, `Nano Fabricator`, `Void Reaper`, `Aegis Guardian`, `Tempest Angel`, `Glitch Seraph` from custom ores!)
- **Full Save/Load Persistence (`write`/`read`)** across `Adjustable Overdrive`, `Allied/Enemy Status Towers`, `Team Changer Pad`, `Chrono Unloader`, `Chrono Item Transmuter`, `Unit Portal`, and `Enemy Wave Tester Pad`.
- **Campaign & Boss Guide** — interactive 3-tab guide inside Hub & Settings (Sectors with live unlock/capture badges, Mega Bosses with stats/counters/Spawn button, Ores & Liquid Pools reference).
- **Rule Presets & Wave Controls** in World Options (`Default`, `Sandbox God`, `Boss Rush`, `Ultra Fast`, `Jump to Wave`, `Spawn Boss`).
- **Upgraded `Hackusis Archipelago` (360×360)** — radiating `Singularity Plating` expedition roads, crystal/obelisk waypoints, 2 guarded ruin caches, 3 Sentinel outposts, and the NW `Singularity Overlord` Boss Citadel.
- **Visual & Stability Polish** — luminous flight trails + glow lights on ships & bosses, safe `Fonts.outline` restore inside `try/finally` on DPS walls, clean `fogRadius = 200` on Global Radar (no longer clobbers `rules.fog`), wider boss `shootCone`.

## Content Totals
- **67** custom cheat, refinery, factory, and Sentinel security blocks (**95** total incl. 28 world/env blocks)
- **13** custom ships & bosses (`Omega Prime`, `Hyperion Sovereign`, `Chrono Sprite`, `Void Reaper`, `Aegis Guardian`, `Tempest Angel`, `Glitch Seraph`, `Singularity Titan`, `Nano Fabricator`, `DPS Test Dummy`, `Warden Prime`, `Abyssal Archon`, `Singularity Overlord`)
- **8** custom items + **8** mineable ores | **6** custom liquids + **6** pools | **8** custom statuses
- **1** playable planet (`Hackusis Prime`), **5** sectors, **1** bundled 360×360 map (`assets/maps/hackusis-archipelago.msav`), **107-node** branched TechTree.

## Build
```bash
./gradlew deploy
```
