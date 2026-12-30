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
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.io.*;
import mindustry.maps.*;
import mindustry.mod.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.world.*;

import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.zip.*;

/**
 * Headless Mindustry v160.9 regression test suite for Part 02:
 * wave schedules across presets/numbered sectors/custom schedules before & after reload,
 * boss warning timing/pause/skip/dedup/multi-boss counts, Archipelago single NW Overlord,
 * and BossTracker explicit-type/encounter/shield/conversion/death/reset/DPS-dummy rules.
 */
public final class WaveAndBossTestTool {
    private static final String MOD_ID = "hackustry-reborn";
    private static final String MAP_ENTRY = "maps/hackusis-archipelago.msav";
    private static final int NW_SPAWN_X = 72;
    private static final int NW_SPAWN_Y = 308;

    private WaveAndBossTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: WaveAndBossTestTool <modJar> <workDir>");
            System.exit(2);
        }

        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-waves-test");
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
            if (level == Log.LogLevel.err || level == Log.LogLevel.warn) {
                System.out.println("[" + level.name() + "] " + text);
            }
        };

        new HeadlessApplication(new ApplicationListener() {
            @Override
            public void init() {
                int exitCode = 0;
                try {
                    bootHeadless(new Fi(dataDir));
                    runAllTests(modJar, workDir, dataDir);
                    System.out.println("WAVE_AND_BOSS_TESTS_OK");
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

        if (Vars.mods.hasContentErrors()) {
            fail("Mods reported content errors during headless boot.");
        }
        Vars.bases.load();
        Vars.logic = new Logic();
        Vars.mods.eachClass(Mod::init);
        if (Vars.mods.getMod(MOD_ID) == null) fail("Mod not loaded: " + MOD_ID);
    }

    private static void runAllTests(File modJar, File workDir, File dataDir) throws Exception {
        Class<?> planetsClass = loadModClass("hackustry.content.HackusatedPlanets");
        Class<?> unitsClass = loadModClass("hackustry.content.HackusatedUnits");
        Class<?> genClass = loadModClass("hackustry.world.HackusisPlanetGenerator");
        Class<?> trackerClass = loadModClass("hackustry.game.BossTracker");
        Class<?> warnClass = loadModClass("hackustry.game.WaveWarningController");
        Class<?> sinkIface = loadModClass("hackustry.game.WaveWarningController$WarningSink");

        Planet planet = (Planet) planetsClass.getField("hackusisPrime").get(null);
        SectorPreset[] presets = {
            (SectorPreset) planetsClass.getField("quantumLanding").get(null),
            (SectorPreset) planetsClass.getField("chronoCanyons").get(null),
            (SectorPreset) planetsClass.getField("aetherBastion").get(null),
            (SectorPreset) planetsClass.getField("voidTrench").get(null),
            (SectorPreset) planetsClass.getField("nullSingularity").get(null)
        };
        UnitType warden = (UnitType) unitsClass.getField("wardenPrime").get(null);
        UnitType archon = (UnitType) unitsClass.getField("abyssalArchon").get(null);
        UnitType overlord = (UnitType) unitsClass.getField("singularityOverlord").get(null);
        UnitType dummy = (UnitType) unitsClass.getField("dpsDummy").get(null);
        UnitType titan = (UnitType) unitsClass.getField("singularityTitan").get(null);
        UnitType omega = (UnitType) unitsClass.getField("omegaPrime").get(null);

        Method buildWaves = genClass.getMethod("buildWaves", int.class);
        Method resolveWaveTier = genClass.getMethod("resolveWaveTier", Sector.class);
        Method presetTier = genClass.getMethod("presetTier", SectorPreset.class);
        Method describeBossWaves = genClass.getMethod("describeBossWaves", Seq.class, int.class);

        testPresetsAndReload(presets, buildWaves, presetTier, describeBossWaves, dataDir);
        testNumberedSectorsAndReload(planet, presets[1], buildWaves, resolveWaveTier, dataDir);
        testCustomSchedulePreservation(presets[1], warden, dataDir);
        testQuietAndChronoWardenWave10(presets[0], presets[1], warden, warnClass, sinkIface);
        testVoidTrenchArchonWave15AndManualSkip(presets[3], warden, archon, warnClass, sinkIface);
        testArchipelagoSingleOverlordAndCustomMultiBoss(modJar, workDir, overlord, warnClass, sinkIface);
        testBossTrackerLifecycle(presets[0], warden, archon, dummy, titan, omega, trackerClass);
    }

    @SuppressWarnings("unchecked")
    private static void testPresetsAndReload(
        SectorPreset[] presets,
        Method buildWaves,
        Method presetTier,
        Method describeBossWaves,
        File dataDir
    ) throws Exception {
        String[] expectedLabels = {"quantum-landing", "chrono-canyons", "aether-bastion", "void-trench", "null-singularity"};
        for (int tier = 0; tier < presets.length; tier++) {
            SectorPreset sp = presets[tier];
            assertEquals("presetTier " + expectedLabels[tier], tier, presetTier.invoke(null, sp));
            Seq<SpawnGroup> expected = (Seq<SpawnGroup>) buildWaves.invoke(null, tier);

            resetFreshWorld();
            Vars.world.loadSector(sp.sector);
            assertScheduleEquals("Preset initial " + expectedLabels[tier], expected, Vars.state.rules.spawns);

            Fi save = new Fi(new File(dataDir, "saves/preset-" + tier + ".msav"));
            save.parent().mkdirs();
            SaveIO.save(save);

            resetFreshWorld();
            SaveIO.load(save, Vars.world.makeSectorContext(sp.sector));
            Events.fire(new SaveLoadEvent(false));
            assertScheduleEquals("Preset reloaded " + expectedLabels[tier], expected, Vars.state.rules.spawns);

            // Check guide description agrees with actual schedule.
            int maxWave = sp.captureWave > 0 ? sp.captureWave : 25;
            String desc = (String) describeBossWaves.invoke(null, Vars.state.rules.spawns, maxWave);
            if (tier == 0) {
                assertEquals("Guide tier 0", "None", desc);
            } else if (tier == 1 || tier == 2) {
                assertTrue("Guide tier " + tier + " mentions Warden Prime w10: " + desc, desc.contains("Warden Prime (w10, 15)"));
            } else if (tier == 3) {
                assertTrue("Guide tier 3 mentions Archon w15: " + desc, desc.contains("Abyssal Archon (w15)") && desc.contains("Warden Prime (w10, 15, 20)"));
            } else {
                assertTrue("Guide tier 4 mentions Overlord w19: " + desc, desc.contains("Singularity Overlord (w19)"));
            }
            System.out.println("PRESET_OK tier=" + tier + " id=" + sp.sector.id + " groups=" + Vars.state.rules.spawns.size + " bossWaves=[" + desc + "]");
        }
    }

    @SuppressWarnings("unchecked")
    private static void testNumberedSectorsAndReload(
        Planet planet,
        SectorPreset chronoPreset,
        Method buildWaves,
        Method resolveWaveTier,
        File dataDir
    ) throws Exception {
        // Verify preset tier takes precedence over raw sector ID when remapped.
        Sector remapped = planet.sectors.get(12); // numbered diff = 2 + 5 = 7 (tier 3)
        SectorPreset origPreset = remapped.preset;
        try {
            remapped.preset = chronoPreset; // preset tier 1
            assertEquals("Preset tier overrides sector id", 1, resolveWaveTier.invoke(null, remapped));
        } finally {
            remapped.preset = origPreset;
        }

        int[] ids = {7, 8, 9, 11, 13}; // diff = 2, 3, 4, 6, 8 -> tiers = 0, 1, 2, 3, 4
        int[] expectedTiers = {0, 1, 2, 3, 4};

        for (int i = 0; i < ids.length; i++) {
            Sector sec = planet.sectors.get(ids[i]);
            assertTrue("Expected numbered sector without preset for id=" + ids[i], sec.preset == null);
            int tier = (int) resolveWaveTier.invoke(null, sec);
            assertEquals("Numbered tier for sector " + ids[i], expectedTiers[i], tier);
            Seq<SpawnGroup> expected = (Seq<SpawnGroup>) buildWaves.invoke(null, tier);

            resetFreshWorld();
            Vars.world.loadSector(sec);
            assertScheduleEquals("Numbered initial id=" + ids[i], expected, Vars.state.rules.spawns);

            Fi save = new Fi(new File(dataDir, "saves/numbered-" + ids[i] + ".msav"));
            save.parent().mkdirs();
            SaveIO.save(save);

            resetFreshWorld();
            SaveIO.load(save, Vars.world.makeSectorContext(sec));
            Events.fire(new SaveLoadEvent(false));
            assertScheduleEquals("Numbered reloaded id=" + ids[i], expected, Vars.state.rules.spawns);
            System.out.println("NUMBERED_OK id=" + ids[i] + " tier=" + tier + " groups=" + Vars.state.rules.spawns.size);
        }
    }

    private static void testCustomSchedulePreservation(SectorPreset chrono, UnitType warden, File dataDir) {
        resetFreshWorld();
        Vars.world.loadSector(chrono.sector);

        Seq<SpawnGroup> custom = new Seq<>();
        custom.add(new SpawnGroup(UnitTypes.crawler) {{ begin = 0; spacing = 1; unitAmount = 7; }});
        custom.add(new SpawnGroup(warden) {{ begin = 2; spacing = 3; unitAmount = 2; shields = 123456f; }});
        Vars.state.rules.spawns = custom;

        Fi save = new Fi(new File(dataDir, "saves/custom-schedule.msav"));
        save.parent().mkdirs();
        SaveIO.save(save);

        resetFreshWorld();
        SaveIO.load(save, Vars.world.makeSectorContext(chrono.sector));
        Events.fire(new SaveLoadEvent(false));
        assertScheduleEquals("Custom schedule reloaded", custom, Vars.state.rules.spawns);
        assertEquals("Custom crawler amount", 7, Vars.state.rules.spawns.get(0).unitAmount);
        assertEquals("Custom unbound multi-boss spawn", -1, Vars.state.rules.spawns.get(1).spawn);
        assertEquals("Custom boss shield", 123456f, Vars.state.rules.spawns.get(1).shields);
        System.out.println("CUSTOM_SCHEDULE_OK");
    }

    @SuppressWarnings("unchecked")
    private static void testQuietAndChronoWardenWave10(
        SectorPreset quantum,
        SectorPreset chrono,
        UnitType warden,
        Class<?> warnClass,
        Class<?> sinkIface
    ) throws Exception {
        // Quiet wave on Quantum Landing wave 5
        resetFreshWorld();
        Vars.world.loadSector(quantum.sector);
        Vars.state.set(GameState.State.playing);
        List<String> alerts = new ArrayList<>();
        Object ctrl = newWarningController(warnClass, sinkIface, alerts);
        Method update = warnClass.getMethod("update", boolean.class);
        Method onWaveSpawned = warnClass.getMethod("onWaveSpawned", int.class);
        Method dueBossCounts = warnClass.getMethod("dueBossCounts", Seq.class, int.class);

        Vars.state.wave = 5;
        Vars.state.wavetime = 300f;
        OrderedMap<UnitType, Integer> qDue = (OrderedMap<UnitType, Integer>) dueBossCounts.invoke(null, Vars.state.rules.spawns, 5);
        assertEquals("Quantum wave 5 quiet", 0, qDue.size);
        update.invoke(ctrl, false);
        onWaveSpawned.invoke(ctrl, 5);
        assertEquals("Quantum wave 5 zero alerts", 0, alerts.size());

        // Chrono Canyons: wave 1 quiet, wave 9 quiet, wave 10 = Warden Prime x3
        resetFreshWorld();
        Vars.world.loadSector(chrono.sector);
        Vars.state.set(GameState.State.playing);
        alerts.clear();
        ctrl.getClass().getMethod("reset").invoke(ctrl);

        Vars.state.wave = 1;
        Vars.state.wavetime = 300f;
        update.invoke(ctrl, false);
        onWaveSpawned.invoke(ctrl, 1);
        assertEquals("Chrono wave 1 quiet", 0, alerts.size());

        OrderedMap<UnitType, Integer> w9 = (OrderedMap<UnitType, Integer>) dueBossCounts.invoke(null, Vars.state.rules.spawns, 9);
        assertEquals("Chrono wave 9 off-by-one quiet", 0, w9.size);

        OrderedMap<UnitType, Integer> w10 = (OrderedMap<UnitType, Integer>) dueBossCounts.invoke(null, Vars.state.rules.spawns, 10);
        assertEquals("Chrono wave 10 boss types", 1, w10.size);
        assertEquals("Chrono wave 10 Warden count", 3, w10.get(warden, 0));

        // Paused game must suppress countdown warning.
        Vars.state.wave = 10;
        Vars.state.wavetime = 600f;
        Vars.state.set(GameState.State.paused);
        update.invoke(ctrl, false);
        assertEquals("Paused suppresses countdown alert", 0, alerts.size());

        // External 0x time pause also suppresses countdown warning.
        Vars.state.set(GameState.State.playing);
        update.invoke(ctrl, true);
        assertEquals("0x time pause suppresses countdown alert", 0, alerts.size());

        // Unpause -> warns once!
        update.invoke(ctrl, false);
        assertEquals("Unpaused fires pre-wave alert", 1, alerts.size());
        assertTrue("Alert names Wave 10 and Warden Prime x3: " + alerts.get(0),
            alerts.get(0).contains("Wave 10") && alerts.get(0).contains("Warden Prime x3"));

        // Repeated update does not duplicate.
        update.invoke(ctrl, false);
        assertEquals("Repeated update suppressed", 1, alerts.size());

        // Actual wave spawn increments state.wave to 11; WaveEvent passes state.wave - 1 == 10 -> suppressed (already warned).
        Vars.logic.runWave();
        assertEquals("state.wave incremented", 11, Vars.state.wave);
        onWaveSpawned.invoke(ctrl, Vars.state.wave - 1);
        assertEquals("WaveEvent suppressed after countdown warning", 1, alerts.size());

        int spawnedWardens = Groups.unit.count(u -> u.type() == warden && u.team() == Team.crux);
        assertEquals("Actual spawned Wardens on Chrono wave 10", 3, spawnedWardens);
        System.out.println("CHRONO_WAVE10_OK alert=\"" + alerts.get(0) + "\" spawnedWardens=" + spawnedWardens);
    }

    @SuppressWarnings("unchecked")
    private static void testVoidTrenchArchonWave15AndManualSkip(
        SectorPreset voidTrench,
        UnitType warden,
        UnitType archon,
        Class<?> warnClass,
        Class<?> sinkIface
    ) throws Exception {
        resetFreshWorld();
        Vars.world.loadSector(voidTrench.sector);
        Vars.state.set(GameState.State.playing);
        assertTrue("Void Trench is attackMode", Vars.state.rules.attackMode);
        assertEquals("Void Trench spawn markers", 2, Vars.spawner.countSpawns());
        assertEquals("Void Trench crux cores", 2, Team.crux.cores().size);

        List<String> alerts = new ArrayList<>();
        Object ctrl = newWarningController(warnClass, sinkIface, alerts);
        Method onWaveSpawned = warnClass.getMethod("onWaveSpawned", int.class);
        Method dueBossCounts = warnClass.getMethod("dueBossCounts", Seq.class, int.class);

        OrderedMap<UnitType, Integer> w14 = (OrderedMap<UnitType, Integer>) dueBossCounts.invoke(null, Vars.state.rules.spawns, 14);
        assertEquals("Void Trench wave 14 quiet", 0, w14.size);

        OrderedMap<UnitType, Integer> w15 = (OrderedMap<UnitType, Integer>) dueBossCounts.invoke(null, Vars.state.rules.spawns, 15);
        assertEquals("Void Trench wave 15 boss types", 2, w15.size);
        assertEquals("Void Trench wave 15 Warden count (2 markers + 2 cores)", 4, w15.get(warden, 0));
        assertEquals("Void Trench wave 15 Archon count (2 markers + 2 cores)", 4, w15.get(archon, 0));

        // Manual skip BEFORE countdown warning window fires -> immediate alert listing ALL due boss types & counts.
        Vars.state.wave = 15;
        Vars.state.wavetime = 5000f;
        Vars.logic.skipWave();
        assertEquals("state.wave incremented after skip", 16, Vars.state.wave);
        onWaveSpawned.invoke(ctrl, Vars.state.wave - 1);
        assertEquals("Manual skip fires immediate alert", 1, alerts.size());
        assertTrue("Immediate alert lists both bosses & counts: " + alerts.get(0),
            alerts.get(0).contains("Wave 15")
                && alerts.get(0).contains("Warden Prime x4")
                && alerts.get(0).contains("Abyssal Archon x4"));

        // Duplicate call suppressed.
        onWaveSpawned.invoke(ctrl, 15);
        assertEquals("Duplicate WaveEvent suppressed", 1, alerts.size());

        int spawnedWardens = Groups.unit.count(u -> u.type() == warden && u.team() == Team.crux);
        int spawnedArchons = Groups.unit.count(u -> u.type() == archon && u.team() == Team.crux);
        assertEquals("Actual spawned Wardens wave 15", 4, spawnedWardens);
        assertEquals("Actual spawned Archons wave 15", 4, spawnedArchons);
        System.out.println("VOID_TRENCH_WAVE15_OK alert=\"" + alerts.get(0) + "\" wardens=" + spawnedWardens + " archons=" + spawnedArchons);
    }

    @SuppressWarnings("unchecked")
    private static void testArchipelagoSingleOverlordAndCustomMultiBoss(
        File modJar,
        File workDir,
        UnitType overlord,
        Class<?> warnClass,
        Class<?> sinkIface
    ) throws Exception {
        File extracted = extractMapFromJar(modJar, new File(workDir, "extracted-waves-test/hackusis-archipelago.msav"));
        mindustry.maps.Map map = MapIO.createMap(new Fi(extracted), true);

        resetFreshWorld();
        MapIO.loadMap(map);
        Vars.state.rules = map.rules();
        Vars.state.map = map;
        Vars.state.set(GameState.State.playing);

        assertEquals("Archipelago has 4 spawn markers", 4, Vars.spawner.countSpawns());
        assertTrue("Archipelago standard mode attackMode=false", !Vars.state.rules.attackMode);
        assertTrue("NW marker tile exists", Vars.world.tiles.getn(NW_SPAWN_X, NW_SPAWN_Y).overlay() == Blocks.spawn);

        SpawnGroup overlordGroup = null;
        for (SpawnGroup g : Vars.state.rules.spawns) {
            if (g.type == overlord) overlordGroup = g;
        }
        assertTrue("Archipelago contains Overlord group", overlordGroup != null);
        assertEquals("Overlord bound to NW marker pos", Point2.pack(NW_SPAWN_X, NW_SPAWN_Y), overlordGroup.spawn);

        Method countEligible = warnClass.getMethod("countEligibleSpawns", SpawnGroup.class);
        Method dueBossCounts = warnClass.getMethod("dueBossCounts", Seq.class, int.class);
        assertEquals("Overlord eligible spawn count", 1, countEligible.invoke(null, overlordGroup));

        // Wave 18 has Abyssal Archon (begin=12, spacing=5 -> w18), NOT Singularity Overlord (begin=18 -> w19).
        OrderedMap<UnitType, Integer> w1 = (OrderedMap<UnitType, Integer>) dueBossCounts.invoke(null, Vars.state.rules.spawns, 1);
        assertEquals("Archipelago wave 1 quiet", 0, w1.size);
        OrderedMap<UnitType, Integer> w18 = (OrderedMap<UnitType, Integer>) dueBossCounts.invoke(null, Vars.state.rules.spawns, 18);
        assertEquals("Archipelago wave 18 has no Overlord", 0, w18.get(overlord, 0));
        assertEquals("Archipelago wave 18 boss types (Archon only)", 1, w18.size);
        OrderedMap<UnitType, Integer> w19 = (OrderedMap<UnitType, Integer>) dueBossCounts.invoke(null, Vars.state.rules.spawns, 19);
        assertEquals("Archipelago wave 19 boss types", 1, w19.size);
        assertEquals("Archipelago wave 19 Overlord count", 1, w19.get(overlord, 0));

        List<String> alerts = new ArrayList<>();
        Object ctrl = newWarningController(warnClass, sinkIface, alerts);
        Vars.state.wave = 19;
        Vars.logic.runWave();
        warnClass.getMethod("onWaveSpawned", int.class).invoke(ctrl, Vars.state.wave - 1);
        assertEquals("Archipelago wave 19 alert count", 1, alerts.size());
        assertTrue("Archipelago wave 19 alert text: " + alerts.get(0),
            alerts.get(0).contains("Wave 19") && alerts.get(0).contains("Singularity Overlord x1"));

        Seq<Unit> overlords = new Seq<>();
        Groups.unit.each(u -> { if (u.type() == overlord && u.team() == Team.crux) overlords.add(u); });
        assertEquals("Archipelago spawns exactly 1 Overlord at wave 19", 1, overlords.size);
        Unit ol = overlords.get(0);
        assertEquals("Overlord wave shield", 100_000_000f, ol.shield());
        float midX = (Vars.world.width() * Vars.tilesize) / 2f;
        float midY = (Vars.world.height() * Vars.tilesize) / 2f;
        assertTrue("Overlord spawned on NW approach (" + ol.x() + "," + ol.y() + ")", ol.x() < midX && ol.y() > midY);
        System.out.println("ARCHIPELAGO_OVERLORD_OK count=1 pos=(" + ol.x() + "," + ol.y() + ") shield=" + ol.shield());

        // Custom scenario: unbound Overlord group preserves deliberate multi-boss fight across all 4 markers.
        Groups.unit.clear();
        SpawnGroup customMulti = new SpawnGroup(overlord) {{ begin = 0; spacing = 1; unitAmount = 1; spawn = -1; }};
        Vars.state.rules.spawns = Seq.with(customMulti);
        assertEquals("Custom unbound Overlord eligible spawns", 4, countEligible.invoke(null, customMulti));
        Vars.state.wave = 1;
        Vars.logic.runWave();
        int customCount = Groups.unit.count(u -> u.type() == overlord && u.team() == Team.crux);
        assertEquals("Custom multi-boss Overlord count", 4, customCount);
        System.out.println("CUSTOM_MULTIBOSS_OK count=" + customCount);
    }

    @SuppressWarnings("unchecked")
    private static void testBossTrackerLifecycle(
        SectorPreset quantum,
        UnitType warden,
        UnitType archon,
        UnitType dummy,
        UnitType titan,
        UnitType omega,
        Class<?> trackerClass
    ) throws Exception {
        resetFreshWorld();
        Vars.world.loadSector(quantum.sector);
        Vars.state.set(GameState.State.playing);

        Object tracker = trackerClass.getDeclaredConstructor().newInstance();
        Method update = trackerClass.getMethod("update", Team.class);
        Method activeBosses = trackerClass.getMethod("activeBosses");
        Method registerEnc = trackerClass.getMethod("registerEncounterBoss", Unit.class);
        Method maxShield = trackerClass.getMethod("maxObservedShield", Unit.class);
        Method clear = trackerClass.getMethod("clear");

        // Negative cases: 100M HP DPS dummy, 250M HP Titan, 10M HP Omega Prime must NOT trigger boss bar.
        Unit uDummy = dummy.spawn(Team.crux, 100f, 100f);
        Unit uTitan = titan.spawn(Team.crux, 120f, 100f);
        Unit uOmega = omega.spawn(Team.crux, 140f, 100f);
        assertTrue("Dummy has 100M HP", uDummy.maxHealth() == 100_000_000f);
        update.invoke(tracker, Team.sharded);
        assertEquals("High-HP non-bosses ignored", 0, ((Seq<Unit>) activeBosses.invoke(tracker)).size);
        uDummy.remove();
        uTitan.remove();
        uOmega.remove();

        // Simultaneous explicit bosses with shields.
        Unit uWarden = warden.spawn(Team.crux, 200f, 200f);
        uWarden.shield = 2_000_000f;
        Unit uArchon = archon.spawn(Team.crux, 240f, 200f);
        uArchon.shield = 10_000_000f;
        assertTrue("Membership changed on boss spawn", (boolean) update.invoke(tracker, Team.sharded));
        Seq<Unit> active = (Seq<Unit>) activeBosses.invoke(tracker);
        assertEquals("Simultaneous bosses tracked", 2, active.size);
        assertEquals("Sorted highest maxHealth first", archon, active.get(0).type());
        assertEquals("Second boss is Warden", warden, active.get(1).type());
        assertEquals("Archon peak shield tracked", 10_000_000f, maxShield.invoke(tracker, uArchon));
        uArchon.shield = 4_000_000f;
        assertEquals("Peak shield retained after shield damage", 10_000_000f, maxShield.invoke(tracker, uArchon));

        // Explicit encounter registration for a normal UnitType.
        Unit uDagger = UnitTypes.dagger.spawn(Team.crux, 280f, 200f);
        registerEnc.invoke(tracker, uDagger);
        update.invoke(tracker, Team.sharded);
        assertEquals("Encounter-registered dagger tracked", 3, ((Seq<Unit>) activeBosses.invoke(tracker)).size);

        // Team conversion clears boss bar immediately.
        uWarden.team(Team.sharded);
        uDagger.team(Team.derelict);
        update.invoke(tracker, Team.sharded);
        active = (Seq<Unit>) activeBosses.invoke(tracker);
        assertEquals("Converted bosses cleared", 1, active.size);
        assertEquals("Only Archon remains", uArchon, active.get(0));

        // Death clears boss bar immediately.
        uArchon.kill();
        update.invoke(tracker, Team.sharded);
        assertEquals("Dead boss cleared", 0, ((Seq<Unit>) activeBosses.invoke(tracker)).size);

        // World exit / reload clears stale registrations and shield records.
        Unit uWarden2 = warden.spawn(Team.crux, 300f, 300f);
        uWarden2.shield = 5_000_000f;
        registerEnc.invoke(tracker, uWarden2);
        update.invoke(tracker, Team.sharded);
        assertEquals("Pre-reset boss active", 1, ((Seq<Unit>) activeBosses.invoke(tracker)).size);
        uWarden2.shield = 0f;
        assertEquals("Pre-clear peak shield still stored", 5_000_000f, maxShield.invoke(tracker, uWarden2));
        clear.invoke(tracker);
        assertEquals("Post-clear boss list empty", 0, ((Seq<Unit>) activeBosses.invoke(tracker)).size);
        assertEquals("Post-clear shield map reset", 0f, maxShield.invoke(tracker, uWarden2));
        System.out.println("BOSS_TRACKER_OK");
    }

    private static Object newWarningController(Class<?> warnClass, Class<?> sinkIface, List<String> alerts) throws Exception {
        Object ctrl = warnClass.getDeclaredConstructor().newInstance();
        Object proxy = Proxy.newProxyInstance(
            sinkIface.getClassLoader(),
            new Class<?>[]{sinkIface},
            (p, method, mArgs) -> {
                if ("warn".equals(method.getName())) {
                    alerts.add((String) mArgs[0]);
                }
                return null;
            }
        );
        warnClass.getMethod("setSink", sinkIface).invoke(ctrl, proxy);
        return ctrl;
    }

    private static void resetFreshWorld() {
        Vars.logic.reset();
    }

    private static void assertScheduleEquals(String label, Seq<SpawnGroup> expected, Seq<SpawnGroup> actual) {
        assertTrue(label + " actual spawns non-null", actual != null);
        assertEquals(label + " group count", expected.size, actual.size);
        for (int i = 0; i < expected.size; i++) {
            SpawnGroup e = expected.get(i);
            SpawnGroup a = actual.get(i);
            assertEquals(label + "[" + i + "].type", e.type.name, a.type.name);
            assertEquals(label + "[" + i + "].begin", e.begin, a.begin);
            assertEquals(label + "[" + i + "].end", e.end, a.end);
            assertEquals(label + "[" + i + "].spacing", e.spacing, a.spacing);
            assertEquals(label + "[" + i + "].unitAmount", e.unitAmount, a.unitAmount);
            assertEquals(label + "[" + i + "].shields", e.shields, a.shields);
            assertEquals(label + "[" + i + "].spawn", e.spawn, a.spawn);
        }
    }

    private static File extractMapFromJar(File modJar, File dest) throws IOException {
        if (dest.getParentFile() != null) dest.getParentFile().mkdirs();
        try (ZipFile zip = new ZipFile(modJar)) {
            ZipEntry entry = zip.getEntry(MAP_ENTRY);
            if (entry == null) fail("JAR missing " + MAP_ENTRY);
            try (InputStream in = zip.getInputStream(entry); OutputStream out = new FileOutputStream(dest)) {
                in.transferTo(out);
            }
        }
        return dest;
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
