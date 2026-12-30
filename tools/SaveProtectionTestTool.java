import arc.*;
import arc.backend.headless.*;
import arc.files.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.ctype.*;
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
import java.security.*;
import java.util.*;
import java.util.zip.*;

/**
 * Headless Mindustry v160.9 regression test suite for Part 03 — Protect existing saves.
 *
 * Tests disposable v4.0.0 (rev 0, 0 bytes), v5.0.0 (rev 0, unversioned payloads), current v1
 * (rev 1), untouched enemy wave pad, bounds clamping (NaN/Inf/count), missing mod content
 * (header block + payload item/status IDs without substitution), truncated records,
 * mixed/contradictory records, fog/visibleFlags baseVersion=4, and non-destructive backup separation.
 */
public final class SaveProtectionTestTool {
    private static final String MOD_ID = "hackustry-reborn";

    private static final int[][] TARGET_POS = {
        // {x, y, sentinelX, sentinelY, sentinelHealth}
        {4,  4,  6,  4, 111}, // adj-overdrive (2x2)
        {10, 4,  12, 4, 122}, // chrono-buffer (2x2)
        {16, 4,  18, 4, 133}, // chrono-debuffer (2x2)
        {22, 4,  24, 4, 144}, // team-changer (2x2)
        {4,  10, 5,  10, 155}, // chrono-unloader (1x1)
        {10, 10, 12, 10, 166}, // item-converter (2x2)
        {16, 10, 19, 10, 177}, // hackusated-spawner (3x3)
        {22, 10, 24, 10, 188}  // wave-spawner-pad (2x2)
    };
    private static final int UNTOUCHED_PAD_X = 28;
    private static final int UNTOUCHED_PAD_Y = 10;
    private static final int UNTOUCHED_SENTINEL_X = 30;
    private static final int UNTOUCHED_SENTINEL_Y = 10;

    private SaveProtectionTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: SaveProtectionTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-save-protection");
        deleteRecursively(dataDir);
        File modsDir = new File(dataDir, "mods");
        if (!modsDir.mkdirs() && !modsDir.isDirectory()) fail("Cannot create mods dir: " + modsDir);
        try {
            copyFile(modJar, new File(modsDir, "hackustry-reborn.jar"));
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
                    runAllTests(dataDir);
                    System.out.println("SAVE_PROTECTION_TESTS_OK");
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

    private static void runAllTests(File dataDir) throws Exception {
        Class<?> blocksClass = loadModClass("hackustry.content.HackusatedBlocks");
        Class<?> statusesClass = loadModClass("hackustry.content.HackusatedStatuses");
        Class<?> migratorClass = loadModClass("hackustry.io.HackustrySaveMigrator");
        Class<?> formatClass = loadModClass("hackustry.io.LegacySaveFormat");
        Class<?> infoIface = loadModClass("hackustry.content.HackusatedBlocks$SavedStateInfo");

        Block[] targetBlocks = {
            (Block) blocksClass.getField("adjOverdrive").get(null),
            (Block) blocksClass.getField("chronoBuffer").get(null),
            (Block) blocksClass.getField("chronoDebuffer").get(null),
            (Block) blocksClass.getField("teamChanger").get(null),
            (Block) blocksClass.getField("chronoUnloader").get(null),
            (Block) blocksClass.getField("itemConverter").get(null),
            (Block) blocksClass.getField("hackusatedSpawner").get(null),
            (Block) blocksClass.getField("waveSpawnerPad").get(null)
        };
        StatusEffect defBuff = (StatusEffect) statusesClass.getField("omegaOverdrive").get(null);
        StatusEffect defDebuff = (StatusEffect) statusesClass.getField("nullDrain").get(null);

        File fixturesDir = new File(dataDir, "fixtures");
        File backupDir = new File(dataDir, "backups");
        File outDir = new File(dataDir, "migrated");
        fixturesDir.mkdirs();
        outDir.mkdirs();

        // Build base modern save containing all 8 configured buildings + following sentinels + untouched enemy pad.
        Fi baseSave = new Fi(new File(fixturesDir, "current-base.msav"));
        buildBaseWorld(targetBlocks, false);
        SaveIO.save(baseSave);

        // Also build a fog-enabled base save to verify baseVersion=4 visibleFlags handling.
        Fi fogBaseSave = new Fi(new File(fixturesDir, "current-fog-base.msav"));
        buildBaseWorld(targetBlocks, true);
        SaveIO.save(fogBaseSave);

        // Test 1: current -> current round-trip (including untouched enemy pad + Team 255).
        testCurrentRoundTrip(baseSave, fogBaseSave, outDir, migratorClass);

        // Synthesize true v4 (rev 0, 0 bytes) and v5 (rev 0, unversioned payloads) fixtures from baseSave.
        Fi v4Fixture = new Fi(new File(fixturesDir, "legacy-v4.msav"));
        Fi v5Fixture = new Fi(new File(fixturesDir, "legacy-v5.msav"));
        Fi v5BoundsFixture = new Fi(new File(fixturesDir, "legacy-v5-bounds.msav"));
        Fi v5FogFixture = new Fi(new File(fixturesDir, "legacy-v5-fog.msav"));
        rewriteFixture(baseSave, v4Fixture, "4.0.0", FixtureMode.V4, null, false);
        rewriteFixture(baseSave, v5Fixture, "5.0.0", FixtureMode.V5, null, false);
        rewriteFixture(baseSave, v5BoundsFixture, "5.0.0", FixtureMode.V5_BAD_BOUNDS, null, false);
        rewriteFixture(fogBaseSave, v5FogFixture, "5.0.0", FixtureMode.V5, null, false);

        // Test 2: raw SaveIO.load() rejects unmigrated revision-0 saves without guessing.
        testRawLoadRejectsLegacy(v4Fixture, "v4");
        testRawLoadRejectsLegacy(v5Fixture, "v5");

        // Test 3: v4 -> current migration, backup separation, defaults, sentinels, and resave round-trip.
        testV4Migration(v4Fixture, new Fi(new File(outDir, "v4-migrated.msav")), new Fi(new File(outDir, "v4-resaved.msav")),
            new Fi(backupDir), defBuff, defDebuff, migratorClass);

        // Test 4: v5 -> current migration (+ fog visibleFlags + bounds clamping NaN/Inf/count).
        testV5Migration(v5Fixture, new Fi(new File(outDir, "v5-migrated.msav")), new Fi(new File(outDir, "v5-resaved.msav")),
            new Fi(backupDir), migratorClass);
        testV5FogAndBounds(v5FogFixture, v5BoundsFixture, outDir, new Fi(backupDir), migratorClass);

        // Test 5: missing-mod fixture (missing payload IDs + missing header block).
        Fi missingFixture = new Fi(new File(fixturesDir, "missing-mod.msav"));
        rewriteFixture(baseSave, missingFixture, "5.0.0", FixtureMode.V5_MISSING_CONTENT, "missing-mod-mystery-block", false);
        testMissingModFixture(missingFixture, new Fi(new File(outDir, "missing-migrated.msav")),
            new Fi(new File(outDir, "missing-resaved.msav")), new Fi(backupDir), migratorClass, infoIface);

        // Test 6: truncated record, mixed v4+v5 layouts, and metadata contradiction.
        Fi truncatedFixture = new Fi(new File(fixturesDir, "truncated.msav"));
        Fi mixedFixture = new Fi(new File(fixturesDir, "mixed-v4-v5.msav"));
        Fi contradictFixture = new Fi(new File(fixturesDir, "contradict-meta.msav"));
        rewriteFixture(baseSave, truncatedFixture, "5.0.0", FixtureMode.V5, null, true);
        rewriteFixture(baseSave, mixedFixture, "5.0.0", FixtureMode.MIXED_V4_V5, null, false);
        rewriteFixture(baseSave, contradictFixture, "5.0.0", FixtureMode.V4, null, false);
        testRejectedFixtures(truncatedFixture, mixedFixture, contradictFixture, outDir, new Fi(backupDir), migratorClass);

        // Test 7: LegacySaveFormat helper bounds check.
        assertEquals("NaN overdrive fallback", 5f, formatClass.getMethod("clampOverdrive", float.class).invoke(null, Float.NaN));
        assertEquals("+Inf overdrive fallback", 5f, formatClass.getMethod("clampOverdrive", float.class).invoke(null, Float.POSITIVE_INFINITY));
        assertEquals("low overdrive clamp", 0.1f, formatClass.getMethod("clampOverdrive", float.class).invoke(null, -10f));
        assertEquals("high overdrive clamp", 50f, formatClass.getMethod("clampOverdrive", float.class).invoke(null, 999f));
        assertEquals("low spawn count clamp", 1, formatClass.getMethod("clampSpawnCount", int.class).invoke(null, 0));
        assertEquals("high spawn count clamp", 50, formatClass.getMethod("clampSpawnCount", int.class).invoke(null, 999));
        System.out.println("BOUNDS_HELPERS_OK");
    }

    private static void buildBaseWorld(Block[] targetBlocks, boolean fog) throws Exception {
        Vars.logic.reset();
        Vars.world.beginMapLoad();
        Tiles tiles = Vars.world.resize(36, 20);
        for (int x = 0; x < 36; x++) {
            for (int y = 0; y < 20; y++) {
                tiles.set(x, y, new Tile(x, y, Blocks.stone, Blocks.air, Blocks.air));
            }
        }
        tiles.getn(2, 2).setBlock(Blocks.coreShard, Team.sharded, 0);

        for (int i = 0; i < targetBlocks.length; i++) {
            int[] p = TARGET_POS[i];
            tiles.getn(p[0], p[1]).setBlock(targetBlocks[i], Team.sharded, 0);
            Building b = tiles.getn(p[0], p[1]).build;
            switch (i) {
                case 0 -> setField(b, "mult", 25f);
                case 1 -> setField(b, "effect", StatusEffects.overclock);
                case 2 -> setField(b, "effect", StatusEffects.freezing);
                case 3 -> setField(b, "target", Team.malis);
                case 4 -> setField(b, "selected", Items.surgeAlloy);
                case 5 -> setField(b, "out", Items.phaseFabric);
                case 6 -> {
                    setField(b, "spawnTeam", Team.get(255)); // high team id tests no sentinel collision
                    setField(b, "spawnCount", 7);
                }
                case 7 -> {
                    setField(b, "spawnTeam", Team.blue);
                    setField(b, "spawnCount", 4);
                }
            }
            // Place a distinct following sentinel building immediately east in serialization order.
            tiles.getn(p[2], p[3]).setBlock(Blocks.copperWall, Team.sharded, 0);
            tiles.getn(p[2], p[3]).build.health(p[4]);
        }

        // Untouched enemy wave pad (spawnTeam stays null before first configuration!)
        tiles.getn(UNTOUCHED_PAD_X, UNTOUCHED_PAD_Y).setBlock(targetBlocks[7], Team.sharded, 0);
        tiles.getn(UNTOUCHED_SENTINEL_X, UNTOUCHED_SENTINEL_Y).setBlock(Blocks.copperWall, Team.sharded, 0);
        tiles.getn(UNTOUCHED_SENTINEL_X, UNTOUCHED_SENTINEL_Y).build.health(199f);

        // Extra wall used as missing-mod block target slot in missing-mod fixture (with its own sentinel).
        tiles.getn(28, 4).setBlock(Blocks.titaniumWall, Team.sharded, 0);
        tiles.getn(28, 4).build.health(222f);
        tiles.getn(29, 4).setBlock(Blocks.copperWall, Team.sharded, 0);
        tiles.getn(29, 4).build.health(233f);

        Vars.state.rules = new Rules();
        Vars.state.rules.fog = fog;
        Vars.state.map = new mindustry.maps.Map(StringMap.of("name", fog ? "Fog Fixture" : "Save Fixture"));
        Vars.world.endMapLoad();
        if (fog) {
            tiles.getn(4, 4).build.visibleFlags = 0x123L;
        }
    }

    private static void testCurrentRoundTrip(Fi baseSave, Fi fogBaseSave, File outDir, Class<?> migratorClass) throws Exception {
        Object report = inspect(migratorClass, baseSave);
        assertEquals("Current base status", "CURRENT_V1", statusOf(report));
        assertEquals("Current v1Matches", 9, intField(report, "v1Matches")); // 8 + untouched enemy pad

        Fi copy = new Fi(new File(outDir, "current-copy.msav"));
        Vars.logic.reset();
        SaveIO.load(baseSave);
        verifyCurrentState(25f, StatusEffects.overclock, StatusEffects.freezing, Team.malis,
            Items.surgeAlloy, Items.phaseFabric, Team.get(255), 7, Team.blue, 4, true);
        SaveIO.save(copy);

        Vars.logic.reset();
        SaveIO.load(copy);
        verifyCurrentState(25f, StatusEffects.overclock, StatusEffects.freezing, Team.malis,
            Items.surgeAlloy, Items.phaseFabric, Team.get(255), 7, Team.blue, 4, true);

        Object fogReport = inspect(migratorClass, fogBaseSave);
        assertEquals("Fog current base status", "CURRENT_V1", statusOf(fogReport));
        System.out.println("CURRENT_ROUNDTRIP_OK (incl. untouched enemy pad, Team 255, fog visibleFlags)");
    }

    private static void testRawLoadRejectsLegacy(Fi fixture, String label) {
        Vars.logic.reset();
        boolean rejected = false;
        String msg = "";
        try {
            SaveIO.load(fixture);
        } catch (Throwable t) {
            rejected = true;
            msg = fullMessage(t);
        }
        assertTrue("Raw SaveIO.load must reject unmigrated " + label + " save", rejected);
        assertTrue("Compatibility error mentions revision 0 / Save Migration for " + label + ": " + msg,
            msg.contains("revision 0") && msg.contains("Save Migration"));
        System.out.println("RAW_REJECT_OK label=" + label);
    }

    private static void testV4Migration(
        Fi source, Fi migrated, Fi resaved, Fi backupDir,
        StatusEffect defBuff, StatusEffect defDebuff, Class<?> migratorClass
    ) throws Exception {
        String srcHash = sha256(source.file());
        // Refuse in-place overwrite.
        boolean refused = false;
        try {
            migratorClass.getMethod("migrate", Fi.class, Fi.class, Fi.class).invoke(null, source, source, backupDir);
        } catch (InvocationTargetException e) {
            refused = e.getCause() instanceof IllegalArgumentException;
        }
        assertTrue("Migrator must refuse overwriting source save", refused);

        Object report = inspect(migratorClass, source);
        assertEquals("v4 fixture status", "V4_LEGACY", statusOf(report));
        assertEquals("v4Matches", 9, intField(report, "v4Matches"));

        Object result = migratorClass.getMethod("migrate", Fi.class, Fi.class, Fi.class).invoke(null, source, migrated, backupDir);
        Fi backup = (Fi) result.getClass().getField("backup").get(result);
        assertTrue("v4 backup distinct and exists", backup.exists() && !backup.file().equals(source.file()) && !backup.file().equals(migrated.file()));
        assertEquals("v4 source unchanged", srcHash, sha256(source.file()));
        assertEquals("v4 backup byte-identical", srcHash, sha256(backup.file()));
        assertEquals("v4 migrated status", "CURRENT_V1", statusOf(inspect(migratorClass, migrated)));

        Vars.logic.reset();
        SaveIO.load(migrated);
        verifyCurrentState(5f, defBuff, defDebuff, Team.sharded, null, null, null, 1, null, 1, true);
        SaveIO.save(resaved);

        Vars.logic.reset();
        SaveIO.load(resaved);
        verifyCurrentState(5f, defBuff, defDebuff, Team.sharded, null, null, null, 1, null, 1, true);
        System.out.println("V4_MIGRATION_OK");
    }

    private static void testV5Migration(Fi source, Fi migrated, Fi resaved, Fi backupDir, Class<?> migratorClass) throws Exception {
        String srcHash = sha256(source.file());
        Object report = inspect(migratorClass, source);
        assertEquals("v5 fixture status", "V5_LEGACY", statusOf(report));
        assertEquals("v5Matches", 9, intField(report, "v5Matches"));

        Object result = migratorClass.getMethod("migrate", Fi.class, Fi.class, Fi.class).invoke(null, source, migrated, backupDir);
        Fi backup = (Fi) result.getClass().getField("backup").get(result);
        assertEquals("v5 source unchanged", srcHash, sha256(source.file()));
        assertEquals("v5 backup byte-identical", srcHash, sha256(backup.file()));
        assertEquals("v5 migrated status", "CURRENT_V1", statusOf(inspect(migratorClass, migrated)));

        Vars.logic.reset();
        SaveIO.load(migrated);
        verifyCurrentState(25f, StatusEffects.overclock, StatusEffects.freezing, Team.malis,
            Items.surgeAlloy, Items.phaseFabric, Team.get(255), 7, Team.blue, 4, false);
        SaveIO.save(resaved);

        Vars.logic.reset();
        SaveIO.load(resaved);
        verifyCurrentState(25f, StatusEffects.overclock, StatusEffects.freezing, Team.malis,
            Items.surgeAlloy, Items.phaseFabric, Team.get(255), 7, Team.blue, 4, false);
        System.out.println("V5_MIGRATION_OK");
    }

    private static void testV5FogAndBounds(Fi v5Fog, Fi v5Bounds, File outDir, Fi backupDir, Class<?> migratorClass) throws Exception {
        Fi fogOut = new Fi(new File(outDir, "v5-fog-migrated.msav"));
        assertEquals("v5 fog status", "V5_LEGACY", statusOf(inspect(migratorClass, v5Fog)));
        migratorClass.getMethod("migrate", Fi.class, Fi.class, Fi.class).invoke(null, v5Fog, fogOut, backupDir);
        Vars.logic.reset();
        SaveIO.load(fogOut);
        assertEquals("v5 fog visibleFlags preserved", 0x123L, Vars.world.tiles.getn(4, 4).build.visibleFlags);
        verifySentinels();

        Fi boundsOut = new Fi(new File(outDir, "v5-bounds-migrated.msav"));
        assertEquals("v5 bounds status", "V5_LEGACY", statusOf(inspect(migratorClass, v5Bounds)));
        migratorClass.getMethod("migrate", Fi.class, Fi.class, Fi.class).invoke(null, v5Bounds, boundsOut, backupDir);
        Vars.logic.reset();
        SaveIO.load(boundsOut);
        assertEquals("NaN overdrive defaulted", 5f, getField(Vars.world.tiles.getn(TARGET_POS[0][0], TARGET_POS[0][1]).build, "mult"));
        assertEquals("spawnCount 999 clamped to 50", 50, getField(Vars.world.tiles.getn(TARGET_POS[6][0], TARGET_POS[6][1]).build, "spawnCount"));
        assertEquals("spawnCount -5 clamped to 1", 1, getField(Vars.world.tiles.getn(TARGET_POS[7][0], TARGET_POS[7][1]).build, "spawnCount"));
        verifySentinels();
        System.out.println("V5_FOG_AND_BOUNDS_OK");
    }

    @SuppressWarnings("unchecked")
    private static void testMissingModFixture(
        Fi source, Fi migrated, Fi resaved, Fi backupDir, Class<?> migratorClass, Class<?> infoIface
    ) throws Exception {
        String srcHash = sha256(source.file());
        Object report = inspect(migratorClass, source);
        assertEquals("Missing-mod status", "V5_LEGACY", statusOf(report));
        Seq<String> missingHdr = (Seq<String>) report.getClass().getField("missingHeaderContent").get(report);
        Seq<String> missingPayload = (Seq<String>) report.getClass().getField("missingPayloadContent").get(report);
        assertTrue("Missing header block detected: " + missingHdr, missingHdr.contains("block:missing-mod-mystery-block"));
        assertTrue("Missing payload item unloader detected: " + missingPayload, missingPayload.contains("item:missing-mod-unobtanium"));
        assertTrue("Missing payload item converter detected: " + missingPayload, missingPayload.contains("item:missing-mod-voidcore"));
        assertTrue("Missing payload status buffer detected: " + missingPayload, missingPayload.contains("status:missing-mod-turbo"));
        assertTrue("Missing payload status debuffer detected: " + missingPayload, missingPayload.contains("status:missing-mod-curse"));

        migratorClass.getMethod("migrate", Fi.class, Fi.class, Fi.class).invoke(null, source, migrated, backupDir);
        assertEquals("Missing-mod source untouched", srcHash, sha256(source.file()));

        Vars.logic.reset();
        SaveIO.load(migrated);
        verifyMissingPreserved(infoIface);
        SaveIO.save(resaved);

        Vars.logic.reset();
        SaveIO.load(resaved);
        verifyMissingPreserved(infoIface);
        System.out.println("MISSING_MOD_FIXTURE_OK");
    }

    private static void verifyMissingPreserved(Class<?> infoIface) throws Exception {
        Building buf = Vars.world.tiles.getn(TARGET_POS[1][0], TARGET_POS[1][1]).build;
        Building deb = Vars.world.tiles.getn(TARGET_POS[2][0], TARGET_POS[2][1]).build;
        Building unl = Vars.world.tiles.getn(TARGET_POS[4][0], TARGET_POS[4][1]).build;
        Building cvt = Vars.world.tiles.getn(TARGET_POS[5][0], TARGET_POS[5][1]).build;
        assertTrue("Buffer effect null (no substitution)", getField(buf, "effect") == null);
        assertTrue("Debuffer effect null (no substitution)", getField(deb, "effect") == null);
        assertTrue("Unloader selected null (no substitution)", getField(unl, "selected") == null);
        assertTrue("Converter out null (no substitution)", getField(cvt, "out") == null);
        assertEquals("Buffer missing id preserved", "missing-mod-turbo", infoIface.getMethod("missingContentId").invoke(buf));
        assertEquals("Debuffer missing id preserved", "missing-mod-curse", infoIface.getMethod("missingContentId").invoke(deb));
        assertEquals("Unloader missing id preserved", "missing-mod-unobtanium", infoIface.getMethod("missingContentId").invoke(unl));
        assertEquals("Converter missing id preserved", "missing-mod-voidcore", infoIface.getMethod("missingContentId").invoke(cvt));
        assertEquals("Missing block replaced with air by engine", Blocks.air, Vars.world.tiles.getn(28, 4).block());
        verifySentinels();
    }

    private static void testRejectedFixtures(Fi truncated, Fi mixed, Fi contradict, File outDir, Fi backupDir, Class<?> migratorClass) throws Exception {
        Object tRep = inspect(migratorClass, truncated);
        assertEquals("Truncated fixture status", "CORRUPTED", statusOf(tRep));
        Fi badOut = new Fi(new File(outDir, "should-not-exist.msav"));
        assertMigrateThrows(migratorClass, truncated, badOut, backupDir, "truncated");
        assertTrue("No output written for truncated fixture", !badOut.exists());

        Object mRep = inspect(migratorClass, mixed);
        assertEquals("Mixed v4+v5 fixture status", "MIXED_INCOMPATIBLE", statusOf(mRep));
        assertMigrateThrows(migratorClass, mixed, badOut, backupDir, "mixed");

        Object cRep = inspect(migratorClass, contradict);
        assertEquals("Meta-contradiction fixture status", "MIXED_INCOMPATIBLE", statusOf(cRep));
        assertMigrateThrows(migratorClass, contradict, badOut, backupDir, "contradict");
        System.out.println("REJECTED_FIXTURES_OK");
    }

    private static void assertMigrateThrows(Class<?> migratorClass, Fi src, Fi out, Fi bak, String label) throws Exception {
        boolean threw = false;
        try {
            migratorClass.getMethod("migrate", Fi.class, Fi.class, Fi.class).invoke(null, src, out, bak);
        } catch (InvocationTargetException e) {
            threw = e.getCause() instanceof IOException;
        }
        assertTrue("Migrator must reject " + label + " fixture", threw);
    }

    private static void verifyCurrentState(
        float mult, StatusEffect buff, StatusEffect debuff, Team changerTeam,
        Item unloaderItem, Item converterItem,
        Team spawnerExplicit, int spawnerCount,
        Team padExplicit, int padCount,
        boolean expectUntouchedPadDefault
    ) throws Exception {
        assertEquals("adjOverdrive.mult", mult, getField(Vars.world.tiles.getn(TARGET_POS[0][0], TARGET_POS[0][1]).build, "mult"));
        assertEquals("chronoBuffer.effect", buff, getField(Vars.world.tiles.getn(TARGET_POS[1][0], TARGET_POS[1][1]).build, "effect"));
        assertEquals("chronoDebuffer.effect", debuff, getField(Vars.world.tiles.getn(TARGET_POS[2][0], TARGET_POS[2][1]).build, "effect"));
        assertEquals("teamChanger.target", changerTeam, getField(Vars.world.tiles.getn(TARGET_POS[3][0], TARGET_POS[3][1]).build, "target"));
        assertEquals("chronoUnloader.selected", unloaderItem, getField(Vars.world.tiles.getn(TARGET_POS[4][0], TARGET_POS[4][1]).build, "selected"));
        assertEquals("itemConverter.out", converterItem, getField(Vars.world.tiles.getn(TARGET_POS[5][0], TARGET_POS[5][1]).build, "out"));

        Building sp = Vars.world.tiles.getn(TARGET_POS[6][0], TARGET_POS[6][1]).build;
        assertEquals("hackusatedSpawner.spawnTeam", spawnerExplicit, getField(sp, "spawnTeam"));
        assertEquals("hackusatedSpawner.spawnCount", spawnerCount, getField(sp, "spawnCount"));

        Building wp = Vars.world.tiles.getn(TARGET_POS[7][0], TARGET_POS[7][1]).build;
        assertEquals("waveSpawnerPad.spawnTeam", padExplicit, getField(wp, "spawnTeam"));
        assertEquals("waveSpawnerPad.spawnCount", padCount, getField(wp, "spawnCount"));

        if (expectUntouchedPadDefault) {
            Building untouched = Vars.world.tiles.getn(UNTOUCHED_PAD_X, UNTOUCHED_PAD_Y).build;
            assertTrue("Untouched enemy pad explicitSpawnTeam is null", untouched.getClass().getMethod("explicitSpawnTeam").invoke(untouched) == null);
            assertEquals("Untouched enemy pad effectiveSpawnTeam is crux", Team.crux, untouched.getClass().getMethod("effectiveSpawnTeam").invoke(untouched));
            assertEquals("Untouched enemy pad spawnCount", 1, untouched.getClass().getMethod("spawnCount").invoke(untouched));
        }
        verifySentinels();
    }

    private static void verifySentinels() {
        for (int i = 0; i < TARGET_POS.length; i++) {
            int[] p = TARGET_POS[i];
            Building s = Vars.world.tiles.getn(p[2], p[3]).build;
            assertTrue("Sentinel " + i + " present at (" + p[2] + "," + p[3] + ")", s != null && s.block == Blocks.copperWall);
            assertEquals("Sentinel " + i + " team", Team.sharded, s.team);
            assertEquals("Sentinel " + i + " health", (float) p[4], s.health);
        }
        Building us = Vars.world.tiles.getn(UNTOUCHED_SENTINEL_X, UNTOUCHED_SENTINEL_Y).build;
        assertTrue("Untouched pad sentinel intact", us != null && us.block == Blocks.copperWall && us.health == 199f);
        Building ms = Vars.world.tiles.getn(29, 4).build;
        assertTrue("Missing-block sentinel intact", ms != null && ms.block == Blocks.copperWall && ms.health == 233f);
    }

    private enum FixtureMode { V4, V5, V5_BAD_BOUNDS, V5_MISSING_CONTENT, MIXED_V4_V5 }

    /** Rewrites a real Save13 .msav into an authentic legacy/missing/corrupt disposable fixture. */
    private static void rewriteFixture(
        Fi src, Fi dst, String modVersion, FixtureMode mode, String renameTitaniumWallTo, boolean truncateFirst
    ) throws Exception {
        byte[] rawHdr = new byte[SaveIO.header.length];
        int saveVersion;
        byte[] metaBytes, patchesBytes, contentBytes, mapBytes, restBytes;
        try (DataInputStream in = new DataInputStream(new InflaterInputStream(src.read(8192)))) {
            in.readFully(rawHdr);
            saveVersion = in.readInt();
            metaBytes = readRegion(in);
            patchesBytes = readRegion(in);
            contentBytes = readRegion(in);
            mapBytes = readRegion(in);
            restBytes = in.readAllBytes();
        }

        byte[] newMeta = rewriteMetaModVersion(metaBytes, modVersion);
        Object[] contentOut = rewriteContentHeader(contentBytes, renameTitaniumWallTo);
        byte[] newContent = (byte[]) contentOut[0];
        String[] blockNames = (String[]) contentOut[1];
        byte[] newMap = rewriteMapPayloads(mapBytes, blockNames, mode, truncateFirst);

        if (dst.parent() != null) dst.parent().mkdirs();
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(dst.write(false, 8192)))) {
            out.write(rawHdr);
            out.writeInt(saveVersion);
            writeRegion(out, newMeta);
            writeRegion(out, patchesBytes);
            writeRegion(out, newContent);
            writeRegion(out, newMap);
            out.write(restBytes);
        }
    }

    private static byte[] rewriteMetaModVersion(byte[] metaBytes, String modVersion) throws IOException {
        DataInputStream din = new DataInputStream(new ByteArrayInputStream(metaBytes));
        int pairs = din.readUnsignedShort();
        LinkedHashMap<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs; i++) {
            map.put(din.readUTF(), din.readUTF());
        }
        map.put("mods", "[\"hackustry-reborn:" + modVersion + "\"]");
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(baos);
        dos.writeShort(map.size());
        for (java.util.Map.Entry<String, String> e : map.entrySet()) {
            dos.writeUTF(e.getKey());
            dos.writeUTF(e.getValue());
        }
        return baos.toByteArray();
    }

    private static Object[] rewriteContentHeader(byte[] contentBytes, String renameTitaniumWallTo) throws IOException {
        DataInputStream din = new DataInputStream(new ByteArrayInputStream(contentBytes));
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(baos);
        int types = din.readUnsignedByte();
        dos.writeByte(types);
        String[] blockNames = new String[0];
        for (int t = 0; t < types; t++) {
            int ord = din.readUnsignedByte();
            int count = din.readShort() & 0xFFFF;
            dos.writeByte(ord);
            dos.writeShort(count);
            String[] names = new String[count];
            for (int i = 0; i < count; i++) {
                String nm = din.readUTF();
                if (ord == ContentType.block.ordinal() && renameTitaniumWallTo != null && "titanium-wall".equals(nm)) {
                    nm = renameTitaniumWallTo;
                }
                names[i] = nm;
                dos.writeUTF(nm);
            }
            if (ord == ContentType.block.ordinal()) blockNames = names;
        }
        return new Object[]{baos.toByteArray(), blockNames};
    }

    private static byte[] rewriteMapPayloads(byte[] mapBytes, String[] blockNames, FixtureMode mode, boolean truncateFirst) throws IOException {
        DataInputStream din = new DataInputStream(new ByteArrayInputStream(mapBytes));
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(baos);

        int width = din.readUnsignedShort();
        int height = din.readUnsignedShort();
        dos.writeShort(width);
        dos.writeShort(height);
        int total = width * height;

        for (int i = 0; i < total; ) {
            short fl = din.readShort();
            short ov = din.readShort();
            int consec = din.readUnsignedByte();
            dos.writeShort(fl);
            dos.writeShort(ov);
            dos.writeByte(consec);
            i += 1 + consec;
        }

        boolean truncatedOne = false;
        for (int i = 0; i < total; ) {
            int blockId = din.readUnsignedShort();
            byte packed = din.readByte();
            dos.writeShort(blockId);
            dos.writeByte(packed);
            boolean hasBuilding = (packed & 1) != 0;
            boolean hasData = (packed & 4) != 0;
            if (hasData) {
                dos.writeByte(din.readByte());
                dos.writeByte(din.readByte());
                dos.writeByte(din.readByte());
                dos.writeInt(din.readInt());
            }
            if (hasBuilding) {
                boolean isCenter = din.readBoolean();
                dos.writeBoolean(isCenter);
                if (isCenter) {
                    int len = din.readInt();
                    byte[] rec = new byte[len];
                    din.readFully(rec);
                    String name = blockId < blockNames.length ? blockNames[blockId] : "";
                    byte[] rewritten = rewriteBuildingRecord(name, rec, mode);
                    if (truncateFirst && !truncatedOne && "hackustry-reborn-adj-overdrive".equals(name)) {
                        rewritten = Arrays.copyOf(rewritten, rewritten.length - 2);
                        truncatedOne = true;
                    }
                    dos.writeInt(rewritten.length);
                    dos.write(rewritten);
                }
                i++;
            } else if (!hasData) {
                int consec = din.readUnsignedByte();
                dos.writeByte(consec);
                i += 1 + consec;
            } else {
                i++;
            }
        }
        return baos.toByteArray();
    }

    private static byte[] rewriteBuildingRecord(String blockName, byte[] rec, FixtureMode mode) throws IOException {
        boolean isPortal = "hackustry-reborn-hackusated-spawner".equals(blockName)
            || "hackustry-reborn-wave-spawner-pad".equals(blockName);
        boolean isOverdrive = "hackustry-reborn-adj-overdrive".equals(blockName);
        boolean isChanger = "hackustry-reborn-team-changer".equals(blockName);
        boolean isUnloader = "hackustry-reborn-chrono-unloader".equals(blockName);
        boolean isConverter = "hackustry-reborn-item-converter".equals(blockName);
        boolean isBuffer = "hackustry-reborn-chrono-buffer".equals(blockName);
        boolean isDebuffer = "hackustry-reborn-chrono-debuffer".equals(blockName);
        if (!isPortal && !isOverdrive && !isChanger && !isUnloader && !isConverter && !isBuffer && !isDebuffer) {
            return rec;
        }

        int baseLen = rec.length - (isPortal ? 6 : isOverdrive ? 4 : isChanger ? 1 : utfLen(rec));
        byte[] base = Arrays.copyOfRange(rec, 1, baseLen);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(baos);
        dos.writeByte(0); // Legacy revision 0!
        dos.write(base);

        if (mode == FixtureMode.V4 || (mode == FixtureMode.MIXED_V4_V5 && isOverdrive)) {
            return baos.toByteArray(); // 0 payload bytes!
        }

        // V5 unversioned payload bytes
        if (isOverdrive) {
            dos.writeFloat(mode == FixtureMode.V5_BAD_BOUNDS ? Float.NaN : 25f);
        } else if (isChanger) {
            dos.writeByte(rec[baseLen]);
        } else if (isPortal) {
            boolean hasExplicit = rec[baseLen] != 0;
            byte teamId = rec[baseLen + 1];
            int count = new DataInputStream(new ByteArrayInputStream(rec, baseLen + 2, 4)).readInt();
            if (mode == FixtureMode.V5_BAD_BOUNDS) {
                count = "hackustry-reborn-hackusated-spawner".equals(blockName) ? 999 : -5;
            }
            dos.writeByte(hasExplicit ? teamId : Team.sharded.id);
            dos.writeInt(count);
        } else if (isUnloader && mode == FixtureMode.V5_MISSING_CONTENT) {
            dos.writeUTF("missing-mod-unobtanium");
        } else if (isConverter && mode == FixtureMode.V5_MISSING_CONTENT) {
            dos.writeUTF("missing-mod-voidcore");
        } else if (isBuffer && mode == FixtureMode.V5_MISSING_CONTENT) {
            dos.writeUTF("missing-mod-turbo");
        } else if (isDebuffer && mode == FixtureMode.V5_MISSING_CONTENT) {
            dos.writeUTF("missing-mod-curse");
        } else {
            // Preserve exact v1 UTF payload bytes for item/status blocks.
            dos.write(rec, baseLen, rec.length - baseLen);
        }
        return baos.toByteArray();
    }

    private static int utfLen(byte[] rec) {
        // Locate trailing modified-UTF string matching exact remaining length (after base).
        for (int off = 7; off <= rec.length - 2; off++) {
            int len = ((rec[off] & 0xFF) << 8) | (rec[off + 1] & 0xFF);
            if (off + 2 + len == rec.length) {
                return rec.length - off;
            }
        }
        throw new IllegalStateException("Cannot locate trailing UTF payload in fixture record (len=" + rec.length + ")");
    }

    private static byte[] readRegion(DataInputStream in) throws IOException {
        int len = in.readInt();
        byte[] b = new byte[len];
        in.readFully(b);
        return b;
    }

    private static void writeRegion(DataOutputStream out, byte[] data) throws IOException {
        out.writeInt(data.length);
        out.write(data);
    }

    private static Object inspect(Class<?> migratorClass, Fi file) throws Exception {
        return migratorClass.getMethod("inspect", Fi.class).invoke(null, file);
    }

    private static String statusOf(Object report) throws Exception {
        return String.valueOf(report.getClass().getField("status").get(report));
    }

    private static int intField(Object obj, String name) throws Exception {
        return obj.getClass().getField(name).getInt(obj);
    }

    private static Object getField(Object target, String name) throws Exception {
        Field f = target.getClass().getField(name);
        return f.get(target);
    }

    private static void setField(Object target, String name, Object val) throws Exception {
        Field f = target.getClass().getField(name);
        f.set(target, val);
    }

    private static String fullMessage(Throwable t) {
        StringBuilder sb = new StringBuilder();
        Throwable cur = t;
        while (cur != null) {
            if (cur.getMessage() != null) sb.append(cur.getMessage()).append(" | ");
            cur = cur.getCause();
        }
        return sb.toString();
    }

    private static String sha256(File file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] bytes = java.nio.file.Files.readAllBytes(file.toPath());
        byte[] digest = md.digest(bytes);
        StringBuilder sb = new StringBuilder();
        for (byte b : digest) sb.append(String.format("%02x", b & 0xFF));
        return sb.toString();
    }

    private static Class<?> loadModClass(String name) throws ClassNotFoundException {
        return Vars.mods.getMod(MOD_ID).loader.loadClass(name);
    }

    private static void copyFile(File src, File dst) throws IOException {
        try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dst)) {
            in.transferTo(out);
        }
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File c : children) deleteRecursively(c);
        }
        file.delete();
    }

    private static void assertEquals(String msg, Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) fail(msg + ": expected=" + expected + " actual=" + actual);
    }

    private static void assertTrue(String msg, boolean condition) {
        if (!condition) fail(msg);
    }

    private static void fail(String msg) {
        throw new AssertionError(msg);
    }
}
