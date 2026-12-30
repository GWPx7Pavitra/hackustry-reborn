import arc.*;
import arc.backend.headless.*;
import arc.files.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.*;
import mindustry.mod.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.world.*;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;

/**
 * Automated headless Mindustry v160.9 regression test suite for Part 19 —
 * Verify co-op and cross-mod behavior.
 *
 * NOTE: Client roles and snapshots below are SIMULATED in-process (automated tests),
 * distinct from a live multi-machine LAN session.
 */
public final class CoopAndCrossModTestTool {
    private static final String MOD_ID = "hackustry-reborn";

    private CoopAndCrossModTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: CoopAndCrossModTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-coop-crossmod");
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
                    runAllTests();
                    System.out.println("COOP_CROSSMOD_TESTS_OK");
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

    private static Object enumVal(Class<?> cls, String name) {
        return Enum.valueOf((Class<Enum>) cls, name);
    }

    private static void runAllTests() throws Exception {
        Class<?> nsCls = modClass("hackustry.game.NetworkSyncManager");
        Class<?> roleCls = modClass("hackustry.game.NetworkSyncManager$Role");
        Class<?> reqCls = modClass("hackustry.game.NetworkSyncManager$ActionRequest");
        Class<?> policyCls = modClass("hackustry.game.PlayModePolicy");
        Class<?> modeCls = modClass("hackustry.game.PlayModePolicy$Mode");
        Class<?> actCls = modClass("hackustry.game.PlayModePolicy$Action");
        Class<?> msnCls = modClass("hackustry.game.SectorMissionEngine");
        Class<?> expCls = modClass("hackustry.game.ExpeditionEngine");
        Class<?> artCls = modClass("hackustry.game.ArtifactEngine");

        testHostPlusTwoSimulatedClientsAndIdempotency(nsCls, roleCls, reqCls, policyCls, modeCls, actCls);
        testLateJoinDisconnectSyncAndPrivateIsolation(nsCls, msnCls, expCls, artCls, policyCls, modeCls);
        testDedicatedServerTickAndCrossModCompatibility(nsCls);
    }

    private static void testHostPlusTwoSimulatedClientsAndIdempotency(Class<?> nsCls, Class<?> roleCls, Class<?> reqCls,
                                                                      Class<?> policyCls, Class<?> modeCls, Class<?> actCls) throws Exception {
        System.out.println("[TEST] [SIMULATED CLIENTS] Host + 2 clients (Builder/Observer), bounds, amounts, offline lock & idempotency...");
        resetWorld(40, 40, policyCls, modeCls, "UNRESTRICTED");
        nsCls.getMethod("clearForTests").invoke(null);

        // Default role for remote client is OBSERVER!
        assertEquals("OBSERVER", nsCls.getMethod("defaultRoleFor", boolean.class).invoke(null, false).toString(), "Client defaults to OBSERVER");
        assertTrue(!(Boolean) nsCls.getMethod("setPlayerRole", String.class, roleCls, boolean.class)
            .invoke(null, "sim-client-b", enumVal(roleCls, "BUILDER"), false), "Non-host cannot escalate roles");
        assertTrue((Boolean) nsCls.getMethod("setPlayerRole", String.class, roleCls, boolean.class)
            .invoke(null, "sim-client-a", enumVal(roleCls, "BUILDER"), true), "Host approved sim-client-a as BUILDER");

        Constructor<?> ctor = reqCls.getConstructor(String.class, String.class, roleCls, actCls,
            boolean.class, boolean.class, int.class, int.class, boolean.class, int.class, int.class);

        // Observer blocked from mutating!
        Object obsReq = ctor.newInstance("act-1", "sim-client-b", enumVal(roleCls, "OBSERVER"), enumVal(actCls, "CHEAT_CODES"),
            false, true, 10, 10, true, 1, 10);
        Object obsRes = nsCls.getMethod("validateSharedAction", reqCls).invoke(null, obsReq);
        assertTrue(!getBool(obsRes, "ok") && getStr(obsRes, "reason").contains("Observer"), "Observer blocked with clear reason");

        // Builder blocked from host-only world cheats & out-of-bounds & bad amounts!
        Object wcReq = ctor.newInstance("act-wc", "sim-client-a", enumVal(roleCls, "BUILDER"), enumVal(actCls, "WORLD_CHEATS"),
            false, true, 10, 10, true, 1, 10);
        assertTrue(!getBool(nsCls.getMethod("validateSharedAction", reqCls).invoke(null, wcReq), "ok"), "Builder blocked from host world cheats");
        Object oobReq = ctor.newInstance("act-oob", "host", enumVal(roleCls, "HOST"), enumVal(actCls, "CHEAT_CODES"),
            false, true, 999, 10, true, 1, 10);
        assertTrue(!getBool(nsCls.getMethod("validateSharedAction", reqCls).invoke(null, oobReq), "ok"), "Out-of-bounds rejected");
        Object amtReq = ctor.newInstance("act-amt", "host", enumVal(roleCls, "HOST"), enumVal(actCls, "CHEAT_CODES"),
            false, true, 10, 10, true, 500, 10);
        assertTrue(!getBool(nsCls.getMethod("validateSharedAction", reqCls).invoke(null, amtReq), "ok"), "Oversized amount rejected");

        // Valid action executes strictly ONCE (duplicate ID rejected)!
        Object okReq = ctor.newInstance("act-once", "sim-client-a", enumVal(roleCls, "BUILDER"), enumVal(actCls, "CHEAT_CODES"),
            false, true, 10, 10, true, 2, 10);
        assertTrue(getBool(nsCls.getMethod("validateSharedAction", reqCls).invoke(null, okReq), "ok"), "First valid action accepted");
        Object dupReq = ctor.newInstance("act-once", "sim-client-a", enumVal(roleCls, "BUILDER"), enumVal(actCls, "CHEAT_CODES"),
            false, true, 10, 10, true, 2, 10);
        assertTrue(!getBool(nsCls.getMethod("validateSharedAction", reqCls).invoke(null, dupReq), "ok"), "Duplicate action replay blocked");

        // Offline-only guard blocks during active multiplayer!
        Field activeF = Vars.net.getClass().getDeclaredField("active");
        activeF.setAccessible(true);
        activeF.setBoolean(Vars.net, true);
        try {
            Object offReq = ctor.newInstance("act-off", "host", enumVal(roleCls, "HOST"), enumVal(actCls, "WORLD_CHEATS"),
                true, true, 10, 10, true, 1, 10);
            assertTrue(!getBool(nsCls.getMethod("validateSharedAction", reqCls).invoke(null, offReq), "ok"), "Offline tool blocked in multiplayer");
        } finally {
            activeF.setBoolean(Vars.net, false);
        }
        System.out.println("[OK] [SIMULATED] Host + 2 clients validation & idempotency passed.");
    }

    private static void testLateJoinDisconnectSyncAndPrivateIsolation(Class<?> nsCls, Class<?> msnCls,
                                                                      Class<?> expCls, Class<?> artCls,
                                                                      Class<?> policyCls, Class<?> modeCls) throws Exception {
        System.out.println("[TEST] [SIMULATED] Disconnect during capture, late-join state sync & private local-HUD isolation...");
        resetWorld(40, 40, policyCls, modeCls, "UNRESTRICTED");
        expCls.getMethod("addWaypoint", String.class, int.class, int.class).invoke(null, "Rally", 12, 15);
        ((Seq<String>) expCls.getMethod("discoveredArtifacts").invoke(null)).add("chronos-heart");
        artCls.getMethod("equip", int.class, String.class).invoke(null, 0, "chronos-heart");
        msnCls.getMethod("recordRelayDestroyed", Team.class).invoke(null, Team.sharded);
        // Set private local preference — MUST NOT appear in shared network snapshot!
        Core.settings.put("hackustry-reborn.favorites", "PRIVATE_FAV");

        String payload = (String) nsCls.getMethod("buildSharedStateSnapshot").invoke(null);
        assertTrue(!payload.contains("PRIVATE_FAV"), "Private favorites MUST stay local, excluded from shared snapshot");

        // Simulate late-joining/reconnecting client with blank local state receiving host snapshot!
        expCls.getMethod("onWorldReset").invoke(null);
        artCls.getMethod("onWorldReset").invoke(null);
        msnCls.getMethod("onWorldReset").invoke(null);
        Vars.state.rules = new Rules();

        Object applyRes = nsCls.getMethod("applySharedStateSnapshot", String.class).invoke(null, payload);
        assertTrue(getBool(applyRes, "ok"), "Late-join snapshot applied cleanly");
        assertEquals(1, ((Seq<?>) expCls.getMethod("waypoints").invoke(null)).size, "Waypoints synced to late-join client");
        assertEquals("chronos-heart", artCls.getMethod("equippedSlot", int.class).invoke(null, 0), "Equipped artifact synced");
        assertEquals(1, msnCls.getMethod("relaysDown").invoke(null), "Mission progress synced after disconnect/capture");

        // Incompatible protocol version rejected cleanly!
        Object badProto = nsCls.getMethod("applySharedStateSnapshot", String.class).invoke(null, "{\"protocol\":999}");
        assertTrue(!getBool(badProto, "ok") && getStr(badProto, "reason").contains("Incompatible"), "Protocol mismatch rejected cleanly");
        System.out.println("[OK] [SIMULATED] Late-join sync, private isolation & protocol guard passed.");
    }

    private static void testDedicatedServerTickAndCrossModCompatibility(Class<?> nsCls) throws Exception {
        System.out.println("[TEST] Dedicated headless server tick (no ClientLoadEvent) & cross-mod duplicate display names...");
        long before = (Long) nsCls.getMethod("serverTickCount").invoke(null);
        nsCls.getMethod("tickServerHeadless", float.class).invoke(null, 0.5f);
        assertEquals(before + 1L, nsCls.getMethod("serverTickCount").invoke(null), "Headless server ticked independently of ClientLoadEvent");

        // Simulate duplicate display name across two distinct unit IDs!
        UnitType dupA = new UnitType("sim-mod-a-twin"); dupA.localizedName = "TwinMech";
        UnitType dupB = new UnitType("sim-mod-b-twin"); dupB.localizedName = "TwinMech";
        ObjectMap<String, String> req = new ObjectMap<>();
        req.put("missing-example-mod", "2.0.0");
        Object rep = nsCls.getMethod("buildCompatibilityReport", ObjectMap.class, int.class, Seq.class)
            .invoke(null, req, 2, Seq.with("skipped-unit-x"));
        assertTrue(!getBool(rep, "compatible"), "Mismatched target protocol flagged incompatible");
        assertTrue(((Seq<?>) rep.getClass().getField("missingRequirements").get(rep)).size >= 2, "Protocol + missing mod reported");
        assertTrue(((Seq<?>) rep.getClass().getField("duplicateDisplayNames").get(rep)).size >= 1, "Duplicate display name 'TwinMech' detected");
        assertTrue(((Seq<?>) rep.getClass().getField("recoveryInstructions").get(rep)).size >= 1, "Recovery instructions provided");
        System.out.println("[OK] Dedicated headless tick & cross-mod compatibility passed.");
    }

    private static void resetWorld(int w, int h, Class<?> policyCls, Class<?> modeCls, String mode) throws Exception {
        Vars.logic.reset();
        Vars.world.beginMapLoad();
        Tiles tiles = Vars.world.resize(w, h);
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) tiles.set(x, y, new Tile(x, y, Blocks.sand, Blocks.air, Blocks.air));
        Vars.world.endMapLoad();
        Vars.state.rules = new Rules();
        Vars.state.set(GameState.State.playing);
        policyCls.getMethod("setWorldMode", modeCls, boolean.class).invoke(null, enumVal(modeCls, mode), false);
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

    private static void fail(String msg) { throw new AssertionError("COOP_CROSSMOD_TEST_FAILED: " + msg); }
}