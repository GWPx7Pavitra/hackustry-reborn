import arc.*;
import arc.backend.headless.*;
import arc.files.*;
import arc.input.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.mod.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.world.*;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;

/**
 * Headless Mindustry v160.9 regression test suite for Part 08 — Make Cheat Studio fast to use.
 */
public final class CheatStudioTestTool {
    private static final String MOD_ID = "hackustry-reborn";

    private CheatStudioTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: CheatStudioTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-cheat-studio");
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
                    System.out.println("CHEAT_STUDIO_TESTS_OK");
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
        Class<?> studioCls = modClass("hackustry.features.CheatStudioManager");
        Class<?> dockCls = modClass("hackustry.features.CheatStudioManager$DockSide");
        Class<?> scopeCls = modClass("hackustry.features.CheatStudioManager$UnlockScope");
        Class<?> policyCls = modClass("hackustry.game.PlayModePolicy");
        Class<?> modeCls = modClass("hackustry.game.PlayModePolicy$Mode");
        Class<?> featuresCls = modClass("hackustry.features.HackustryFeatures");
        Class<?> registryCls = modClass("hackustry.features.FeatureRegistry");

        featuresCls.getMethod("registerAll").invoke(null);
        studioCls.getMethod("resetAndReload").invoke(null);

        resetWorld(32, 32);
        Vars.state.rules = new Rules();
        Vars.state.set(GameState.State.playing);
        policyCls.getMethod("setWorldMode", modeCls, boolean.class)
            .invoke(null, Enum.valueOf((Class<Enum>) modeCls, "UNRESTRICTED"), false);

        testKeyboardPlayerAndPinnedCancel(studioCls);
        testTouchRadialAndFavorites(studioCls, dockCls);
        testDuplicateShortcutDetection(studioCls);
        testClientRestrictionsAndUnavailableReason(studioCls, policyCls, modeCls);
        testBulkPreview(studioCls);
        testInvalidImportMissingModAndProfileRoundtrip(studioCls, registryCls);
        testExplicitScopedUnlockWithBackup(dataDir, studioCls, scopeCls);
    }

    private static void testKeyboardPlayerAndPinnedCancel(Class<?> studioCls) throws Exception {
        System.out.println("[TEST] Keyboard-only hotkeys, typing guard, alias search, fire & cancel pinned action...");
        final boolean[] hubOpened = {false};
        studioCls.getField("openHubAction").set(null, (Runnable) () -> hubOpened[0] = true);

        Method shouldIgnore = studioCls.getMethod("shouldIgnoreHotkeys", boolean.class, boolean.class, boolean.class);
        Method handleKeyTap = studioCls.getMethod("handleKeyTap", KeyCode.class, boolean.class);
        Method search = studioCls.getMethod("search", String.class);
        Method execute = studioCls.getMethod("execute", String.class);
        Method tick = studioCls.getMethod("tick", float.class);
        Method activeEffects = studioCls.getMethod("activeEffects");
        Method cancelEffect = studioCls.getMethod("cancelEffect", String.class);

        // Typing suppresses gameplay hotkeys.
        assertTrue((Boolean) shouldIgnore.invoke(null, false, true, false), "TextField focus must ignore hotkeys");
        assertTrue((Boolean) shouldIgnore.invoke(null, true, false, false), "Open console must ignore hotkeys");
        assertTrue(!(Boolean) handleKeyTap.invoke(null, KeyCode.f8, true), "F8 ignored while typing");
        assertTrue(!hubOpened[0], "Hub must NOT open while typing");

        // Normal F8 tap opens Hub.
        assertTrue((Boolean) handleKeyTap.invoke(null, KeyCode.f8, false), "F8 triggers Hub when not typing");
        assertTrue(hubOpened[0], "Hub callback fired on F8");

        // Search by alias.
        Seq<?> matches = (Seq<?>) search.invoke(null, "stasis");
        assertTrue(!matches.isEmpty(), "Alias search 'stasis' finds Chrono Freeze Enemies");
        Object first = matches.first();
        assertEquals("code:freezethem", first.getClass().getField("id").get(first), "Alias resolves to code:freezethem");
        assertEquals("hackustry-reborn", first.getClass().getField("sourceMod").get(first), "Source mod populated");

        // Fire pinned favorite action directly (no Hub reopen) and verify active strip + duration + cancel.
        hubOpened[0] = false;
        Unit enemy = UnitTypes.dagger.spawn(Team.crux, 100f, 100f);
        assertTrue((Boolean) execute.invoke(null, "code:freezethem"), "Pinned freeze executes directly");
        assertTrue(enemy.hasEffect(Vars.content.statusEffect("hackustry-reborn-chrono-freeze")), "Enemy frozen");
        assertTrue(!hubOpened[0], "Hub was NOT reopened");

        tick.invoke(null, 5f);
        Seq<?> effs = (Seq<?>) activeEffects.invoke(null);
        Object freezeEff = null;
        for (Object e : effs) {
            if ("code:freezethem".equals(e.getClass().getField("id").get(e))) freezeEff = e;
        }
        assertNotNull(freezeEff, "Freeze effect appears in Active Strip");
        float rem = freezeEff.getClass().getField("remainingSeconds").getFloat(freezeEff);
        assertEquals(25f, rem, 0.2f, "Remaining duration decremented to ~25s");

        // Cancel effect from strip directly (no Hub reopen); update refreshes UnitEntity.applied bitset.
        assertTrue((Boolean) cancelEffect.invoke(null, "code:freezethem"), "cancelEffect removes freeze");
        enemy.update();
        assertTrue(!enemy.hasEffect(Vars.content.statusEffect("hackustry-reborn-chrono-freeze")), "Enemy unfrozen by strip cancel");
        assertTrue(!hubOpened[0], "Hub still untouched during cancel");
        enemy.remove();
        System.out.println("[OK] Keyboard-only hotkeys, typing guard, alias search & pinned fire/cancel passed.");
    }

    private static void testTouchRadialAndFavorites(Class<?> studioCls, Class<?> dockCls) throws Exception {
        System.out.println("[TEST] Touch-only radial dock LEFT/RIGHT, tap alternative, and 6 favorites...");
        Object left = Enum.valueOf((Class<Enum>) dockCls, "LEFT");
        Object right = Enum.valueOf((Class<Enum>) dockCls, "RIGHT");
        studioCls.getMethod("setRadialDock", dockCls).invoke(null, left);
        assertEquals(left, studioCls.getMethod("radialDock").invoke(null), "Dock side LEFT persists");
        studioCls.getMethod("setRadialDock", dockCls).invoke(null, right);
        assertEquals(right, studioCls.getMethod("radialDock").invoke(null), "Dock side RIGHT persists");

        studioCls.getMethod("setRadialTapMode", boolean.class).invoke(null, true);
        assertTrue((Boolean) studioCls.getMethod("radialTapMode").invoke(null), "Tap-to-open alternative persists");

        String[] favs = (String[]) studioCls.getMethod("favoriteIds").invoke(null);
        assertEquals(6, favs.length, "Exactly 6 configurable favorite slots");
        studioCls.getMethod("setFavorite", int.class, String.class).invoke(null, 0, "code:nuke");
        assertEquals("code:nuke", ((String[]) studioCls.getMethod("favoriteIds").invoke(null))[0], "Favorite slot 0 updated");
        System.out.println("[OK] Touch radial docking, tap alternative & 6 favorites passed.");
    }

    private static void testDuplicateShortcutDetection(Class<?> studioCls) throws Exception {
        System.out.println("[TEST] Duplicate shortcut conflict detection...");
        Method rebind = studioCls.getMethod("rebind", String.class, KeyCode.class);
        Object dup = rebind.invoke(null, "code:nuke", KeyCode.f8);
        assertTrue(!dup.getClass().getField("ok").getBoolean(dup), "Duplicate F8 binding must be rejected");
        assertEquals("open-hub", dup.getClass().getField("conflictActionId").get(dup), "Reports conflicting action ID");

        Object ok = rebind.invoke(null, "code:nuke", KeyCode.f9);
        assertTrue(ok.getClass().getField("ok").getBoolean(ok), "Unique F9 binding succeeds");
        assertEquals("f9", studioCls.getMethod("boundKeyName", String.class).invoke(null, "code:nuke"), "Bound key persisted");
        System.out.println("[OK] Duplicate shortcut detection passed.");
    }

    private static void testClientRestrictionsAndUnavailableReason(
        Class<?> studioCls, Class<?> policyCls, Class<?> modeCls
    ) throws Exception {
        System.out.println("[TEST] Client unsupported actions & clear unavailable reasons...");
        Field activeField = Vars.net.getClass().getDeclaredField("active");
        Field serverField = Vars.net.getClass().getDeclaredField("server");
        activeField.setAccessible(true);
        serverField.setAccessible(true);
        boolean prevA = activeField.getBoolean(Vars.net);
        boolean prevS = serverField.getBoolean(Vars.net);
        try {
            activeField.setBoolean(Vars.net, true);
            serverField.setBoolean(Vars.net, false);

            Object nuke = studioCls.getMethod("findAction", String.class).invoke(null, "code:nuke");
            String reason = (String) studioCls.getMethod("unavailableReason", nuke.getClass()).invoke(null, nuke);
            assertNotNull(reason, "Nuke unavailable on client");
            assertTrue(reason.toLowerCase().contains("host"), "Reason explains host-only (got: " + reason + ")");
            assertTrue(!(Boolean) studioCls.getMethod("execute", String.class).invoke(null, "code:nuke"), "Client cannot execute nuke");

            Object palette = studioCls.getMethod("findAction", String.class).invoke(null, "open-palette");
            assertNull(studioCls.getMethod("unavailableReason", palette.getClass()).invoke(null, palette),
                "Local UI palette stays available on client");
        } finally {
            activeField.setBoolean(Vars.net, prevA);
            serverField.setBoolean(Vars.net, prevS);
        }

        // Also check Campaign mode reason.
        policyCls.getMethod("setWorldMode", modeCls, boolean.class)
            .invoke(null, Enum.valueOf((Class<Enum>) modeCls, "CAMPAIGN"), false);
        Object nuke = studioCls.getMethod("findAction", String.class).invoke(null, "code:nuke");
        String campReason = (String) studioCls.getMethod("unavailableReason", nuke.getClass()).invoke(null, nuke);
        assertTrue(campReason != null && campReason.contains("Campaign"), "Campaign reason shown (got: " + campReason + ")");
        policyCls.getMethod("setWorldMode", modeCls, boolean.class)
            .invoke(null, Enum.valueOf((Class<Enum>) modeCls, "UNRESTRICTED"), false);
        System.out.println("[OK] Client restrictions & unavailable reasons passed.");
    }

    private static void testBulkPreview(Class<?> studioCls) throws Exception {
        System.out.println("[TEST] Bulk action preview (target count, area, duration, team)...");
        Unit e1 = UnitTypes.dagger.spawn(Team.crux, 50f, 50f);
        Unit e2 = UnitTypes.dagger.spawn(Team.crux, 80f, 80f);
        Object bp = studioCls.getMethod("computeBulkPreview", String.class, Team.class).invoke(null, "freezethem", Team.sharded);
        assertEquals(2, bp.getClass().getField("targetCount").getInt(bp), "Preview counts 2 enemy targets");
        assertEquals("30s", bp.getClass().getField("duration").get(bp), "Preview duration is 30s");
        String summary = (String) bp.getClass().getMethod("summary").invoke(bp);
        assertTrue(summary.contains("32x32") && summary.contains("sharded"), "Summary includes area and team (got: " + summary + ")");
        e1.remove();
        e2.remove();
        System.out.println("[OK] Bulk action preview passed (" + summary + ").");
    }

    private static void testInvalidImportMissingModAndProfileRoundtrip(Class<?> studioCls, Class<?> registryCls) throws Exception {
        System.out.println("[TEST] Invalid import, missing mod, research rejection, profile round trip & one-click restore...");
        Method exportJson = studioCls.getMethod("exportProfileJson", String.class);
        Method previewImport = studioCls.getMethod("previewImport", String.class);
        Method applyImport = studioCls.getMethod("applyImport", String.class);
        Method restorePrev = studioCls.getMethod("restorePreviousProfile");

        // Invalid JSON.
        Object bad = previewImport.invoke(null, "{not valid json");
        assertTrue(!bad.getClass().getField("valid").getBoolean(bad), "Invalid JSON rejected");

        // Future version.
        Object fut = previewImport.invoke(null, "{\"version\": 99, \"features\": {}}");
        assertTrue(!fut.getClass().getField("valid").getBoolean(fut), "Future schema version rejected");

        // Missing mod + unknown entries + embedded research rejected.
        String missingModJson = """
            {
              "version": 3,
              "name": "External",
              "requiredMods": ["hackustry-reborn", "nonexistent-mod-xyz"],
              "features": { "op-turrets": true, "ghost-feature": true },
              "blockVisibility": { "missing-mod-block": false },
              "content": { "hackustry-reborn-null-ingot": { "unlocked": true } }
            }
            """;
        Object prev = previewImport.invoke(null, missingModJson);
        assertTrue(prev.getClass().getField("valid").getBoolean(prev), "Partial profile preview still succeeds");
        @SuppressWarnings("unchecked")
        Seq<String> missing = (Seq<String>) prev.getClass().getField("missingMods").get(prev);
        Seq<?> skipped = (Seq<?>) prev.getClass().getField("skippedEntries").get(prev);
        assertTrue(missing.contains("nonexistent-mod-xyz"), "Missing mod reported");
        assertTrue(prev.getClass().getField("researchRejected").getBoolean(prev), "Research section rejected");
        assertTrue(skipped.size >= 3, "Skipped entries include ghost-feature, missing block & research (got " + skipped.size + ")");

        // Full round trip + one-click restoration.
        registryCls.getMethod("setEnabled", String.class, boolean.class).invoke(null, "fast-build", true);
        Core.settings.put("hackustry-reborn.block.hackusated-wall", false);
        studioCls.getMethod("setRadialTapMode", boolean.class).invoke(null, true);
        String saved = (String) exportJson.invoke(null, "MySpeedrun");

        // Mutate state & apply saved profile.
        registryCls.getMethod("setEnabled", String.class, boolean.class).invoke(null, "fast-build", false);
        Core.settings.put("hackustry-reborn.block.hackusated-wall", true);
        studioCls.getMethod("setRadialTapMode", boolean.class).invoke(null, false);

        Object applied = applyImport.invoke(null, saved);
        assertTrue(applied.getClass().getField("valid").getBoolean(applied), "Saved profile imported cleanly");
        assertTrue((Boolean) registryCls.getMethod("isEnabled", String.class).invoke(null, "fast-build"), "fast-build restored");
        assertTrue(!Core.settings.getBool("hackustry-reborn.block.hackusated-wall", true), "blockVisibility restored");
        assertTrue((Boolean) studioCls.getMethod("radialTapMode").invoke(null), "HUD radialTapMode restored");

        // One-click Restore Previous Profile recovers pre-import state!
        assertTrue((Boolean) restorePrev.invoke(null), "restorePreviousProfile succeeds");
        assertTrue(!(Boolean) registryCls.getMethod("isEnabled", String.class).invoke(null, "fast-build"), "fast-build reverted to pre-import false");
        assertTrue(Core.settings.getBool("hackustry-reborn.block.hackusated-wall", false), "blockVisibility reverted to pre-import true");
        assertTrue(!(Boolean) studioCls.getMethod("radialTapMode").invoke(null), "radialTapMode reverted to pre-import false");
        System.out.println("[OK] Invalid import, missing mod, profile round trip & one-click restore passed.");
    }

    private static void testExplicitScopedUnlockWithBackup(File dataDir, Class<?> studioCls, Class<?> scopeCls) throws Exception {
        System.out.println("[TEST] Explicit scoped research unlock with JSON backup...");
        Item nullIngot = Vars.content.item("hackustry-reborn-null-ingot");
        Block meltdownOmega = Vars.content.block("hackustry-reborn-meltdown-omega");
        nullIngot.clearUnlock();
        nullIngot.alwaysUnlocked = false;
        meltdownOmega.clearUnlock();
        meltdownOmega.alwaysUnlocked = false;

        Fi backupDir = new Fi(new File(dataDir, "research-backups"));
        Object itemsScope = Enum.valueOf((Class<Enum>) scopeCls, "HACKUSTRY_ITEMS");
        Object res = studioCls.getMethod("unlockWithBackup", scopeCls, Fi.class).invoke(null, itemsScope, backupDir);
        assertTrue(res.getClass().getField("ok").getBoolean(res), "Scoped unlock succeeded");
        Fi backup = (Fi) res.getClass().getField("backupFile").get(res);
        assertNotNull(backup, "Backup file created");
        assertTrue(backup.exists() && backup.length() > 10, "Backup file non-empty");
        assertTrue(nullIngot.unlocked(), "Null Ingot unlocked inside HACKUSTRY_ITEMS scope");
        assertTrue(!meltdownOmega.unlocked(), "Meltdown Omega NOT unlocked outside HACKUSTRY_ITEMS scope");
        System.out.println("[OK] Explicit scoped unlock & backup passed (" + backup.name() + ").");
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
        throw new AssertionError("CHEAT_STUDIO_TEST_FAILED: " + msg);
    }
}
