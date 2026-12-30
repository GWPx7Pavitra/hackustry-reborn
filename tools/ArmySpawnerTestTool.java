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

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;

/**
 * Headless Mindustry v160.9 regression test suite for Part 10 —
 * Create the army spawner and wave designer.
 */
public final class ArmySpawnerTestTool {
    private static final String MOD_ID = "hackustry-reborn";

    private ArmySpawnerTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: ArmySpawnerTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-army-spawner");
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
                    System.out.println("ARMY_SPAWNER_TESTS_OK");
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
        if (Vars.mods.hasContentErrors()) fail("Mods reported content errors during headless boot.");
        Vars.bases.load();
        Vars.logic = new Logic();
        Vars.mods.eachClass(Mod::init);
        if (Vars.mods.getMod(MOD_ID) == null) fail("Mod not loaded: " + MOD_ID);
    }

    private static Class<?> modClass(String name) throws Exception {
        return Class.forName(name, true, Vars.mods.getMod(MOD_ID).loader);
    }

    private static void runAllTests() throws Exception {
        Class<?> engineCls = modClass("hackustry.game.ArmySpawnerEngine");
        Class<?> tplCls = modClass("hackustry.game.ArmySpawnerEngine$ArmyTemplate");
        Class<?> entryCls = modClass("hackustry.game.ArmySpawnerEngine$SquadEntry");
        Class<?> formCls = modClass("hackustry.game.ArmySpawnerEngine$Formation");
        Class<?> qtyCls = modClass("hackustry.game.ArmySpawnerEngine$QuantityMode");
        Class<?> policyCls = modClass("hackustry.game.PlayModePolicy");
        Class<?> modeCls = modClass("hackustry.game.PlayModePolicy$Mode");

        resetWorld(64, 64);
        Vars.state.rules = new Rules();
        Vars.state.rules.disableUnitCap = true;
        Vars.state.set(GameState.State.playing);
        policyCls.getMethod("setWorldMode", modeCls, boolean.class)
            .invoke(null, Enum.valueOf((Class<Enum>) modeCls, "UNRESTRICTED"), false);

        testMixedModSeededAndTagCleanup(engineCls, tplCls, entryCls, formCls);
        testBlockedAndNavalOnLand(engineCls, tplCls, entryCls);
        testMultipleMarkersTotalVsPerMarker(engineCls, tplCls, entryCls, qtyCls);
        testTickSpreadCancelledJobAndMissingTemplate(engineCls, tplCls, entryCls);
        testHostOnlySingleExecution(engineCls, tplCls, entryCls);
    }

    private static void testMixedModSeededAndTagCleanup(
        Class<?> engineCls, Class<?> tplCls, Class<?> entryCls, Class<?> formCls
    ) throws Exception {
        System.out.println("[TEST] Mixed-mod army, seeded RANDOM determinism, and isolated tag cleanup...");
        Object tpl = tplCls.getDeclaredConstructor().newInstance();
        @SuppressWarnings("unchecked")
        Seq<Object> squad = (Seq<Object>) tplCls.getField("squad").get(tpl);
        squad.add(entryCls.getDeclaredConstructor(String.class, int.class).newInstance("dagger", 3));
        squad.add(entryCls.getDeclaredConstructor(String.class, int.class).newInstance("hackustry-reborn-void-reaper", 2));
        tplCls.getField("formation").set(tpl, Enum.valueOf((Class<Enum>) formCls, "RANDOM"));
        tplCls.getField("seed").setLong(tpl, 1337L);
        tplCls.getField("originX").setFloat(tpl, 200f);
        tplCls.getField("originY").setFloat(tpl, 200f);

        Method buildPreview = engineCls.getMethod("buildPreview", tplCls, Seq.class);
        Object p1 = buildPreview.invoke(null, tpl, Seq.with(new Vec2(200f, 200f)));
        Object p2 = buildPreview.invoke(null, tpl, Seq.with(new Vec2(200f, 200f)));
        Seq<?> s1 = (Seq<?>) p1.getClass().getField("spawns").get(p1);
        Seq<?> s2 = (Seq<?>) p2.getClass().getField("spawns").get(p2);
        assertEquals(5, s1.size, "Mixed squad has 5 units");
        for (int i = 0; i < s1.size; i++) {
            assertEquals(s1.get(i).getClass().getField("unitId").get(s1.get(i)),
                s2.get(i).getClass().getField("unitId").get(s2.get(i)), "Order identical for same seed");
            assertEquals(s1.get(i).getClass().getField("x").getFloat(s1.get(i)),
                s2.get(i).getClass().getField("x").getFloat(s2.get(i)), 0.0001f, "X identical for same seed");
            assertEquals(s1.get(i).getClass().getField("y").getFloat(s1.get(i)),
                s2.get(i).getClass().getField("y").getFloat(s2.get(i)), 0.0001f, "Y identical for same seed");
        }

        // Bystander unit must NOT be touched by tag cleanup!
        Unit bystander = UnitTypes.flare.spawn(Team.sharded, 300f, 300f);
        Object res = engineCls.getMethod("spawnImmediate", tplCls, Seq.class, String.class)
            .invoke(null, tpl, Seq.with(new Vec2(200f, 200f)), "test-tag-A");
        assertEquals(5, res.getClass().getField("actualSpawned").getInt(res), "Spawned all 5 mixed-mod units");

        int cleaned = (Integer) engineCls.getMethod("cleanupTag", String.class).invoke(null, "test-tag-A");
        assertEquals(5, cleaned, "Cleanup removed exact 5 tagged units");
        assertEquals(0, (Integer) engineCls.getMethod("cleanupTag", String.class).invoke(null, "test-tag-A"), "Second cleanup is idempotent");
        assertTrue(!bystander.dead(), "Unrelated bystander unit untouched by cleanup");
        bystander.remove();
        System.out.println("[OK] Mixed-mod army, seeded determinism & isolated tag cleanup passed.");
    }

    private static void testBlockedAndNavalOnLand(Class<?> engineCls, Class<?> tplCls, Class<?> entryCls) throws Exception {
        System.out.println("[TEST] Blocked wall spawn & naval unit on land validation + nearest valid...");
        Vars.world.tile(30, 30).setBlock(Blocks.copperWall, Team.crux, 0);
        // Place water nearby at (32, 30) so nearest valid for naval is found!
        Vars.world.tile(32, 30).setFloor(Blocks.water.asFloor());

        Object blockedTpl = tplCls.getDeclaredConstructor().newInstance();
        ((Seq<Object>) tplCls.getField("squad").get(blockedTpl))
            .add(entryCls.getDeclaredConstructor(String.class, int.class).newInstance("dagger", 1));
        Object bp = engineCls.getMethod("buildPreview", tplCls, Seq.class)
            .invoke(null, blockedTpl, Seq.with(new Vec2(30 * 8f, 30 * 8f)));
        assertEquals(1, bp.getClass().getField("invalidCount").getInt(bp), "Solid wall blocks ground spawn");
        Object ps1 = ((Seq<?>) bp.getClass().getField("spawns").get(bp)).first();
        assertTrue(!Float.isNaN(ps1.getClass().getField("suggestedX").getFloat(ps1)), "Offers nearest valid tile for blocked ground unit");

        Object navalTpl = tplCls.getDeclaredConstructor().newInstance();
        ((Seq<Object>) tplCls.getField("squad").get(navalTpl))
            .add(entryCls.getDeclaredConstructor(String.class, int.class).newInstance("risso", 1));
        Object np = engineCls.getMethod("buildPreview", tplCls, Seq.class)
            .invoke(null, navalTpl, Seq.with(new Vec2(30 * 8f, 29 * 8f)));
        assertEquals(1, np.getClass().getField("invalidCount").getInt(np), "Naval unit on sand must be invalid");
        Object ps2 = ((Seq<?>) np.getClass().getField("spawns").get(np)).first();
        String reason = (String) ps2.getClass().getField("reason").get(ps2);
        assertTrue(reason != null && reason.toLowerCase().contains("liquid"), "Naval error mentions liquid (got: " + reason + ")");
        assertTrue(!Float.isNaN(ps2.getClass().getField("suggestedX").getFloat(ps2)), "Suggests nearby water tile for naval unit");
        Vars.world.tile(30, 30).setBlock(Blocks.air);
        System.out.println("[OK] Blocked spawn & naval-on-land validation passed.");
    }

    private static void testMultipleMarkersTotalVsPerMarker(
        Class<?> engineCls, Class<?> tplCls, Class<?> entryCls, Class<?> qtyCls
    ) throws Exception {
        System.out.println("[TEST] Multiple spawn markers: TOTAL vs PER_MARKER...");
        Seq<Vec2> markers = Seq.with(new Vec2(100f, 100f), new Vec2(220f, 100f), new Vec2(340f, 100f));
        Object tpl = tplCls.getDeclaredConstructor().newInstance();
        ((Seq<Object>) tplCls.getField("squad").get(tpl))
            .add(entryCls.getDeclaredConstructor(String.class, int.class).newInstance("flare", 6));

        tplCls.getField("quantityMode").set(tpl, Enum.valueOf((Class<Enum>) qtyCls, "TOTAL"));
        Object pTotal = engineCls.getMethod("buildPreview", tplCls, Seq.class).invoke(null, tpl, markers);
        assertEquals(6, pTotal.getClass().getField("requestedTotal").getInt(pTotal), "TOTAL distributes 6 across 3 markers");

        tplCls.getField("quantityMode").set(tpl, Enum.valueOf((Class<Enum>) qtyCls, "PER_MARKER"));
        Object pPer = engineCls.getMethod("buildPreview", tplCls, Seq.class).invoke(null, tpl, markers);
        assertEquals(18, pPer.getClass().getField("requestedTotal").getInt(pPer), "PER_MARKER spawns 6x3=18");
        System.out.println("[OK] TOTAL (6) vs PER_MARKER (18) passed.");
    }

    private static void testTickSpreadCancelledJobAndMissingTemplate(
        Class<?> engineCls, Class<?> tplCls, Class<?> entryCls
    ) throws Exception {
        System.out.println("[TEST] Large tick-spread cancelled job & template with missing unit...");
        String badJson = """
            {
              "version": 1,
              "name": "MissingUnitTpl",
              "formation": "GRID",
              "squad": [
                { "unitId": "ghost-mod-unit", "count": 4 },
                { "unitId": "dagger", "count": 10 }
              ]
            }
            """;
        Object loaded = tplCls.getMethod("fromJson", String.class).invoke(null, badJson);
        Object prev = engineCls.getMethod("buildPreview", tplCls, Seq.class).invoke(null, loaded, Seq.with(new Vec2(160f, 160f)));
        assertTrue(((Seq<?>) prev.getClass().getField("missingUnits").get(prev)).size == 1, "Reports missing unit without crashing");
        assertEquals(10, prev.getClass().getField("validCount").getInt(prev), "Valid 10 daggers still planned");

        // Schedule batchPerTick=2 job, tick twice (4 spawned), then cancel — remaining 6 MUST NOT spawn!
        Object job = engineCls.getMethod("scheduleTimeline",
            tplCls, Seq.class, float.class, float.class, int.class, int.class, float.class, float.class, int.class, String.class)
            .invoke(null, loaded, Seq.with(new Vec2(160f, 160f)), 0f, 5f, 2, 100, 1f, 1f, 2, "job-cancel-test");
        String jobId = (String) job.getClass().getField("id").get(job);
        Method tick = engineCls.getMethod("tick", float.class);
        tick.invoke(null, 0.1f);
        tick.invoke(null, 0.1f);
        int spawnedBeforeCancel = job.getClass().getField("spawnedTotal").getInt(job);
        assertEquals(4, spawnedBeforeCancel, "Tick-spread spawned 2+2=4 units");
        assertTrue((Boolean) engineCls.getMethod("cancelJob", String.class).invoke(null, jobId), "Cancelled job cleanly");
        tick.invoke(null, 10f);
        tick.invoke(null, 10f);
        assertEquals(4, job.getClass().getField("spawnedTotal").getInt(job), "Cancelled job spawns 0 additional units");
        assertEquals(4, (Integer) engineCls.getMethod("cleanupTag", String.class).invoke(null, "job-cancel-test"), "Cleaned exact 4 job units");
        System.out.println("[OK] Tick-spread cancel & missing-unit template passed.");
    }

    private static void testHostOnlySingleExecution(Class<?> engineCls, Class<?> tplCls, Class<?> entryCls) throws Exception {
        System.out.println("[TEST] Host-only spawn & cleanup enforcement...");
        Field activeField = Vars.net.getClass().getDeclaredField("active");
        Field serverField = Vars.net.getClass().getDeclaredField("server");
        activeField.setAccessible(true);
        serverField.setAccessible(true);
        boolean prevA = activeField.getBoolean(Vars.net);
        boolean prevS = serverField.getBoolean(Vars.net);
        Object tpl = tplCls.getDeclaredConstructor().newInstance();
        ((Seq<Object>) tplCls.getField("squad").get(tpl))
            .add(entryCls.getDeclaredConstructor(String.class, int.class).newInstance("dagger", 2));
        try {
            activeField.setBoolean(Vars.net, true);
            serverField.setBoolean(Vars.net, false);
            Object res = engineCls.getMethod("spawnImmediate", tplCls, Seq.class, String.class)
                .invoke(null, tpl, Seq.with(new Vec2(160f, 160f)), "client-blocked");
            assertEquals(0, res.getClass().getField("actualSpawned").getInt(res), "Client cannot spawn units");
        } finally {
            activeField.setBoolean(Vars.net, prevA);
            serverField.setBoolean(Vars.net, prevS);
        }
        System.out.println("[OK] Host-only enforcement passed.");
    }

    private static void resetWorld(int w, int h) {
        Vars.logic.reset();
        Vars.world.beginMapLoad();
        Tiles tiles = Vars.world.resize(w, h);
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                tiles.set(x, y, new Tile(x, y, Blocks.sand, Blocks.air, Blocks.air));
            }
        }
        Vars.world.endMapLoad();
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

    private static void assertEquals(float expected, float actual, float eps, String msg) {
        if (Float.isNaN(actual) || Math.abs(expected - actual) > eps) {
            fail(msg + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    private static void fail(String msg) {
        throw new AssertionError("ARMY_SPAWNER_TEST_FAILED: " + msg);
    }
}
