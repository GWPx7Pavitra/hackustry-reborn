import arc.*;
import arc.backend.headless.*;
import arc.files.*;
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
import java.nio.file.*;

/**
 * Headless Mindustry v160.9 regression test suite for Part 17 —
 * Build the battle simulator.
 */
public final class BattleSimulatorTestTool {
    private static final String MOD_ID = "hackustry-reborn";

    private BattleSimulatorTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: BattleSimulatorTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-battle-sim");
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
                    runAllTests(new Fi(dataDir));
                    System.out.println("BATTLE_SIMULATOR_TESTS_OK");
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

    private static void runAllTests(Fi dataDir) throws Exception {
        Class<?> simCls = modClass("hackustry.game.BattleSimulatorEngine");
        Class<?> scenCls = modClass("hackustry.game.BattleSimulatorEngine$SimScenario");
        Class<?> ueCls = modClass("hackustry.game.BattleSimulatorEngine$UnitEntry");
        Class<?> policyCls = modClass("hackustry.game.PlayModePolicy");
        Class<?> modeCls = modClass("hackustry.game.PlayModePolicy$Mode");

        Fi workDir = dataDir.child("sim-tmp");

        testPresetsAndUnavailableUnit(simCls, scenCls, ueCls);
        testAbortRetriesModifiedTeamDoubleCountingAndSourceRestore(simCls, scenCls, ueCls, policyCls, modeCls, workDir);
    }

    private static void testPresetsAndUnavailableUnit(Class<?> simCls, Class<?> scenCls, Class<?> ueCls) throws Exception {
        System.out.println("[TEST] Presets (Aegis vs Archons, Overlord vs 100 Eclipse, Installed-Mod Matchup), export JSON & missing unit...");
        Seq<?> presets = (Seq<?>) simCls.getMethod("presets").invoke(null);
        assertEquals(3, presets.size, "Exactly 3 simulator presets");
        String json = (String) simCls.getMethod("exportScenarioJson", scenCls).invoke(null, presets.get(0));
        assertTrue(json.contains("requiredMods") && json.contains("hackustry-reborn"), "Export includes requiredMods & versions");

        Object p2 = presets.get(1);
        Seq<?> uA = (Seq<?>) scenCls.getField("unitsA").get(p2);
        assertEquals(100, ueCls.getField("count").getInt(uA.first()), "Preset 2 has 100 Eclipse units");

        // Unavailable unit fails validation cleanly without crashing!
        Object bad = scenCls.getMethod("copy").invoke(presets.get(0));
        ((Seq<Object>) scenCls.getField("unitsB").get(bad)).add(ueCls.getConstructor(String.class, int.class).newInstance("nonexistent-mod-titan", 1));
        assertTrue(!(Boolean) simCls.getMethod("enterPreview", scenCls).invoke(null, bad), "Unavailable unit rejected cleanly");
        assertTrue(((String) simCls.getMethod("lastError").invoke(null)).contains("nonexistent-mod-titan"), "Missing unit named clearly");
        System.out.println("[OK] Presets, JSON export & unavailable-unit check passed.");
    }

    private static void testAbortRetriesModifiedTeamDoubleCountingAndSourceRestore(Class<?> simCls, Class<?> scenCls,
                                                                                   Class<?> ueCls, Class<?> policyCls,
                                                                                   Class<?> modeCls, Fi workDir) throws Exception {
        System.out.println("[TEST] Aborted countdown, 2 retries, modified team diff, shield non-double-count & exact source-world restoration...");
        // Set up recognizable source world with specific inventory, rule tag, wave, and research state!
        Vars.logic.reset();
        Vars.world.beginMapLoad();
        Tiles tiles = Vars.world.resize(40, 40);
        for (int x = 0; x < 40; x++) {
            for (int y = 0; y < 40; y++) tiles.set(x, y, new Tile(x, y, Blocks.sand, Blocks.air, Blocks.air));
        }
        Vars.world.endMapLoad();
        Vars.world.tile(10, 10).setBlock(Blocks.coreShard, Team.sharded, 0);
        Vars.world.tile(10, 10).build.items.set(Items.copper, 321);
        Vars.world.tile(10, 10).build.items.set(Items.silicon, 88);
        Vars.state.rules = new Rules();
        Vars.state.rules.tags.put("hackustry.testMarker", "source-intact");
        Vars.state.wave = 7;
        Vars.state.set(GameState.State.playing);
        policyCls.getMethod("setWorldMode", modeCls, boolean.class).invoke(null, enumVal(modeCls, "CAMPAIGN"), false);

        Seq<?> presets = (Seq<?>) simCls.getMethod("presets").invoke(null);
        Object scen = scenCls.getMethod("copy").invoke(presets.get(0));

        // 1. Aborted countdown leaves source world untouched!
        assertTrue((Boolean) simCls.getMethod("startCountdown", scenCls, float.class).invoke(null, scen, 3f), "Countdown started");
        simCls.getMethod("abortCountdown").invoke(null);
        assertEquals("ABORTED", simCls.getMethod("phase").invoke(null).toString(), "Countdown aborted cleanly");
        assertEquals(321, Vars.world.tile(10, 10).build.items.get(Items.copper), "Source inventory untouched after abort");

        // 2. Launch arena, deal separate shield + hull damage (check zero double-counting!), retry TWICE!
        simCls.getMethod("startCountdown", scenCls, float.class).invoke(null, scen, 1f);
        simCls.getMethod("tick", float.class, Fi.class).invoke(null, 1.5f, workDir);
        assertEquals("RUNNING", simCls.getMethod("phase").invoke(null).toString(), "Arena launched after countdown");

        // Simulate 500,000 shield absorbed + 200,000 hull lost (exact in float32 at Archon's 150M HP / 60M shield!).
        Unit bUnit = Groups.unit.find(u -> u.team() == Team.crux);
        float startShield = bUnit.shield();
        float startHp = bUnit.health();
        bUnit.shield(Math.max(0f, startShield - 500_000f));
        bUnit.health(startHp - 200_000f);
        simCls.getMethod("tick", float.class, Fi.class).invoke(null, 0.1f, workDir);

        // Retry #1
        assertTrue((Boolean) simCls.getMethod("retry").invoke(null), "Retry #1 succeeded");
        Object r1 = simCls.getMethod("latestResult").invoke(null);
        assertTrue(r1 != null, "Previous result retained after retry #1");
        assertEquals(500_000f, r1.getClass().getField("absorbedByShieldB").getFloat(r1), 16f, "Shield absorption counted strictly separately");
        assertEquals(200_000f, r1.getClass().getField("hullDamageDealtA").getFloat(r1), 16f, "Hull loss NOT double-counted with shield absorption");

        // Modify team (add +1 Aegis Guardian) & Retry #2!
        Object active = simCls.getMethod("activeScenario").invoke(null);
        ((Seq<Object>) scenCls.getField("unitsA").get(active)).first().getClass().getField("count").setInt(
            ((Seq<Object>) scenCls.getField("unitsA").get(active)).first(), 6);
        assertTrue((Boolean) simCls.getMethod("retry").invoke(null), "Retry #2 with modified team succeeded");
        int countA = 0;
        for (Unit u : Groups.unit) if (u.team() == Team.sharded && "hackustry-reborn-aegis-guardian".equals(u.type().name)) countA++;
        assertEquals(6, countA, "Modified team spawned 6 Aegis Guardians");

        String cmp = (String) simCls.getMethod("compareResults", r1.getClass(), r1.getClass())
            .invoke(null, simCls.getMethod("previousResult").invoke(null), simCls.getMethod("latestResult").invoke(null));
        assertTrue(cmp.contains("not guaranteed bit-identical"), "Comparison includes honest physics rerun disclaimer");

        // 3. Exit mid-fight restores EXACT source world inventory, wave, rules, and progress!
        assertTrue((Boolean) simCls.getMethod("exitToSourceWorld").invoke(null), "Exit restored source world");
        assertEquals(321, Vars.world.tile(10, 10).build.items.get(Items.copper), "Restored exact Copper inventory");
        assertEquals(88, Vars.world.tile(10, 10).build.items.get(Items.silicon), "Restored exact Silicon inventory");
        assertEquals(7, Vars.state.wave, "Restored exact wave number");
        assertEquals("source-intact", Vars.state.rules.tags.get("hackustry.testMarker", ""), "Restored exact rules.tags");
        assertEquals("CAMPAIGN", policyCls.getMethod("currentMode").invoke(null).toString(), "Restored exact play mode");
        simCls.getMethod("forceClearForTests").invoke(null);
        System.out.println("[OK] Abort, 2 retries, modified team, shield separation & source restoration passed.");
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

    private static void assertEquals(float expected, float actual, float eps, String msg) {
        if (Float.isNaN(actual) || Math.abs(expected - actual) > eps) {
            fail(msg + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    private static void fail(String msg) { throw new AssertionError("BATTLE_SIMULATOR_TEST_FAILED: " + msg); }
}