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
import mindustry.mod.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.world.*;

import java.io.*;
import java.nio.file.*;

/**
 * Headless Mindustry v160.9 regression test suite for Part 15 —
 * Give every sector a distinct objective.
 */
public final class SectorMissionsTestTool {
    private static final String MOD_ID = "hackustry-reborn";

    private SectorMissionsTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: SectorMissionsTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-sector-missions");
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
                    System.out.println("SECTOR_MISSIONS_TESTS_OK");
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
        Class<?> msnCls = modClass("hackustry.game.SectorMissionEngine");
        Class<?> expCls = modClass("hackustry.game.ExpeditionEngine");
        Class<?> planetsCls = modClass("hackustry.content.HackusatedPlanets");
        Class<?> policyCls = modClass("hackustry.game.PlayModePolicy");
        Class<?> modeCls = modClass("hackustry.game.PlayModePolicy$Mode");

        testDefinitionsAndBothRoutes(msnCls);
        testQuantumLandingSkipCacheAndCompletedReplay(msnCls, planetsCls, policyCls, modeCls);
        testChronoCanyonsAetherBastionAndReload(msnCls, expCls, planetsCls, policyCls, modeCls, dataDir);
        testVoidTrenchAndNullSingularityOutcomesAndLoss(msnCls, expCls, planetsCls, policyCls, modeCls);
    }

    private static void testDefinitionsAndBothRoutes(Class<?> msnCls) throws Exception {
        System.out.println("[TEST] 5 sector mission definitions, VictoryKind labels, ordinary & Aether-skipped routes...");
        Seq<?> defs = (Seq<?>) msnCls.getMethod("definitions").invoke(null);
        assertEquals(5, defs.size, "Exactly 5 campaign mission definitions");
        for (int i = 0; i < 5; i++) {
            Object d = defs.get(i);
            assertEquals(i, d.getClass().getField("sectorId").getInt(d), "Preserved sectorId=" + i);
        }
        assertTrue((Boolean) msnCls.getMethod("isOptionalSector", int.class).invoke(null, 2), "Aether Bastion is optional");
        assertTrue(!(Boolean) msnCls.getMethod("isOptionalSector", int.class).invoke(null, 3), "Void Trench is required");

        // Ordinary route: 0 -> 1 -> 2 -> 3 -> 4
        assertTrue((Boolean) msnCls.getMethod("canProceedMainRoute", boolean.class, boolean.class, boolean.class, boolean.class, int.class)
            .invoke(null, true, true, true, false, 3), "Ordinary route reaches Void Trench");
        // Skip Aether Bastion route: 0 -> 1 -> (skip 2) -> 3 -> 4
        assertTrue((Boolean) msnCls.getMethod("canProceedMainRoute", boolean.class, boolean.class, boolean.class, boolean.class, int.class)
            .invoke(null, true, true, false, false, 3), "Skipping Aether Bastion still reaches Void Trench");
        assertTrue((Boolean) msnCls.getMethod("canProceedMainRoute", boolean.class, boolean.class, boolean.class, boolean.class, int.class)
            .invoke(null, true, true, false, true, 4), "Skipping Aether Bastion still reaches Null Singularity");
        System.out.println("[OK] Definitions & both routes passed.");
    }

    private static void testQuantumLandingSkipCacheAndCompletedReplay(Class<?> msnCls, Class<?> planetsCls, Class<?> policyCls, Class<?> modeCls) throws Exception {
        System.out.println("[TEST] Quantum Landing capture without NE cache + returning to completed sector...");
        setupSector(msnCls, planetsCls, policyCls, modeCls, "quantumLanding", "CAMPAIGN");
        Tile core = Vars.world.tile(10, 10);
        Item alloy = Vars.content.item("hackustry-reborn-omega-alloy");

        Object cap1 = msnCls.getMethod("recordSectorCaptured", boolean.class, Team.class).invoke(null, false, Team.sharded);
        assertTrue(getBool(cap1, "ok"), "Quantum Landing captured without touching NE cache");
        assertEquals(20, core.build.items.get(alloy), "Capture awarded +20 Omega Alloy once");

        // Returning to completed sector grants ZERO duplicate reward!
        Object cap2 = msnCls.getMethod("recordSectorCaptured", boolean.class, Team.class).invoke(null, true, Team.sharded);
        assertTrue(getStr(cap2, "message").contains("already claimed"), "Replay warns rewards already claimed");
        assertEquals(20, core.build.items.get(alloy), "No duplicate reward on completed sector replay");
        System.out.println("[OK] Quantum Landing without cache & completed replay passed.");
    }

    private static void testChronoCanyonsAetherBastionAndReload(Class<?> msnCls, Class<?> expCls, Class<?> planetsCls,
                                                                 Class<?> policyCls, Class<?> modeCls, Fi dataDir) throws Exception {
        System.out.println("[TEST] Chrono Canyons interrupt + save/reload midway + Aether Bastion convoy rescue...");
        setupSector(msnCls, planetsCls, policyCls, modeCls, "chronoCanyons", "CAMPAIGN");
        Tile core = Vars.world.tile(10, 10);
        Item chronos = Vars.content.item("hackustry-reborn-chronos-shard");

        Object ch = msnCls.getMethod("chooseOption", int.class, String.class, Team.class).invoke(null, 1, "production", Team.sharded);
        assertTrue(getBool(ch, "ok"), "Chrono Canyons decision recorded");
        assertEquals(20, core.build.items.get(chronos), "Production choice awarded +20 Chronos");

        // Midway save/reload preserves decision and blocks duplicate choice/reward.
        Fi save = dataDir.child("chrono-mid.msav");
        SaveIO.save(save);
        msnCls.getMethod("onWorldReset").invoke(null);
        SaveIO.load(save);
        Vars.state.set(GameState.State.playing);
        SectorPreset chronoPreset = (SectorPreset) planetsCls.getField("chronoCanyons").get(null);
        Vars.state.rules.sector = chronoPreset.sector;
        msnCls.getMethod("onWorldLoaded", Rules.class).invoke(null, Vars.state.rules);

        assertEquals("production", msnCls.getMethod("choice").invoke(null), "Decision persisted across midway reload");
        Object dupCh = msnCls.getMethod("chooseOption", int.class, String.class, Team.class).invoke(null, 1, "time-field", Team.sharded);
        assertTrue(!getBool(dupCh, "ok"), "Duplicate decision blocked after reload");

        Object intr = msnCls.getMethod("recordChargeInterrupted", Team.class).invoke(null, Team.sharded);
        assertTrue(getBool(intr, "ok"), "Warden charge interrupt credited");
        assertEquals(40, Vars.world.tile(10, 10).build.items.get(chronos), "+20 Chronos awarded for interrupt");

        // Late capture recorded cleanly.
        msnCls.getMethod("recordSectorCaptured", boolean.class, Team.class).invoke(null, true, Team.sharded);
        assertEquals("late-capture", msnCls.getMethod("outcome").invoke(null), "Late capture recorded");

        // Aether Bastion convoy repair choice grants quantum-crown artifact!
        setupSector(msnCls, planetsCls, policyCls, modeCls, "aetherBastion", "CAMPAIGN");
        Tile acore = Vars.world.tile(10, 10);
        acore.build.items.set(Items.copper, 50);
        acore.build.items.set(Items.titanium, 30);
        Object ab = msnCls.getMethod("chooseOption", int.class, String.class, Team.class).invoke(null, 2, "repair-convoy", Team.sharded);
        assertTrue(getBool(ab, "ok"), "Aether convoy repair succeeded");
        assertTrue(((Seq<String>) expCls.getMethod("discoveredArtifacts").invoke(null)).contains("quantum-crown"), "Convoy repair awarded quantum-crown");
        System.out.println("[OK] Chrono Canyons, midway reload, late capture & Aether Bastion passed.");
    }

    private static void testVoidTrenchAndNullSingularityOutcomesAndLoss(Class<?> msnCls, Class<?> expCls, Class<?> planetsCls,
                                                                        Class<?> policyCls, Class<?> modeCls) throws Exception {
        System.out.println("[TEST] Void Trench pylons + spoiler-free view + Null Singularity early-core/boss + lost sector...");
        setupSector(msnCls, planetsCls, policyCls, modeCls, "voidTrench", "CAMPAIGN");
        // Spoiler-free view hides exact pylon count before any are discovered/hit!
        Object noSpoil = msnCls.getMethod("evaluate", Rules.class, Team.class, boolean.class).invoke(null, Vars.state.rules, Team.sharded, false);
        assertTrue(getStr(noSpoil, "currentObjective").contains("Undiscovered"), "Spoiler-free view hides pylon details initially");

        msnCls.getMethod("recordPylonDestroyed", Team.class).invoke(null, Team.sharded);
        msnCls.getMethod("recordPylonDestroyed", Team.class).invoke(null, Team.sharded);
        assertTrue(((Seq<String>) expCls.getMethod("discoveredArtifacts").invoke(null)).contains("void-engine"), "Clearing 2 Void Trench pylons awarded void-engine");

        // Null Singularity: early core attack -> "early-breach", then boss defeat -> "victory"!
        setupSector(msnCls, planetsCls, policyCls, modeCls, "nullSingularity", "CAMPAIGN");
        String early = (String) msnCls.getMethod("recordCoreDestroyed").invoke(null);
        assertEquals("early-breach", early, "Early core destruction sets intentional early-breach outcome");
        String win = (String) msnCls.getMethod("recordBossDefeated").invoke(null);
        assertEquals("victory", win, "Boss defeat after early breach completes victory");

        // Lost sector resets encounter flags while keeping claimedRewards safe!
        setupSector(msnCls, planetsCls, policyCls, modeCls, "nullSingularity", "CAMPAIGN");
        msnCls.getMethod("recordRelayDestroyed", Team.class).invoke(null, Team.sharded);
        msnCls.getMethod("recordRelayDestroyed", Team.class).invoke(null, Team.sharded);
        msnCls.getMethod("recordSectorLost").invoke(null);
        assertTrue((Boolean) msnCls.getMethod("isLost").invoke(null), "Lost flag set");
        assertEquals(0, msnCls.getMethod("relaysDown").invoke(null), "Encounter flags reset cleanly on loss");
        System.out.println("[OK] Void Trench pylons, spoiler-free HUD, Null Singularity outcomes & lost sector passed.");
    }

    private static void setupSector(Class<?> msnCls, Class<?> planetsCls, Class<?> policyCls, Class<?> modeCls,
                                    String presetField, String mode) throws Exception {
        Vars.logic.reset();
        Vars.world.beginMapLoad();
        Tiles tiles = Vars.world.resize(40, 40);
        for (int x = 0; x < 40; x++) {
            for (int y = 0; y < 40; y++) tiles.set(x, y, new Tile(x, y, Blocks.sand, Blocks.air, Blocks.air));
        }
        Vars.world.endMapLoad();
        Vars.world.tile(10, 10).setBlock(Blocks.coreShard, Team.sharded, 0);
        SectorPreset sp = (SectorPreset) planetsCls.getField(presetField).get(null);
        Vars.state.rules = new Rules();
        Vars.state.rules.sector = sp.sector;
        Vars.state.set(GameState.State.playing);
        policyCls.getMethod("setWorldMode", modeCls, boolean.class).invoke(null, enumVal(modeCls, mode), false);
        msnCls.getMethod("onWorldLoaded", Rules.class).invoke(null, Vars.state.rules);
    }

    private static boolean getBool(Object obj, String field) throws Exception {
        return obj.getClass().getField(field).getBoolean(obj);
    }

    private static String getStr(Object obj, String field) throws Exception {
        Object v = obj.getClass().getField(field).get(obj);
        return v == null ? "" : v.toString();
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

    private static void fail(String msg) { throw new AssertionError("SECTOR_MISSIONS_TEST_FAILED: " + msg); }
}