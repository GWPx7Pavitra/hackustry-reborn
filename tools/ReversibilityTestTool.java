import arc.*;
import arc.backend.headless.*;
import arc.files.*;
import arc.struct.*;
import arc.util.*;
import arc.util.serialization.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.ctype.*;
import mindustry.entities.bullet.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.io.*;
import mindustry.mod.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import mindustry.world.*;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.blocks.sandbox.*;
import mindustry.world.blocks.storage.*;
import mindustry.world.blocks.units.*;
import mindustry.world.meta.*;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;

/**
 * Headless Mindustry v160.9 regression test suite for Part 04 — Make cheats reversible across worlds.
 */
public final class ReversibilityTestTool {
    private static final String MOD_ID = "hackustry-reborn";
    private static final String VIS_PREFIX = "hackustry-reborn.block.";

    private ReversibilityTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: ReversibilityTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-reversibility");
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
                    runAllTests(dataDir);
                    System.out.println("REVERSIBILITY_TESTS_OK");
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

    private static void runAllTests(File dataDir) throws Exception {
        Class<?> registryCls = modClass("hackustry.features.FeatureRegistry");
        Class<?> categoryCls = modClass("hackustry.features.FeatureRegistry$Category");
        Class<?> featuresCls = modClass("hackustry.features.HackustryFeatures");
        Class<?> blocksCls = modClass("hackustry.content.HackusatedBlocks");
        Class<?> presetMgrCls = modClass("hackustry.game.WorldRulePresetManager");
        Class<?> presetEnumCls = modClass("hackustry.game.WorldRulePresetManager$Preset");
        Class<?> configIoCls = modClass("hackustry.util.ConfigIO");

        testSavedFalseAndOmegaCoreRuntime(dataDir, registryCls, featuresCls, blocksCls);
        testCategorySeparationAndDisableAllCheats(registryCls, categoryCls, featuresCls, blocksCls);
        testToggleIdempotencyAndRestore(registryCls, featuresCls);
        testRulePresetsSnapshotAndRestore(presetMgrCls, presetEnumCls);
        testCrossTeamWorldResetAndZeroSpeedDelta(registryCls, featuresCls, presetMgrCls, presetEnumCls);
        testConfigIoV2AndLegacyV1(registryCls, configIoCls);
    }

    private static void testSavedFalseAndOmegaCoreRuntime(
        File dataDir, Class<?> registryCls, Class<?> featuresCls, Class<?> blocksCls
    ) throws Exception {
        System.out.println("[TEST] Saved false persistence, per-block ownership, and Omega Core refill/heal runtime...");

        // Duplicate competing per-block entries must no longer exist in FeatureRegistry.
        Method find = registryCls.getMethod("find", String.class);
        assertNull(find.invoke(null, "hackusated-conveyor"), "Duplicate hackusated-conveyor must be removed from FeatureRegistry");
        assertNull(find.invoke(null, "hackusated-walls"), "Duplicate hackusated-walls must be removed from FeatureRegistry");

        // Persist explicit false values plus independent per-block choices.
        Core.settings.put("hackustry-reborn.feature.omega-core-refill", false);
        Core.settings.put("hackustry-reborn.feature.omega-core-aura-heal", false);
        Core.settings.put("hackustry-reborn.feature.cheat-blocks", false);
        Core.settings.put(VIS_PREFIX + "hackusated-conveyor", false);
        Core.settings.put(VIS_PREFIX + "hackusated-wall", true);
        Core.settings.forceSave();

        // Simulate fresh static defaults before client startup applies persisted settings.
        Field refillField = blocksCls.getField("omegaCoreAutoRefill");
        Field healField = blocksCls.getField("omegaCoreAuraHeal");
        Method setMasterVisible = blocksCls.getMethod("setMasterVisible", boolean.class);
        Method isMasterVisible = blocksCls.getMethod("isMasterVisible");
        refillField.setBoolean(null, true);
        healField.setBoolean(null, true);
        setMasterVisible.invoke(null, true);

        // Reload settings from disk, re-register, and apply persisted values.
        Core.settings.load();
        featuresCls.getMethod("registerAll").invoke(null);
        registryCls.getMethod("applyAllPersisted").invoke(null);

        assertTrue(!refillField.getBoolean(null), "omegaCoreAutoRefill must stay false after startup applyAllPersisted");
        assertTrue(!healField.getBoolean(null), "omegaCoreAuraHeal must stay false after startup applyAllPersisted");
        assertTrue(!((Boolean) isMasterVisible.invoke(null)), "masterVisible must stay false after startup applyAllPersisted");
        assertTrue(!Core.settings.getBool(VIS_PREFIX + "hackusated-conveyor", true), "Independent conveyor=false must survive startup");
        assertTrue(Core.settings.getBool(VIS_PREFIX + "hackusated-wall", false), "Independent wall=true must survive startup");

        // Build and save a disposable map with an Omega Core (copper=7) and a damaged copper wall (hp=10).
        Block omegaCore = Vars.content.block("hackustry-reborn-hackusated-core");
        assertNotNull(omegaCore, "hackustry-reborn-hackusated-core missing");

        Vars.logic.reset();
        Vars.world.beginMapLoad();
        Tiles tiles = Vars.world.resize(32, 32);
        for (int x = 0; x < 32; x++) {
            for (int y = 0; y < 32; y++) {
                tiles.set(x, y, new Tile(x, y, Blocks.sand, Blocks.air, Blocks.air));
            }
        }
        Vars.state.rules = new Rules();
        Vars.state.rules.waves = false;
        tiles.getn(10, 10).setBlock(omegaCore, Team.sharded, 0);
        tiles.getn(14, 10).setBlock(Blocks.copperWall, Team.sharded, 0);
        Vars.world.endMapLoad();
        CoreBlock.CoreBuild coreBuild = (CoreBlock.CoreBuild) tiles.getn(10, 10).build;
        Building wallBuild = tiles.getn(14, 10).build;
        assertNotNull(coreBuild, "Omega Core build missing");
        assertNotNull(wallBuild, "Copper wall build missing");
        coreBuild.items.set(Items.copper, 7);
        wallBuild.health(10f);
        Vars.state.set(GameState.State.playing);
        Vars.indexer.notifyHealthChanged(wallBuild);

        Fi saveFile = new Fi(new File(dataDir, "omega-false-test.msav"));
        SaveIO.save(saveFile);

        // Simulate restart & reopening the same save.
        Vars.logic.reset();
        refillField.setBoolean(null, true);
        healField.setBoolean(null, true);
        setMasterVisible.invoke(null, true);
        Core.settings.load();
        featuresCls.getMethod("registerAll").invoke(null);
        registryCls.getMethod("applyAllPersisted").invoke(null);
        SaveIO.load(saveFile);
        Vars.state.set(GameState.State.playing);
        Vars.indexer.notifyHealthChanged(Vars.world.tile(14, 10).build);

        CoreBlock.CoreBuild reloadedCore = (CoreBlock.CoreBuild) Vars.world.tile(10, 10).build;
        Building reloadedWall = Vars.world.tile(14, 10).build;
        assertNotNull(reloadedCore, "Reloaded Omega Core missing");
        assertNotNull(reloadedWall, "Reloaded copper wall missing");
        assertEquals(7, reloadedCore.items.get(Items.copper), "Reloaded copper count before tick");
        float hpBefore = reloadedWall.health();
        assertTrue(hpBefore < reloadedWall.maxHealth(), "Reloaded wall should remain damaged before tick");

        float prevDelta = Time.delta;
        try {
            Time.delta = 35f;
            reloadedCore.updateTile();
            reloadedCore.updateTile();
            assertEquals(7, reloadedCore.items.get(Items.copper), "Disabled auto-refill must NOT refill Omega Core");
            assertEquals(hpBefore, reloadedWall.health(), 0.01f, "Disabled aura-heal must NOT heal nearby damaged wall");

            // Now explicitly enable refill & heal and verify they DO act on tick.
            Method setEnabled = registryCls.getMethod("setEnabled", String.class, boolean.class);
            setEnabled.invoke(null, "omega-core-refill", true);
            setEnabled.invoke(null, "omega-core-aura-heal", true);
            reloadedCore.updateTile();
            assertEquals(reloadedCore.storageCapacity, reloadedCore.items.get(Items.copper), "Enabled auto-refill should fill copper");
            assertEquals(reloadedWall.maxHealth(), reloadedWall.health(), 0.01f, "Enabled aura-heal should heal nearby damaged wall");

            // Re-enabling master visibility must preserve independent per-block choices.
            setEnabled.invoke(null, "cheat-blocks", true);
            Block conv = Vars.content.block("hackustry-reborn-hackusated-conveyor");
            Block wall = Vars.content.block("hackustry-reborn-hackusated-wall");
            assertEquals(BuildVisibility.hidden, conv.buildVisibility, "Conveyor must stay hidden when master turns back on");
            assertEquals(BuildVisibility.shown, wall.buildVisibility, "Wall must be shown when master turns back on");

            // Turn refill/heal/master back off cleanly for subsequent tests.
            setEnabled.invoke(null, "omega-core-refill", false);
            setEnabled.invoke(null, "omega-core-aura-heal", false);
            setEnabled.invoke(null, "cheat-blocks", false);
        } finally {
            Time.delta = prevDelta;
        }
        Vars.logic.reset();
        System.out.println("[OK] Saved false persistence, per-block ownership, and Omega Core runtime passed.");
    }

    private static void testCategorySeparationAndDisableAllCheats(
        Class<?> registryCls, Class<?> categoryCls, Class<?> featuresCls, Class<?> blocksCls
    ) throws Exception {
        System.out.println("[TEST] Category separation and disableAllCheats() safety...");
        Method setEnabled = registryCls.getMethod("setEnabled", String.class, boolean.class);
        Method isEnabled = registryCls.getMethod("isEnabled", String.class);
        Method disableAllCheats = registryCls.getMethod("disableAllCheats");
        Method disableAll = registryCls.getMethod("disableAll");
        Method activeCount = registryCls.getMethod("activeCount");
        Method all = registryCls.getMethod("all");

        // Set policy + interface + UI prefs FIRST, snapshot alwaysUnlocked before enabling cheats.
        setEnabled.invoke(null, "progression-mode", true);
        setEnabled.invoke(null, "title-bar", true);
        setEnabled.invoke(null, "extended-zoom", true);
        Core.settings.put("hackustry-reborn.hud-button", true);
        Core.settings.put("hackustry-reborn.time-hud", false);
        Core.settings.put(VIS_PREFIX + "hackusated-conveyor", false);

        ObjectMap<UnlockableContent, Boolean> unlockedBefore = snapshotAlwaysUnlocked();
        int lockedCount = 0;
        for (ObjectMap.Entry<UnlockableContent, Boolean> e : unlockedBefore) {
            if (!e.value) lockedCount++;
        }
        assertTrue(lockedCount > 0, "Expected progression-mode=true to keep some Hackustry content locked");

        setEnabled.invoke(null, "reconstructors", true);
        setEnabled.invoke(null, "power-sources", true);
        setEnabled.invoke(null, "cursed-mode", true);
        setEnabled.invoke(null, "op-turrets", true);
        setEnabled.invoke(null, "launch-anywhere", true);
        setEnabled.invoke(null, "omega-core-refill", true);
        setEnabled.invoke(null, "omega-core-aura-heal", true);
        setEnabled.invoke(null, "fast-build", true);
        setEnabled.invoke(null, "god-mode", true);

        int disabled = (Integer) disableAllCheats.invoke(null);
        assertTrue(disabled >= 9, "Expected disableAllCheats to disable at least 9 cheats, got " + disabled);
        assertEquals(0, activeCount.invoke(null), "activeCount() must be 0 after disableAllCheats()");

        // Verify policy, interface prefs, and per-block choices are untouched.
        assertTrue((Boolean) isEnabled.invoke(null, "progression-mode"), "disableAllCheats must NOT disable progression-mode");
        assertTrue((Boolean) isEnabled.invoke(null, "title-bar"), "disableAllCheats must NOT disable title-bar");
        assertTrue((Boolean) isEnabled.invoke(null, "extended-zoom"), "disableAllCheats must NOT disable extended-zoom");
        assertTrue(Core.settings.getBool("hackustry-reborn.hud-button", false), "hud-button pref must remain true");
        assertTrue(!Core.settings.getBool("hackustry-reborn.time-hud", true), "time-hud pref must remain false");
        assertTrue(!Core.settings.getBool(VIS_PREFIX + "hackusated-conveyor", true), "Per-block conveyor=false must remain intact");

        // Verify NO research / alwaysUnlocked flags were unlocked.
        ObjectMap<UnlockableContent, Boolean> unlockedAfter = snapshotAlwaysUnlocked();
        for (ObjectMap.Entry<UnlockableContent, Boolean> e : unlockedBefore) {
            Boolean after = unlockedAfter.get(e.key);
            assertEquals(e.value, after, "alwaysUnlocked mutated for " + e.key.name + " by disableAllCheats()");
        }

        // Also confirm legacy disableAll() delegates safely to disableAllCheats().
        setEnabled.invoke(null, "power-sources", true);
        disableAll.invoke(null);
        assertTrue(!(Boolean) isEnabled.invoke(null, "power-sources"), "disableAll() should turn off cheats");
        assertTrue((Boolean) isEnabled.invoke(null, "progression-mode"), "disableAll() must NOT turn off progression-mode");
        assertTrue((Boolean) isEnabled.invoke(null, "extended-zoom"), "disableAll() must NOT turn off extended-zoom");

        // Verify enum categories exist and cover every feature properly.
        Object policyCat = Enum.valueOf((Class<Enum>) categoryCls, "POLICY");
        Object ifaceCat = Enum.valueOf((Class<Enum>) categoryCls, "INTERFACE");
        Object cheatCat = Enum.valueOf((Class<Enum>) categoryCls, "CHEAT");
        int policySeen = 0, ifaceSeen = 0, cheatSeen = 0;
        for (Object f : (Seq<?>) all.invoke(null)) {
            Object cat = f.getClass().getField("category").get(f);
            if (cat == policyCat) policySeen++;
            else if (cat == ifaceCat) ifaceSeen++;
            else if (cat == cheatCat) cheatSeen++;
        }
        assertEquals(1, policySeen, "Expected 1 POLICY feature");
        assertEquals(2, ifaceSeen, "Expected 2 INTERFACE features");
        assertTrue(cheatSeen >= 10, "Expected >=10 CHEAT features, got " + cheatSeen);
        System.out.println("[OK] Category separation and disableAllCheats() safety passed.");
    }

    private static void testToggleIdempotencyAndRestore(Class<?> registryCls, Class<?> featuresCls) throws Exception {
        System.out.println("[TEST] Toggle idempotency (double-apply) and exact snapshot restore...");
        Method find = registryCls.getMethod("find", String.class);
        Method setEnabled = registryCls.getMethod("setEnabled", String.class, boolean.class);

        ItemTurret duo = (ItemTurret) Blocks.duo;
        ItemTurret salvo = (ItemTurret) Blocks.salvo;
        ItemTurret scorch = (ItemTurret) Blocks.scorch;
        Turret meltdown = (Turret) Blocks.meltdown;
        PowerSource ps = (PowerSource) Blocks.powerSource;
        Reconstructor additive = (Reconstructor) Blocks.additiveReconstructor;

        float origDuoRange = duo.range;
        float origSalvoRange = salvo.range;
        float origScorchRange = scorch.range;
        float origMeltdownRange = meltdown.range;
        String origScorchName = scorch.localizedName;
        String origRippleName = Blocks.ripple.localizedName;
        String origLancerName = Blocks.lancer.localizedName;
        String origMeltdownName = Blocks.meltdown.localizedName;
        String origForeshadowName = Blocks.foreshadow.localizedName;
        ObjectMap<BulletType, Float> origLifetimes = snapshotAmmoLifetimes(duo, salvo, scorch);
        float origPowerProd = ps.powerProduction;
        float origReconTime = additive.constructTime;
        int origReconConsumers = additive.consumers.length;
        int origThoriumWallLargeSize = Blocks.thoriumWallLarge.size;
        boolean origDebugSelect = PlanetDialog.debugSelect;
        ObjectMap<SectorPreset, Boolean> origSectorUnlocks = new ObjectMap<>();
        Vars.content.sectors().each(sp -> origSectorUnlocks.put(sp, sp.alwaysUnlocked));

        // Double-invoke handlers directly (bypassing any UI state guard) to prove strict idempotency.
        String[] idempotentIds = {"op-turrets", "cursed-mode", "reconstructors", "power-sources", "launch-anywhere", "progression-mode"};
        for (String id : idempotentIds) {
            Object feat = find.invoke(null, id);
            Object handler = feat.getClass().getField("handler").get(feat);
            Method get = handler.getClass().getMethod("get", boolean.class);
            get.setAccessible(true);

            get.invoke(handler, true);
            if ("op-turrets".equals(id)) {
                float r1Duo = duo.range;
                float r1Salvo = salvo.range;
                float r1Scorch = scorch.range;
                float r1Meltdown = meltdown.range;
                ObjectMap<BulletType, Float> life1 = snapshotAmmoLifetimes(duo, salvo, scorch);

                // Second apply must yield the exact same values!
                get.invoke(handler, true);
                assertEquals(r1Duo, duo.range, 0.001f, "duo.range compounded on 2nd OP Turrets apply");
                assertEquals(r1Salvo, salvo.range, 0.001f, "salvo.range compounded on 2nd OP Turrets apply");
                assertEquals(r1Scorch, scorch.range, 0.001f, "scorch.range compounded on 2nd OP Turrets apply");
                assertEquals(r1Meltdown, meltdown.range, 0.001f, "meltdown.range compounded on 2nd OP Turrets apply");
                for (ObjectMap.Entry<BulletType, Float> e : life1) {
                    assertEquals(e.value, e.key.lifetime, 0.001f, "BulletType.lifetime compounded on 2nd OP Turrets apply");
                }
            } else if ("cursed-mode".equals(id)) {
                int s1 = Blocks.thoriumWallLarge.size;
                get.invoke(handler, true);
                assertEquals(s1, Blocks.thoriumWallLarge.size, "cursed-mode size compounded on 2nd apply");
            } else if ("reconstructors".equals(id)) {
                float t1 = additive.constructTime;
                get.invoke(handler, true);
                assertEquals(t1, additive.constructTime, 0.001f, "reconstructor constructTime changed on 2nd apply");
            } else if ("power-sources".equals(id)) {
                float p1 = ps.powerProduction;
                get.invoke(handler, true);
                assertEquals(p1, ps.powerProduction, 0.001f, "powerSource production changed on 2nd apply");
            } else {
                get.invoke(handler, true);
            }
        }

        // Now turn all back off (except progression-mode stays true).
        setEnabled.invoke(null, "op-turrets", false);
        setEnabled.invoke(null, "cursed-mode", false);
        setEnabled.invoke(null, "reconstructors", false);
        setEnabled.invoke(null, "power-sources", false);
        setEnabled.invoke(null, "launch-anywhere", false);

        assertEquals(origDuoRange, duo.range, 0.001f, "duo.range not restored");
        assertEquals(origSalvoRange, salvo.range, 0.001f, "salvo.range not restored");
        assertEquals(origScorchRange, scorch.range, 0.001f, "scorch.range not restored");
        assertEquals(origMeltdownRange, meltdown.range, 0.001f, "meltdown.range not restored");
        assertEquals(origScorchName, scorch.localizedName, "scorch localizedName not restored");
        assertEquals(origRippleName, Blocks.ripple.localizedName, "ripple localizedName not restored");
        assertEquals(origLancerName, Blocks.lancer.localizedName, "lancer localizedName not restored");
        assertEquals(origMeltdownName, Blocks.meltdown.localizedName, "meltdown localizedName not restored");
        assertEquals(origForeshadowName, Blocks.foreshadow.localizedName, "foreshadow localizedName not restored");
        for (ObjectMap.Entry<BulletType, Float> e : origLifetimes) {
            assertEquals(e.value, e.key.lifetime, 0.001f, "BulletType.lifetime not restored");
        }
        assertEquals(origPowerProd, ps.powerProduction, 0.001f, "powerSource.powerProduction not restored");
        assertEquals(origReconTime, additive.constructTime, 0.001f, "reconstructor.constructTime not restored");
        assertEquals(origReconConsumers, additive.consumers.length, "reconstructor.consumers not restored");
        assertEquals(origThoriumWallLargeSize, Blocks.thoriumWallLarge.size, "thoriumWallLarge.size not restored");
        assertEquals(origDebugSelect, PlanetDialog.debugSelect, "PlanetDialog.debugSelect not restored");
        for (ObjectMap.Entry<SectorPreset, Boolean> e : origSectorUnlocks) {
            assertEquals(e.value, e.key.alwaysUnlocked, "SectorPreset.alwaysUnlocked not restored for " + e.key.name);
        }
        System.out.println("[OK] Toggle idempotency and exact snapshot restore passed.");
    }

    private static void testRulePresetsSnapshotAndRestore(Class<?> presetMgrCls, Class<?> presetEnumCls) throws Exception {
        System.out.println("[TEST] WorldRulePresetManager Boss Rush -> Ultra Fast -> Sandbox God -> Restore Original...");
        Method applyPreset = presetMgrCls.getMethod("applyPreset", Rules.class, presetEnumCls);
        Method restoreOriginal = presetMgrCls.getMethod("restoreOriginal", Rules.class);
        Method hasSnapshot = presetMgrCls.getMethod("hasSnapshot", Rules.class);
        Method markTeam = presetMgrCls.getMethod("markTeamMultipliersTouched", Rules.class);

        Object factoryDefaults = Enum.valueOf((Class<Enum>) presetEnumCls, "FACTORY_DEFAULTS");
        Object sandboxGod = Enum.valueOf((Class<Enum>) presetEnumCls, "SANDBOX_GOD");
        Object bossRush = Enum.valueOf((Class<Enum>) presetEnumCls, "BOSS_RUSH");
        Object ultraFast = Enum.valueOf((Class<Enum>) presetEnumCls, "ULTRA_FAST");

        Rules rules = new Rules();
        rules.waves = true;
        rules.waveTimer = false;
        rules.waveSpacing = 3600f;
        SpawnGroup origGroup = new SpawnGroup(UnitTypes.crawler);
        origGroup.begin = 1;
        origGroup.end = 5;
        origGroup.unitAmount = 3;
        rules.spawns = Seq.with(origGroup);
        rules.buildSpeedMultiplier = 2.5f;
        rules.unitBuildSpeedMultiplier = 1.4f;
        rules.unitMineSpeedMultiplier = 1.75f;
        rules.solarMultiplier = 3.0f;
        rules.unitDamageMultiplier = 0.8f;
        rules.unitHealthMultiplier = 1.25f;
        rules.blockHealthMultiplier = 1.6f;
        rules.infiniteResources = false;
        rules.instantBuild = false;
        rules.disableUnitCap = false;
        rules.teams.get(Team.crux).buildSpeedMultiplier = 0.7f;
        rules.teams.get(Team.crux).unitMineSpeedMultiplier = 0.6f;
        rules.fire = true;
        rules.winWave = 17;

        assertTrue(!(Boolean) hasSnapshot.invoke(null, rules), "No snapshot before first preset");
        assertTrue(!(Boolean) restoreOriginal.invoke(null, rules), "restoreOriginal returns false without snapshot");

        // Apply Boss Rush -> Ultra Fast -> Sandbox God and touch team multipliers.
        applyPreset.invoke(null, rules, bossRush);
        assertTrue((Boolean) hasSnapshot.invoke(null, rules), "Snapshot should exist after first preset");
        assertEquals(600f, rules.waveSpacing, 0.01f, "Boss Rush waveSpacing");
        assertTrue(rules.spawns.size > 1, "Boss Rush should replace spawns");

        applyPreset.invoke(null, rules, ultraFast);
        assertEquals(50f, rules.buildSpeedMultiplier, 0.01f, "Ultra Fast buildSpeedMultiplier");
        assertEquals(20f, rules.solarMultiplier, 0.01f, "Ultra Fast solarMultiplier");

        applyPreset.invoke(null, rules, sandboxGod);
        assertTrue(rules.infiniteResources && rules.instantBuild && rules.disableUnitCap, "Sandbox God flags");
        assertEquals(20f, rules.buildSpeedMultiplier, 0.01f, "Sandbox God buildSpeedMultiplier");

        markTeam.invoke(null, rules);
        rules.teams.get(Team.crux).buildSpeedMultiplier = 9f;
        rules.teams.get(Team.crux).unitMineSpeedMultiplier = 8f;

        // Make unrelated manual edits — Restore Original must NOT clobber these!
        rules.fire = false;
        rules.winWave = 42;
        // Also verify deep-copy of spawns: mutate original group reference after snapshot was taken.
        origGroup.unitAmount = 99;

        assertTrue((Boolean) restoreOriginal.invoke(null, rules), "restoreOriginal should return true");
        assertTrue(!(Boolean) hasSnapshot.invoke(null, rules), "Snapshot cleared after restoreOriginal");
        assertEquals(true, rules.waves, "waves restored");
        assertEquals(false, rules.waveTimer, "waveTimer restored");
        assertEquals(3600f, rules.waveSpacing, 0.01f, "waveSpacing restored");
        assertEquals(1, rules.spawns.size, "spawns size restored");
        assertEquals(UnitTypes.crawler, rules.spawns.first().type, "spawns type restored");
        assertEquals(3, rules.spawns.first().unitAmount, "spawns deep-copy unitAmount restored");
        assertEquals(2.5f, rules.buildSpeedMultiplier, 0.001f, "buildSpeedMultiplier restored");
        assertEquals(1.4f, rules.unitBuildSpeedMultiplier, 0.001f, "unitBuildSpeedMultiplier restored");
        assertEquals(1.75f, rules.unitMineSpeedMultiplier, 0.001f, "unitMineSpeedMultiplier restored");
        assertEquals(3.0f, rules.solarMultiplier, 0.001f, "solarMultiplier restored");
        assertEquals(0.8f, rules.unitDamageMultiplier, 0.001f, "unitDamageMultiplier restored");
        assertEquals(1.25f, rules.unitHealthMultiplier, 0.001f, "unitHealthMultiplier restored");
        assertEquals(1.6f, rules.blockHealthMultiplier, 0.001f, "blockHealthMultiplier unchanged/restored");
        assertEquals(false, rules.infiniteResources, "infiniteResources restored");
        assertEquals(false, rules.instantBuild, "instantBuild restored");
        assertEquals(false, rules.disableUnitCap, "disableUnitCap restored");
        assertEquals(0.7f, rules.teams.get(Team.crux).buildSpeedMultiplier, 0.001f, "crux buildSpeedMultiplier restored");
        assertEquals(0.6f, rules.teams.get(Team.crux).unitMineSpeedMultiplier, 0.001f, "crux unitMineSpeedMultiplier restored");
        assertEquals(false, rules.fire, "Unrelated edit rules.fire must NOT be clobbered");
        assertEquals(42, rules.winWave, "Unrelated edit rules.winWave must NOT be clobbered");

        // Distinguish Factory Defaults from Restore Original.
        applyPreset.invoke(null, rules, factoryDefaults);
        assertEquals(1f, rules.buildSpeedMultiplier, 0.001f, "Factory Defaults sets buildSpeedMultiplier=1");
        assertEquals(1f, rules.solarMultiplier, 0.001f, "Factory Defaults sets solarMultiplier=1");
        assertEquals(1f, rules.blockHealthMultiplier, 0.001f, "Factory Defaults sets blockHealthMultiplier=1");
        assertTrue((Boolean) restoreOriginal.invoke(null, rules), "Restore Original after Factory Defaults succeeds");
        assertEquals(2.5f, rules.buildSpeedMultiplier, 0.001f, "Restore Original recovers nondefault buildSpeedMultiplier");
        assertEquals(3.0f, rules.solarMultiplier, 0.001f, "Restore Original recovers nondefault solarMultiplier");
        assertEquals(1.6f, rules.blockHealthMultiplier, 0.001f, "Restore Original recovers nondefault blockHealthMultiplier");
        System.out.println("[OK] WorldRulePresetManager snapshot & restore passed.");
    }

    private static void testCrossTeamWorldResetAndZeroSpeedDelta(
        Class<?> registryCls, Class<?> featuresCls, Class<?> presetMgrCls, Class<?> presetEnumCls
    ) throws Exception {
        System.out.println("[TEST] Cross-team fast-build isolation, world exit reset, and 0x dialog freeze...");
        Method computeDelta = featuresCls.getMethod("computeGameDelta", float.class, boolean.class, boolean.class, boolean.class, float.class);
        Method onWorldReset = featuresCls.getMethod("onWorldReset");
        Method applyFastBuild = featuresCls.getMethod("applyFastBuild", Team.class, Rules.class);
        Method setEnabled = registryCls.getMethod("setEnabled", String.class, boolean.class);
        Field timeSpeed = featuresCls.getField("timeSpeed");

        // 0x delta semantics: frozen battle stays strictly 0x even when a dialog opens; menus stay 1x.
        assertEquals(0f, (Float) computeDelta.invoke(null, 1f, true, false, false, 0f), 0.0001f, "0x playing must be 0");
        assertEquals(0f, (Float) computeDelta.invoke(null, 1f, true, false, true, 0f), 0.0001f, "0x playing with dialog open must STAY 0");
        assertEquals(1f, (Float) computeDelta.invoke(null, 1f, false, false, true, 0f), 0.0001f, "Menu must stay usable at 1x");
        assertEquals(1f, (Float) computeDelta.invoke(null, 1f, true, true, false, 0f), 0.0001f, "Multiplayer must ignore speed override");
        assertEquals(4f, (Float) computeDelta.invoke(null, 1f, true, false, false, 4f), 0.0001f, "4x speed scales playing delta");

        // World exit resets timeSpeed to 1x and clears preset snapshot.
        Rules rulesA = new Rules();
        rulesA.teams.get(Team.sharded).buildSpeedMultiplier = 2.0f;
        rulesA.teams.get(Team.sharded).unitMineSpeedMultiplier = 1.5f;
        rulesA.teams.get(Team.crux).buildSpeedMultiplier = 0.8f;
        rulesA.teams.get(Team.crux).unitMineSpeedMultiplier = 0.9f;

        Object sandboxGod = Enum.valueOf((Class<Enum>) presetEnumCls, "SANDBOX_GOD");
        presetMgrCls.getMethod("applyPreset", Rules.class, presetEnumCls).invoke(null, rulesA, sandboxGod);
        timeSpeed.setFloat(null, 0f);
        onWorldReset.invoke(null);
        assertEquals(1f, timeSpeed.getFloat(null), 0.0001f, "onWorldReset must reset timeSpeed to 1x");
        assertTrue(!(Boolean) presetMgrCls.getMethod("hasSnapshot", Rules.class).invoke(null, rulesA),
            "onWorldReset must clear WorldRulePresetManager snapshot");

        // Cross-team & cross-world fast-build isolation.
        setEnabled.invoke(null, "fast-build", true);
        applyFastBuild.invoke(null, Team.sharded, rulesA);
        assertEquals(10f, rulesA.teams.get(Team.sharded).buildSpeedMultiplier, 0.001f, "World A sharded build boosted");
        assertEquals(10f, rulesA.teams.get(Team.sharded).unitMineSpeedMultiplier, 0.001f, "World A sharded mine boosted");
        assertEquals(0.8f, rulesA.teams.get(Team.crux).buildSpeedMultiplier, 0.001f, "World A crux unaffected yet");

        // Switch team to crux inside World A: sharded must restore, crux must boost.
        applyFastBuild.invoke(null, Team.crux, rulesA);
        assertEquals(2.0f, rulesA.teams.get(Team.sharded).buildSpeedMultiplier, 0.001f, "World A sharded build restored on team switch");
        assertEquals(1.5f, rulesA.teams.get(Team.sharded).unitMineSpeedMultiplier, 0.001f, "World A sharded mine restored on team switch");
        assertEquals(10f, rulesA.teams.get(Team.crux).buildSpeedMultiplier, 0.001f, "World A crux build boosted");

        // Exit World A and enter World B while fast-build stays enabled.
        onWorldReset.invoke(null);
        Rules rulesB = new Rules();
        rulesB.teams.get(Team.sharded).buildSpeedMultiplier = 1.0f;
        rulesB.teams.get(Team.sharded).unitMineSpeedMultiplier = 1.0f;
        rulesB.teams.get(Team.crux).buildSpeedMultiplier = 1.2f;
        rulesB.teams.get(Team.crux).unitMineSpeedMultiplier = 1.3f;

        applyFastBuild.invoke(null, Team.sharded, rulesB);
        assertEquals(10f, rulesB.teams.get(Team.sharded).buildSpeedMultiplier, 0.001f, "World B sharded boosted");
        assertEquals(1.2f, rulesB.teams.get(Team.crux).buildSpeedMultiplier, 0.001f, "World B crux untouched (no World A leak)");
        assertEquals(10f, rulesA.teams.get(Team.crux).buildSpeedMultiplier, 0.001f, "World A crux NOT overwritten by World B");

        Vars.state.rules = rulesB;
        setEnabled.invoke(null, "fast-build", false);
        assertEquals(1.0f, rulesB.teams.get(Team.sharded).buildSpeedMultiplier, 0.001f, "World B sharded restored when fast-build disabled");
        assertEquals(1.0f, rulesB.teams.get(Team.sharded).unitMineSpeedMultiplier, 0.001f, "World B sharded mine restored when fast-build disabled");
        onWorldReset.invoke(null);
        System.out.println("[OK] Cross-team isolation, world exit reset, and 0x delta freeze passed.");
    }

    private static void testConfigIoV2AndLegacyV1(Class<?> registryCls, Class<?> configIoCls) throws Exception {
        System.out.println("[TEST] ConfigIO v2 export/import and legacy v1 retired-key skipping...");
        Method setEnabled = registryCls.getMethod("setEnabled", String.class, boolean.class);
        Method isEnabled = registryCls.getMethod("isEnabled", String.class);
        Method exportJson = configIoCls.getMethod("exportJson", boolean.class);
        Method importJson = configIoCls.getMethod("importJson", String.class, boolean.class);

        setEnabled.invoke(null, "progression-mode", true);
        setEnabled.invoke(null, "op-turrets", false);
        setEnabled.invoke(null, "title-bar", false);
        Core.settings.put("hackustry-reborn.hud-button", false);
        Core.settings.put("hackustry-reborn.time-hud", true);
        Core.settings.put(VIS_PREFIX + "hackusated-conveyor", false);

        String exported = (String) exportJson.invoke(null, false);
        Jval parsed = Jval.read(exported);
        assertEquals(2, parsed.getInt("version", 0), "Expected ConfigIO version 2");
        assertTrue(parsed.has("policy") && parsed.has("cheats") && parsed.has("interface"), "Expected policy/cheats/interface sections");
        assertTrue(!parsed.has("features"), "v2 export must not emit flat legacy features map");

        // Mutate and re-import v2.
        setEnabled.invoke(null, "progression-mode", false);
        setEnabled.invoke(null, "op-turrets", true);
        setEnabled.invoke(null, "title-bar", true);
        Object v2Res = importJson.invoke(null, exported, false);
        assertTrue((Boolean) isEnabled.invoke(null, "progression-mode"), "v2 import restored progression-mode");
        assertTrue(!(Boolean) isEnabled.invoke(null, "op-turrets"), "v2 import restored op-turrets=false");
        assertTrue(!(Boolean) isEnabled.invoke(null, "title-bar"), "v2 import restored title-bar=false");
        assertTrue(v2Res.getClass().getField("applied").getInt(v2Res) >= 3, "v2 import should report applied updates");

        // Import legacy v1 JSON containing retired duplicate per-block keys.
        String legacyV1 = """
            {
              "format": "hackustry-reborn",
              "version": 1,
              "features": {
                "hackusated-conveyor": true,
                "hackusated-walls": false,
                "op-turrets": true
              }
            }
            """;
        Object v1Res = importJson.invoke(null, legacyV1, false);
        assertEquals(2, v1Res.getClass().getField("skipped").getInt(v1Res), "Legacy duplicate keys must be skipped");
        assertEquals(1, v1Res.getClass().getField("applied").getInt(v1Res), "Valid legacy cheat key should still apply");
        assertTrue((Boolean) isEnabled.invoke(null, "op-turrets"), "Legacy import enabled op-turrets");
        assertTrue(!Core.settings.getBool(VIS_PREFIX + "hackusated-conveyor", true),
            "Legacy import must NOT overwrite independent VIS_PREFIX conveyor choice");
        setEnabled.invoke(null, "op-turrets", false);
        System.out.println("[OK] ConfigIO v2 and legacy v1 tests passed.");
    }

    private static ObjectMap<UnlockableContent, Boolean> snapshotAlwaysUnlocked() {
        ObjectMap<UnlockableContent, Boolean> map = new ObjectMap<>();
        Vars.content.each(c -> {
            if (c instanceof UnlockableContent u && u.minfo != null && u.minfo.mod != null && MOD_ID.equals(u.minfo.mod.name)) {
                map.put(u, u.alwaysUnlocked);
            }
        });
        return map;
    }

    private static ObjectMap<BulletType, Float> snapshotAmmoLifetimes(ItemTurret... turrets) {
        ObjectMap<BulletType, Float> map = new ObjectMap<>();
        for (ItemTurret it : turrets) {
            if (it.ammoTypes == null) continue;
            for (ObjectMap.Entry<Item, BulletType> e : it.ammoTypes) {
                if (e.value != null && !map.containsKey(e.value)) {
                    map.put(e.value, e.value.lifetime);
                }
            }
        }
        return map;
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

    private static void assertNull(Object obj, String msg) {
        if (obj != null) fail(msg + " (got " + obj + ")");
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
        throw new AssertionError("REVERSIBILITY_TEST_FAILED: " + msg);
    }
}
