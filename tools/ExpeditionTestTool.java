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
import java.util.*;

/**
 * Headless Mindustry v160.9 regression test suite for Part 13 —
 * Make exploration change the final battle.
 */
public final class ExpeditionTestTool {
    private static final String MOD_ID = "hackustry-reborn";

    private ExpeditionTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: ExpeditionTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-expedition");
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
                    System.out.println("EXPEDITION_TESTS_OK");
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
        Class<?> expCls = modClass("hackustry.game.ExpeditionEngine");
        Class<?> builderCls = modClass("hackustry.world.HackusisMapBuilder");
        Class<?> policyCls = modClass("hackustry.game.PlayModePolicy");
        Class<?> modeCls = modClass("hackustry.game.PlayModePolicy$Mode");

        testIdenticalSeedsAndBatchReachability(expCls, builderCls);
        testAllEightOutpostCombinationsAndLiveMechanics(expCls, builderCls, policyCls, modeCls);
        testSurveyPulseFogInteractionsAndReloadNoRepeat(expCls, builderCls, policyCls, modeCls, dataDir);
    }

    private static void testIdenticalSeedsAndBatchReachability(Class<?> expCls, Class<?> builderCls) throws Exception {
        System.out.println("[TEST] Identical seed determinism + batch of 10 seeds reachability & non-overlap...");
        // Identical seeds produce identical site coordinates & types.
        builderCls.getMethod("generateIntoWorld", long.class).invoke(null, 424242L);
        Seq<?> s1 = new Seq<>((Seq<?>) expCls.getMethod("sites").invoke(null));
        assertTrue(s1.size >= 3, "At least 3 site types generated (got " + s1.size + ")");
        String snap1 = snapshotSites(s1);

        builderCls.getMethod("generateIntoWorld", long.class).invoke(null, 424242L);
        Seq<?> s2 = new Seq<>((Seq<?>) expCls.getMethod("sites").invoke(null));
        assertEquals(snap1, snapshotSites(s2), "Identical seeds MUST produce identical sites");

        // Batch of 10 seeds checking all 3 site types present, valid footprints, and BFS reachability from Omega Core shore.
        long[] seeds = {9001L, 101L, 202L, 303L, 404L, 505L, 606L, 707L, 808L, 909L};
        for (long seed : seeds) {
            builderCls.getMethod("generateIntoWorld", long.class).invoke(null, seed);
            Seq<?> list = (Seq<?>) expCls.getMethod("sites").invoke(null);
            Set<String> types = new HashSet<>();
            boolean[][] reachable = bfsFromCore(Vars.world.tiles, 180, 180);
            for (Object site : list) {
                String type = site.getClass().getField("type").get(site).toString();
                int sx = site.getClass().getField("x").getInt(site);
                int sy = site.getClass().getField("y").getInt(site);
                types.add(type);
                // Verify site pad is reachable from the central Omega Core shore via main road + side trail!
                boolean reached = false;
                for (int dx = -6; dx <= 6 && !reached; dx++) {
                    for (int dy = -6; dy <= 6 && !reached; dy++) {
                        int tx = sx + dx, ty = sy + dy;
                        if (Vars.world.tiles.in(tx, ty) && reachable[tx][ty]) reached = true;
                    }
                }
                assertTrue(reached, "Site " + type + " at (" + sx + "," + sy + ") unreachable on seed=" + seed);
            }
            assertTrue(types.contains("ABANDONED_REFINERY"), "Missing refinery on seed=" + seed);
            assertTrue(types.contains("CRASHED_SHIP"), "Missing crashed ship on seed=" + seed);
            assertTrue(types.contains("SEALED_BUNKER"), "Missing sealed bunker on seed=" + seed);
        }
        System.out.println("[OK] Determinism & 10-seed BFS reachability passed.");
    }

    private static void testAllEightOutpostCombinationsAndLiveMechanics(Class<?> expCls, Class<?> builderCls,
                                                                        Class<?> policyCls, Class<?> modeCls) throws Exception {
        System.out.println("[TEST] All 8 outpost capture combinations (000..111) + direct NW route + live final-fight mechanics...");
        UnitType overlordType = Vars.content.unit("hackustry-reborn-singularity-overlord");
        for (int mask = 0; mask < 8; mask++) {
            boolean ne = (mask & 1) != 0;
            boolean se = (mask & 2) != 0;
            boolean sw = (mask & 4) != 0;

            builderCls.getMethod("generateIntoWorld", long.class).invoke(null, 9001L);
            Vars.state.set(GameState.State.playing);
            policyCls.getMethod("setWorldMode", modeCls, boolean.class)
                .invoke(null, enumVal(modeCls, "CAMPAIGN"), false);

            expCls.getMethod("setOutpostCaptured", String.class, boolean.class).invoke(null, "NE", ne);
            expCls.getMethod("setOutpostCaptured", String.class, boolean.class).invoke(null, "SE", se);
            expCls.getMethod("setOutpostCaptured", String.class, boolean.class).invoke(null, "SW", sw);

            assertTrue((Boolean) expCls.getMethod("canAssaultCitadelDirectly").invoke(null), "Direct NW assault always open");
            Object os = expCls.getMethod("outpostState").invoke(null);
            float expectedShieldMult = ne ? 0.5f : 1.0f;
            int expectedDelay = se ? 3 : 0;
            float expectedRepair = sw ? 0f : 650f;
            assertEquals(expectedShieldMult, (Float) os.getClass().getMethod("bossShieldMultiplier").invoke(os), 0.001f, "NE shield mult mask=" + mask);
            assertEquals(expectedDelay, (Integer) os.getClass().getMethod("reinforcementDelayWaves").invoke(os), "SE delay mask=" + mask);
            assertEquals(expectedRepair, (Float) os.getClass().getMethod("bossRepairPerSecond").invoke(os), 0.001f, "SW repair mask=" + mask);

            // Capture baseline NW Citadel domes & Overlord wave begin/spacing.
            int domesBefore = countCruxDomesNear(72, 288, 16);
            int baseBegin = overlordWaveBegin();
            float baseSpacing = Vars.state.rules.waveSpacing;

            // Spawn a damaged, shielded Overlord and tick live final-battle consequences!
            Unit boss = overlordType.spawn(Team.crux, 72 * 8f, 288 * 8f);
            boss.health(boss.maxHealth() * 0.5f);
            boss.shield(10000f);
            float hpBefore = boss.health();

            expCls.getMethod("tickFinalBattleEffects", float.class).invoke(null, 2f);

            int domesAfter = countCruxDomesNear(72, 288, 16);
            assertEquals(ne ? domesBefore - 1 : domesBefore, domesAfter, "NE dome destruction check mask=" + mask);
            assertEquals(ne ? 5000f : 10000f, boss.shield(), 1f, "NE Overlord shield reduction mask=" + mask);
            assertEquals(se ? baseBegin + 3 : baseBegin, overlordWaveBegin(), "SE wave begin delay mask=" + mask);
            if (se) assertTrue(Vars.state.rules.waveSpacing > baseSpacing * 1.4f, "SE increased waveSpacing mask=" + mask);
            float expectedHp = sw ? hpBefore : Math.min(boss.maxHealth(), hpBefore + 1300f);
            assertEquals(expectedHp, boss.health(), 1f, "SW repair regen check mask=" + mask);

            boss.remove();
        }
        System.out.println("[OK] All 8 outpost combinations & live Citadel/Overlord mechanics passed.");
    }

    private static void testSurveyPulseFogInteractionsAndReloadNoRepeat(Class<?> expCls, Class<?> builderCls,
                                                                        Class<?> policyCls, Class<?> modeCls, Fi dataDir) throws Exception {
        System.out.println("[TEST] Survey pulse fog gating, Refinery/Ship/Bunker interactions & reload repeat-claim block...");
        builderCls.getMethod("generateIntoWorld", long.class).invoke(null, 9001L);
        Vars.state.set(GameState.State.playing);
        Vars.state.rules.fog = true;
        policyCls.getMethod("setWorldMode", modeCls, boolean.class)
            .invoke(null, enumVal(modeCls, "CAMPAIGN"), false);

        // Survey pulse with fog active -> sites move to BEARING_ONLY (NOT exact coords yet!).
        int pinged = (Integer) expCls.getMethod("triggerSurveyPulse", Team.class, int.class, int.class)
            .invoke(null, Team.sharded, 180, 180);
        assertTrue(pinged >= 3, "Survey pulse revealed bearings for undiscovered sites");
        Seq<?> sites = (Seq<?>) expCls.getMethod("sites").invoke(null);
        Object refinery = findByType(sites, "ABANDONED_REFINERY");
        Object ship = findByType(sites, "CRASHED_SHIP");
        Object bunker = findByType(sites, "SEALED_BUNKER");
        assertTrue(!((Boolean) refinery.getClass().getMethod("showsExactCoordinates").invoke(refinery)), "Bearing-only hides exact coordinates initially");

        // Supply core with copper + lead for Refinery repair.
        Tile coreT = Vars.world.tile(180, 180);
        coreT.build.items.set(Items.copper, 100);
        coreT.build.items.set(Items.lead, 100);

        String refId = (String) refinery.getClass().getField("id").get(refinery);
        String shipId = (String) ship.getClass().getField("id").get(ship);
        String bunkId = (String) bunker.getClass().getField("id").get(bunker);

        // 1. Refinery repair succeeds & deducts finite supplies & grants 15 Omega Alloy.
        Object refRes = expCls.getMethod("interactSite", String.class, String.class, Team.class)
            .invoke(null, refId, "", Team.sharded);
        assertTrue(getBool(refRes, "ok"), "Refinery repair succeeded: " + getStr(refRes, "message"));
        Item omegaAlloy = Vars.content.item("hackustry-reborn-omega-alloy");
        assertEquals(15, coreT.build.items.get(omegaAlloy), "Refinery awarded 15 Omega Alloy");
        assertEquals(60, coreT.build.items.get(Items.copper), "Refinery consumed 40 copper");

        // 2. Crashed ship salvage grants items once.
        Object shipRes = expCls.getMethod("interactSite", String.class, String.class, Team.class)
            .invoke(null, shipId, "salvage", Team.sharded);
        assertTrue(getBool(shipRes, "ok"), "Crashed ship salvage succeeded");
        assertEquals(60, coreT.build.items.get(Items.titanium), "Ship salvaged 60 titanium");

        // 3. Sealed bunker refuses WITHOUT power reroute in Campaign mode!
        Object bunkRefused = expCls.getMethod("interactSite", String.class, String.class, Team.class)
            .invoke(null, bunkId, "", Team.sharded);
        assertTrue(!getBool(bunkRefused, "ok"), "Unpowered sealed bunker MUST refuse");

        // Energize a solar panel next to the bunker and retry -> unseals & grants Artifact!
        int bx = bunker.getClass().getField("x").getInt(bunker);
        int by = bunker.getClass().getField("y").getInt(bunker);
        Tile panelTile = Vars.world.tile(bx + 3, by);
        panelTile.setBlock(Blocks.solarPanel, Team.sharded, 0);
        panelTile.build.power.status = 1f;
        Object bunkOk = expCls.getMethod("interactSite", String.class, String.class, Team.class)
            .invoke(null, bunkId, "", Team.sharded);
        assertTrue(getBool(bunkOk, "ok"), "Powered sealed bunker unsealed: " + getStr(bunkOk, "message"));
        Seq<?> arts = (Seq<?>) expCls.getMethod("discoveredArtifacts").invoke(null);
        assertEquals(1, arts.size, "Artifact recorded in journal");

        // Save, reset, reload, and confirm repeat claims are STILL strictly blocked!
        Fi saveFile = dataDir.child("expedition-reload.msav");
        SaveIO.save(saveFile);
        expCls.getMethod("onWorldReset").invoke(null);
        SaveIO.load(saveFile);
        expCls.getMethod("onWorldLoaded", Rules.class).invoke(null, Vars.state.rules);

        Object refDup = expCls.getMethod("interactSite", String.class, String.class, Team.class)
            .invoke(null, refId, "", Team.sharded);
        Object shipDup = expCls.getMethod("interactSite", String.class, String.class, Team.class)
            .invoke(null, shipId, "salvage", Team.sharded);
        Object bunkDup = expCls.getMethod("interactSite", String.class, String.class, Team.class)
            .invoke(null, bunkId, "", Team.sharded);
        assertTrue(!getBool(refDup, "ok"), "Refinery repeat claim blocked after reload");
        assertTrue(!getBool(shipDup, "ok"), "Crashed ship repeat claim blocked after reload");
        assertTrue(!getBool(bunkDup, "ok"), "Sealed bunker repeat claim blocked after reload");
        Seq<?> artsReloaded = (Seq<?>) expCls.getMethod("discoveredArtifacts").invoke(null);
        assertEquals(1, artsReloaded.size, "Artifact persisted across reload");
        System.out.println("[OK] Survey pulse, site interactions, power reroute & reload repeat-claim block passed.");
    }

    private static String snapshotSites(Seq<?> sites) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (Object s : sites) {
            sb.append(s.getClass().getField("type").get(s)).append('@')
                .append(s.getClass().getField("x").getInt(s)).append(',')
                .append(s.getClass().getField("y").getInt(s)).append(';');
        }
        return sb.toString();
    }

    private static Object findByType(Seq<?> sites, String target) throws Exception {
        for (Object s : sites) {
            if (target.equals(s.getClass().getField("type").get(s).toString())) return s;
        }
        fail("Site type not found: " + target);
        return null;
    }

    private static int countCruxDomesNear(int cx, int cy, int rad) {
        int count = 0;
        for (int dx = -rad; dx <= rad; dx++) {
            for (int dy = -rad; dy <= rad; dy++) {
                Tile t = Vars.world.tile(cx + dx, cy + dy);
                if (t != null && t.isCenter() && t.team() == Team.crux && "hackustry-reborn-sentinel-dome".equals(t.block().name)) {
                    count++;
                }
            }
        }
        return count;
    }

    private static int overlordWaveBegin() {
        for (SpawnGroup g : Vars.state.rules.spawns) {
            if (g != null && g.type != null && "hackustry-reborn-singularity-overlord".equals(g.type.name)) {
                return g.begin;
            }
        }
        return -1;
    }

    private static boolean[][] bfsFromCore(Tiles tiles, int cx, int cy) {
        boolean[][] vis = new boolean[tiles.width][tiles.height];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int dx = -2; dx <= 3; dx++) {
            for (int dy = -2; dy <= 3; dy++) {
                if (dx >= -1 && dx <= 2 && dy >= -1 && dy <= 2) continue;
                int sx = cx + dx, sy = cy + dy;
                if (tiles.in(sx, sy) && isWalkable(tiles.getn(sx, sy))) {
                    vis[sx][sy] = true;
                    q.add(new int[]{sx, sy});
                }
            }
        }
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            int[] cur = q.poll();
            for (int[] d : dirs) {
                int nx = cur[0] + d[0], ny = cur[1] + d[1];
                if (!tiles.in(nx, ny) || vis[nx][ny]) continue;
                if (isWalkable(tiles.getn(nx, ny))) {
                    vis[nx][ny] = true;
                    q.add(new int[]{nx, ny});
                }
            }
        }
        return vis;
    }

    private static boolean isWalkable(Tile t) {
        return !t.floor().isLiquid && t.block() == Blocks.air && t.build == null;
    }

    private static boolean getBool(Object obj, String field) throws Exception {
        return obj.getClass().getField(field).getBoolean(obj);
    }

    private static String getStr(Object obj, String field) throws Exception {
        Object v = obj.getClass().getField(field).get(obj);
        return v == null ? null : v.toString();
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
        throw new AssertionError("EXPEDITION_TEST_FAILED: " + msg);
    }
}