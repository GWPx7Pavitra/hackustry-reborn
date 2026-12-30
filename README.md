# Hackustry Reborn v6.0.0-rc1 — Beyond Singularity

> **Release Candidate Notice:** `v6.0.0-rc1` is a local release candidate pending manual desktop/Android GUI playtesting and live multi-machine LAN verification. No tags or GitHub Releases have been published.

A **Mindustry v8 (Build 160.9)** expansion built for **Java 17** bytecode (`maxMajor=61`) and packaged as both a Desktop JAR and a Universal Desktop + Android JAR (`classes.dex` included via `d8`).

## Verified Content Totals (derived from live `ReleaseAuditTool` registrations)
- **76** registered custom cheat, progression, refinery, factory, security, and endgame blocks (**104** total mod blocks incl. **20** environment/floor blocks, **8** ores, **6** liquid pools)
- **13** custom ships & bosses (`Omega Prime`, `Hyperion Sovereign`, `Chrono Sprite`, `Void Reaper`, `Aegis Guardian`, `Tempest Angel`, `Glitch Seraph`, `Singularity Titan`, `Nano Fabricator`, `DPS Test Dummy`, `Warden Prime`, `Abyssal Archon`, `Singularity Overlord`)
- **8** custom items | **6** custom liquids | **8** custom status effects
- **2** planets (`Hackusis Prime` + fractured moon `Aetheris Shard`) | **8** sector presets (`5` on Hackusis Prime + `3` on Aetheris Shard)
- **1** bundled 360×360 exploration map (`assets/maps/hackusis-archipelago.msav`)
- **115-node** branched acyclic TechTree | **7** artifacts | **3** dynamic event types | **3** Battle Simulator presets
- **380** Java classes (`maxMajor=61`, Java 17) | **192** packaged PNG sprites

## Key Features in v6.0.0-rc1
- **Play Modes (`Campaign` / `Assisted` / `Unrestricted` / `Legacy`)** scoped per world via `rules.tags` without breaking binary save compatibility.
- **Reversible Cheats & Cheat Studio** — Command Palette (`F7`), Hub (`F8`), Profiles, Active Strip cancel, Radial Menu (`LEFT`/`RIGHT`), Content Inspector with mod filter & shared-projectile copy-on-write cloning, Army Spawner & Wave Designer.
- **Tactical Time Controls** — unified `0×..8×` (+ `16×`), offline exact 1-tick single-step (`>|`), prior `Time.deltaimpl` provider preservation, local time bubbles with per-instance projectile stasis.
- **Checkpoints, Terrain Editing & Base Tools** — verified readable checkpoints, separate-copy restore, full mod-filtered search (98+ floors, no 40-floor cap), 5 brush shapes, seeded veins/lakes, zero-duplication schematic move/rotate preserving inventories & links, bounded undo/redo (`32`).
- **Expedition, Artifacts, Dynamic Events & Sector Missions** — seeded Archipelago optional sites + side trails, Survey Pulse bearing-only fog gating, NE/SE/SW outpost consequences on the NW Citadel final fight, 7 artifacts (2 slots), 3 dynamic events, and 5 distinct Hackusis Prime missions (Aether Bastion optional).
- **Multi-Phase Bosses & Battle Simulator** — Warden Prime, Abyssal Archon (pylons + standalone), Singularity Overlord (multi-threshold safe, Campaign cheat conversion → `4s` stagger), plus isolated 96×96 Battle Simulator arena with snapshot return to the exact source world.
- **Beyond Singularity Endgame (`Aetheris Shard`)** — fractured moon orbiting Hackusis Prime unlocked immediately for migrated cleared campaigns, 3 missions (`Orbital Station Wreck`, `Relay Corridor`, `Singularity Fracture`), mastery reward `Gravity Anchor` (2×2, `180/s` power), and replayable seeded expeditions.
- **Performance, Visuals, Audio & Co-op** — spatial queries (`6.08×` faster median scan at 2,000 units headless), 4-state refinery/shipyard overlays, Low/Medium/High/Ultra quality presets (boss warnings always visible), rate-limited non-musical cues, `bundle.properties` localization, host-authorized `HOST`/`BUILDER`/`OBSERVER` roles, idempotent validation, dedicated headless tick loop, and Cross-Mod Compatibility screen.

## Installation
1. Install **Mindustry v8 (Build 160.9)** on desktop or Android.
2. Copy `build/libs/hackustry-reborn.jar` (universal Desktop + Android) into your Mindustry `mods/` directory — or `build/libs/hackustry-rebornDesktop.jar` for desktop only.
3. Restart Mindustry and open **Settings → Hackustry Reborn** or press **F8** in-game.

## Backups, Migration & Rollback
- Existing **v4.0.0** and **v5.0.0** saves remain protected: raw `SaveIO.load()` refuses ambiguous unversioned legacy payloads and directs players to **Hub → More → Save Migration & Backups**, which backs up and migrates into a **separate copy** without modifying the original save.
- Before destructive batch terrain/base edits, create a verified checkpoint in **Toolbox → Terrain**.
- **Rollback:** remove the v6 JAR and restore your backed-up `.msav` save and `v5.0.0` JAR; no player files are overwritten automatically.

## Controls
- `F8`: Open Hackustry Hub | `F7`: Command Palette | `F6`: Reset Time to `1×` | `Alt + Click`: Teleport (Unrestricted SP/Host).
- Touch/mobile: floating Hub button & dockable Radial Menu (`LEFT`/`RIGHT`, tap or hold toggle), Compact Layout & HUD Scale under **More → Visuals, Audio & Accessibility**.

## Build & Verify
```bash
./gradlew clean deploy auditRelease
./gradlew validateArchipelagoMap testArchipelagoRoundtrip testWavesAndBosses \
  testSaveProtection testReversibility testItemsWallsStorage testPlayModes \
  testEconomyAndOnboarding testCheatStudio testEditorAndCompare testArmySpawner \
  testTimeControls testTerrainAndCheckpoints testExpedition testArtifactsAndEvents \
  testSectorMissions testBossEncounters testBattleSimulator testPolishAndAssets \
  testCoopAndCrossMod benchmarkLargeBattles testBeyondSingularity
```

## Known Limits
- Automated verification runs in headless Mindustry v160.9 (`macOS aarch64`, JDK 21 targeting Java 17); live desktop/Android GUI rendering, audio mix feel, and multi-machine LAN TCP sessions remain **unverified** manually.
- `Call.clientPacketReliable` syncs full shared state on `PlayerJoin`; continuous per-tick client delta pushes are not yet implemented.
- Boss warning geometry renders at `Layer.effect + 5f`; secondary hazard projectile damage continues using each boss's existing `HackusatedUnits` weapons.
- `oneShotTurret` raw `100M` laser damage is not yet capped inside Campaign (`hypnoTower`, `teamChanger`, and `killSwitch` convert to `4s` stagger/interrupt).
