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
import mindustry.io.*;
import mindustry.mod.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.world.*;

import java.io.*;
import java.nio.file.*;

/**
 * Headless Mindustry v160.9 regression test suite for Part 16 —
 * Turn bosses into multi-phase fights.
 */
public final class BossEncounterTestTool {
    private static final String MOD_ID = "hackustry-reborn";

    private BossEncounterTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: BossEncounterTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-boss-encounters");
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
                    System.out.println("BOSS_ENCOUNTER_TESTS_OK");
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
        Class<?> bcCls = modClass("hackustry.game.BossEncounterController");
        Class<?> expCls = modClass("hackustry.game.ExpeditionEngine");
        Class<?> msnCls = modClass("hackustry.game.SectorMissionEngine");
        Class<?> planetsCls = modClass("hackustry.content.HackusatedPlanets");
        Class<?> policyCls = modClass("hackustry.game.PlayModePolicy");
        Class<?> modeCls = modClass("hackustry.game.PlayModePolicy$Mode");

        UnitType warden = Vars.content.unit("hackustry-reborn-warden-prime");
        UnitType archon = Vars.content.unit("hackustry-reborn-abyssal-archon");
        UnitType overlord = Vars.content.unit("hackustry-reborn-singularity-overlord");

        testWardenArchonAndStandalone(bcCls, msnCls, planetsCls, policyCls, modeCls, warden, archon);
        testOverlordMultiThresholdAndSaveMidCharge(bcCls, expCls, msnCls, planetsCls, policyCls, modeCls, overlord, dataDir);
        testSimultaneousDeathCapturedCheatConversionAndPractice(bcCls, msnCls, planetsCls, policyCls, modeCls, warden, archon, overlord);
    }

    private static void testWardenArchonAndStandalone(Class<?> bcCls, Class<?> msnCls, Class<?> planetsCls,
                                                      Class<?> policyCls, Class<?> modeCls, UnitType warden, UnitType archon) throws Exception {
        System.out.println("[TEST] Warden Prime charge/interrupt + Abyssal Archon pylons & standalone mode...");
        setupWorld(bcCls, msnCls, planetsCls, policyCls, modeCls, "chronoCanyons", "CAMPAIGN");

        Unit w = warden.spawn(Team.crux, 200f, 200f);
        w.health(w.maxHealth() * 0.65f); // below 70% triggers EMP drones!
        bcCls.getMethod("tick", float.class, Team.class).invoke(null, 5f, Team.sharded);
        Object wst = bcCls.getMethod("stateFor", Unit.class).invoke(null, w);
        assertTrue(wst != null, "Warden encounter state created");
        assertTrue((wst.getClass().getField("thresholdsMask").getInt(wst) & 1) != 0, "Warden 70% EMP drone threshold triggered");
        assertTrue(((Seq<?>) wst.getClass().getField("ownedSummons").get(wst)).size == 2, "Warden spawned 2 EMP drones");
        assertTrue((Boolean) wst.getClass().getMethod("isCharging").invoke(wst), "Warden entered narrowing beam charge");

        // Interrupting charge staggers boss & credits Chrono Canyons optional objective!
        boolean interrupted = (Boolean) bcCls.getMethod("interruptBoss", Unit.class, Team.class).invoke(null, w, Team.sharded);
        assertTrue(interrupted, "Beam charge interrupted");
        assertTrue((Boolean) msnCls.getMethod("isOptionalDone").invoke(null), "Chrono Canyons interrupt objective credited");
        bcCls.getMethod("onBossDestroyedEvent", Unit.class, Team.class).invoke(null, w, Team.sharded);
        w.remove();

        // Archon WITH 2 pylons: heals until both broken -> 10s damage window!
        setupWorld(bcCls, msnCls, planetsCls, policyCls, modeCls, "voidTrench", "CAMPAIGN");
        Vars.world.tile(20, 20).setBlock(Blocks.copperWall, Team.crux, 0);
        Vars.world.tile(28, 20).setBlock(Blocks.copperWall, Team.crux, 0);
        bcCls.getMethod("registerArchonPylons", Seq.class).invoke(null, Seq.with(new Point2(20, 20), new Point2(28, 20)));
        Unit a = archon.spawn(Team.crux, 24 * 8f, 20 * 8f);
        a.health(a.maxHealth() * 0.5f);
        float hpBefore = a.health();
        bcCls.getMethod("tick", float.class, Team.class).invoke(null, 1f, Team.sharded);
        assertTrue(a.health() > hpBefore + 1_000_000f, "Archon healed from 2 intact pylons");

        Vars.world.tile(20, 20).setBlock(Blocks.air);
        Vars.world.tile(28, 20).setBlock(Blocks.air);
        bcCls.getMethod("tick", float.class, Team.class).invoke(null, 0.5f, Team.sharded);
        Object ast = bcCls.getMethod("stateFor", Unit.class).invoke(null, a);
        assertTrue((Boolean) ast.getClass().getMethod("isVulnerable").invoke(ast), "Breaking both pylons opened damage window");
        a.remove();

        // Archon STANDALONE (0 pylons): valid standalone behavior without NPE/softlock!
        setupWorld(bcCls, msnCls, planetsCls, policyCls, modeCls, "voidTrench", "CAMPAIGN");
        bcCls.getMethod("clearArchonPylons").invoke(null);
        Unit solo = archon.spawn(Team.crux, 24 * 8f, 20 * 8f);
        bcCls.getMethod("tick", float.class, Team.class).invoke(null, 4.5f, Team.sharded);
        Object sast = bcCls.getMethod("stateFor", Unit.class).invoke(null, solo);
        assertTrue(sast.getClass().getField("standaloneNoPylons").getBoolean(sast), "Archon ran cleanly in standalone mode");
        assertTrue(((Seq<?>) bcCls.getMethod("hazards").invoke(null)).size >= 1, "Standalone Archon emitted teleport/plasma hazards");
        bcCls.getMethod("tick", float.class, Team.class).invoke(null, 6f, Team.sharded);
        assertEquals(0, ((Seq<?>) bcCls.getMethod("hazards").invoke(null)).size, "Expired hazards cleaned up");
        solo.remove();
        System.out.println("[OK] Warden Prime + Archon pylons & standalone mode passed.");
    }

    private static void testOverlordMultiThresholdAndSaveMidCharge(Class<?> bcCls, Class<?> expCls, Class<?> msnCls,
                                                                   Class<?> planetsCls, Class<?> policyCls, Class<?> modeCls,
                                                                   UnitType overlord, Fi dataDir) throws Exception {
        System.out.println("[TEST] Overlord single-hit multi-threshold (100%->20%), 0/3 vs 3/3 outposts & mid-charge reload...");
        // 0/3 outposts: 4 reinforcements!
        setupWorld(bcCls, msnCls, planetsCls, policyCls, modeCls, "nullSingularity", "CAMPAIGN");
        expCls.getMethod("setOutpostCaptured", String.class, boolean.class).invoke(null, "SE", false);
        Unit o1 = overlord.spawn(Team.crux, 200f, 200f);
        o1.health(o1.maxHealth() * 0.20f); // ONE massive hit crossing 75%, 50%, AND 25%!
        bcCls.getMethod("tick", float.class, Team.class).invoke(null, 0.5f, Team.sharded);
        Object st1 = bcCls.getMethod("stateFor", Unit.class).invoke(null, o1);
        assertEquals(7, st1.getClass().getField("thresholdsMask").getInt(st1), "Single hit crossed bits 1|2|4 (75/50/25%) cleanly once");
        assertEquals(4, st1.getClass().getField("phase").getInt(st1), "Overlord transitioned to Phase 4");
        assertEquals(4, st1.getClass().getField("reinforcementsSpawned").getInt(st1), "0/3 outposts spawned 4 reinforcements");

        // Save mid-state & reload: thresholdsMask MUST remain 7 (no double spawns!).
        bcCls.getMethod("persistCurrentRules").invoke(null);
        Fi save = dataDir.child("overlord-mid.msav");
        SaveIO.save(save);
        bcCls.getMethod("onWorldReset").invoke(null);
        SaveIO.load(save);
        Vars.state.set(GameState.State.playing);
        bcCls.getMethod("onWorldLoaded", Rules.class).invoke(null, Vars.state.rules);
        // Find the reloaded Overlord saved inside overlord-mid.msav (do not spawn a duplicate!).
        Unit oReload = Groups.unit.find(u -> u.type() == overlord && u.team() == Team.crux);
        assertTrue(oReload != null, "Reloaded Overlord present in save");
        bcCls.getMethod("tick", float.class, Team.class).invoke(null, 0.5f, Team.sharded);
        Object stR = bcCls.getMethod("stateFor", Unit.class).invoke(null, oReload);
        assertEquals(7, stR.getClass().getField("thresholdsMask").getInt(stR), "Reload preserved crossed threshold mask");
        assertEquals(0, stR.getClass().getField("reinforcementsSpawned").getInt(stR), "Reload did NOT double-spawn reinforcements");
        oReload.remove();

        // 3/3 outposts (specifically SE captured): reduced reinforcements (2)!
        setupWorld(bcCls, msnCls, planetsCls, policyCls, modeCls, "nullSingularity", "CAMPAIGN");
        expCls.getMethod("setOutpostCaptured", String.class, boolean.class).invoke(null, "NE", true);
        expCls.getMethod("setOutpostCaptured", String.class, boolean.class).invoke(null, "SE", true);
        expCls.getMethod("setOutpostCaptured", String.class, boolean.class).invoke(null, "SW", true);
        Unit o2 = overlord.spawn(Team.crux, 200f, 200f);
        o2.health(o2.maxHealth() * 0.20f);
        bcCls.getMethod("tick", float.class, Team.class).invoke(null, 0.5f, Team.sharded);
        Object st2 = bcCls.getMethod("stateFor", Unit.class).invoke(null, o2);
        assertEquals(2, st2.getClass().getField("reinforcementsSpawned").getInt(st2), "3/3 outposts reduced reinforcements to 2");
        o2.remove();
        System.out.println("[OK] Overlord multi-threshold, outposts & mid-charge reload passed.");
    }

    private static void testSimultaneousDeathCapturedCheatConversionAndPractice(Class<?> bcCls, Class<?> msnCls,
                                                                                Class<?> planetsCls, Class<?> policyCls,
                                                                                Class<?> modeCls, UnitType warden,
                                                                                UnitType archon, UnitType overlord) throws Exception {
        System.out.println("[TEST] Simultaneous bosses, death cleanup, captured boss, Campaign cheat conversion & practice spawn...");
        setupWorld(bcCls, msnCls, planetsCls, policyCls, modeCls, "nullSingularity", "CAMPAIGN");

        Unit w = warden.spawn(Team.crux, 120f, 120f);
        Unit a = archon.spawn(Team.crux, 260f, 260f);
        bcCls.getMethod("tick", float.class, Team.class).invoke(null, 10f, Team.sharded);
        assertEquals(2, ((IntMap<?>) bcCls.getMethod("encounters").invoke(null)).size, "Both simultaneous bosses tracked independently");

        // Campaign cheat conversion: instant-delete/mind-control intercepted -> 4s stagger, NOT killed/flipped!
        boolean intercepted = (Boolean) bcCls.getMethod("interceptInstantCheat", Unit.class, String.class, Team.class)
            .invoke(null, w, "Mind-Control Beacon", Team.sharded);
        assertTrue(intercepted, "Campaign intercepted mind-control on boss");
        assertTrue(w.team() == Team.crux, "Boss NOT permanently mind-controlled in Campaign");
        assertTrue((Boolean) bcCls.getMethod("stateFor", Unit.class).invoke(null, w).getClass().getMethod("isStaggered").invoke(
            bcCls.getMethod("stateFor", Unit.class).invoke(null, w)), "Boss staggered temporarily in Campaign");

        // Death during transition cleans up ALL hazards owned by Warden!
        bcCls.getMethod("onBossDestroyedEvent", Unit.class, Team.class).invoke(null, w, Team.sharded);
        w.remove();
        assertEquals(1, ((IntMap<?>) bcCls.getMethod("encounters").invoke(null)).size, "Only Archon remains tracked");

        // Unrestricted allows full capture (flip team) -> cleans up Archon encounter cleanly!
        policyCls.getMethod("setWorldMode", modeCls, boolean.class).invoke(null, enumVal(modeCls, "UNRESTRICTED"), false);
        assertTrue(!(Boolean) bcCls.getMethod("interceptInstantCheat", Unit.class, String.class, Team.class)
            .invoke(null, a, "Mind-Control Beacon", Team.sharded), "Unrestricted preserves full cheat on bosses");
        a.team(Team.sharded);
        bcCls.getMethod("tick", float.class, Team.class).invoke(null, 0.5f, Team.sharded);
        assertEquals(0, ((IntMap<?>) bcCls.getMethod("encounters").invoke(null)).size, "Captured boss cleared from encounter tracker");
        a.remove();

        // Manual practice spawn does NOT grant mission victory reward!
        Unit practice = overlord.spawn(Team.crux, 200f, 200f);
        bcCls.getMethod("markPracticeSpawn", Unit.class).invoke(null, practice);
        bcCls.getMethod("tick", float.class, Team.class).invoke(null, 0.5f, Team.sharded);
        bcCls.getMethod("onBossDestroyedEvent", Unit.class, Team.class).invoke(null, practice, Team.sharded);
        practice.remove();
        assertTrue(!(Boolean) msnCls.getMethod("isBossDown").invoke(null), "Practice Overlord MUST NOT credit Null Singularity boss victory");
        System.out.println("[OK] Simultaneous bosses, death/capture cleanup, cheat conversion & practice isolation passed.");
    }

    private static void setupWorld(Class<?> bcCls, Class<?> msnCls, Class<?> planetsCls,
                                   Class<?> policyCls, Class<?> modeCls, String presetField, String mode) throws Exception {
        Vars.logic.reset();
        Vars.world.beginMapLoad();
        Tiles tiles = Vars.world.resize(60, 60);
        for (int x = 0; x < 60; x++) {
            for (int y = 0; y < 60; y++) tiles.set(x, y, new Tile(x, y, Blocks.sand, Blocks.air, Blocks.air));
        }
        Vars.world.endMapLoad();
        Vars.world.tile(5, 5).setBlock(Blocks.coreShard, Team.sharded, 0);
        SectorPreset sp = (SectorPreset) planetsCls.getField(presetField).get(null);
        Vars.state.rules = new Rules();
        Vars.state.rules.sector = sp.sector;
        Vars.state.set(GameState.State.playing);
        policyCls.getMethod("setWorldMode", modeCls, boolean.class).invoke(null, enumVal(modeCls, mode), false);
        msnCls.getMethod("onWorldLoaded", Rules.class).invoke(null, Vars.state.rules);
        bcCls.getMethod("onWorldReset").invoke(null);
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

    private static void fail(String msg) { throw new AssertionError("BOSS_ENCOUNTER_TEST_FAILED: " + msg); }
}