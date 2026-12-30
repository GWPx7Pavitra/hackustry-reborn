import arc.*;
import arc.backend.headless.*;
import arc.files.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.*;
import mindustry.io.*;
import mindustry.maps.*;
import mindustry.mod.*;
import mindustry.ui.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;

import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.zip.*;

/**
 * Repeatable headless Mindustry tool (pinned via build.gradle.kts) for exporting,
 * validating, and round-trip testing Hackusis Archipelago in an isolated directory.
 */
public final class ArchipelagoMapTool {
    private static final int EXPECTED_SIZE = 360;
    private static final int CORE_X = 180;
    private static final int CORE_Y = 180;
    private static final String MOD_ID = "hackustry-reborn";
    private static final String MAP_ENTRY = "maps/hackusis-archipelago.msav";
    private static final String EXPECTED_MAP_NAME = "Hackusis Archipelago";
    private static final String EXPECTED_AUTHOR = "Hackustry Reborn";

    private static final String[] EXPECTED_ORES = {
        "hackustry-reborn-ore-hackium",
        "hackustry-reborn-ore-aether-crystal",
        "hackustry-reborn-ore-glitch-dust",
        "hackustry-reborn-ore-chronos-shard",
        "hackustry-reborn-ore-omega-alloy",
        "hackustry-reborn-ore-voidite",
        "hackustry-reborn-ore-quantum-matrix",
        "hackustry-reborn-ore-null-ingot"
    };

    private static final String[] EXPECTED_POOLS = {
        "hackustry-reborn-pool-hyper-coolant",
        "hackustry-reborn-pool-liquid-hackium",
        "hackustry-reborn-pool-chrono-fluid",
        "hackustry-reborn-pool-omega-serum",
        "hackustry-reborn-pool-void-plasma",
        "hackustry-reborn-pool-null-sludge"
    };

    private static final String OMEGA_CORE_ID = "hackustry-reborn-hackusated-core";
    private static final String SENTINEL_DOME_ID = "hackustry-reborn-sentinel-dome";
    private static final String SENTINEL_TURRET_ID = "hackustry-reborn-sentinel-turret";
    private static final String SENTINEL_WALL_ID = "hackustry-reborn-sentinel-wall";

    private static final int[][] FORTRESS_SPECS = {
        // {cx, cy, wRad, rad, bossCitadel (1/0)}
        {288, 288, 10, 12, 0},
        {288, 72, 10, 12, 0},
        {72, 72, 10, 12, 0},
        {72, 288, 14, 18, 1}
    };

    private static final int[][] CACHE_CENTERS = {
        {242, 242},
        {118, 118}
    };

    private ArchipelagoMapTool() {}

    public static void main(String[] args) {
        if (args.length < 3) {
            System.err.println("Usage: ArchipelagoMapTool <export|validate|roundtrip> <modJar> <workDir> [outputMsav]");
            System.exit(2);
        }

        String mode = args[0];
        File modJar = new File(args[1]).getAbsoluteFile();
        File workDir = new File(args[2]).getAbsoluteFile();
        File outputMsav = args.length >= 4 ? new File(args[3]).getAbsoluteFile() : null;

        if (!modJar.isFile()) {
            fail("Mod JAR not found: " + modJar);
        }

        File dataDir = new File(workDir, "config-" + mode);
        deleteRecursively(dataDir);
        File modsDir = new File(dataDir, "mods");
        if (!modsDir.mkdirs() && !modsDir.isDirectory()) {
            fail("Unable to create isolated mods directory: " + modsDir);
        }

        try {
            copyFile(modJar, new File(modsDir, "hackustry-reborn.jar"));
        } catch (IOException e) {
            throw new RuntimeException("Failed to stage mod JAR into isolated directory", e);
        }

        Vars.platform = new Platform() {};
        Vars.net = new mindustry.net.Net(Vars.platform.getNet());
        Log.logger = (level, text) -> System.out.println("[" + level.name() + "] " + text);

        new HeadlessApplication(new ApplicationListener() {
            @Override
            public void init() {
                int exitCode = 0;
                try {
                    bootHeadless(new Fi(dataDir));
                    switch (mode) {
                        case "export" -> {
                            if (outputMsav == null) fail("export mode requires outputMsav path");
                            runExport(outputMsav);
                        }
                        case "validate" -> runValidate(modJar, workDir);
                        case "roundtrip" -> runRoundtrip(modJar, workDir, dataDir);
                        default -> fail("Unknown mode: " + mode);
                    }
                } catch (Throwable t) {
                    t.printStackTrace(System.err);
                    exitCode = 1;
                } finally {
                    System.exit(exitCode);
                }
            }
        }, err -> {
            err.printStackTrace(System.err);
            System.exit(1);
        });
    }

    private static void bootHeadless(Fi dataDir) {
        Core.settings.setDataDirectory(dataDir);
        Vars.loadLocales = false;
        Vars.headless = true;
        Vars.loadSettings();
        Vars.init();
        UI.loadColors();
        Fonts.loadContentIconsHeadless();
        Vars.content.createBaseContent();
        Vars.mods.loadScripts();
        Vars.content.createModContent();
        Vars.content.init();
        Vars.mods.loadModPatches();

        if (Vars.mods.hasContentErrors()) {
            for (Mods.LoadedMod mod : Vars.mods.list()) {
                if (mod.hasContentErrors()) {
                    System.err.println("Content errors in mod: " + mod.name);
                    for (mindustry.ctype.Content c : mod.erroredContent) {
                        System.err.println("  - " + c + ": " + c.minfo.baseError);
                    }
                }
            }
            fail("Mods reported content errors during headless boot.");
        }

        Vars.bases.load();
        Vars.logic = new Logic();
        Vars.mods.eachClass(Mod::init);

        Mods.LoadedMod mod = Vars.mods.getMod(MOD_ID);
        if (mod == null || mod.loader == null) {
            fail("Expected mod not loaded: " + MOD_ID);
        }
    }

    private static void runExport(File outputMsav) throws Exception {
        Class<?> builderClass = loadModClass("hackustry.world.HackusisMapBuilder");
        Method exportMsav = builderClass.getMethod("exportMsav", Fi.class);
        Fi dest = new Fi(outputMsav);
        exportMsav.invoke(null, dest);
        if (!outputMsav.isFile() || outputMsav.length() == 0) {
            fail("Exported map file missing or empty: " + outputMsav);
        }
        File backup = new File(outputMsav.getParentFile(), outputMsav.getName().replace(".msav", "-backup.msav"));
        if (backup.exists()) {
            fail("Unexpected backup file created next to exported map: " + backup);
        }
        System.out.println("EXPORT_OK file=" + outputMsav + " bytes=" + outputMsav.length());
    }

    private static void runValidate(File modJar, File workDir) throws Exception {
        File extracted = extractMapFromJar(modJar, new File(workDir, "extracted-validate/hackusis-archipelago.msav"));
        mindustry.maps.Map map = MapIO.createMap(new Fi(extracted), true);
        assertEquals("Map metadata name", EXPECTED_MAP_NAME, map.name());
        assertEquals("Map metadata author", EXPECTED_AUTHOR, map.author());
        assertEquals("Map metadata width", EXPECTED_SIZE, map.width);
        assertEquals("Map metadata height", EXPECTED_SIZE, map.height);

        MapIO.loadMap(map);
        MapCounts counts = inspectLoadedWorld("JAR_MAP", true);
        assertArchipelagoCounts("JAR_MAP", counts, false);
        assertOverlordSpawnBinding("JAR_MAP", map.rules().spawns);

        runFortressRegressionChecks();
        System.out.println("VALIDATE_OK");
    }

    private static void runRoundtrip(File modJar, File workDir, File dataDir) throws Exception {
        File extracted = extractMapFromJar(modJar, new File(workDir, "extracted-roundtrip/hackusis-archipelago.msav"));
        mindustry.maps.Map map = MapIO.createMap(new Fi(extracted), true);
        MapIO.loadMap(map);
        Vars.state.rules = map.rules();
        Vars.state.map = map;

        MapCounts before = inspectLoadedWorld("ROUND_START", true);
        assertArchipelagoCounts("ROUND_START", before, false);

        // Place a player building on the open starter pad next to the Omega Core.
        int buildX = CORE_X + 5;
        int buildY = CORE_Y;
        Tile buildTile = Vars.world.tiles.getn(buildX, buildY);
        assertTrue("Build test tile must start empty", buildTile.block() == Blocks.air && buildTile.build == null && !buildTile.floor().isLiquid);
        buildTile.setBlock(Blocks.copperWall, Team.sharded, 0);
        assertTrue("Build test tile must hold copperWall", buildTile.block() == Blocks.copperWall && buildTile.team() == Team.sharded);

        Fi saveFile = new Fi(new File(dataDir, "saves/disposable-round.msav"));
        saveFile.parent().mkdirs();
        SaveIO.save(saveFile);
        assertTrue("Disposable save must exist", saveFile.exists() && saveFile.length() > 0);

        // Wipe the live world before reloading so assertions prove data came from the save file.
        Vars.world.resize(12, 12);
        assertEquals("World reset check", 12, Vars.world.tiles.width);

        SaveIO.load(saveFile);
        MapCounts after = inspectLoadedWorld("ROUND_RELOAD", true);
        assertArchipelagoCounts("ROUND_RELOAD", after, true);
        assertOverlordSpawnBinding("ROUND_RELOAD", Vars.state.rules.spawns);

        Tile reloadedBuildTile = Vars.world.tiles.getn(buildX, buildY);
        assertTrue("Reloaded test block must persist", reloadedBuildTile.block() == Blocks.copperWall && reloadedBuildTile.team() == Team.sharded);
        System.out.println("ROUNDTRIP_OK save=" + saveFile.file().getAbsolutePath() + " built=(" + buildX + "," + buildY + ")");
    }

    private static void runFortressRegressionChecks() throws Exception {
        Class<?> genClass = loadModClass("hackustry.world.HackusisPlanetGenerator");
        Method buildFortress = genClass.getMethod("buildSentinelFortress", Tiles.class, int.class, int.class, int.class, boolean.class);

        checkFortressCase("OUTPOST_CENTER", buildFortress, 64, 64, 32, 32, 5, false);
        checkFortressCase("CITADEL_CENTER", buildFortress, 64, 64, 32, 32, 9, true);
        checkFortressCase("OUTPOST_EDGE_SW", buildFortress, 64, 64, 0, 0, 5, false);
        checkFortressCase("OUTPOST_EDGE_NE", buildFortress, 64, 64, 63, 63, 5, false);
        checkFortressCase("CITADEL_EDGE_NW", buildFortress, 64, 64, 0, 63, 9, true);
        System.out.println("FORTRESS_REGRESSION_OK");
    }

    private static void checkFortressCase(String label, Method buildFortress, int w, int h, int cx, int cy, int diff, boolean bossCitadel) throws Exception {
        Vars.world.beginMapLoad();
        Tiles tiles = Vars.world.resize(w, h);
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                tiles.set(x, y, new Tile(x, y, Blocks.stone, Blocks.air, Blocks.air));
            }
        }
        buildFortress.invoke(null, tiles, cx, cy, diff, bossCitadel);
        Vars.world.endMapLoad();

        MapCounts c = inspectLoadedWorld(label, false);
        assertEquals(label + " cruxCores", 1, c.cruxCores);
        assertEquals(label + " sentinelDomes", bossCitadel ? 2 : 1, c.sentinelDomes);
        assertEquals(label + " sentinelTurrets", bossCitadel ? 8 : 4, c.sentinelTurrets);
        assertEquals(label + " sentinelWalls", bossCitadel ? 44 : 28, c.sentinelWalls);
        assertEquals(label + " spawns", 1, c.spawns);

        // Locate placed core center (may be clamped for edge cases) and verify gates + dome/turret separation.
        int actualCx = c.cruxCoreCoords.get(0)[0];
        int actualCy = c.cruxCoreCoords.get(0)[1];
        int wRad = bossCitadel ? 14 : 10;
        verifyFortressGates(label, tiles, actualCx, actualCy, wRad);

        // Verify every Sentinel dome center is well separated from every Sentinel turret center.
        for (int[] dome : c.domeCoords) {
            for (int[] turret : c.turretCoords) {
                float dist = Mathf.dst(dome[0], dome[1], turret[0], turret[1]);
                assertTrue(label + " dome (" + dome[0] + "," + dome[1] + ") too close to turret (" + turret[0] + "," + turret[1] + ") dist=" + dist, dist >= 3f);
            }
        }
    }

    private static MapCounts inspectLoadedWorld(String label, boolean fullArchipelagoChecks) {
        Tiles tiles = Vars.world.tiles;
        MapCounts c = new MapCounts();
        c.width = tiles.width;
        c.height = tiles.height;

        // Track claimed footprint ownership to detect any overlap or broken multiblock linkage.
        mindustry.gen.Building[][] owner = new mindustry.gen.Building[tiles.width][tiles.height];
        int centerCount = 0;

        for (int x = 0; x < tiles.width; x++) {
            for (int y = 0; y < tiles.height; y++) {
                Tile t = tiles.getn(x, y);
                Floor fl = t.floor();
                Floor ov = t.overlay();

                if (fl.isLiquid) {
                    c.pools.merge(fl.name, 1, Integer::sum);
                }
                if (ov == Blocks.spawn) {
                    c.spawns++;
                    c.spawnCoords.add(new int[]{x, y});
                } else if (ov != Blocks.air) {
                    c.ores.merge(ov.name, 1, Integer::sum);
                }

                if (t.block() != Blocks.air && t.build != null && t.build.tile == t) {
                    centerCount++;
                    Block b = t.block();
                    int size = b.size;
                    int off = -((size - 1) / 2);
                    for (int dx = 0; dx < size; dx++) {
                        for (int dy = 0; dy < size; dy++) {
                            int fx = x + off + dx;
                            int fy = y + off + dy;
                            if (!tiles.in(fx, fy)) {
                                fail(label + " out-of-bounds multiblock tile (" + fx + "," + fy + ") for " + b.name + " at (" + x + "," + y + ")");
                            }
                            if (owner[fx][fy] != null && owner[fx][fy] != t.build) {
                                fail(label + " overlapping multiblock tile (" + fx + "," + fy + ") between " + owner[fx][fy].block.name + " and " + b.name);
                            }
                            owner[fx][fy] = t.build;
                            Tile ft = tiles.getn(fx, fy);
                            if (ft.build != t.build) {
                                fail(label + " broken multiblock link at (" + fx + "," + fy + ") for " + b.name + " centered at (" + x + "," + y + ")");
                            }
                        }
                    }

                    if (OMEGA_CORE_ID.equals(b.name) && t.team() == Team.sharded) {
                        c.shardedOmega++;
                        c.shardedCoreCoords.add(new int[]{x, y});
                    } else if (t.team() == Team.crux && b.name.startsWith("core-")) {
                        c.cruxCores++;
                        c.cruxCoreCoords.add(new int[]{x, y});
                    } else if (SENTINEL_DOME_ID.equals(b.name)) {
                        c.sentinelDomes++;
                        c.domeCoords.add(new int[]{x, y});
                    } else if (SENTINEL_TURRET_ID.equals(b.name)) {
                        c.sentinelTurrets++;
                        c.turretCoords.add(new int[]{x, y});
                    } else if (SENTINEL_WALL_ID.equals(b.name)) {
                        c.sentinelWalls++;
                    } else if (b == Blocks.scrapWallLarge && t.team() == Team.derelict) {
                        c.ruinWalls++;
                    }
                }
            }
        }

        // Verify no dangling non-center building references exist outside verified centers.
        for (int x = 0; x < tiles.width; x++) {
            for (int y = 0; y < tiles.height; y++) {
                Tile t = tiles.getn(x, y);
                if (t.build != null && owner[x][y] != t.build) {
                    fail(label + " orphaned building reference at (" + x + "," + y + ") block=" + t.block().name);
                }
            }
        }

        System.out.println(label + " dims=" + c.width + "x" + c.height
            + " centers=" + centerCount
            + " shardedOmega=" + c.shardedOmega
            + " cruxCores=" + c.cruxCores
            + " spawns=" + c.spawns
            + " sentinelDomes=" + c.sentinelDomes
            + " sentinelTurrets=" + c.sentinelTurrets
            + " sentinelWalls=" + c.sentinelWalls
            + " ruinWalls=" + c.ruinWalls);
        System.out.println(label + " pools(" + c.pools.size() + ")=" + formatSortedMap(c.pools));
        System.out.println(label + " customOres=" + formatFilteredSortedMap(c.ores, "hackustry-reborn-"));

        if (fullArchipelagoChecks) {
            for (int[] spec : FORTRESS_SPECS) {
                verifyFortressGates(label, tiles, spec[0], spec[1], spec[2]);
            }
            verifyRoads(label, tiles);
            verifyCaches(label, tiles);
            verifyStarterAndCitadelPatches(label, tiles);
            verifyPoolAccessibility(label, tiles, "hackustry-reborn-pool-liquid-hackium");
        }
        return c;
    }

    private static void assertArchipelagoCounts(String label, MapCounts c, boolean allowExtraBuild) {
        assertEquals(label + " width", EXPECTED_SIZE, c.width);
        assertEquals(label + " height", EXPECTED_SIZE, c.height);
        assertEquals(label + " shardedOmega", 1, c.shardedOmega);
        int[] omega = c.shardedCoreCoords.get(0);
        assertEquals(label + " Omega Core x", CORE_X, omega[0]);
        assertEquals(label + " Omega Core y", CORE_Y, omega[1]);

        Tile center = Vars.world.tiles.getn(CORE_X, CORE_Y);
        assertTrue(label + " Omega Core at (180,180)", center.block().name.equals(OMEGA_CORE_ID) && center.team() == Team.sharded && center.build != null);

        // Full 4x4 footprint [-1..+2] must belong to the single Omega Core building.
        for (int dx = -1; dx <= 2; dx++) {
            for (int dy = -1; dy <= 2; dy++) {
                Tile ft = Vars.world.tiles.getn(CORE_X + dx, CORE_Y + dy);
                assertTrue(label + " Omega Core footprint tile (" + (CORE_X + dx) + "," + (CORE_Y + dy) + ")", ft.build == center.build);
            }
        }

        assertEquals(label + " cruxCores", 4, c.cruxCores);
        assertEquals(label + " spawns", 4, c.spawns);
        assertEquals(label + " sentinelDomes", 5, c.sentinelDomes);
        assertEquals(label + " sentinelTurrets", 22, c.sentinelTurrets);
        assertEquals(label + " sentinelWalls", 128, c.sentinelWalls);
        assertEquals(label + " ruinWalls", 16, c.ruinWalls);

        for (String ore : EXPECTED_ORES) {
            int count = c.ores.getOrDefault(ore, 0);
            assertTrue(label + " missing custom ore " + ore, count > 0);
        }
        assertTrue(label + " expected copper starter ore", c.ores.getOrDefault("ore-copper", 0) > 0);
        assertTrue(label + " expected lead starter ore", c.ores.getOrDefault("ore-lead", 0) > 0);

        for (String pool : EXPECTED_POOLS) {
            int count = c.pools.getOrDefault(pool, 0);
            assertTrue(label + " missing custom pool " + pool, count > 0);
        }
        if (allowExtraBuild) {
            assertTrue(label + " pools remain 6 after reload", c.pools.size() == 6);
        } else {
            assertEquals(label + " distinct pool types", 6, c.pools.size());
        }
    }

    private static void assertOverlordSpawnBinding(String label, Seq<SpawnGroup> spawns) {
        assertTrue(label + " spawns non-null", spawns != null);
        int expectedPos = arc.math.geom.Point2.pack(72, 308);
        int overlords = 0;
        for (SpawnGroup g : spawns) {
            if (g != null && g.type != null && "hackustry-reborn-singularity-overlord".equals(g.type.name)) {
                overlords++;
                assertEquals(label + " Overlord spawn pos", expectedPos, g.spawn);
            }
        }
        assertEquals(label + " Overlord group count", 1, overlords);
    }

    private static void verifyFortressGates(String label, Tiles tiles, int cx, int cy, int wRad) {
        // Cardinal gate gaps span [-2..+3] along each wall line (-wRad..-wRad+1 and +wRad..+wRad+1).
        for (int g = -2; g <= 3; g++) {
            for (int off = 0; off <= 1; off++) {
                assertGateOpen(label, tiles, cx + g, cy - wRad + off);
                assertGateOpen(label, tiles, cx + g, cy + wRad + off);
                assertGateOpen(label, tiles, cx - wRad + off, cy + g);
                assertGateOpen(label, tiles, cx + wRad + off, cy + g);
            }
        }
    }

    private static void assertGateOpen(String label, Tiles tiles, int x, int y) {
        assertTrue(label + " gate tile in bounds (" + x + "," + y + ")", tiles.in(x, y));
        Tile t = tiles.getn(x, y);
        assertTrue(label + " gate tile blocked at (" + x + "," + y + ") by " + t.block().name, t.block() == Blocks.air && !t.floor().isLiquid);
    }

    private static void verifyRoads(String label, Tiles tiles) {
        int[][] targets = {{288, 288}, {288, 72}, {72, 72}, {72, 288}};
        for (int[] target : targets) {
            int x1 = target[0], y1 = target[1];
            int steps = Math.max(Math.abs(x1 - CORE_X), Math.abs(y1 - CORE_Y));
            int checked = 0;
            int plating = 0;
            for (int i = 26; i <= steps - 24; i++) {
                float t = i / (float) steps;
                int px = Math.round(Mathf.lerp(CORE_X, x1, t));
                int py = Math.round(Mathf.lerp(CORE_Y, y1, t));
                // Skip derelict cache pads along NE/SW roads.
                if (Mathf.dst(px, py, 242, 242) <= 12f || Mathf.dst(px, py, 118, 118) <= 12f) continue;
                checked++;
                Tile tile = tiles.getn(px, py);
                if ("hackustry-reborn-singularity-plating".equals(tile.floor().name) && tile.block() == Blocks.air) {
                    plating++;
                }
            }
            assertTrue(label + " road to (" + x1 + "," + y1 + ") intact (" + plating + "/" + checked + ")", checked > 40 && plating == checked);
        }
    }

    private static void verifyCaches(String label, Tiles tiles) {
        for (int[] cc : CACHE_CENTERS) {
            Tile turret = tiles.getn(cc[0] + 4, cc[1] + 4);
            assertTrue(label + " cache guardian turret at (" + (cc[0] + 4) + "," + (cc[1] + 4) + ")", SENTINEL_TURRET_ID.equals(turret.block().name) && turret.team() == Team.crux);
            int qm = countRegionOverlay(tiles, cc[0], cc[1], 5, "hackustry-reborn-ore-quantum-matrix");
            assertTrue(label + " cache quantum matrix ore near (" + cc[0] + "," + cc[1] + ") count=" + qm, qm >= 30);
        }
    }

    private static void verifyStarterAndCitadelPatches(String label, Tiles tiles) {
        assertTrue(label + " starter oreHackium", countRegionOverlay(tiles, CORE_X - 14, CORE_Y, 4, "hackustry-reborn-ore-hackium") >= 40);
        assertTrue(label + " starter oreAetherCrystal", countRegionOverlay(tiles, CORE_X + 14, CORE_Y, 4, "hackustry-reborn-ore-aether-crystal") >= 40);
        assertTrue(label + " starter oreCopper", countRegionOverlay(tiles, CORE_X, CORE_Y - 14, 4, "ore-copper") >= 40);
        assertTrue(label + " starter oreLead", countRegionOverlay(tiles, CORE_X, CORE_Y + 14, 4, "ore-lead") >= 40);
        assertTrue(label + " citadel oreNullIngot", countRegionOverlay(tiles, CORE_X - 80, CORE_Y + 108, 5, "hackustry-reborn-ore-null-ingot") >= 50);
        assertTrue(label + " citadel oreQuantumMatrix", countRegionOverlay(tiles, CORE_X - 108, CORE_Y + 80, 5, "hackustry-reborn-ore-quantum-matrix") >= 50);
    }

    private static void verifyPoolAccessibility(String label, Tiles tiles, String poolName) {
        boolean[][] visited = new boolean[tiles.width][tiles.height];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        // Seed BFS with walkable tiles immediately outside the 4x4 Omega Core footprint.
        for (int dx = -2; dx <= 3; dx++) {
            for (int dy = -2; dy <= 3; dy++) {
                if (dx >= -1 && dx <= 2 && dy >= -1 && dy <= 2) continue;
                int sx = CORE_X + dx, sy = CORE_Y + dy;
                if (tiles.in(sx, sy) && isWalkable(tiles.getn(sx, sy))) {
                    visited[sx][sy] = true;
                    q.add(new int[]{sx, sy});
                }
            }
        }
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            int[] cur = q.poll();
            int x = cur[0], y = cur[1];
            for (int[] d : dirs) {
                int nx = x + d[0], ny = y + d[1];
                if (!tiles.in(nx, ny)) continue;
                Tile nt = tiles.getn(nx, ny);
                if (poolName.equals(nt.floor().name)) {
                    System.out.println(label + " ACCESS_OK pool=" + poolName + " reachedShore=(" + x + "," + y + ") poolTile=(" + nx + "," + ny + ")");
                    return;
                }
                if (!visited[nx][ny] && isWalkable(nt)) {
                    visited[nx][ny] = true;
                    q.add(new int[]{nx, ny});
                }
            }
        }
        fail(label + " pool is not reachable from the Omega Core shore: " + poolName);
    }

    private static boolean isWalkable(Tile t) {
        return !t.floor().isLiquid && t.block() == Blocks.air && t.build == null;
    }

    private static int countRegionOverlay(Tiles tiles, int cx, int cy, int rad, String oreName) {
        int count = 0;
        for (int dx = -rad; dx <= rad; dx++) {
            for (int dy = -rad; dy <= rad; dy++) {
                if (dx * dx + dy * dy > rad * rad) continue;
                int tx = cx + dx, ty = cy + dy;
                if (tiles.in(tx, ty) && oreName.equals(tiles.getn(tx, ty).overlay().name)) {
                    count++;
                }
            }
        }
        return count;
    }

    private static File extractMapFromJar(File modJar, File dest) throws IOException {
        if (dest.getParentFile() != null) dest.getParentFile().mkdirs();
        try (ZipFile zip = new ZipFile(modJar)) {
            ZipEntry entry = zip.getEntry(MAP_ENTRY);
            if (entry == null) {
                fail("Built JAR is missing " + MAP_ENTRY + ": " + modJar);
            }
            try (InputStream in = zip.getInputStream(entry); OutputStream out = new FileOutputStream(dest)) {
                in.transferTo(out);
            }
        }
        return dest;
    }

    private static Class<?> loadModClass(String className) throws ClassNotFoundException {
        return Vars.mods.getMod(MOD_ID).loader.loadClass(className);
    }

    private static String formatSortedMap(java.util.Map<String, Integer> map) {
        TreeMap<String, Integer> sorted = new TreeMap<>(map);
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : sorted.entrySet()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    private static String formatFilteredSortedMap(java.util.Map<String, Integer> map, String prefix) {
        TreeMap<String, Integer> sorted = new TreeMap<>();
        for (java.util.Map.Entry<String, Integer> e : map.entrySet()) {
            if (e.getKey().startsWith(prefix)) sorted.put(e.getKey(), e.getValue());
        }
        return formatSortedMap(sorted);
    }

    private static void copyFile(File src, File dst) throws IOException {
        try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dst)) {
            in.transferTo(out);
        }
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteRecursively(child);
        }
        file.delete();
    }

    private static void assertEquals(String msg, Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            fail(msg + ": expected=" + expected + " actual=" + actual);
        }
    }

    private static void assertTrue(String msg, boolean condition) {
        if (!condition) fail(msg);
    }

    private static void fail(String msg) {
        throw new AssertionError(msg);
    }

    private static final class MapCounts {
        int width, height;
        int shardedOmega, cruxCores, spawns, sentinelDomes, sentinelTurrets, sentinelWalls, ruinWalls;
        final List<int[]> shardedCoreCoords = new ArrayList<>();
        final List<int[]> cruxCoreCoords = new ArrayList<>();
        final List<int[]> spawnCoords = new ArrayList<>();
        final List<int[]> domeCoords = new ArrayList<>();
        final List<int[]> turretCoords = new ArrayList<>();
        final java.util.Map<String, Integer> ores = new HashMap<>();
        final java.util.Map<String, Integer> pools = new HashMap<>();
    }
}
