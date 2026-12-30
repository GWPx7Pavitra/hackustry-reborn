# Changelog

## v6.0.0-rc1 — Beyond Singularity (Release Candidate)

Linear roadmap implementation on top of `v5.0.0` (`f970c13`), targeting Mindustry v160.9 and Java 17 bytecode. No git tags or GitHub releases published yet pending manual review.

- **Part 01** (`e2d112b`): Repaired 360×360 Archipelago map, Omega Core footprint, accessible Molten Hackium pool, repeatable map validator/roundtrip tasks.
- **Part 02** (`9464024`): Fixed wave schedules, tier resolution, boss warning timing, single NW Overlord binding, and `BossTracker` lifecycle.
- **Part 03** (`94442ed`): Protected v4/v5 saves with revision-1 builds, missing-ID preservation, and separate-copy migration UI.
- **Part 04** (`ccb2d6e`): Made cheats reversible across worlds with category separation, explicit `false` persistence, and `ConfigIO` v2/v1.
- **Part 05** (`8eaca85`): Repaired item stats, laser turret widths, guaranteed `ReflectWallBuild` deflection with anti-recursion, and core-linked vaults.
- **Part 06** (`42a871b`): Separated `Campaign`, `Assisted`, `Unrestricted`, and `Legacy` play modes with starter gear and `rules.tags` persistence.
- **Part 07** (`a7d973e`): Built first-10-minutes onboarding flow, Survey Beacon choice, pumps/conduits, capped liquid benefits, and 115-node acyclic TechTree.
- **Part 08** (`ca826ff`): Added Command Palette (`F7`), Profiles, Active Strip cancel, Radial Menu, and conflict-checked keybinds.
- **Part 09** (`af297a4`): Upgraded Content Inspector with mod filters, unit/turret comparison, isolated single-unit editing, and shared-projectile copy-on-write cloning.
- **Part 10** (`00418d1`): Added Army Spawner & Wave Designer with seeded formations, validation, tick-spread cancel, and per-tag cleanup.
- **Part 11** (`1dca46c`): Unified tactical time controls (`0×..16×`), offline exact 1-tick step, prior `Time.deltaimpl` chaining, time bubbles, and per-instance projectile stasis.
- **Part 12** (`ed7d41e`): Added verified checkpoints, separate-copy restore, full mod-filtered terrain search, 5 brush shapes, seeded veins/lakes, zero-duplication base move/rotate, and bounded undo/redo (`32`).
- **Part 13** (`adce91b`): Turned Archipelago into a seeded expedition with 3 optional site types, side trails, survey pulse fog gating, journal, and NE/SE/SW outpost consequences on the final fight.
- **Part 14** (`e45bfe8`): Implemented 7 tactical artifacts (2 slots, cooldowns, non-stacking bonuses) and extensible Dynamic Event Scheduler (3 events, single-claim host rewards).
- **Part 15** (`33a7cda`): Unified all 5 Hackusis Prime sector missions, Aether Bastion optionality, spoiler-free HUD, recovery notes, and duplicate-reward prevention.
- **Part 16** (`9d808d4`): Built multi-phase `BossEncounterController` for Warden Prime, Abyssal Archon (pylons + standalone), and Singularity Overlord with Campaign instant-cheat stagger conversion.
- **Part 17** (`8abf2d8`): Added isolated 96×96 Battle Simulator arena with 3 presets, non-double-counted stats, comparison, JSON export, and source-world snapshot restoration.
- **Part 18** (`b6a5b21`): Added 4-state refinery/shipyard overlays, directional conveyor chevrons, layered warning cues, quality presets, accessibility settings, rate-limited cues, and `bundle.properties` keys.
- **Part 19** (`0851a35`): Centralized co-op host validation (`HOST`/`BUILDER`/`OBSERVER`), idempotency, `Jval` late-join sync, dedicated headless server tick loop, and Cross-Mod Compatibility screen.
- **Part 20** (`1300a44`): Replaced whole-world aura scans with spatial `Units.nearbyEnemies` + reusable buffers and throttled `BossTracker` (`6.08×` faster median scan at 2,000 units headless) + adaptive particle shedding.
- **Part 21** (`7364bb5`): Added post-campaign fractured moon `Aetheris Shard` (`3` linked sectors), immediate unlock for cleared campaigns, `Gravity Anchor` mastery reward (`2×2`, `180/s` power), and seeded replayable expeditions.
- **Part 22**: Clean rebuild, desktop + universal Android JAR (`d8` verified), Java 17 bytecode audit, live registration audit, full 22-task release verification matrix, updated docs & metadata.
