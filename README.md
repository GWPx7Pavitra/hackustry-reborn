# Hackustry Reborn v4.0.0

A massive Java Hackustry expansion built for **Mindustry v8 (Build 160.9)** — featuring a **brand-new playable planet (`Hackusis Prime`)**, a **5-sector boss campaign**, a **360×360 standalone exploration map (`Hackusis Archipelago`)**, **real mineable resources & liquid pools**, a **full branched Tech Tree** (with toggleable Progression vs. Cheat Bypass mode!), **breachable Sentinel security fortresses**, **3 mega-bosses up to 500M HP**, **63 cheat & security blocks**, **13 custom OP ships & bosses**, **8 items**, **6 liquids**, **8 statuses**, and an all-in-one **Toolbox & Cheat Studio**.

## What’s in v4.0.0

### New Playable Planet: `Hackusis Prime` (5 Sectors + Outer Sectors)
1. **Quantum Landing (Diff 1, Wave 10)** — Starter obsidian basin with Hackium, Aether Crystal, Hyper Coolant, Molten Hackium, and a hidden NE derelict cache.
2. **Chrono Canyons (Diff 3, Wave 15)** — Golden canyon corridors rich in Chronos Shard, Glitch Dust, Chrono Fluid rapids, a Sentinel outpost, and **Warden Prime** mini-boss!
3. **Aether Bastion (Diff 4, Wave 18)** — Crystal peaks with Omega Alloy & Omega Serum healing springs, heavy air + ground raids!
4. **Void Trench (Diff 6, Attack)** — Dark fog-of-war attack sector with Voidite, Void Plasma/Null Sludge hazards, twin Sentinel fortresses, and **Abyssal Archon** boss!
5. **Null Singularity (Diff 9, Attack Citadel)** — Final multi-layered Sentinel fortress protecting Null Ingot & Quantum Matrix reserves and the **500M HP Singularity Overlord**!

### Standalone Exploration Map: `Hackusis Archipelago` (360×360)
Found right inside **Play → Custom Game → Maps → Hackusis Archipelago**! Contains ALL 5 biomes, ALL 8 custom ores, ALL 6 liquid pools, central Omega Core starter ring, derelict caches, 3 guarded Sentinel outposts, and the colossal NW **Singularity Overlord Boss Citadel**.

### Real Resources & Environment (28 blocks)
- **8 Mineable Ores (`OreBlock`):** Hackium, Aether Crystal, Glitch Dust, Chronos Shard, Omega Alloy, Voidite, Quantum Matrix, Null Ingot (+ vanilla starter ores).
- **6 Liquid Pools:** Hyper Coolant, Molten Hackium, Chrono Fluid (*Hyper Haste*), Omega Serum (*God Blessing*), Void Plasma (*Null Drain hazard!*), Null Sludge (*Chrono Freeze hazard!*).
- **6 Biome Floors, 5 Cliff Walls, 3 Crystal/Obelisk Props.**

### Escalating Threat: 3 Bosses & 3 Destructible Sentinel Security Blocks
- **Warden Prime** (25M HP, crimson-gold orbital beams, EMP slow missiles, 10M shield)
- **Abyssal Archon** (150M HP, Null Drain rails, chain lightning, 60M shield)
- **Singularity Overlord** (500M HP, 2500 armor, 200M shield, twin annihilation rails, homing volleys, lightning storm)
- **Sentinel Bastion Wall** (2×2 destructible 500K HP), **Sentinel Rail Defense** (3×3 destructible 500K laser), **Sentinel Security Dome** (3×3 destructible 5M HP barrier).

### Full Branched Tech Tree + Progression / Cheat Toggle
- Every single custom item, liquid, status, sector, unit, and block is wired into **`Hackusis Prime.techTree`**!
- **Tech Tree Progression Mode** (ON by default in **Settings → Hackustry Reborn** & Hub): genuinely mine ores, breach Sentinel fortresses, and conquer Sectors 1→5 to unlock **Omega Core (`Omega Prime`)**, **Oblivion Turret**, **Hyperion Nexus Core (`Hyperion Sovereign`)**, and endgame super-weapons!
- Flip it **OFF** anytime to immediately unlock everything in Cheat/Sandbox Bypass mode.

### Full Content Totals (133 Custom Entries + 16 Toggles + Toolbox Studio)
- **63** cheat & security blocks (incl. 3 custom cores, DPS walls, teleporters, mind-control, stasis/EMP, OP turrets, ore/liquid tilers, portals, Sentinel defenses)
- **28** world/environment blocks (6 floors, 5 cliff walls, 8 ores, 6 liquid pools, 3 props)
- **13** custom OP ships & bosses (**Omega Prime**, **Hyperion Sovereign**, **Chrono Sprite**, **Void Reaper**, **Aegis Guardian**, **Tempest Angel**, **Glitch Seraph**, **Singularity Titan**, **Nano Fabricator**, **DPS Dummy**, **Warden Prime**, **Abyssal Archon**, **Singularity Overlord**)
- **8** custom items, **6** custom liquids, **8** custom statuses
- **1** new planet (`Hackusis Prime`), **5** sector presets, **1** bundled 360×360 exploration map (`assets/maps/hackusis-archipelago.msav`)
- **Toolbox & Cheat Studio:** Time Control (`0×`–`16×`), Cheat Codes console (16 codes), Status Effects Studio, Terrain Painter, Weather Studio, Sound Room, Alt+Click Teleport, Extended Camera Zoom (`0.25×`–`32×`).

## Building

```bash
./gradlew deploy
```
Outputs `build/libs/hackustry-reborn.jar` (universal Desktop + Android) and `build/libs/hackustry-rebornDesktop.jar`.
