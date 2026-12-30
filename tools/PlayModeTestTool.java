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
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.blocks.environment.*;
import mindustry.world.blocks.production.*;
import mindustry.world.blocks.storage.*;
import mindustry.world.meta.*;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;

/**
 * Headless Mindustry v160.9 regression test suite for Part 06 —
 * Separate Campaign, Assisted, Unrestricted, and Legacy play modes.
 */
public final class PlayModeTestTool {
    private static final String MOD_ID = "hackustry-reborn";

    private PlayModeTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: PlayModeTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-play-modes");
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
                    System.out.println("PLAY_MODE_TESTS_OK");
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
        Class<?> policyCls = modClass("hackustry.game.PlayModePolicy");
        Class<?> modeCls = modClass("hackustry.game.PlayModePolicy$Mode");
        Class<?> assistCls = modClass("hackustry.game.PlayModePolicy$Assist");
        Class<?> actionCls = modClass("hackustry.game.PlayModePolicy$Action");
        Class<?> registryCls = modClass("hackustry.features.FeatureRegistry");
        Class<?> featuresCls = modClass("hackustry.features.HackustryFeatures");

        // Ensure features are registered for gating tests.
        featuresCls.getMethod("registerAll").invoke(null);

        testCampaignModeDefenseAndLoss(policyCls, modeCls, actionCls, registryCls, featuresCls);
        testAssistedModeAndSaveSummary(dataDir, policyCls, modeCls, assistCls, actionCls);
        testUnrestrictedPreservesPowersAndSeparateResearch(policyCls, modeCls, actionCls, featuresCls);
        testLegacyCompatibilityAndBackedUpConversion(dataDir, policyCls, modeCls);
        testUnrelatedPlanetAndHostAuthorization(policyCls, modeCls, assistCls, actionCls);
    }

    private static void testCampaignModeDefenseAndLoss(
        Class<?> policyCls, Class<?> modeCls, Class<?> actionCls, Class<?> registryCls, Class<?> featuresCls
    ) throws Exception {
        System.out.println("[TEST] Campaign mode gating, starter gun/drill, wave-1 defense, and real loss/retry...");
        Planet hackusis = Vars.content.planet("hackustry-reborn-hackusis-prime");
        SectorPreset qlPreset = null;
        for (SectorPreset sp : Vars.content.sectors()) {
            if ("hackustry-reborn-quantum-landing".equals(sp.name)) qlPreset = sp;
        }
        assertNotNull(hackusis, "hackusis-prime missing");
        assertNotNull(qlPreset, "quantum-landing preset missing");

        resetWorld(40, 40);
        Rules r = new Rules();
        r.sector = qlPreset.sector;
        qlPreset.rules.get(r);
        Vars.state.rules = r;
        Vars.state.set(GameState.State.playing);

        Method onWorldLoaded = policyCls.getMethod("onWorldLoaded", Rules.class);
        Method currentMode = policyCls.getMethod("currentMode");
        Method isAllowed = policyCls.getMethod("isAllowed", actionCls);
        Object campaign = Enum.valueOf((Class<Enum>) modeCls, "CAMPAIGN");
        Object clientHud = Enum.valueOf((Class<Enum>) actionCls, "CLIENT_HUD_PREFS");

        onWorldLoaded.invoke(null, r);
        assertEquals(campaign, currentMode.invoke(null), "Fresh Hackusis sector must default to CAMPAIGN");
        assertEquals("campaign", r.tags.get("hackustry.playMode"), "rules.tags records campaign mode");

        // Every cheat/bypass action except CLIENT_HUD_PREFS must be denied.
        for (Object act : actionCls.getEnumConstants()) {
            boolean allowed = (Boolean) isAllowed.invoke(null, act);
            if (act == clientHud) assertTrue(allowed, "CLIENT_HUD_PREFS must stay allowed in CAMPAIGN");
            else assertTrue(!allowed, act + " must be DENIED in CAMPAIGN");
        }

        // FeatureRegistry refuses enabling cheats in CAMPAIGN.
        registryCls.getMethod("setEnabled", String.class, boolean.class).invoke(null, "op-turrets", true);
        assertTrue(!(Boolean) registryCls.getMethod("isEnabled", String.class).invoke(null, "op-turrets"),
            "op-turrets must stay disabled when toggled in CAMPAIGN");

        // Time Control locked to 1x in CAMPAIGN.
        float delta = (Float) featuresCls.getMethod("computeGameDelta", float.class, boolean.class, boolean.class, boolean.class, float.class)
            .invoke(null, 1f, true, false, false, 8f);
        assertEquals(1f, delta, 0.001f, "Time Control must stay 1x in CAMPAIGN");

        // Starter loadout covers affordable Hackium Blaster + Hackium Drill.
        ItemTurret blaster = (ItemTurret) Vars.content.block("hackustry-reborn-hackium-blaster");
        Drill starterDrill = (Drill) Vars.content.block("hackustry-reborn-hackium-drill");
        CoreBlock miniCore = (CoreBlock) Vars.content.block("hackustry-reborn-mini-core");
        Item hackium = Vars.content.item("hackustry-reborn-hackium");
        OreBlock oreHackium = (OreBlock) Vars.content.block("hackustry-reborn-ore-hackium");
        assertNotNull(blaster, "hackium-blaster missing");
        assertNotNull(starterDrill, "hackium-drill missing");
        assertTrue(blaster.alwaysUnlocked && starterDrill.alwaysUnlocked, "Starter gun and drill must be unlocked in Campaign");
        assertEquals(BuildVisibility.shown, blaster.buildVisibility, "hackium-blaster shown in Campaign");
        assertEquals(BuildVisibility.shown, starterDrill.buildVisibility, "hackium-drill shown in Campaign");
        assertTrue(blaster.requirements.length > 0 && blaster.buildCostMultiplier >= 1f, "hackium-blaster has finite Campaign cost");
        assertTrue(starterDrill.requirements.length > 0 && starterDrill.buildCostMultiplier >= 1f, "hackium-drill has finite Campaign cost");
        assertTrue(starterDrill.tier >= oreHackium.itemDrop.hardness, "hackium-drill must mine starter Hackium ore");
        assertTrue(canAfford(r.loadout, blaster.requirements, starterDrill.requirements),
            "Quantum Landing starter loadout must afford both Hackium Blaster and Hackium Drill");

        // Verify wave 1 enemies (3x Dagger = 420 HP) can be defeated cleanly by 1 Hackium Blaster (copper ammo).
        int w1Daggers = 0;
        for (SpawnGroup g : r.spawns) {
            if (g.type == UnitTypes.dagger) w1Daggers += g.getSpawned(0);
        }
        float w1TotalHp = w1Daggers * UnitTypes.dagger.health;
        float copperDmg = blaster.ammoTypes.get(Items.copper).damage;
        float blasterDps = copperDmg * (60f / blaster.reload);
        assertTrue(w1Daggers == 3, "Expected 3 Daggers on Wave 1 (got " + w1Daggers + ")");
        assertTrue(blasterDps > 60f && (w1TotalHp / blasterDps) < 10f,
            "Starter Hackium Blaster must clear Wave 1 quickly (dps=" + blasterDps + ", wave1Hp=" + w1TotalHp + ")");

        // Verify cheat blocks are hidden and inert if placed in Campaign.
        Block source = Vars.content.block("hackustry-reborn-hackusated-source");
        Block spawner = Vars.content.block("hackustry-reborn-hackusated-spawner");
        Block coreFiller = Vars.content.block("hackustry-reborn-core-filler");
        Block pusher = Vars.content.block("hackustry-reborn-chrono-pusher");
        assertEquals(BuildVisibility.hidden, source.buildVisibility, "Infinite source hidden in Campaign");
        assertEquals(BuildVisibility.hidden, spawner.buildVisibility, "Unit Portal hidden in Campaign");
        assertEquals(BuildVisibility.hidden, coreFiller.buildVisibility, "Core Filler hidden in Campaign");
        Vars.world.tile(4, 4).setBlock(pusher, Team.sharded, 0);
        assertTrue(!Vars.world.tile(4, 4).build.acceptItem(null, Items.copper), "Chrono Pusher rejects items in Campaign");

        // Verify real loss & retry: vulnerable miniCore (1500 HP) dies to 2000 damage; fresh sector restores it.
        assertEquals(1_500, miniCore.health, "miniCore has finite 1500 HP in Campaign");
        Vars.world.tile(20, 20).setBlock(miniCore, Team.sharded, 0);
        CoreBlock.CoreBuild coreBuild = (CoreBlock.CoreBuild) Vars.world.tile(20, 20).build;
        coreBuild.damage(2_000f);
        assertTrue(coreBuild.dead(), "Campaign miniCore MUST die from fatal damage (real loss possible)");

        // Retry sector: fresh placement has full 1500 HP.
        Vars.world.tile(20, 20).setBlock(miniCore, Team.sharded, 0);
        CoreBlock.CoreBuild retryCore = (CoreBlock.CoreBuild) Vars.world.tile(20, 20).build;
        assertTrue(!retryCore.dead() && retryCore.health() == 1_500f, "Retry restores living finite miniCore");

        // Verify starter Chrono Sprite stats are finite (not 500K OP).
        UnitType sprite = Vars.content.unit("hackustry-reborn-chrono-sprite");
        assertEquals(320f, sprite.health, 0.01f, "Campaign chronoSprite has finite 320 HP");
        assertTrue(sprite.mineTier >= hackium.hardness, "Campaign chronoSprite can still mine Hackium");
        System.out.println("[OK] Campaign mode passed (w1Hp=" + w1TotalHp + ", blasterDps=" + blasterDps + ").");
    }

    private static void testAssistedModeAndSaveSummary(
        File dataDir, Class<?> policyCls, Class<?> modeCls, Class<?> assistCls, Class<?> actionCls
    ) throws Exception {
        System.out.println("[TEST] Assisted mode individual benefits, discovered-only refill, and save summary...");
        Method setWorldMode = policyCls.getMethod("setWorldMode", modeCls, boolean.class);
        Method setAssist = policyCls.getMethod("setAssistEnabled", assistCls, boolean.class, boolean.class);
        Method isAllowed = policyCls.getMethod("isAllowed", actionCls);
        Method describeSave = policyCls.getMethod("describeSaveSummary", SaveMeta.class);
        Method onWorldLoaded = policyCls.getMethod("onWorldLoaded", Rules.class);

        Object assisted = Enum.valueOf((Class<Enum>) modeCls, "ASSISTED");
        Object fastBuild = Enum.valueOf((Class<Enum>) assistCls, "FAST_BUILD");
        Object extraDur = Enum.valueOf((Class<Enum>) assistCls, "EXTRA_DURABILITY");
        Object discRefill = Enum.valueOf((Class<Enum>) assistCls, "DISCOVERED_REFILL");
        Object allRefill = Enum.valueOf((Class<Enum>) actionCls, "ALL_ITEM_REFILL");
        Object discAction = Enum.valueOf((Class<Enum>) actionCls, "DISCOVERED_ITEM_REFILL");
        Object placeAction = Enum.valueOf((Class<Enum>) actionCls, "ARBITRARY_PLACEMENT");

        resetWorld(32, 32);
        Vars.state.rules = new Rules();
        Vars.state.set(GameState.State.playing);
        setWorldMode.invoke(null, assisted, false);
        setAssist.invoke(null, fastBuild, true, false);
        setAssist.invoke(null, discRefill, true, false);

        assertEquals(2f, Vars.state.rules.teams.get(Team.sharded).buildSpeedMultiplier, 0.001f, "Assisted FAST_BUILD = 2x");
        assertEquals(1f, Vars.state.rules.teams.get(Team.sharded).blockHealthMultiplier, 0.001f, "EXTRA_DURABILITY off = 1x");
        assertTrue((Boolean) isAllowed.invoke(null, discAction), "DISCOVERED_ITEM_REFILL allowed when enabled");
        assertTrue(!(Boolean) isAllowed.invoke(null, allRefill), "ALL_ITEM_REFILL denied in Assisted");
        assertTrue(!(Boolean) isAllowed.invoke(null, placeAction), "ARBITRARY_PLACEMENT denied in Assisted");

        // Copper (vanilla) is discovered; Voidite is genuinely unlocked; Null Ingot is NOT unlocked.
        Item voidite = Vars.content.item("hackustry-reborn-voidite");
        Item nullIngot = Vars.content.item("hackustry-reborn-null-ingot");
        voidite.clearUnlock();
        voidite.alwaysUnlocked = false;
        voidite.quietUnlock();
        nullIngot.clearUnlock();
        nullIngot.alwaysUnlocked = false;

        CoreBlock miniCore = (CoreBlock) Vars.content.block("hackustry-reborn-mini-core");
        Vars.world.tile(10, 10).setBlock(miniCore, Team.sharded, 0);
        CoreBlock.CoreBuild core = (CoreBlock.CoreBuild) Vars.world.tile(10, 10).build;
        core.items.clear();

        float prevDelta = Time.delta;
        try {
            Time.delta = 35f;
            core.updateTile();
        } finally {
            Time.delta = prevDelta;
        }
        assertEquals(10, core.items.get(Items.copper), "Assisted discovered refill replenishes discovered Copper");
        assertEquals(10, core.items.get(voidite), "Assisted discovered refill replenishes legitimately unlocked Voidite");
        assertEquals(0, core.items.get(nullIngot), "Assisted discovered refill must NOT conjure locked Null Ingot");

        // Save and inspect header summary.
        Fi saveFile = new Fi(new File(dataDir, "assisted-save.msav"));
        SaveIO.save(saveFile);
        SaveMeta meta = SaveIO.getMeta(saveFile);
        String summary = (String) describeSave.invoke(null, meta);
        assertTrue(summary.contains("Assisted") && summary.contains("Faster Construction") && summary.contains("Discovered Item Refill"),
            "Save summary must list enabled assists (got: " + summary + ")");
        assertTrue(!summary.contains("Extra Durability"), "Unselected assist must not appear in save summary");

        // Reload and verify mode & assists restored.
        Vars.logic.reset();
        SaveIO.load(saveFile);
        onWorldLoaded.invoke(null, Vars.state.rules);
        assertEquals(assisted, policyCls.getMethod("currentMode").invoke(null), "Reloaded save stays ASSISTED");
        assertEquals(2f, Vars.state.rules.teams.get(Team.sharded).buildSpeedMultiplier, 0.001f, "Reloaded FAST_BUILD multiplier restored");

        // Toggle EXTRA_DURABILITY on and then off cleanly.
        setAssist.invoke(null, extraDur, true, false);
        assertEquals(3f, Vars.state.rules.teams.get(Team.sharded).blockHealthMultiplier, 0.001f, "EXTRA_DURABILITY = 3x");
        setAssist.invoke(null, extraDur, false, false);
        assertEquals(1f, Vars.state.rules.teams.get(Team.sharded).blockHealthMultiplier, 0.001f, "EXTRA_DURABILITY off restores 1x");
        System.out.println("[OK] Assisted mode passed (summary=" + summary + ").");
    }

    private static void testUnrestrictedPreservesPowersAndSeparateResearch(
        Class<?> policyCls, Class<?> modeCls, Class<?> actionCls, Class<?> featuresCls
    ) throws Exception {
        System.out.println("[TEST] Unrestricted signature powers and temporary bypass vs earned research...");
        Method setWorldMode = policyCls.getMethod("setWorldMode", modeCls, boolean.class);
        Method isAllowed = policyCls.getMethod("isAllowed", actionCls);
        Object unrestricted = Enum.valueOf((Class<Enum>) modeCls, "UNRESTRICTED");
        Object campaign = Enum.valueOf((Class<Enum>) modeCls, "CAMPAIGN");

        resetWorld(32, 32);
        Vars.state.rules = new Rules();
        Vars.state.set(GameState.State.playing);

        Item nullIngot = Vars.content.item("hackustry-reborn-null-ingot");
        Items.copper.quietUnlock();
        nullIngot.clearUnlock();
        nullIngot.alwaysUnlocked = false;

        setWorldMode.invoke(null, unrestricted, false);
        for (Object act : actionCls.getEnumConstants()) {
            assertTrue((Boolean) isAllowed.invoke(null, act), act + " must be ALLOWED in UNRESTRICTED");
        }
        Block omegaCore = Vars.content.block("hackustry-reborn-hackusated-core");
        Block source = Vars.content.block("hackustry-reborn-hackusated-source");
        assertEquals(0, omegaCore.requirements.length, "Unrestricted Omega Core is free");
        assertEquals(0f, omegaCore.buildCostMultiplier, 0.001f, "Unrestricted Omega Core buildCostMultiplier=0");
        assertEquals(100_000_000, omegaCore.health, "Unrestricted Omega Core restores 100M HP");
        assertEquals(BuildVisibility.shown, source.buildVisibility, "Unrestricted infinite source shown");

        Vars.world.tile(12, 12).setBlock(omegaCore, Team.sharded, 0);
        CoreBlock.CoreBuild ob = (CoreBlock.CoreBuild) Vars.world.tile(12, 12).build;
        ob.damage(1_000_000_000f);
        ob.kill();
        assertTrue(!ob.dead(), "Unrestricted Omega Core stays invincible");

        UnitType sprite = Vars.content.unit("hackustry-reborn-chrono-sprite");
        assertEquals(500_000f, sprite.health, 0.01f, "Unrestricted chronoSprite keeps 500K HP");
        assertEquals(99, sprite.mineTier, "Unrestricted chronoSprite keeps mineTier=99");

        float delta4 = (Float) featuresCls.getMethod("computeGameDelta", float.class, boolean.class, boolean.class, boolean.class, float.class)
            .invoke(null, 1f, true, false, false, 4f);
        assertEquals(4f, delta4, 0.001f, "Time Control 4x active in UNRESTRICTED");

        // Bypass must remain strictly temporary and never flip persistent earned research.
        assertTrue(nullIngot.alwaysUnlocked, "Unrestricted temporarily bypasses Null Ingot");
        assertTrue(!Core.settings.getBool(nullIngot.name + "-unlocked", false), "Unrestricted must NOT write earned unlock for Null Ingot");

        setWorldMode.invoke(null, campaign, false);
        assertTrue(!nullIngot.alwaysUnlocked, "Returning to Campaign removes temporary Null Ingot bypass");
        assertTrue(!nullIngot.unlocked(), "Null Ingot remains locked after returning to Campaign");
        assertTrue(Items.copper.unlocked(), "Earned Copper unlock remains untouched");
        System.out.println("[OK] Unrestricted powers & separate research verified.");
    }

    private static void testLegacyCompatibilityAndBackedUpConversion(File dataDir, Class<?> policyCls, Class<?> modeCls) throws Exception {
        System.out.println("[TEST] Legacy pre-v6 world compatibility and backed-up opt-in conversion...");
        Object legacy = Enum.valueOf((Class<Enum>) modeCls, "LEGACY");
        Object campaign = Enum.valueOf((Class<Enum>) modeCls, "CAMPAIGN");

        resetWorld(24, 24);
        Vars.state.rules = new Rules(); // No hackustry.playMode tag!
        Vars.state.set(GameState.State.playing);
        Block miniCore = Vars.content.block("hackustry-reborn-mini-core");
        Block wall = Vars.content.block("hackustry-reborn-hackusated-wall");
        Vars.world.tile(10, 10).setBlock(miniCore, Team.sharded, 0);
        Vars.world.tile(14, 10).setBlock(wall, Team.sharded, 0);
        CoreBlock.CoreBuild core = (CoreBlock.CoreBuild) Vars.world.tile(10, 10).build;
        core.items.set(Items.copper, 123);

        Fi legacySave = new Fi(new File(dataDir, "legacy-world.msav"));
        SaveIO.save(legacySave);

        Vars.logic.reset();
        SaveIO.load(legacySave);
        policyCls.getMethod("onWorldLoaded", Rules.class).invoke(null, Vars.state.rules);
        assertEquals(legacy, policyCls.getMethod("currentMode").invoke(null), "Untagged save loads as LEGACY");
        CoreBlock.CoreBuild loadedCore = (CoreBlock.CoreBuild) Vars.world.tile(10, 10).build;
        loadedCore.damage(50_000f);
        assertTrue(!loadedCore.dead(), "LEGACY world keeps legacy invincibility intact");

        Fi backupDir = new Fi(new File(dataDir, "hackustry-backups"));
        Fi backup = (Fi) policyCls.getMethod("backupAndConvertActiveWorld", Fi.class, Fi.class, modeCls)
            .invoke(null, legacySave, backupDir, campaign);
        assertNotNull(backup, "Conversion must write a backup copy");
        assertTrue(backup.exists() && backup.length() == legacySave.length(), "Backup copy matches original save");
        assertEquals(campaign, policyCls.getMethod("currentMode").invoke(null), "World converted to CAMPAIGN");
        assertEquals(1_500f, loadedCore.maxHealth, 0.01f, "Converted miniCore clamped to finite 1500 HP");
        assertEquals(123, loadedCore.items.get(Items.copper), "Inventory preserved during conversion");
        assertEquals(wall, Vars.world.tile(14, 10).block(), "Placed buildings preserved during conversion");
        System.out.println("[OK] Legacy compatibility & backed-up conversion passed.");
    }

    private static void testUnrelatedPlanetAndHostAuthorization(
        Class<?> policyCls, Class<?> modeCls, Class<?> assistCls, Class<?> actionCls
    ) throws Exception {
        System.out.println("[TEST] Unrelated planet isolation and host-only shared action enforcement...");
        Method onWorldLoaded = policyCls.getMethod("onWorldLoaded", Rules.class);
        Method isManaged = policyCls.getMethod("isManagedWorld");
        Method isAllowed = policyCls.getMethod("isAllowed", actionCls);
        Method setWorldMode = policyCls.getMethod("setWorldMode", modeCls, boolean.class);
        Method setAssist = policyCls.getMethod("setAssistEnabled", assistCls, boolean.class, boolean.class);

        int origDuoHealth = Blocks.duo.health;
        float origDuoCostMult = Blocks.duo.buildCostMultiplier;

        Rules serpuloRules = new Rules();
        serpuloRules.sector = Planets.serpulo.sectors.first();
        onWorldLoaded.invoke(null, serpuloRules);
        assertTrue(!(Boolean) isManaged.invoke(null), "Serpulo sector must NOT be managed by Hackustry mode");
        assertTrue(!serpuloRules.tags.containsKey("hackustry.playMode"), "Serpulo rules must NOT be tagged by Hackustry");
        assertEquals(origDuoHealth, Blocks.duo.health, "Vanilla duo health untouched");
        assertEquals(origDuoCostMult, Blocks.duo.buildCostMultiplier, 0.001f, "Vanilla duo cost untouched");

        // Host authorization check: simulate multiplayer client on Vars.net (active=true, server=false).
        Field activeField = Vars.net.getClass().getDeclaredField("active");
        Field serverField = Vars.net.getClass().getDeclaredField("server");
        activeField.setAccessible(true);
        serverField.setAccessible(true);
        boolean prevActive = activeField.getBoolean(Vars.net);
        boolean prevServer = serverField.getBoolean(Vars.net);
        Object unrestricted = Enum.valueOf((Class<Enum>) modeCls, "UNRESTRICTED");
        Object clientHud = Enum.valueOf((Class<Enum>) actionCls, "CLIENT_HUD_PREFS");
        Object fastBuild = Enum.valueOf((Class<Enum>) assistCls, "FAST_BUILD");
        try {
            // First put host in UNRESTRICTED, then test as client.
            setWorldMode.invoke(null, unrestricted, false);
            activeField.setBoolean(Vars.net, true);
            serverField.setBoolean(Vars.net, false);
            assertTrue(Vars.net.client(), "Simulated Vars.net.client() must be true");
            for (Object act : actionCls.getEnumConstants()) {
                boolean allowed = (Boolean) isAllowed.invoke(null, act);
                if (act == clientHud) assertTrue(allowed, "Clients must ALWAYS be allowed CLIENT_HUD_PREFS");
                else assertTrue(!allowed, "Clients must be DENIED shared action " + act);
            }
            assertTrue(!(Boolean) setWorldMode.invoke(null, Enum.valueOf((Class<Enum>) modeCls, "CAMPAIGN"), false),
                "Client must NOT be allowed to change world mode");
            assertTrue(!(Boolean) setAssist.invoke(null, fastBuild, true, false),
                "Client must NOT be allowed to toggle assists");
        } finally {
            activeField.setBoolean(Vars.net, prevActive);
            serverField.setBoolean(Vars.net, prevServer);
        }
        policyCls.getMethod("onWorldReset").invoke(null);
        System.out.println("[OK] Unrelated planet isolation & host authorization passed.");
    }

    private static boolean canAfford(Seq<ItemStack> loadout, ItemStack[] a, ItemStack[] b) {
        ObjectIntMap<Item> pool = new ObjectIntMap<>();
        if (loadout != null) {
            for (ItemStack s : loadout) pool.increment(s.item, 0, s.amount);
        }
        for (ItemStack[] reqs : new ItemStack[][]{a, b}) {
            for (ItemStack s : reqs) {
                int have = pool.get(s.item, 0);
                if (have < s.amount) return false;
                pool.put(s.item, have - s.amount);
            }
        }
        return true;
    }

    private static void resetWorld(int w, int h) {
        Vars.logic.reset();
        Vars.world.beginMapLoad();
        Tiles tiles = Vars.world.resize(w, h);
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                tiles.set(x, y, new Tile(x, y, Blocks.sand, Blocks.air, Blocks.air));
            }
        }
        Vars.world.endMapLoad();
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
        throw new AssertionError("PLAY_MODE_TEST_FAILED: " + msg);
    }
}
