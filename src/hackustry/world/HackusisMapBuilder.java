package hackustry.world;

import arc.files.*;
import arc.graphics.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import arc.util.noise.*;
import hackustry.content.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.io.*;
import mindustry.maps.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;

/** Deterministic builder creating the giant 360x360 "Hackusis Archipelago" exploration map (.msav). */
public final class HackusisMapBuilder {
    public static final int SIZE = 360;

    private HackusisMapBuilder() {}

    public static void generateIntoWorld() {
        Vars.world.beginMapLoad();
        Tiles tiles = Vars.world.resize(SIZE, SIZE);
        Rand rand = new Rand(9001);
        int cx = SIZE / 2;
        int cy = SIZE / 2;

        // 1. 5 explorable quadrant biomes around central Quantum Landing ring!
        for (int x = 0; x < SIZE; x++) {
            for (int y = 0; y < SIZE; y++) {
                float dist = Mathf.dst(x, y, cx, cy);
                float elev = Simplex.noise2d(901, 5, 0.55, 1.0 / 42.0, x, y);
                float pool = Simplex.noise2d(999, 3, 0.5, 1.0 / 28.0, x, y);

                Floor fl;
                if (dist < 46f) {
                    fl = HackusatedEnvironment.obsidianFloor;
                } else if (x >= cx && y >= cy) {
                    fl = HackusatedEnvironment.aetherSlate; // NE: Crystal Basin
                } else if (x >= cx && y < cy) {
                    fl = HackusatedEnvironment.chronoSand;  // SE: Chrono Canyons
                } else if (x < cx && y < cy) {
                    fl = HackusatedEnvironment.glitchShale; // SW: Glitch/Void Trench
                } else {
                    fl = HackusatedEnvironment.voidBasalt;  // NW: Boss Singularity Citadel
                }

                Block wall = Blocks.air;
                Block ov = Blocks.air;

                if (pool < 0.22f && dist > 26f) {
                    if (dist < 46f) fl = HackusatedEnvironment.poolHyperCoolant;
                    else if (x >= cx && y >= cy) fl = HackusatedEnvironment.poolOmegaSerum;
                    else if (x >= cx && y < cy) fl = HackusatedEnvironment.poolChronoFluid;
                    else if (x < cx && y < cy) fl = HackusatedEnvironment.poolVoidPlasma;
                    else fl = HackusatedEnvironment.poolNullSludge;
                } else if (elev > 0.78f && dist > 24f) {
                    wall = fl.wall != null ? fl.wall : HackusatedEnvironment.obsidianWall;
                } else if (rand.chance(0.014) && dist > 24f) {
                    wall = x < cx ? HackusatedEnvironment.voiditeShardProp : HackusatedEnvironment.hackiumCrystalProp;
                }

                if (wall == Blocks.air && !fl.isLiquid) {
                    float oreN = Simplex.noise2d(777, 2, 0.5, 1.0 / 12.0, x, y);
                    if (oreN > 0.74f) {
                        if (dist < 46f) ov = rand.chance(0.5) ? HackusatedEnvironment.oreHackium : HackusatedEnvironment.oreAetherCrystal;
                        else if (x >= cx && y >= cy) ov = rand.chance(0.6) ? HackusatedEnvironment.oreOmegaAlloy : HackusatedEnvironment.oreAetherCrystal;
                        else if (x >= cx && y < cy) ov = rand.chance(0.6) ? HackusatedEnvironment.oreChronosShard : HackusatedEnvironment.oreGlitchDust;
                        else if (x < cx && y < cy) ov = rand.chance(0.65) ? HackusatedEnvironment.oreVoidite : HackusatedEnvironment.oreGlitchDust;
                        else ov = rand.chance(0.55) ? HackusatedEnvironment.oreNullIngot : HackusatedEnvironment.oreQuantumMatrix;
                    }
                }

                tiles.set(x, y, new Tile(x, y, fl, ov, wall));
            }
        }

        // 2. Central Player Starter Base (Omega Core + starter ores + coolant pool!)
        HackusisPlanetGenerator.clearPad(tiles, cx, cy, 22, HackusatedEnvironment.singularityPlating);
        tiles.getn(cx, cy).setBlock(HackusatedBlocks.hackusatedCore, Team.sharded, 0);
        HackusisPlanetGenerator.stampOrePatch(tiles, cx - 14, cy, 4, HackusatedEnvironment.oreHackium);
        HackusisPlanetGenerator.stampOrePatch(tiles, cx + 14, cy, 4, HackusatedEnvironment.oreAetherCrystal);
        HackusisPlanetGenerator.stampOrePatch(tiles, cx, cy - 14, 4, Blocks.oreCopper);
        HackusisPlanetGenerator.stampOrePatch(tiles, cx, cy + 14, 4, Blocks.oreLead);

        // 3. Expedition Roads (Singularity Plating) guiding players out to every biome fortress!
        carveRoad(tiles, cx, cy, cx + 108, cy + 108, HackusatedEnvironment.hackiumCrystalProp);
        carveRoad(tiles, cx, cy, cx + 108, cy - 108, HackusatedEnvironment.chronoObeliskProp);
        carveRoad(tiles, cx, cy, cx - 108, cy - 108, HackusatedEnvironment.voiditeShardProp);
        carveRoad(tiles, cx, cy, cx - 108, cy + 108, HackusatedEnvironment.voiditeShardProp);

        // 4. Guarded Sentinel Outposts in NE, SE, SW + Hidden Derelict Caches!
        HackusisPlanetGenerator.buildRuinedCache(tiles, cx + 62, cy + 62, true);
        HackusisPlanetGenerator.buildRuinedCache(tiles, cx - 62, cy - 62, true);
        HackusisPlanetGenerator.buildSentinelFortress(tiles, cx + 108, cy + 108, 5, false); // NE Crystal Bastion
        HackusisPlanetGenerator.buildSentinelFortress(tiles, cx + 108, cy - 108, 5, false); // SE Chrono Stronghold
        HackusisPlanetGenerator.buildSentinelFortress(tiles, cx - 108, cy - 108, 7, false); // SW Void Outpost

        // 5. Colossal NW Final Boss Citadel (Singularity Overlord fortress!)
        HackusisPlanetGenerator.buildSentinelFortress(tiles, cx - 108, cy + 108, 9, true);
        HackusisPlanetGenerator.stampOrePatch(tiles, cx - 80, cy + 108, 5, HackusatedEnvironment.oreNullIngot);
        HackusisPlanetGenerator.stampOrePatch(tiles, cx - 108, cy + 80, 5, HackusatedEnvironment.oreQuantumMatrix);

        // 5. Configure Map Metadata & Escalating Boss Rules!
        Vars.state.rules = new Rules();
        Vars.state.rules.waves = true;
        Vars.state.rules.waveTimer = true;
        Vars.state.rules.waveTeam = Team.crux;
        Vars.state.rules.fog = true;
        Vars.state.rules.staticFog = true;
        Vars.state.rules.lighting = true;
        Vars.state.rules.ambientLight = Color.valueOf("1b2236b0");
        Vars.state.rules.spawns = HackusisPlanetGenerator.buildWaves(4);
        Vars.state.rules.winWave = 25;
        Vars.state.rules.tags.put("name", "Hackusis Archipelago");
        Vars.state.rules.tags.put("author", "Hackustry Reborn");
        Vars.state.rules.tags.put("description", "360x360 5-biome exploration map with ALL 8 custom ores, ALL 6 liquid pools, Sentinel fortresses, and the NW Singularity Overlord Boss Citadel!");
        Vars.state.map = new Map(StringMap.of(
            "name", "Hackusis Archipelago",
            "author", "Hackustry Reborn",
            "description", "360x360 5-biome exploration map with ALL 8 custom ores, ALL 6 liquid pools, Sentinel fortresses, and the NW Singularity Overlord Boss Citadel!"
        ));
        Vars.world.endMapLoad();
    }

    private static void carveRoad(Tiles tiles, int x0, int y0, int x1, int y1, Block marker) {
        int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            int px = Math.round(Mathf.lerp(x0, x1, t));
            int py = Math.round(Mathf.lerp(y0, y1, t));
            for (int dx = -2; dx <= 2; dx++) {
                for (int dy = -2; dy <= 2; dy++) {
                    int tx = px + dx, ty = py + dy;
                    if (!tiles.in(tx, ty)) continue;
                    Tile tile = tiles.getn(tx, ty);
                    tile.setFloor(HackusatedEnvironment.singularityPlating);
                    if (Math.abs(dx) <= 1 && Math.abs(dy) <= 1) tile.setBlock(Blocks.air);
                }
            }
            if (i > 16 && i < steps - 18 && i % 22 == 0 && tiles.in(px + 3, py)) {
                Tile m = tiles.getn(px + 3, py);
                if (!m.floor().isLiquid) m.setBlock(marker);
            }
        }
    }

    public static void exportMsav(Fi dest) {
        generateIntoWorld();
        try {
            MapIO.writeMap(dest, Vars.state.map);
        } catch (java.io.IOException e) {
            throw new RuntimeException("Failed to write map: " + dest, e);
        }
    }
}
