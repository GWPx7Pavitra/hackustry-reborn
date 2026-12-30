package hackustry.world;

import arc.files.*;
import arc.graphics.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import arc.util.noise.*;
import hackustry.content.*;
import hackustry.game.*;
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
        generateIntoWorld(ExpeditionEngine.DEFAULT_ARCHIPELAGO_SEED);
    }

    public static void generateIntoWorld(long expeditionSeed) {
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

        // 2. Expedition Roads (Singularity Plating) guiding players out to every biome fortress!
        // Carve roads BEFORE clearing pads, placing caches/fortresses, ores, pools, and the Omega Core,
        // and explicitly protect the entire 4x4 Omega Core footprint.
        carveRoad(tiles, cx, cy, cx + 108, cy + 108, HackusatedEnvironment.hackiumCrystalProp, cx, cy);
        carveRoad(tiles, cx, cy, cx + 108, cy - 108, HackusatedEnvironment.chronoObeliskProp, cx, cy);
        carveRoad(tiles, cx, cy, cx - 108, cy - 108, HackusatedEnvironment.voiditeShardProp, cx, cy);
        carveRoad(tiles, cx, cy, cx - 108, cy + 108, HackusatedEnvironment.voiditeShardProp, cx, cy);

        // 3. Central Player Starter Base pad (clear terrain/props before structures and starter ores)
        HackusisPlanetGenerator.clearPad(tiles, cx, cy, 22, HackusatedEnvironment.singularityPlating);

        // 4. Guarded Sentinel Outposts in NE, SE, SW + Hidden Derelict Caches!
        HackusisPlanetGenerator.buildRuinedCache(tiles, cx + 62, cy + 62, true);
        HackusisPlanetGenerator.buildRuinedCache(tiles, cx - 62, cy - 62, true);
        HackusisPlanetGenerator.buildSentinelFortress(tiles, cx + 108, cy + 108, 5, false); // NE Crystal Bastion
        HackusisPlanetGenerator.buildSentinelFortress(tiles, cx + 108, cy - 108, 5, false); // SE Chrono Stronghold
        HackusisPlanetGenerator.buildSentinelFortress(tiles, cx - 108, cy - 108, 7, false); // SW Void Outpost

        // 5. Colossal NW Final Boss Citadel (Singularity Overlord fortress!)
        int nwCx = cx - 108;
        int nwCy = cy + 108;
        HackusisPlanetGenerator.buildSentinelFortress(tiles, nwCx, nwCy, 9, true);
        HackusisPlanetGenerator.stampOrePatch(tiles, cx - 80, cy + 108, 5, HackusatedEnvironment.oreNullIngot);
        HackusisPlanetGenerator.stampOrePatch(tiles, cx - 108, cy + 80, 5, HackusatedEnvironment.oreQuantumMatrix);

        // 6. Starter ore patches inside the central pad (clear of the 4x4 Omega Core footprint and roads)
        HackusisPlanetGenerator.stampOrePatch(tiles, cx - 14, cy, 4, HackusatedEnvironment.oreHackium);
        HackusisPlanetGenerator.stampOrePatch(tiles, cx + 14, cy, 4, HackusatedEnvironment.oreAetherCrystal);
        HackusisPlanetGenerator.stampOrePatch(tiles, cx, cy - 14, 4, Blocks.oreCopper);
        HackusisPlanetGenerator.stampOrePatch(tiles, cx, cy + 14, 4, Blocks.oreLead);

        // 7. Accessible Molten Hackium pool just west of the central pad (clear shore walkway from base)
        stampLiquidPool(tiles, cx - 28, cy, 4, 6, HackusatedEnvironment.poolLiquidHackium, cx, cy);

        // Guarantee all 6 custom liquid pools and all 8 custom ores survive the final terrain pass
        ensureMinimumPool(tiles, HackusatedEnvironment.poolHyperCoolant, cx, cy + 28, 4, 6, cx, cy);
        ensureMinimumPool(tiles, HackusatedEnvironment.poolLiquidHackium, cx - 28, cy, 4, 6, cx, cy);
        ensureMinimumPool(tiles, HackusatedEnvironment.poolOmegaSerum, cx + 48, cy + 36, 4, 6, cx, cy);
        ensureMinimumPool(tiles, HackusatedEnvironment.poolChronoFluid, cx + 48, cy - 36, 4, 6, cx, cy);
        ensureMinimumPool(tiles, HackusatedEnvironment.poolVoidPlasma, cx - 48, cy - 36, 4, 6, cx, cy);
        ensureMinimumPool(tiles, HackusatedEnvironment.poolNullSludge, cx - 48, cy + 36, 4, 6, cx, cy);

        ensureMinimumOre(tiles, HackusatedEnvironment.oreHackium, cx - 14, cy, 4, cx, cy);
        ensureMinimumOre(tiles, HackusatedEnvironment.oreAetherCrystal, cx + 14, cy, 4, cx, cy);
        ensureMinimumOre(tiles, HackusatedEnvironment.oreOmegaAlloy, cx + 40, cy + 24, 4, cx, cy);
        ensureMinimumOre(tiles, HackusatedEnvironment.oreChronosShard, cx + 40, cy - 24, 4, cx, cy);
        ensureMinimumOre(tiles, HackusatedEnvironment.oreGlitchDust, cx - 40, cy - 24, 4, cx, cy);
        ensureMinimumOre(tiles, HackusatedEnvironment.oreVoidite, cx - 56, cy - 24, 4, cx, cy);
        ensureMinimumOre(tiles, HackusatedEnvironment.oreNullIngot, cx - 80, cy + 108, 5, cx, cy);
        ensureMinimumOre(tiles, HackusatedEnvironment.oreQuantumMatrix, cx - 108, cy + 80, 5, cx, cy);

        // 7b. Seeded optional expedition sites (Refinery, Crashed Ship, Sealed Bunker) + side trails!
        ExpeditionEngine.placeSeededSites(tiles, expeditionSeed);

        // 8. Place the central 4x4 Sharded Omega Core LAST on a verified-clear footprint.
        int coreSize = HackusatedBlocks.hackusatedCore.size;
        int coreOff = HackusisPlanetGenerator.footprintOffset(coreSize);
        for (int dx = 0; dx < coreSize; dx++) {
            for (int dy = 0; dy < coreSize; dy++) {
                Tile ct = tiles.getn(cx + coreOff + dx, cy + coreOff + dy);
                ct.setFloor(HackusatedEnvironment.singularityPlating);
                ct.setOverlay(Blocks.air);
                ct.setBlock(Blocks.air);
            }
        }
        tiles.getn(cx, cy).setBlock(HackusatedBlocks.hackusatedCore, Team.sharded, 0);

        // 9. Configure Map Metadata & Escalating Boss Rules!
        Vars.state.rules = new Rules();
        Vars.state.rules.waves = true;
        Vars.state.rules.waveTimer = true;
        Vars.state.rules.waveTeam = Team.crux;
        Vars.state.rules.fog = true;
        Vars.state.rules.staticFog = true;
        Vars.state.rules.lighting = true;
        Vars.state.rules.ambientLight = Color.valueOf("1b2236b0");
        int nwSpawnY = HackusisPlanetGenerator.fortressSpawnY(SIZE, nwCy, true);
        Tile nwSpawnTile = tiles.getn(nwCx, nwSpawnY);
        if (nwSpawnTile.overlay() != Blocks.spawn) {
            throw new IllegalStateException("Expected NW Citadel spawn marker at (" + nwCx + "," + nwSpawnY + ")");
        }
        Seq<SpawnGroup> spawns = HackusisPlanetGenerator.buildWaves(4);
        int boundOverlords = 0;
        for (SpawnGroup group : spawns) {
            if (group.type == HackusatedUnits.singularityOverlord) {
                // Standard Archipelago binds the Overlord to the single NW Citadel approach marker.
                group.spawn = nwSpawnTile.pos();
                boundOverlords++;
            }
        }
        if (boundOverlords != 1) {
            throw new IllegalStateException("Expected 1 Singularity Overlord group on Archipelago, got " + boundOverlords);
        }
        Vars.state.rules.spawns = spawns;
        Vars.state.rules.winWave = 25;
        Vars.state.rules.tags.put("name", "Hackusis Archipelago");
        Vars.state.rules.tags.put("author", "Hackustry Reborn");
        Vars.state.rules.tags.put("description", "360x360 5-biome exploration map with ALL 8 custom ores, ALL 6 liquid pools, Sentinel fortresses, seeded expedition sites, and the NW Singularity Overlord Boss Citadel!");
        ExpeditionEngine.persistToRules(Vars.state.rules);
        Vars.state.map = new Map(StringMap.of(
            "name", "Hackusis Archipelago",
            "author", "Hackustry Reborn",
            "description", "360x360 5-biome exploration map with ALL 8 custom ores, ALL 6 liquid pools, Sentinel fortresses, and the NW Singularity Overlord Boss Citadel!"
        ));
        Vars.world.endMapLoad();
    }

    private static boolean isProtectedCoreTile(int tx, int ty, int coreCx, int coreCy) {
        return HackusisPlanetGenerator.isInFootprint(tx, ty, coreCx, coreCy, HackusatedBlocks.hackusatedCore.size);
    }

    private static void carveRoad(Tiles tiles, int x0, int y0, int x1, int y1, Block marker, int coreCx, int coreCy) {
        int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            int px = Math.round(Mathf.lerp(x0, x1, t));
            int py = Math.round(Mathf.lerp(y0, y1, t));
            for (int dx = -2; dx <= 2; dx++) {
                for (int dy = -2; dy <= 2; dy++) {
                    int tx = px + dx, ty = py + dy;
                    if (!tiles.in(tx, ty) || isProtectedCoreTile(tx, ty, coreCx, coreCy)) continue;
                    Tile tile = tiles.getn(tx, ty);
                    tile.setFloor(HackusatedEnvironment.singularityPlating);
                    if (Math.abs(dx) <= 1 && Math.abs(dy) <= 1) tile.setBlock(Blocks.air);
                }
            }
            if (i > 24 && i < steps - 18 && i % 22 == 0 && tiles.in(px + 3, py) && !isProtectedCoreTile(px + 3, py, coreCx, coreCy)) {
                Tile m = tiles.getn(px + 3, py);
                if (!m.floor().isLiquid) m.setBlock(marker);
            }
        }
    }

    private static void stampLiquidPool(Tiles tiles, int px, int py, int poolRad, int shoreRad, Floor pool, int coreCx, int coreCy) {
        int pr2 = poolRad * poolRad;
        int sr2 = shoreRad * shoreRad;
        for (int dx = -shoreRad; dx <= shoreRad; dx++) {
            for (int dy = -shoreRad; dy <= shoreRad; dy++) {
                int d2 = dx * dx + dy * dy;
                if (d2 > sr2) continue;
                int tx = px + dx, ty = py + dy;
                if (tx < 2 || ty < 2 || tx >= tiles.width - 2 || ty >= tiles.height - 2) continue;
                if (isProtectedCoreTile(tx, ty, coreCx, coreCy)) continue;
                Tile tile = tiles.getn(tx, ty);
                if (tile.build != null || tile.overlay() == Blocks.spawn) continue;
                if (d2 <= pr2) {
                    tile.setFloor(pool);
                    tile.setOverlay(Blocks.air);
                    tile.setBlock(Blocks.air);
                } else if (!tile.floor().isLiquid) {
                    // Keep the shore clear of cliffs and props so pumps can reach the pool directly.
                    tile.setBlock(Blocks.air);
                }
            }
        }
    }

    private static void ensureMinimumPool(Tiles tiles, Floor pool, int fx, int fy, int poolRad, int shoreRad, int coreCx, int coreCy) {
        if (countFloor(tiles, pool) > 0) return;
        stampLiquidPool(tiles, fx, fy, poolRad, shoreRad, pool, coreCx, coreCy);
        if (countFloor(tiles, pool) == 0) {
            throw new IllegalStateException("Required liquid pool missing after final terrain pass: " + pool.name);
        }
    }

    private static void ensureMinimumOre(Tiles tiles, Block ore, int ox, int oy, int rad, int coreCx, int coreCy) {
        if (countOverlay(tiles, ore) > 0) return;
        for (int dx = -rad; dx <= rad; dx++) {
            for (int dy = -rad; dy <= rad; dy++) {
                if (dx * dx + dy * dy > rad * rad) continue;
                int tx = ox + dx, ty = oy + dy;
                if (tx < 2 || ty < 2 || tx >= tiles.width - 2 || ty >= tiles.height - 2) continue;
                if (isProtectedCoreTile(tx, ty, coreCx, coreCy)) continue;
                Tile tile = tiles.getn(tx, ty);
                if (!tile.floor().isLiquid && tile.build == null && tile.overlay() != Blocks.spawn) {
                    tile.setOverlay(ore);
                }
            }
        }
        if (countOverlay(tiles, ore) == 0) {
            throw new IllegalStateException("Required custom ore missing after final terrain pass: " + ore.name);
        }
    }

    private static int countFloor(Tiles tiles, Floor target) {
        int count = 0;
        for (int x = 0; x < tiles.width; x++) {
            for (int y = 0; y < tiles.height; y++) {
                if (tiles.getn(x, y).floor() == target) count++;
            }
        }
        return count;
    }

    private static int countOverlay(Tiles tiles, Block target) {
        int count = 0;
        for (int x = 0; x < tiles.width; x++) {
            for (int y = 0; y < tiles.height; y++) {
                if (tiles.getn(x, y).overlay() == target) count++;
            }
        }
        return count;
    }

    public static void exportMsav(Fi dest) {
        generateIntoWorld();
        try {
            if (dest.parent() != null) dest.parent().mkdirs();
            MapIO.writeMap(dest, Vars.state.map);
        } catch (java.io.IOException e) {
            throw new RuntimeException("Failed to write map: " + dest, e);
        }
    }
}
