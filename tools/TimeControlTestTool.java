import arc.*;
import arc.backend.headless.*;
import arc.files.*;
import arc.func.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.entities.bullet.*;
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
 * Headless Mindustry v160.9 regression test suite for Part 11 — Add tactical time controls.
 */
public final class TimeControlTestTool {
    private static final String MOD_ID = "hackustry-reborn";

    private TimeControlTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: TimeControlTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-time-controls");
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
                    System.out.println("TIME_CONTROL_TESTS_OK");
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
        Class<?> tcCls = modClass("hackustry.game.TimeControlEngine");
        Class<?> tmCls = modClass("hackustry.game.TimeControlEngine$TargetMode");
        Class<?> policyCls = modClass("hackustry.game.PlayModePolicy");
        Class<?> modeCls = modClass("hackustry.game.PlayModePolicy$Mode");

        resetWorld(40, 40);
        Vars.state.rules = new Rules();
        Vars.state.set(GameState.State.playing);
        policyCls.getMethod("setWorldMode", modeCls, boolean.class)
            .invoke(null, Enum.valueOf((Class<Enum>) modeCls, "UNRESTRICTED"), false);

        testPresetsRenderRatesPauseAndSingleStep(tcCls);
        testPriorTimeProviderPreservation(tcCls);
        testTimeBubbleBossProjectileStasisAndIndependentStatus(tcCls, tmCls);
    }

    private static void testPresetsRenderRatesPauseAndSingleStep(Class<?> tcCls) throws Exception {
        System.out.println("[TEST] Presets, multiple render rates, dialog-open pause, multiplayer lock, and exact single-step...");
        Method setSpeed = tcCls.getMethod("setSpeed", float.class);
        Method compute = tcCls.getMethod("computeDelta", float.class, boolean.class, boolean.class, boolean.class);
        Method reqStep = tcCls.getMethod("requestSingleStep");
        Method simTicks = tcCls.getMethod("simulationTicks");

        float[] expected = {0f, 0.25f, 0.5f, 1f, 2f, 4f, 8f, 16f};
        float[] actual = (float[]) tcCls.getField("ALL_PRESETS").get(null);
        assertEquals(expected.length, actual.length, "All presets 0x..16x present");
        for (int i = 0; i < expected.length; i++) assertEquals(expected[i], actual[i], 0.0001f, "Preset[" + i + "]");

        // Pause at 0x across multiple render rates and with dialogs open.
        setSpeed.invoke(null, 0f);
        long ticksBefore = (Long) simTicks.invoke(null);
        for (float rate : new float[]{0.5f, 1.0f, 2.0f, 3.0f}) {
            assertEquals(0f, (Float) compute.invoke(null, rate, true, false, false), 0.0001f, "Paused frame rate=" + rate);
            assertEquals(0f, (Float) compute.invoke(null, rate, true, false, true), 0.0001f, "Paused + dialog rate=" + rate);
        }
        assertEquals(ticksBefore, (Long) simTicks.invoke(null), "Rendered frames while paused MUST NOT advance simTickCounter");

        // Single step advances EXACTLY one simulation tick (delta = 1f), then pauses again!
        assertTrue((Boolean) reqStep.invoke(null), "requestSingleStep allowed when paused offline");
        assertEquals(1f, (Float) compute.invoke(null, 2.5f, true, false, false), 0.0001f, "Single step returns exact 1f delta");
        assertEquals(ticksBefore + 1L, (Long) simTicks.invoke(null), "simTickCounter incremented by exact 1");
        assertEquals(0f, (Float) compute.invoke(null, 2.5f, true, false, false), 0.0001f, "Immediately paused again after single step");
        assertEquals(ticksBefore + 1L, (Long) simTicks.invoke(null), "No extra tick on following frame");

        // Multiplayer ignores speed override.
        setSpeed.invoke(null, 8f);
        assertEquals(1.2f, (Float) compute.invoke(null, 1.2f, true, true, false), 0.0001f, "Multiplayer preserves raw delta");
        assertEquals(8f, (Float) compute.invoke(null, 1.0f, true, false, false), 0.0001f, "Offline 8x scales delta");

        // Dialog open while non-paused keeps rawBase (menu responsive, no speed-up!).
        assertEquals(1.0f, (Float) compute.invoke(null, 1.0f, true, false, true), 0.0001f, "Dialog open uses rawBase");
        tcCls.getMethod("resetSpeed").invoke(null);
        System.out.println("[OK] Presets, render rates, pause, single-step & multiplayer lock passed.");
    }

    private static void testPriorTimeProviderPreservation(Class<?> tcCls) throws Exception {
        System.out.println("[TEST] Prior Time.deltaimpl provider chaining and restoration...");
        Floatp sentinel = () -> 1.37f;
        Time.setDeltaProvider(sentinel);
        tcCls.getMethod("installDeltaProvider").invoke(null);
        tcCls.getMethod("setSpeed", float.class).invoke(null, 2f);

        Field deltaImpl = Time.class.getDeclaredField("deltaimpl");
        deltaImpl.setAccessible(true);
        Floatp chained = (Floatp) deltaImpl.get(null);
        assertEquals(2.74f, chained.get(), 0.01f, "Chained provider scales prior provider (1.37 * 2 = 2.74)");

        tcCls.getMethod("restoreDeltaProvider").invoke(null);
        assertTrue(deltaImpl.get(null) == sentinel, "restoreDeltaProvider restored exact original provider");
        Time.setDeltaProvider(() -> 1f);
        tcCls.getMethod("resetSpeed").invoke(null);
        System.out.println("[OK] Prior Time provider preservation passed.");
    }

    private static void testTimeBubbleBossProjectileStasisAndIndependentStatus(Class<?> tcCls, Class<?> tmCls) throws Exception {
        System.out.println("[TEST] Time bubble on boss + projectile stasis + independent status preservation + world exit...");
        UnitType warden = Vars.content.unit("hackustry-reborn-warden-prime");
        StatusEffect freeze = Vars.content.statusEffect("hackustry-reborn-chrono-freeze");

        Unit boss = warden.spawn(Team.crux, 120f, 120f);
        Unit independent = UnitTypes.dagger.spawn(Team.crux, 125f, 120f);
        // Apply Chrono Freeze independently BEFORE our bubble!
        independent.apply(freeze, 600f);
        independent.update();

        BasicBulletType sharedType = new BasicBulletType(5f, 100f);
        float origTypeSpeed = sharedType.speed;
        Bullet b = sharedType.create(null, Team.crux, 122f, 120f, 0f);
        float origVx = b.vel.x, origVy = b.vel.y, origX = b.x, origY = b.y, origTime = b.time;

        Object localBubble = Enum.valueOf((Class<Enum>) tmCls, "LOCAL_BUBBLE");
        Object bubble = tcCls.getMethod("triggerFreeze",
            tmCls, float.class, float.class, float.class, float.class, boolean.class, Team.class, arc.struct.Seq.class)
            .invoke(null, localBubble, 120f, 120f, 80f, 4f, true, Team.sharded, null);
        assertNotNull(bubble, "Local time bubble created");

        boss.update();
        assertTrue(boss.hasEffect(freeze), "Boss inside bubble frozen");
        assertEquals(1, tcCls.getMethod("ownedFrozenUnitCount").invoke(null), "Only boss owned (independent skipped!)");
        assertEquals(origTypeSpeed, sharedType.speed, 0.0001f, "Shared BulletType.speed MUST NOT be mutated globally");
        assertEquals(0f, b.vel.x, 0.0001f, "Stasis bullet velocity zeroed");

        // Advance simulation clock 2s (halfway): bullet still pinned, lifetime NOT expired.
        b.x += 50f;
        b.time += 20f;
        tcCls.getMethod("tickEffects", float.class).invoke(null, 2f);
        assertEquals(origX, b.x, 0.0001f, "Stasis bullet X stays pinned");
        assertEquals(origTime, b.time, 0.0001f, "Stasis bullet lifetime paused");

        // Advance remaining 2.5s: bubble expires, boss unfrozen, bullet velocity restored, independent STILL frozen!
        tcCls.getMethod("tickEffects", float.class).invoke(null, 2.5f);
        boss.update();
        independent.update();
        assertTrue(!boss.hasEffect(freeze), "Boss unfrozen when bubble expires");
        assertTrue(independent.hasEffect(freeze), "Independently frozen unit MUST stay frozen!");
        assertEquals(origVx, b.vel.x, 0.0001f, "Bullet vel.x restored on release");
        assertEquals(origVy, b.vel.y, 0.0001f, "Bullet vel.y restored on release");
        assertEquals(0, tcCls.getMethod("ownedStasisBulletCount").invoke(null), "No leaked stasis bullets");

        // World exit clears owned bubbles/freezes & resets speed to 1x while leaving independent unit untouched.
        tcCls.getMethod("setSpeed", float.class).invoke(null, 4f);
        tcCls.getMethod("triggerFreeze",
            tmCls, float.class, float.class, float.class, float.class, boolean.class, Team.class, arc.struct.Seq.class)
            .invoke(null, localBubble, 120f, 120f, 80f, 10f, true, Team.sharded, null);
        tcCls.getMethod("onWorldReset").invoke(null);
        boss.update();
        independent.update();
        assertEquals(1f, (Float) tcCls.getMethod("speed").invoke(null), 0.0001f, "onWorldReset resets speed to 1x");
        assertTrue(!boss.hasEffect(freeze), "onWorldReset cleared owned freeze on boss");
        assertTrue(independent.hasEffect(freeze), "onWorldReset left independently frozen unit untouched");
        b.remove();
        boss.remove();
        independent.remove();
        System.out.println("[OK] Time bubble, projectile stasis, independent status & world exit passed.");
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

    private static void assertNotNull(Object obj, String msg) {
        if (obj == null) fail(msg);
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
        throw new AssertionError("TIME_CONTROL_TEST_FAILED: " + msg);
    }
}
