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
import mindustry.io.*;
import mindustry.mod.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.world.*;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;

/**
 * Headless Mindustry v160.9 regression test suite for Part 14 —
 * Connect artifacts to dynamic events.
 */
public final class ArtifactsAndEventsTestTool {
    private static final String MOD_ID = "hackustry-reborn";

    private ArtifactsAndEventsTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: ArtifactsAndEventsTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-artifacts-events");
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
                    runAllTests(new Fi(dataDir));
                    System.out.println("ARTIFACTS_EVENTS_TESTS_OK");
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
        Class<?> artCls = modClass("hackustry.game.ArtifactEngine");
        Class<?> evtCls = modClass("hackustry.game.DynamicEventEngine");
        Class<?> expCls = modClass("hackustry.game.ExpeditionEngine");
        Class<?> tcCls = modClass("hackustry.game.TimeControlEngine");
        Class<?> policyCls = modClass("hackustry.game.PlayModePolicy");
        Class<?> modeCls = modClass("hackustry.game.PlayModePolicy$Mode");

        testAllSevenArtifactsLifecycle(artCls, tcCls, policyCls, modeCls, dataDir);
        testDynamicEventsMissedConvoySafeZoneAndTwoPlayerClaim(evtCls, expCls, policyCls, modeCls, dataDir);
    }

    private static void testAllSevenArtifactsLifecycle(Class<?> artCls, Class<?> tcCls,
                                                       Class<?> policyCls, Class<?> modeCls, Fi dataDir) throws Exception {
        System.out.println("[TEST] All 7 artifacts (equip, non-stacking, activate, obstructed blink, destroyed override, expiry, unequip, reload)...");
        resetWorld(80, 80, policyCls, modeCls, "UNRESTRICTED");
        Vars.world.tile(5, 5).setBlock(Blocks.coreShard, Team.sharded, 0);
        int baseCap = Vars.state.rules.unitCap;
        Seq<?> catalog = (Seq<?>) artCls.getMethod("catalog").invoke(null);
        assertEquals(7, catalog.size, "Exactly 7 artifacts defined");

        // 1. Quantum Crown: no repeated equip bonus even across both slots & reload!
        assertTrue(getBool(artCls.getMethod("equip", int.class, String.class).invoke(null, 0, "quantum-crown"), "ok"), "Equip crown slot 0");
        assertEquals(baseCap + 8, Vars.state.rules.unitCap, "Crown grants +8 unit cap");
        artCls.getMethod("equip", int.class, String.class).invoke(null, 1, "quantum-crown");
        assertEquals(baseCap + 8, Vars.state.rules.unitCap, "Crown MUST NOT stack across slots");
        Fi saveCrown = dataDir.child("crown.msav");
        SaveIO.save(saveCrown);
        artCls.getMethod("onWorldReset").invoke(null);
        SaveIO.load(saveCrown);
        Vars.state.set(GameState.State.playing);
        artCls.getMethod("onWorldLoaded", Rules.class).invoke(null, Vars.state.rules);
        assertEquals(baseCap + 8, Vars.state.rules.unitCap, "Crown bonus preserved without stacking on reload");
        artCls.getMethod("unequip", int.class).invoke(null, 1);
        assertEquals(baseCap, Vars.state.rules.unitCap, "Unequip crown restores exact original unitCap");

        // 2. Ancient Blueprint: unlocks stasis trap once.
        artCls.getMethod("equip", int.class, String.class).invoke(null, 0, "ancient-blueprint");
        assertTrue((Boolean) artCls.getMethod("isBlueprintUnlocked").invoke(null), "Ancient Blueprint unlocked");
        assertTrue(Vars.content.block("hackustry-reborn-stasis-trap").unlocked(), "Stasis Trap unlocked");

        // 3. Void Engine: safe blink succeeds, OBSTRUCTED blink (wall!) refused without wasting cooldown!
        Unit dagger = UnitTypes.dagger.spawn(Team.sharded, 20 * 8f, 20 * 8f);
        Vars.world.tile(25, 20).setBlock(Blocks.copperWall, Team.crux, 0);
        artCls.getMethod("equip", int.class, String.class).invoke(null, 0, "void-engine");
        Object badBlink = artCls.getMethod("activate", String.class, Team.class, Unit.class, float.class, float.class, Building.class)
            .invoke(null, "void-engine", Team.sharded, dagger, 25 * 8f, 20 * 8f, null);
        String badMsg = String.valueOf(badBlink.getClass().getField("message").get(badBlink));
        assertTrue(!getBool(badBlink, "ok") && badMsg.toLowerCase().contains("obstructed"), "Obstructed blink into wall MUST fail cleanly (got: " + badMsg + ")");
        assertEquals(0f, (Float) artCls.getMethod("remainingCooldown", String.class).invoke(null, "void-engine"), 0.01f, "Obstructed blink must NOT consume cooldown");
        Object okBlink = artCls.getMethod("activate", String.class, Team.class, Unit.class, float.class, float.class, Building.class)
            .invoke(null, "void-engine", Team.sharded, dagger, 22 * 8f, 20 * 8f, null);
        assertTrue(getBool(okBlink, "ok"), "Clear blink succeeded: " + okBlink.getClass().getField("message").get(okBlink));
        assertEquals(22 * 8f, dagger.x(), 0.5f, "Unit blinked to x=22");
        assertTrue((Float) artCls.getMethod("remainingCooldown", String.class).invoke(null, "void-engine") > 0f, "Cooldown started");
        dagger.remove();

        // 4. Chronos Heart: creates local stasis bubble freezing hostile unit.
        Unit enemy = UnitTypes.dagger.spawn(Team.crux, 30 * 8f, 30 * 8f);
        artCls.getMethod("equip", int.class, String.class).invoke(null, 0, "chronos-heart");
        Object chRes = artCls.getMethod("activate", String.class, Team.class, Unit.class, float.class, float.class, Building.class)
            .invoke(null, "chronos-heart", Team.sharded, null, 30 * 8f, 30 * 8f, null);
        assertTrue(getBool(chRes, "ok"), "Chronos Heart activated");
        assertTrue(((Seq<?>) tcCls.getMethod("activeBubbles").invoke(null)).size >= 1, "Chronos Heart created TimeBubble");
        enemy.remove();
        tcCls.getMethod("onWorldReset").invoke(null);

        // 5. Sentinel Override: captures hostile turret, reverts on expiry, AND safely clears destroyed target!
        Tile turT = Vars.world.tile(40, 40);
        turT.setBlock(Blocks.duo, Team.crux, 0);
        artCls.getMethod("equip", int.class, String.class).invoke(null, 0, "sentinel-override");
        Object ovRes = artCls.getMethod("activate", String.class, Team.class, Unit.class, float.class, float.class, Building.class)
            .invoke(null, "sentinel-override", Team.sharded, null, 0f, 0f, turT.build);
        assertTrue(getBool(ovRes, "ok"), "Sentinel Override captured hostile Duo");
        assertTrue(turT.build.team == Team.sharded, "Duo converted temporarily to Sharded");
        artCls.getMethod("tick", float.class).invoke(null, 13f);
        assertTrue(turT.build.team == Team.crux, "Duo reverted cleanly to Crux on expiry");

        // Now test destroyed override target!
        artCls.getMethod("tick", float.class).invoke(null, 30f); // clear cooldown
        artCls.getMethod("activate", String.class, Team.class, Unit.class, float.class, float.class, Building.class)
            .invoke(null, "sentinel-override", Team.sharded, null, 0f, 0f, turT.build);
        turT.setBlock(Blocks.air); // destroy target mid-override!
        artCls.getMethod("tick", float.class).invoke(null, 1f);
        assertTrue(artCls.getMethod("activeOverride").invoke(null) == null, "Destroyed override target cleaned up safely");

        // 6. Omega Reactor: 15s burst activates and expires cleanly.
        Tile prodT = Vars.world.tile(15, 15);
        prodT.setBlock(Blocks.siliconSmelter, Team.sharded, 0);
        artCls.getMethod("equip", int.class, String.class).invoke(null, 1, "omega-reactor");
        Object orRes = artCls.getMethod("activate", String.class, Team.class, Unit.class, float.class, float.class, Building.class)
            .invoke(null, "omega-reactor", Team.sharded, null, 15 * 8f, 15 * 8f, null);
        assertTrue(getBool(orRes, "ok"), "Omega Reactor activated");
        assertTrue((Boolean) artCls.getMethod("isReactorBurstActive").invoke(null), "Omega Reactor burst active");
        artCls.getMethod("tick", float.class).invoke(null, 16f);
        assertTrue(!(Boolean) artCls.getMethod("isReactorBurstActive").invoke(null), "Omega Reactor burst expired");

        // 7. Singularity Fragment: pulls hostile unit inward and expires cleanly.
        Unit pullTarget = UnitTypes.dagger.spawn(Team.crux, 50 * 8f + 80f, 50 * 8f);
        float startX = pullTarget.x();
        artCls.getMethod("equip", int.class, String.class).invoke(null, 1, "singularity-fragment");
        Object sfRes = artCls.getMethod("activate", String.class, Team.class, Unit.class, float.class, float.class, Building.class)
            .invoke(null, "singularity-fragment", Team.sharded, null, 50 * 8f, 50 * 8f, null);
        assertTrue(getBool(sfRes, "ok"), "Singularity Fragment activated");
        artCls.getMethod("tick", float.class).invoke(null, 1f);
        assertTrue(pullTarget.x() < startX - 10f, "Gravity pulse pulled enemy toward center");
        artCls.getMethod("tick", float.class).invoke(null, 4f);
        assertTrue(!(Boolean) artCls.getMethod("isGravityPulseActive").invoke(null), "Gravity pulse expired");
        pullTarget.remove();
        System.out.println("[OK] All 7 artifacts verified (incl. obstructed blink, destroyed target, non-stacking & reload).");
    }

    private static void testDynamicEventsMissedConvoySafeZoneAndTwoPlayerClaim(Class<?> evtCls, Class<?> expCls,
                                                                               Class<?> policyCls, Class<?> modeCls, Fi dataDir) throws Exception {
        System.out.println("[TEST] Dynamic events: safe zone, boss-intro suppression, missed convoy, reload persistence & 2-player single claim...");
        resetWorld(100, 100, policyCls, modeCls, "UNRESTRICTED");
        Tile coreT = Vars.world.tile(50, 50);
        coreT.setBlock(Blocks.coreShard, Team.sharded, 0);

        // Safe zone check: never within 28 tiles of core.
        assertTrue(!(Boolean) evtCls.getMethod("isSafeEventTile", int.class, int.class, Team.class).invoke(null, 50, 50, Team.sharded), "Core tile NOT safe for destructive events");
        assertTrue(!(Boolean) evtCls.getMethod("isSafeEventTile", int.class, int.class, Team.class).invoke(null, 60, 60, Team.sharded), "Near-core tile NOT safe");
        assertTrue((Boolean) evtCls.getMethod("isSafeEventTile", int.class, int.class, Team.class).invoke(null, 10, 10, Team.sharded), "Outer tile IS safe");

        // Trigger Shielded Convoy via Unrestricted panel, let it WARNING -> ACTIVE -> EXPIRED ("missed convoy")!
        Object trig = evtCls.getMethod("forceTrigger", String.class, long.class, Team.class)
            .invoke(null, "shielded-convoy", 777L, Team.sharded);
        assertTrue(getBool(trig, "ok"), "Convoy triggered");
        Object ev = evtCls.getMethod("activeEvent").invoke(null);
        String missedId = (String) ev.getClass().getField("instanceId").get(ev);
        evtCls.getMethod("tick", float.class, Team.class).invoke(null, 16f, Team.sharded); // activate!
        evtCls.getMethod("tick", float.class, Team.class).invoke(null, 50f, Team.sharded); // miss / expire!
        assertTrue(evtCls.getMethod("activeEvent").invoke(null) == null, "Missed convoy cleaned up");
        assertTrue(((String) evtCls.getMethod("lastOutcomeSummary").invoke(null)).contains("escaped"), "Missed convoy recorded 'escaped'");
        Object lateClaim = evtCls.getMethod("resolveDecision", String.class, boolean.class, String.class, Team.class)
            .invoke(null, missedId, true, "player-1", Team.sharded);
        assertTrue(!getBool(lateClaim, "ok"), "Cannot claim missed/expired convoy reward");

        // Two players attempting to claim a single Distress Signal reward -> ONLY Player 1 succeeds!
        evtCls.getMethod("forceTrigger", String.class, long.class, Team.class)
            .invoke(null, "distress-signal", 888L, Team.sharded);
        Object ev2 = evtCls.getMethod("activeEvent").invoke(null);
        String ev2Id = (String) ev2.getClass().getField("instanceId").get(ev2);
        Object p1 = evtCls.getMethod("resolveDecision", String.class, boolean.class, String.class, Team.class)
            .invoke(null, ev2Id, true, "player-1", Team.sharded);
        Object p2 = evtCls.getMethod("resolveDecision", String.class, boolean.class, String.class, Team.class)
            .invoke(null, ev2Id, true, "player-2", Team.sharded);
        assertTrue(getBool(p1, "ok"), "Player 1 claim succeeded");
        assertTrue(!getBool(p2, "ok"), "Player 2 duplicate claim rejected");
        assertTrue(((Seq<String>) expCls.getMethod("discoveredArtifacts").invoke(null)).contains("ancient-blueprint"), "Distress rescue granted ancient-blueprint");

        // Save/reload persistence of active timer & claimed IDs.
        evtCls.getMethod("forceTrigger", String.class, long.class, Team.class)
            .invoke(null, "resource-meteor", 999L, Team.sharded);
        Object ev3 = evtCls.getMethod("activeEvent").invoke(null);
        String ev3Id = (String) ev3.getClass().getField("instanceId").get(ev3);
        Fi saveEv = dataDir.child("events.msav");
        SaveIO.save(saveEv);
        evtCls.getMethod("onWorldReset").invoke(null);
        SaveIO.load(saveEv);
        Vars.state.set(GameState.State.playing);
        evtCls.getMethod("onWorldLoaded", Rules.class).invoke(null, Vars.state.rules);
        Object reloaded = evtCls.getMethod("activeEvent").invoke(null);
        assertTrue(reloaded != null, "Active meteor event persisted across reload");
        assertEquals(ev3Id, reloaded.getClass().getField("instanceId").get(reloaded), "Event ID preserved across reload");
        // Verify claimed distress event stays blocked after reload!
        Object replayClaim = evtCls.getMethod("resolveDecision", String.class, boolean.class, String.class, Team.class)
            .invoke(null, ev2Id, true, "player-2", Team.sharded);
        assertTrue(!getBool(replayClaim, "ok"), "Previously claimed event stays blocked after reload");

        // Client authorization check: client cannot resolve rewards.
        Field activeF = Vars.net.getClass().getDeclaredField("active");
        Field serverF = Vars.net.getClass().getDeclaredField("server");
        activeF.setAccessible(true);
        serverF.setAccessible(true);
        activeF.setBoolean(Vars.net, true);
        serverF.setBoolean(Vars.net, false);
        try {
            Object clientClaim = evtCls.getMethod("resolveDecision", String.class, boolean.class, String.class, Team.class)
                .invoke(null, ev3Id, true, "client", Team.sharded);
            assertTrue(!getBool(clientClaim, "ok"), "Client blocked from granting event rewards");
        } finally {
            activeF.setBoolean(Vars.net, false);
            serverF.setBoolean(Vars.net, false);
        }

        // Boss intro suppression check!
        evtCls.getMethod("forceEndActive", String.class).invoke(null, "cleanup");
        SpawnGroup bossG = new SpawnGroup(Vars.content.unit("hackustry-reborn-warden-prime"));
        bossG.begin = 0;
        bossG.end = 5;
        bossG.unitAmount = 1;
        Vars.state.rules.spawns = Seq.with(bossG);
        Vars.state.wave = 1;
        assertTrue((Boolean) evtCls.getMethod("isBossIntroWindow").invoke(null), "Boss intro window detected");
        System.out.println("[OK] Dynamic events safe zone, missed convoy, 2-player single claim, client lock & boss suppression passed.");
    }

    private static void resetWorld(int w, int h, Class<?> policyCls, Class<?> modeCls, String mode) throws Exception {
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
            .invoke(null, enumVal(modeCls, mode), false);
    }

    private static boolean getBool(Object obj, String field) throws Exception {
        return obj.getClass().getField(field).getBoolean(obj);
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
        throw new AssertionError("ARTIFACTS_EVENTS_TEST_FAILED: " + msg);
    }
}