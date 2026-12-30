import arc.*;
import arc.backend.headless.*;
import arc.files.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.mod.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;

/**
 * Headless Mindustry v160.9 regression test suite for Part 12 —
 * Add checkpoints, terrain editing and base tools.
 */
public final class TerrainAndCheckpointsTestTool {
    private static final String MOD_ID = "hackustry-reborn";

    private TerrainAndCheckpointsTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: TerrainAndCheckpointsTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-terrain-checkpoints");
        deleteRecursively(dataDir);
        File modsDir = new File(dataDir, "mods");
        if (!modsDir.mkdirs() && !modsDir.isDirectory()) fail("Cannot create mods dir: " + modsDir);
        try {
            java.nio.file.Files.copy(modJar.toPath(), new File(modsDir, "hackustry-reborn.jar").toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

        Vars.platform = new Platform() {};
        Vars.net = new mindustry.net.Net(Vars.platform.getNet());
        Log.logger = (level, text) -> {
            if (level == Log.LogLevel.err) {
                System.out.println("[" + level.name() + "] " + text);
            }
        };

        new HeadlessApplication(new ApplicationListener() {
            @Override
            public void init() {
                int exitCode = 0;
                try {
                    bootHeadless(new Fi(dataDir));
                    runAllTests();
                    System.out.println("TERRAIN_CHECKPOINTS_TESTS_OK");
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
        Vars.saveDirectory = dataDir.child("saves");
        Vars.saveDirectory.mkdirs();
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
        if (Vars.mods.hasContentErrors()) fail("Mods reported content errors during headless boot.");
        Vars.bases.load();
        Vars.logic = new Logic();
        Vars.mods.eachClass(Mod::init);
        if (Vars.mods.getMod(MOD_ID) == null) fail("Mod not loaded: " + MOD_ID);
    }

    private static Class<?> modClass(String name) throws Exception {
        return Class.forName(name, true, Vars.mods.getMod(MOD_ID).loader);
    }

    private static Object enumVal(Class<?> cls, String name) {
        return Enum.valueOf((Class<Enum>) cls, name);
    }

    private static void runAllTests() throws Exception {
        Class<?> weCls = modClass("hackustry.game.WorldEditEngine");
        Class<?> kindCls = modClass("hackustry.game.WorldEditEngine$CatalogKind");
        Class<?> shapeCls = modClass("hackustry.game.WorldEditEngine$BrushShape");
        Class<?> policyCls = modClass("hackustry.game.PlayModePolicy");
        Class<?> modeCls = modClass("hackustry.game.PlayModePolicy$Mode");

        resetWorld(40, 40, policyCls, modeCls);

        testCatalogSearchRemoves40FloorLimit(weCls, kindCls);
        testStrokeAcrossMapEdgesAndMixedTerrainUndo(weCls, kindCls, shapeCls, policyCls, modeCls);
        testEraseResourceAndSeededVeinsLakes(weCls, kindCls, policyCls, modeCls);
        testConfiguredMultiblockMoveAndFailedPaste(weCls, policyCls, modeCls);
        testCheckpointsDestructiveGateAndCopyRecovery(weCls, kindCls, shapeCls, policyCls, modeCls);
        testMobileConfirmCancelBoundedHistoryAndOfflineGuard(weCls, kindCls, shapeCls, policyCls, modeCls);
    }

    private static void testCatalogSearchRemoves40FloorLimit(Class<?> weCls, Class<?> kindCls) throws Exception {
        System.out.println("[TEST] Full floor/ore/pool/block catalog search with mod filtering (no 40-floor cap)...");
        Seq<Block> allFloors = (Seq<Block>) weCls.getMethod("searchCatalog", kindCls, String.class, String.class)
            .invoke(null, enumVal(kindCls, "FLOOR"), "", "All");
        assertTrue(allFloors.size > 40, "First-40 floor limit MUST be removed (found=" + allFloors.size + ")");

        Seq<Block> modPools = (Seq<Block>) weCls.getMethod("searchCatalog", kindCls, String.class, String.class)
            .invoke(null, enumVal(kindCls, "POOL"), "", MOD_ID);
        assertTrue(modPools.size >= 6, "All 6 Hackustry liquid pools searchable by mod (found=" + modPools.size + ")");

        Seq<Block> modOres = (Seq<Block>) weCls.getMethod("searchCatalog", kindCls, String.class, String.class)
            .invoke(null, enumVal(kindCls, "ORE"), "hackium", MOD_ID);
        assertTrue(modOres.size >= 1, "Hackium ore found via mod + query search");
        System.out.println("[OK] Catalog search passed (floors=" + allFloors.size + ", modPools=" + modPools.size + ").");
    }

    private static void testStrokeAcrossMapEdgesAndMixedTerrainUndo(Class<?> weCls, Class<?> kindCls, Class<?> shapeCls, Class<?> policyCls, Class<?> modeCls) throws Exception {
        System.out.println("[TEST] Brush stroke across map edges & mixed terrain single-command undo/redo...");
        resetWorld(32, 32, policyCls, modeCls);
        // Set up mixed terrain at (0,0), (1,0), (0,1).
        Vars.world.tile(0, 0).setFloor((Floor) Blocks.grass);
        Vars.world.tile(0, 0).floorData = 7;
        Vars.world.tile(0, 0).setOverlay(Blocks.oreCopper);
        Vars.world.tile(0, 0).overlayData = 3;
        Vars.world.tile(1, 0).setFloor((Floor) Blocks.sand);
        Vars.world.tile(0, 1).setFloor((Floor) Blocks.stone);

        // Stroke centered right on corner (0,0) with radius 3 -> extends to (-3,-3)!
        Seq<Point2> tiles = (Seq<Point2>) weCls.getMethod("previewBrushTiles",
            shapeCls, int.class, int.class, int.class, int.class, int.class, Seq.class)
            .invoke(null, enumVal(shapeCls, "SQUARE"), 0, 0, 0, 0, 3, null);
        assertEquals(16, tiles.size, "Corner radius-3 square clips cleanly to 4x4=16 in-bounds tiles");

        Object res = weCls.getMethod("paintTiles", Seq.class, Block.class, kindCls, String.class, boolean.class)
            .invoke(null, tiles, Blocks.basalt, enumVal(kindCls, "FLOOR"), "Edge basalt stroke", true);
        assertTrue(getBool(res, "ok"), "Edge stroke succeeded");
        assertEquals(1, weCls.getMethod("undoCount").invoke(null), "Whole stroke grouped into ONE undo command");
        assertTrue(Vars.world.tile(0, 0).floor() == Blocks.basalt, "Corner floor changed to basalt");

        // Undo restores mixed floors + floorData + overlay + overlayData!
        Object undoRes = weCls.getMethod("undo").invoke(null);
        assertTrue(getBool(undoRes, "ok"), "Undo succeeded");
        assertTrue(Vars.world.tile(0, 0).floor() == Blocks.grass, "Restored grass at (0,0)");
        assertEquals((byte) 7, Vars.world.tile(0, 0).floorData, "Restored floorData at (0,0)");
        assertTrue(Vars.world.tile(0, 0).overlay() == Blocks.oreCopper, "Restored oreCopper at (0,0)");
        assertEquals((byte) 3, Vars.world.tile(0, 0).overlayData, "Restored overlayData at (0,0)");
        assertTrue(Vars.world.tile(1, 0).floor() == Blocks.sand, "Restored sand at (1,0)");
        assertTrue(Vars.world.tile(0, 1).floor() == Blocks.stone, "Restored stone at (0,1)");

        Object redoRes = weCls.getMethod("redo").invoke(null);
        assertTrue(getBool(redoRes, "ok"), "Redo succeeded");
        assertTrue(Vars.world.tile(0, 0).floor() == Blocks.basalt, "Redo re-applied basalt");
        System.out.println("[OK] Edge clipping & mixed terrain undo/redo passed.");
    }

    private static void testEraseResourceAndSeededVeinsLakes(Class<?> weCls, Class<?> kindCls, Class<?> policyCls, Class<?> modeCls) throws Exception {
        System.out.println("[TEST] Erasing a resource + seeded vein/lake determinism...");
        resetWorld(32, 32, policyCls, modeCls);
        Tile t = Vars.world.tile(10, 10);
        t.setOverlay(Blocks.oreTitanium);
        Object res = weCls.getMethod("paintTiles", Seq.class, Block.class, kindCls, String.class, boolean.class)
            .invoke(null, Seq.with(new Point2(10, 10)), Blocks.air, enumVal(kindCls, "ORE"), "Erase ore", true);
        assertTrue(getBool(res, "ok"), "Erase ore succeeded");
        assertTrue(t.overlay() == Blocks.air, "Ore erased to air");
        weCls.getMethod("undo").invoke(null);
        assertTrue(t.overlay() == Blocks.oreTitanium, "Undo restored erased titanium ore");

        Seq<Point2> v1 = (Seq<Point2>) weCls.getMethod("previewVeinTiles", int.class, int.class, int.class, long.class, float.class)
            .invoke(null, 15, 15, 5, 4242L, 0.7f);
        Seq<Point2> v2 = (Seq<Point2>) weCls.getMethod("previewVeinTiles", int.class, int.class, int.class, long.class, float.class)
            .invoke(null, 15, 15, 5, 4242L, 0.7f);
        assertEquals(v1.size, v2.size, "Same vein seed produces identical tile count");
        assertTrue(v1.size > 0, "Vein non-empty");
        for (int i = 0; i < v1.size; i++) {
            assertEquals(v1.get(i), v2.get(i), "Vein tile[" + i + "] deterministic");
        }

        Seq<Point2> l1 = (Seq<Point2>) weCls.getMethod("previewLakeTiles", int.class, int.class, int.class, long.class)
            .invoke(null, 20, 20, 5, 7777L);
        Seq<Point2> l2 = (Seq<Point2>) weCls.getMethod("previewLakeTiles", int.class, int.class, int.class, long.class)
            .invoke(null, 20, 20, 5, 7777L);
        assertEquals(l1.size, l2.size, "Same lake seed produces identical tile count");
        for (int i = 0; i < l1.size; i++) {
            assertEquals(l1.get(i), l2.get(i), "Lake tile[" + i + "] deterministic");
        }
        System.out.println("[OK] Ore erase & seeded vein/lake determinism passed (vein=" + v1.size + ", lake=" + l1.size + ").");
    }

    private static void testConfiguredMultiblockMoveAndFailedPaste(Class<?> weCls, Class<?> policyCls, Class<?> modeCls) throws Exception {
        System.out.println("[TEST] Moving configured multiblock (2x2 container + power node + link) & failed paste rollback...");
        resetWorld(40, 40, policyCls, modeCls);
        // Place a protected core at (30, 30) to test failed paste protection.
        Vars.world.tile(30, 30).setBlock(Blocks.coreShard, Team.sharded, 0);

        // Place configured 2x2 container (size=2, center (6,6) occupies [6..7, 6..7]) + sorter (config=copper) + powerNode linked to container? (powerNode at (5,6) linked to (8,6) battery!)
        Tile contTile = Vars.world.tile(6, 6);
        contTile.setBlock(Blocks.container, Team.sharded, 0);
        contTile.build.items.set(Items.titanium, 123);
        contTile.build.items.set(Items.silicon, 45);

        Tile sorterTile = Vars.world.tile(5, 6);
        sorterTile.setBlock(Blocks.sorter, Team.sharded, 0);
        sorterTile.build.configureAny(Items.titanium);

        Tile nodeTile = Vars.world.tile(5, 7);
        nodeTile.setBlock(Blocks.powerNode, Team.sharded, 0);
        Tile battTile = Vars.world.tile(8, 7);
        battTile.setBlock(Blocks.battery, Team.sharded, 0);
        nodeTile.build.power.links.add(battTile.build.pos());
        battTile.build.power.links.add(nodeTile.build.pos());

        // Capture & test FAILED paste onto core at (29, 29) -> zero tiles mutated!
        Object clip = weCls.getMethod("captureBase", int.class, int.class, int.class, int.class, String.class)
            .invoke(null, 5, 6, 8, 7, "TestCluster");
        Object failPaste = weCls.getMethod("pasteBase", clip.getClass(), int.class, int.class, int.class, boolean.class)
            .invoke(null, clip, 29, 29, 0, false);
        assertTrue(!getBool(failPaste, "ok"), "Paste onto protected core MUST fail");
        assertTrue(Vars.world.tile(30, 30).block() == Blocks.coreShard, "Core untouched after failed paste");

        // Test FAILED paste out of bounds!
        Object oobPaste = weCls.getMethod("pasteBase", clip.getClass(), int.class, int.class, int.class, boolean.class)
            .invoke(null, clip, 39, 39, 0, false);
        assertTrue(!getBool(oobPaste, "ok"), "Out-of-bounds paste MUST fail");

        // Now MOVE cluster from [5..8, 6..7] to (16, 16) with 0 rotation -> ZERO duplication!
        Object moveRes = weCls.getMethod("moveBase", int.class, int.class, int.class, int.class, int.class, int.class, int.class, boolean.class)
            .invoke(null, 5, 6, 8, 7, 16, 16, 0, false);
        assertTrue(getBool(moveRes, "ok"), "Move succeeded: " + getStr(moveRes, "message"));
        assertTrue(Vars.world.tile(6, 6).block() == Blocks.air, "Old container cleared (zero duplication)");
        assertTrue(Vars.world.tile(5, 6).block() == Blocks.air, "Old sorter cleared");
        assertTrue(Vars.world.tile(5, 7).block() == Blocks.air, "Old power node cleared");
        assertTrue(Vars.world.tile(8, 7).block() == Blocks.air, "Old battery cleared");

        Tile newCont = Vars.world.tile(17, 16);
        assertTrue(newCont.block() == Blocks.container, "Container moved to (17,16)");
        assertEquals(123, newCont.build.items.get(Items.titanium), "Titanium inventory preserved exactly");
        assertEquals(45, newCont.build.items.get(Items.silicon), "Silicon inventory preserved exactly");

        Tile newSorter = Vars.world.tile(16, 16);
        assertTrue(newSorter.block() == Blocks.sorter, "Sorter moved to (16,16)");
        assertTrue(newSorter.build.config() == Items.titanium, "Sorter config preserved");

        Tile newNode = Vars.world.tile(16, 17);
        Tile newBatt = Vars.world.tile(19, 17);
        assertTrue(newNode.build.power.links.contains(newBatt.build.pos()), "Power link preserved after move");

        // Verify ZERO duplication by summing total titanium across entire world!
        int totalTi = 0;
        for (int x = 0; x < Vars.world.width(); x++) {
            for (int y = 0; y < Vars.world.height(); y++) {
                Tile t = Vars.world.tile(x, y);
                if (t.build != null && t.isCenter() && t.build.items != null) totalTi += t.build.items.get(Items.titanium);
            }
        }
        assertEquals(123, totalTi, "Zero item duplication across whole map after move");

        // Undo restores exact original positions, inventory, config, and link topology!
        weCls.getMethod("undo").invoke(null);
        assertTrue(Vars.world.tile(6, 6).block() == Blocks.container, "Undo restored container at (6,6)");
        assertEquals(123, Vars.world.tile(6, 6).build.items.get(Items.titanium), "Undo restored inventory");
        assertTrue(Vars.world.tile(5, 6).build.config() == Items.titanium, "Undo restored sorter config");
        assertTrue(Vars.world.tile(17, 16).block() == Blocks.air, "Undo cleared moved container");
        System.out.println("[OK] Configured multiblock move, zero duplication, failed paste & undo passed.");
    }

    private static void testCheckpointsDestructiveGateAndCopyRecovery(Class<?> weCls, Class<?> kindCls, Class<?> shapeCls, Class<?> policyCls, Class<?> modeCls) throws Exception {
        System.out.println("[TEST] Checkpoint verification, destructive-edit gate, restore-to-copy & recovery...");
        resetWorld(32, 32, policyCls, modeCls);
        Vars.world.tile(10, 10).setBlock(Blocks.coreShard, Team.sharded, 0);
        Vars.world.tile(10, 10).build.items.set(Items.copper, 250);
        Vars.world.tile(15, 15).setOverlay(Blocks.spawn);

        // Destructive edit over spawn/core MUST be refused before verified checkpoint!
        Seq<Point2> spawnCoord = Seq.with(new Point2(15, 15));
        Object refused = weCls.getMethod("paintTiles", Seq.class, Block.class, kindCls, String.class, boolean.class, boolean.class)
            .invoke(null, spawnCoord, Blocks.air, enumVal(kindCls, "ORE"), "Erase spawn", false, true);
        assertTrue(!getBool(refused, "ok"), "Destructive edit over spawn MUST be refused without checkpoint");
        assertTrue(Vars.world.tile(15, 15).overlay() == Blocks.spawn, "Spawn untouched");

        // Create & verify named checkpoint!
        Object cp = weCls.getMethod("createCheckpoint", String.class).invoke(null, "BeforeBaseWipe");
        assertTrue(getBool(cp, "verified"), "Checkpoint created and verified readable: " + getStr(cp, "error"));
        assertTrue((Boolean) weCls.getMethod("hasVerifiedCheckpoint").invoke(null), "hasVerifiedCheckpoint() is true");
        Fi origFile = (Fi) cp.getClass().getField("file").get(cp);
        long origLen = origFile.length();

        // Now destructive edit is allowed after verified checkpoint.
        Object allowed = weCls.getMethod("paintTiles", Seq.class, Block.class, kindCls, String.class, boolean.class, boolean.class)
            .invoke(null, spawnCoord, Blocks.air, enumVal(kindCls, "ORE"), "Erase spawn", false, true);
        assertTrue(getBool(allowed, "ok"), "Destructive edit permitted after verified checkpoint");
        assertTrue(Vars.world.tile(15, 15).overlay() == Blocks.air, "Spawn cleared");
        Vars.world.tile(10, 10).build.items.set(Items.copper, 0);

        // Restore into a separate clearly named copy (original checkpoint untouched!).
        Object copy = weCls.getMethod("restoreIntoCopy", cp.getClass(), String.class).invoke(null, cp, "SafeRecoveryCopy");
        assertTrue(getBool(copy, "verified"), "Restored copy verified readable");
        Fi copyFile = (Fi) copy.getClass().getField("file").get(copy);
        assertTrue(!copyFile.equals(origFile), "Copy lives in a separate file from original checkpoint");
        assertEquals(origLen, origFile.length(), "Original checkpoint untouched");

        // Load original checkpoint to recover exact inventory & spawn topology!
        Object loadRes = weCls.getMethod("loadCheckpoint", cp.getClass()).invoke(null, cp);
        assertTrue(getBool(loadRes, "ok"), "loadCheckpoint succeeded: " + getStr(loadRes, "message"));
        assertTrue(Vars.world.tile(15, 15).overlay() == Blocks.spawn, "Spawn marker recovered from checkpoint");
        assertEquals(250, Vars.world.tile(10, 10).build.items.get(Items.copper), "Core inventory recovered from checkpoint");
        System.out.println("[OK] Checkpoint gate, separate copy & full recovery passed.");
    }

    private static void testMobileConfirmCancelBoundedHistoryAndOfflineGuard(Class<?> weCls, Class<?> kindCls, Class<?> shapeCls, Class<?> policyCls, Class<?> modeCls) throws Exception {
        System.out.println("[TEST] Mobile preview confirm/cancel, bounded undo (32) & offline network guard...");
        resetWorld(32, 32, policyCls, modeCls);

        // Cancel path leaves world untouched.
        weCls.getMethod("stagePreview", String.class, Seq.class, Block.class, kindCls, boolean.class, boolean.class)
            .invoke(null, "CancelStroke", Seq.with(new Point2(4, 4)), Blocks.basalt, enumVal(kindCls, "FLOOR"), true, false);
        assertTrue(weCls.getMethod("pendingPreview").invoke(null) != null, "Pending preview staged");
        weCls.getMethod("cancelPending").invoke(null);
        assertTrue(weCls.getMethod("pendingPreview").invoke(null) == null, "Pending preview cleared on cancel");
        assertTrue(Vars.world.tile(4, 4).floor() == Blocks.sand, "Cancelled preview left tile untouched");

        // Confirm path commits stroke as 1 undo command.
        weCls.getMethod("stagePreview", String.class, Seq.class, Block.class, kindCls, boolean.class, boolean.class)
            .invoke(null, "ConfirmStroke", Seq.with(new Point2(4, 4)), Blocks.basalt, enumVal(kindCls, "FLOOR"), true, false);
        Object confRes = weCls.getMethod("commitPending").invoke(null);
        assertTrue(getBool(confRes, "ok"), "Confirmed preview succeeded");
        assertTrue(Vars.world.tile(4, 4).floor() == Blocks.basalt, "Confirmed preview painted basalt");

        // Bounded undo history (MAX_UNDO = 32): execute 40 alternating strokes.
        for (int i = 0; i < 40; i++) {
            Block f = (i % 2 == 0) ? Blocks.stone : Blocks.basalt;
            weCls.getMethod("paintTiles", Seq.class, Block.class, kindCls, String.class, boolean.class)
                .invoke(null, Seq.with(new Point2(12, 12)), f, enumVal(kindCls, "FLOOR"), "Step " + i, true);
        }
        assertEquals(32, weCls.getMethod("undoCount").invoke(null), "Undo history strictly bounded at 32");

        // Offline-only network guard: simulate active client networking!
        Field activeF = Vars.net.getClass().getDeclaredField("active");
        activeF.setAccessible(true);
        activeF.setBoolean(Vars.net, true);
        try {
            Object netRefused = weCls.getMethod("paintTiles", Seq.class, Block.class, kindCls, String.class, boolean.class)
                .invoke(null, Seq.with(new Point2(2, 2)), Blocks.stone, enumVal(kindCls, "FLOOR"), "NetPaint", true);
            assertTrue(!getBool(netRefused, "ok"), "World edit refused while multiplayer active");
        } finally {
            activeF.setBoolean(Vars.net, false);
        }
        System.out.println("[OK] Mobile confirm/cancel, bounded undo (32) & offline network guard passed.");
    }

    private static boolean getBool(Object obj, String field) throws Exception {
        return obj.getClass().getField(field).getBoolean(obj);
    }

    private static String getStr(Object obj, String field) throws Exception {
        Object v = obj.getClass().getField(field).get(obj);
        return v == null ? null : v.toString();
    }

    private static void resetWorld(int w, int h, Class<?> policyCls, Class<?> modeCls) throws Exception {
        Vars.logic.reset();
        Vars.world.beginMapLoad();
        Tiles tiles = Vars.world.resize(w, h);
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                tiles.set(x, y, new Tile(x, y, Blocks.sand, Blocks.air, Blocks.air));
            }
        }
        Vars.world.endMapLoad();
        Vars.state.rules = new Rules();
        Vars.state.set(GameState.State.playing);
        policyCls.getMethod("setWorldMode", modeCls, boolean.class)
            .invoke(null, enumVal(modeCls, "UNRESTRICTED"), false);
    }

    private static void deleteRecursively(File f) {
        if (!f.exists()) return;
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) deleteRecursively(c);
        }
        f.delete();
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) fail(msg);
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            fail(msg + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    private static void fail(String msg) {
        throw new AssertionError("TERRAIN_CHECKPOINTS_TEST_FAILED: " + msg);
    }
}