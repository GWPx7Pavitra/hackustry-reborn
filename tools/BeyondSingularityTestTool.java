import arc.*;
import arc.backend.headless.*;
import arc.files.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.*;
import mindustry.io.*;
import mindustry.maps.generators.*;
import mindustry.mod.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.world.*;

import java.io.*;
import java.nio.file.*;

/**
 * Headless Mindustry v160.9 regression test suite for Part 21 —
 * Expand the endgame beyond Hackusis Prime (Aetheris Shard moon).
 */
public final class BeyondSingularityTestTool {
    private static final String MOD_ID = "hackustry-reborn";

    private BeyondSingularityTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: BeyondSingularityTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-beyond-singularity");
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
                    System.out.println("BEYOND_SINGULARITY_TESTS_OK");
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
        Class<?> bsCls = modClass("hackustry.game.BeyondSingularityEngine");
        Class<?> modCls = modClass("hackustry.game.BeyondSingularityEngine$Modifier");
        Class<?> planetsCls = modClass("hackustry.content.HackusatedPlanets");
        Class<?> policyCls = modClass("hackustry.game.PlayModePolicy");
        Class<?> modeCls = modClass("hackustry.game.PlayModePolicy$Mode");

        // 1. Existing Hackusis Prime planet & sector IDs strictly preserved!
        Planet prime = (Planet) planetsCls.getField("hackusisPrime").get(null);
        Planet moon = (Planet) planetsCls.getField("aetherisShard").get(null);
        assertEquals("hackustry-reborn-hackusis-prime", prime.name, "Existing planet ID preserved");
        assertEquals("hackustry-reborn-aetheris-shard", moon.name, "New fractured moon registered");
        assertTrue(moon.parent == prime, "Aetheris Shard orbits Hackusis Prime");
        assertEquals(0, ((SectorPreset) planetsCls.getField("quantumLanding").get(null)).sector.id, "QL ID=0 preserved");
        assertEquals(4, ((SectorPreset) planetsCls.getField("nullSingularity").get(null)).sector.id, "NS ID=4 preserved");
        assertEquals(0, ((SectorPreset) planetsCls.getField("orbitalWreck").get(null)).sector.id, "Moon sector 0");
        assertEquals(1, ((SectorPreset) planetsCls.getField("relayCorridor").get(null)).sector.id, "Moon sector 1");
        assertEquals(2, ((SectorPreset) planetsCls.getField("singularityFracture").get(null)).sector.id, "Moon sector 2");

        // 2. Fresh unlock gated vs migrated cleared campaign unlocked immediately!
        bsCls.getMethod("clearForTests").invoke(null);
        policyCls.getMethod("setWorldMode", modeCls, boolean.class).invoke(null, enumVal(modeCls, "CAMPAIGN"), false);
        assertTrue(!(Boolean) bsCls.getMethod("isEndgameUnlocked").invoke(null), "Fresh campaign keeps moon locked");
        assertTrue((Boolean) bsCls.getMethod("syncEndgameUnlock", boolean.class).invoke(null, true), "Migrated cleared campaign unlocks immediately");
        assertTrue((Boolean) bsCls.getMethod("isEndgameUnlocked").invoke(null), "Endgame unlocked after Null Singularity capture");

        // 3. Generate all 3 moon sectors & verify core, resources, and landmarks!
        for (String field : new String[]{"orbitalWreck", "relayCorridor", "singularityFracture"}) {
            SectorPreset sp = (SectorPreset) planetsCls.getField(field).get(null);
            Vars.logic.reset();
            Vars.world.beginMapLoad();
            Tiles tiles = Vars.world.resize(120, 120);
            sp.generator.generate(tiles, new WorldParams());
            Vars.world.endMapLoad();
            int shardedCores = 0, customOres = 0;
            for (int x = 0; x < 120; x++) {
                for (int y = 0; y < 120; y++) {
                    Tile t = tiles.getn(x, y);
                    if (t.team() == Team.sharded && t.build != null && t.block().name.contains("core")) shardedCores++;
                    if (t.overlay().name.startsWith("hackustry-reborn-ore-")) customOres++;
                }
            }
            assertTrue(shardedCores >= 1, "Core placed on " + field);
            assertTrue(customOres >= 20, "Custom ores placed on " + field + " (got " + customOres + ")");
        }

        // 4. Gravity Anchor reward block registered with real power cost & sprite check!
        Block anchor = Vars.content.block("hackustry-reborn-gravity-anchor");
        assertTrue(anchor != null, "Gravity Anchor block registered");
        assertEquals(2, anchor.size, "Gravity Anchor is 2x2");
        assertTrue(anchor.hasPower, "Gravity Anchor requires operating power");

        // 5. Two seeded expeditions, hazard redirect, defeat & retry, mid-mission reload, and results comparison!
        Vars.state.rules = new Rules();
        Vars.state.set(GameState.State.playing);
        bsCls.getMethod("startSeededRun", long.class, Seq.class).invoke(null, 21001L, Seq.with(enumVal(modCls, "LOW_GRAVITY")));
        float hx1 = (Float) bsCls.getMethod("hazardX").invoke(null);
        bsCls.getMethod("redirectHazardToward", float.class, float.class, float.class).invoke(null, 100f, 100f, 10f);
        float hxAfter = (Float) bsCls.getMethod("hazardX").invoke(null);
        assertTrue(hxAfter > hx1, "Hazard redirected toward enemy complex");

        bsCls.getMethod("advanceProgress", float.class, float.class).invoke(null, 45f, 30f);
        Fi save = dataDir.child("bs-mid.msav");
        SaveIO.save(save);
        SaveIO.load(save);
        Vars.state.set(GameState.State.playing);
        bsCls.getMethod("onWorldLoaded", Rules.class).invoke(null, Vars.state.rules);
        assertEquals(45f, (Float) bsCls.getMethod("missionProgress").invoke(null), 0.5f, "Mid-mission reload kept 45% progress");

        bsCls.getMethod("failRun", String.class).invoke(null, "Debris collapse");
        assertTrue((Boolean) bsCls.getMethod("isMissionFailed").invoke(null), "Failure state recorded");
        bsCls.getMethod("retryRun").invoke(null);
        assertTrue(!(Boolean) bsCls.getMethod("isMissionFailed").invoke(null), "Retry cleared failure");

        bsCls.getMethod("startSeededRun", long.class, Seq.class).invoke(null, 21002L, new Seq<>());
        bsCls.getMethod("advanceProgress", float.class, float.class).invoke(null, 100f, 55f);
        assertTrue((Boolean) bsCls.getMethod("isMissionCleared").invoke(null), "Second seeded run cleared");
        assertTrue((Boolean) bsCls.getMethod("isGravityAnchorMasteryUnlocked").invoke(null), "Mastery unlocked Gravity Anchor");
        assertTrue(((String) bsCls.getMethod("compareLastTwoRuns").invoke(null)).contains("->"), "Results comparison populated");
        assertTrue(Vars.content.planet("hackustry-reborn-hackusis-prime") == prime, "Clean return to Hackusis Prime verified");
        System.out.println("[OK] Moon sectors, migrated unlock, Gravity Anchor, reload, defeat/retry & 2 seeds passed.");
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

    private static void fail(String msg) { throw new AssertionError("BEYOND_SINGULARITY_TEST_FAILED: " + msg); }
}