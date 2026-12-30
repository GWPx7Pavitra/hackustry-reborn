package hackustry.content;

import arc.graphics.*;
import hackustry.world.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.graphics.g3d.*;
import mindustry.maps.generators.*;
import mindustry.mod.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.meta.*;

/** New playable planet "Hackusis Prime" with 5 escalating explorable SectorPresets and boss attacks. */
public final class HackusatedPlanets {
    public static Planet hackusisPrime, aetherisShard;
    public static SectorPreset quantumLanding, chronoCanyons, aetherBastion, voidTrench, nullSingularity;
    public static SectorPreset orbitalWreck, relayCorridor, singularityFracture;

    private HackusatedPlanets() {}

    public static void load() {
        hackusisPrime = new Planet("hackusis-prime", Planets.sun, 1.15f, 2) {{
            localizedName = "Hackusis Prime";
            description = "A synthetic obsidian-crystal world rich in Hackium, Chronos Shards, Voidite, and Null Ingot — guarded by Sentinel fortresses and colossal boss dreadnoughts.";
            generator = new HackusisPlanetGenerator();
            meshLoader = () -> new HexMesh(this, 5);
            cloudMeshLoader = () -> new MultiMesh(
                new HexSkyMesh(this, 3, 0.25f, 0.14f, 5, Color.valueOf("3df5e6").a(0.62f), 2, 0.42f, 1f, 0.43f),
                new HexSkyMesh(this, 7, 0.65f, 0.16f, 5, Color.valueOf("ff4fd8").a(0.45f), 2, 0.44f, 1.2f, 0.46f)
            );
            alwaysUnlocked = true;
            accessible = true;
            visible = true;
            bloom = true;
            hasAtmosphere = true;
            atmosphereColor = Color.valueOf("3df5e6");
            landCloudColor = Color.valueOf("3df5e6");
            iconColor = Color.valueOf("3df5e6");
            atmosphereRadIn = 0.02f;
            atmosphereRadOut = 0.34f;
            orbitRadius = 56f;
            orbitSpacing = 2.5f;
            defaultEnv = Env.terrestrial | Env.oxygen;
            defaultCore = HackusatedBlocks.miniCore;
            startSector = 0;
            allowLaunchLoadout = true;
            allowLaunchSchematics = true;
            allowLaunchToNumbered = true;
            clearSectorOnLose = false;
            enemyBuildSpeedMultiplier = 0.7f;

            ruleSetter = r -> {
                r.waveTeam = Team.crux;
                r.waves = true;
                r.waveTimer = true;
                r.fog = true;
                r.staticFog = true;
                r.lighting = true;
                r.ambientLight = Color.valueOf("1b2236b0");
                r.placeRangeCheck = false;
                r.hideSpawns = false;
                r.coreDestroyClear = true;
                if (r.spawns == null || r.spawns.isEmpty()) {
                    r.spawns = HackusisPlanetGenerator.buildWaves(HackusisPlanetGenerator.resolveWaveTier(r.sector));
                }
            };
        }};

        Mods.LoadedMod self = Vars.mods != null ? Vars.mods.getMod("hackustry-reborn") : null;

        quantumLanding = makePreset("quantum-landing", self, 0, "Quantum Landing",
            "Starter obsidian basin containing Hackium, Aether Crystal, Hyper Coolant, and a hidden derelict cache to the northeast.",
            1, 10, 2.5f, true, true, false, false,
            r -> {
                r.spawns = HackusisPlanetGenerator.buildWaves(0);
                r.winWave = 10;
                r.fog = true;
                r.loadout = ItemStack.list(
                    Items.copper, 160,
                    Items.lead, 100,
                    HackusatedItems.hackium, 80,
                    HackusatedItems.aetherCrystal, 60
                );
            });

        chronoCanyons = makePreset("chrono-canyons", self, 1, "Chrono Canyons",
            "Golden canyon corridors rich in Chronos Shards and Glitch Dust. Features a guarded Sentinel outpost and Warden Prime boss wave!",
            3, 15, 2.0f, false, false, false, false,
            r -> { r.spawns = HackusisPlanetGenerator.buildWaves(1); r.winWave = 15; r.fog = true; });

        aetherBastion = makePreset("aether-bastion", self, 2, "Aether Bastion",
            "Optional crystalline side sector filled with Omega Alloy veins and Omega Serum healing springs. Prepare for heavy air & ground raids!",
            4, 18, 1.8f, false, false, false, false,
            r -> { r.spawns = HackusisPlanetGenerator.buildWaves(2); r.winWave = 18; r.fog = true; });

        voidTrench = makePreset("void-trench", self, 3, "Void Trench",
            "Dark attack sector teeming with Voidite veins, Void Plasma hazards, twin Sentinel fortresses, and the Abyssal Archon boss!",
            6, 20, 1.5f, false, false, true, false,
            r -> { r.attackMode = true; r.spawns = HackusisPlanetGenerator.buildWaves(3); r.fog = true; r.staticFog = true; });

        nullSingularity = makePreset("null-singularity", self, 4, "Null Singularity",
            "The final Sentinel Citadel protecting Null Ingot and Quantum Matrix reserves. Defeat multi-layered shields and the 500M HP Singularity Overlord!",
            9, 25, 1.4f, false, false, true, true,
            r -> {
                r.attackMode = true;
                r.spawns = HackusisPlanetGenerator.buildWaves(4);
                r.fog = true;
                r.staticFog = true;
                r.lighting = true;
                r.ambientLight = Color.valueOf("120e1ec8");
            });

        // ===== Post-campaign fractured moon: Aetheris Shard (Part 21 — Beyond Singularity) =====
        aetherisShard = new Planet("aetheris-shard", hackusisPrime, 0.55f, 1) {{
            localizedName = "Aetheris Shard";
            description = "A fractured crystalline moon orbiting Hackusis Prime — destination for Beyond Singularity. Unlocked automatically after capturing Null Singularity.";
            generator = new AetherisPlanetGenerator();
            meshLoader = () -> new HexMesh(this, 4);
            cloudMeshLoader = () -> new MultiMesh(
                new HexSkyMesh(this, 5, 0.4f, 0.16f, 4, Color.valueOf("ff4fd8").a(0.55f), 2, 0.4f, 1f, 0.4f)
            );
            alwaysUnlocked = false;
            accessible = false;
            visible = true;
            bloom = true;
            hasAtmosphere = true;
            atmosphereColor = Color.valueOf("ff4fd8");
            iconColor = Color.valueOf("3df5e6");
            orbitRadius = 9f;
            orbitSpacing = 1.5f;
            defaultEnv = Env.space | Env.terrestrial;
            defaultCore = HackusatedBlocks.miniCore;
            startSector = 0;
            allowLaunchLoadout = true;
            allowLaunchSchematics = true;
            clearSectorOnLose = false;
            ruleSetter = r -> {
                r.waveTeam = Team.crux;
                r.waves = true;
                r.waveTimer = true;
                r.fog = true;
                r.lighting = true;
                r.ambientLight = Color.valueOf("141022c0");
                if (r.spawns == null || r.spawns.isEmpty()) r.spawns = HackusisPlanetGenerator.buildWaves(4);
            };
        }};

        orbitalWreck = makeMoonPreset("orbital-wreck", self, 0, "Orbital Station Wreck",
            "Salvage a damaged orbital station under incoming debris warnings.",
            10, 12, 1.5f, false, false, false,
            r -> { r.spawns = HackusisPlanetGenerator.buildWaves(4); r.winWave = 12; r.fog = true; });
        relayCorridor = makeMoonPreset("relay-corridor", self, 1, "Relay Corridor",
            "Route active energy between distant relays while protecting supply convoys.",
            11, 16, 1.4f, false, false, false,
            r -> { r.spawns = HackusisPlanetGenerator.buildWaves(4); r.winWave = 16; r.fog = true; });
        singularityFracture = makeMoonPreset("singularity-fracture", self, 2, "Singularity Fracture",
            "Redirect a moving gravitational hazard toward the fortified enemy complex.",
            12, 20, 1.3f, false, true, true,
            r -> { r.attackMode = true; r.spawns = HackusisPlanetGenerator.buildWaves(4); r.fog = true; });
    }

    private static SectorPreset makeMoonPreset(String id, Mods.LoadedMod mod, int sectorId, String title, String desc,
                                               float diff, int capWave, float waveMult,
                                               boolean startUnlocked, boolean attack, boolean last,
                                               arc.func.Cons<Rules> ruleFn) {
        SectorPreset sp = new SectorPreset(id, mod);
        sp.localizedName = title;
        sp.description = desc;
        sp.difficulty = diff;
        sp.captureWave = capWave;
        sp.startWaveTimeMultiplier = waveMult;
        sp.alwaysUnlocked = startUnlocked;
        sp.isLastSector = last;
        sp.rules = ruleFn;
        sp.generator = new FileMapGenerator(sp) {
            @Override
            public void generate(Tiles tiles, WorldParams params) {
                if (aetherisShard.generator != null) {
                    aetherisShard.generator.generate(tiles, sp.sector, params);
                }
            }
        };
        sp.initialize(aetherisShard, sectorId, false);
        return sp;
    }

    private static SectorPreset makePreset(String id, Mods.LoadedMod mod, int sectorId, String title, String desc,
                                           float diff, int capWave, float waveMult,
                                           boolean startUnlocked, boolean addItems, boolean attack, boolean last,
                                           arc.func.Cons<Rules> ruleFn) {
        SectorPreset sp = new SectorPreset(id, mod);
        sp.localizedName = title;
        sp.description = desc;
        sp.difficulty = diff;
        sp.captureWave = capWave;
        sp.startWaveTimeMultiplier = waveMult;
        sp.alwaysUnlocked = startUnlocked;
        sp.addStartingItems = addItems;
        sp.isLastSector = last;
        sp.rules = ruleFn;
        sp.generator = new FileMapGenerator(sp) {
            @Override
            public void generate(Tiles tiles, WorldParams params) {
                if (hackusisPrime.generator != null) {
                    hackusisPrime.generator.generate(tiles, sp.sector, params);
                }
            }
        };
        sp.initialize(hackusisPrime, sectorId, false);
        return sp;
    }
}
