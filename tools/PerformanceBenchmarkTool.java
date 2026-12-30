import arc.*;
import arc.backend.headless.*;
import arc.files.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.entities.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.mod.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.world.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Reproducible headless JVM benchmark & regression suite for Part 20 —
 * Measure and optimize large battles.
 *
 * NOTE: Desktop/Android GPU render FPS is NOT measured here (headless JVM simulation only).
 */
public final class PerformanceBenchmarkTool {
    private static final String MOD_ID = "hackustry-reborn";

    private PerformanceBenchmarkTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: PerformanceBenchmarkTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-perf-bench");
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
            if (level == Log.LogLevel.err) System.out.println("[" + level.name() + "] " + text);
        };

        new HeadlessApplication(new ApplicationListener() {
            @Override
            public void init() {
                int exitCode = 0;
                try {
                    bootHeadless(new Fi(dataDir));
                    runBenchmarkAndChecks();
                    System.out.println("PERFORMANCE_BENCHMARK_OK");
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

    private static void runBenchmarkAndChecks() throws Exception {
        Class<?> btCls = modClass("hackustry.game.BossTracker");
        Class<?> bcCls = modClass("hackustry.game.BossEncounterController");
        Class<?> fxCls = modClass("hackustry.game.VisualAudioSettings");
        Object bt = btCls.getDeclaredConstructor().newInstance();

        System.out.println("PLATFORM=" + System.getProperty("os.name") + "/" + System.getProperty("os.arch")
            + " java=" + System.getProperty("java.version") + " (HEADLESS JVM ONLY — GPU/Android FPS unmeasured)");

        int[] counts = {100, 500, 2000};
        Seq<Unit> reusableBuf = new Seq<>();
        for (int n : counts) {
            setupBattlefield(n);
            // Warm up 10 iterations
            for (int w = 0; w < 10; w++) {
                runNaiveScanTick();
                runOptimizedTick(bt, btCls, bcCls, reusableBuf);
            }
            int samples = 60;
            double[] naiveMs = new double[samples];
            double[] optMs = new double[samples];
            for (int i = 0; i < samples; i++) {
                long t0 = System.nanoTime();
                runNaiveScanTick();
                naiveMs[i] = (System.nanoTime() - t0) / 1_000_000.0;

                long t1 = System.nanoTime();
                runOptimizedTick(bt, btCls, bcCls, reusableBuf);
                optMs[i] = (System.nanoTime() - t1) / 1_000_000.0;
            }
            Arrays.sort(naiveMs);
            Arrays.sort(optMs);
            long heapMb = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024 * 1024);
            System.out.printf(Locale.ROOT,
                "BENCH units=%d warmup=10 samples=%d heapMB=%d | naive_med=%.3fms p95=%.3fms | opt_med=%.3fms p95=%.3fms | speedup=%.2fx%n",
                n, samples, heapMb,
                naiveMs[samples / 2], naiveMs[(int) (samples * 0.95)],
                optMs[samples / 2], optMs[(int) (samples * 0.95)],
                optMs[samples / 2] > 0.0001 ? naiveMs[samples / 2] / optMs[samples / 2] : 1.0);
        }

        // Test adaptive particle load shedding & gradual recovery while keeping warnings always visible!
        fxCls.getMethod("resetLoadPressure").invoke(null);
        for (int i = 0; i < 12; i++) fxCls.getMethod("updateLoadPressure", float.class).invoke(null, 30f);
        float shed = (Float) fxCls.getMethod("adaptiveLoadFactor").invoke(null);
        assertTrue(shed <= 0.1f, "Sustained heavy frame time sheds decorative particles (got " + shed + ")");
        assertTrue((Boolean) fxCls.getMethod("warningsAlwaysVisible").invoke(null), "Warnings stay visible under max load shedding");
        for (int i = 0; i < 12; i++) fxCls.getMethod("updateLoadPressure", float.class).invoke(null, 8f);
        float recov = (Float) fxCls.getMethod("adaptiveLoadFactor").invoke(null);
        assertTrue(recov > shed, "Particles restore gradually when frame time drops (got " + recov + ")");

        // Test 5 world enter/leave cleanup cycles!
        for (int cycle = 0; cycle < 5; cycle++) {
            setupBattlefield(100);
            btCls.getMethod("update", Team.class).invoke(bt, Team.sharded);
            bcCls.getMethod("tick", float.class, Team.class).invoke(null, 0.5f, Team.sharded);
            btCls.getMethod("clear").invoke(bt);
            bcCls.getMethod("onWorldReset").invoke(null);
            Vars.logic.reset();
        }
        assertEquals(0, ((Seq<?>) btCls.getMethod("activeBosses").invoke(bt)).size, "No leaked bosses after 5 world cycles");
        assertEquals(0, ((IntMap<?>) bcCls.getMethod("encounters").invoke(null)).size, "No leaked encounters after 5 world cycles");
        System.out.println("[OK] Adaptive particle shedding + 5-world cleanup verified.");
    }

    private static void setupBattlefield(int totalUnits) {
        Vars.logic.reset();
        Vars.world.beginMapLoad();
        Tiles tiles = Vars.world.resize(120, 120);
        for (int x = 0; x < 120; x++) for (int y = 0; y < 120; y++) tiles.set(x, y, new Tile(x, y, Blocks.stone, Blocks.air, Blocks.air));
        Vars.world.endMapLoad();
        Vars.world.tile(8, 8).setBlock(Blocks.coreShard, Team.sharded, 0);
        Vars.world.tile(110, 110).setBlock(Blocks.coreShard, Team.crux, 0);
        Vars.state.rules = new Rules();
        Vars.state.rules.unitCap = 5000;
        Vars.state.rules.unitCapVariable = false;
        Vars.state.set(GameState.State.playing);

        // Spread units evenly across the arena + spawn 2 bosses.
        Rand r = new Rand(20001L + totalUnits);
        for (int i = 0; i < totalUnits - 2; i++) {
            Team tm = (i % 2 == 0) ? Team.sharded : Team.crux;
            UnitTypes.flare.spawn(tm, r.random(120f, 840f), r.random(120f, 840f));
        }
        Vars.content.unit("hackustry-reborn-warden-prime").spawn(Team.crux, 600f, 600f);
        Vars.content.unit("hackustry-reborn-abyssal-archon").spawn(Team.crux, 700f, 700f);
    }

    // Emulates pre-Part-20 whole-world Groups.unit scan + per-tower Seq allocation across 10 aura towers!
    private static int runNaiveScanTick() {
        int hits = 0;
        for (int t = 0; t < 10; t++) {
            float tx = 200f + t * 50f, ty = 300f;
            Seq<Unit> list = new Seq<>();
            for (Unit u : Groups.unit) {
                if (u != null && u.team() != Team.sharded && !u.dead() && u.within(tx, ty, 180f)) list.add(u);
            }
            hits += list.size;
        }
        return hits;
    }

    // Part 20 spatial Units.nearbyEnemies + shared reusable buffer + throttled BossTracker!
    private static int runOptimizedTick(Object bt, Class<?> btCls, Class<?> bcCls, Seq<Unit> buf) throws Exception {
        int hits = 0;
        for (int t = 0; t < 10; t++) {
            float tx = 200f + t * 50f, ty = 300f;
            buf.clear();
            Units.nearbyEnemies(Team.sharded, tx, ty, 180f, u -> {
                if (u != null && !u.dead() && u.within(tx, ty, 180f)) buf.add(u);
            });
            hits += buf.size;
        }
        btCls.getMethod("updateThrottled", Team.class).invoke(bt, Team.sharded);
        bcCls.getMethod("tick", float.class, Team.class).invoke(null, 1f / 60f, Team.sharded);
        return hits;
    }

    private static void deleteRecursively(File f) {
        if (!f.exists()) return;
        File[] children = f.listFiles();
        if (children != null) for (File c : children) deleteRecursively(c);
        f.delete();
    }

    private static void assertTrue(boolean cond, String msg) { if (!cond) fail(msg); }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            fail(msg + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    private static void fail(String msg) { throw new AssertionError("PERF_BENCH_FAILED: " + msg); }
}