import arc.*;
import arc.backend.headless.*;
import arc.files.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.ctype.*;
import mindustry.entities.bullet.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.mod.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.world.*;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

/**
 * Headless Mindustry v160.9 regression test suite for Part 09 — Edit units and compare installed mods.
 */
public final class EditorCompareTestTool {
    private static final String MOD_ID = "hackustry-reborn";

    private EditorCompareTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: EditorCompareTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-editor-compare");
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
                    runAllTests();
                    System.out.println("EDITOR_COMPARE_TESTS_OK");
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

    private static void runAllTests() throws Exception {
        Class<?> engineCls = modClass("hackustry.game.ContentInspectorEngine");
        Class<?> instFieldCls = modClass("hackustry.game.ContentInspectorEngine$InstanceField");
        Class<?> bulletFieldCls = modClass("hackustry.game.ContentInspectorEngine$BulletField");
        Class<?> reflCls = modClass("hackustry.util.ReflectionStats");

        String[] supported = (String[]) engineCls.getMethod("supportedInstanceFieldNames").invoke(null);
        System.out.println("SUPPORTED_INSTANCE_FIELDS=" + Arrays.toString(supported));

        testSearchModFilterAndComparison(engineCls);
        testTwoUnitsSameTypeInstanceIsolation(engineCls, instFieldCls);
        testSecondModSharedProjectileCopyOnWrite(engineCls, bulletFieldCls);
        testProtectedFootprintAndPresetCompatibility(engineCls, reflCls);
    }

    private static void testSearchModFilterAndComparison(Class<?> engineCls) throws Exception {
        System.out.println("[TEST] Search by name/ID/source mod, mod filters, and consistent-unit comparison...");
        Method matches = engineCls.getMethod("matchesSearchAndMod", UnlockableContent.class, String.class, String.class);
        Method compare = engineCls.getMethod("compare", UnlockableContent.class, UnlockableContent.class);

        UnitType omega = Vars.content.unit("hackustry-reborn-omega-prime");
        Block duo = Blocks.duo;
        Block oblivion = Vars.content.block("hackustry-reborn-hackusated-turret");

        assertTrue((Boolean) matches.invoke(null, UnitTypes.dagger, "dagger", "vanilla"), "vanilla filter matches dagger");
        assertTrue(!(Boolean) matches.invoke(null, omega, "omega", "vanilla"), "vanilla filter excludes Hackustry unit");
        assertTrue((Boolean) matches.invoke(null, omega, "hackustry-reborn", "Hackustry"), "source-mod search matches Hackustry unit");
        assertTrue((Boolean) matches.invoke(null, omega, "omega-prime", "hackustry-reborn"), "internal ID search matches");

        Object unitComp = compare.invoke(null, UnitTypes.dagger, omega);
        String unitSum = (String) unitComp.getClass().getMethod("formattedSummary").invoke(unitComp);
        assertTrue(unitSum.contains("Range (tiles)") && unitSum.contains("Sustained DPS (est.)") && unitSum.contains("Move speed (tiles/s)"),
            "Unit comparison includes consistent units & estimate label:\n" + unitSum);

        Object turretComp = compare.invoke(null, duo, oblivion);
        String turretSum = (String) turretComp.getClass().getMethod("formattedSummary").invoke(turretComp);
        assertTrue(turretSum.contains("vanilla") && turretSum.contains("hackustry-reborn") && turretSum.contains("Reload (sec)"),
            "Turret comparison labels source mods & reload:\n" + turretSum);
        System.out.println("[OK] Mod filtering & unit/turret comparison passed.");
    }

    private static void testTwoUnitsSameTypeInstanceIsolation(Class<?> engineCls, Class<?> instFieldCls) throws Exception {
        System.out.println("[TEST] Two units of the same type — single-instance editing isolation & clean world reset...");
        resetWorld(32, 32);
        Vars.state.rules = new Rules();
        Vars.state.set(GameState.State.playing);

        Unit u1 = UnitTypes.dagger.spawn(Team.sharded, 100f, 100f);
        Unit u2 = UnitTypes.dagger.spawn(Team.sharded, 140f, 100f);
        float origTypeHp = UnitTypes.dagger.health;
        float origU2Hp = u2.health();
        float origU2Shield = u2.shield();
        float origU2SpeedMult = u2.speedMultiplier();

        Method applyInst = engineCls.getMethod("applyInstanceEdit", Unit.class, instFieldCls, float.class);
        Method applyAi = engineCls.getMethod("applyInstanceAi", Unit.class, String.class);
        Method resetInst = engineCls.getMethod("resetInstance", Unit.class);

        Object fMaxHp = Enum.valueOf((Class<Enum>) instFieldCls, "MAX_HEALTH");
        Object fHp = Enum.valueOf((Class<Enum>) instFieldCls, "HEALTH");
        Object fShield = Enum.valueOf((Class<Enum>) instFieldCls, "SHIELD");
        Object fArmor = Enum.valueOf((Class<Enum>) instFieldCls, "ARMOR_OVERRIDE");
        Object fSpeed = Enum.valueOf((Class<Enum>) instFieldCls, "SPEED_MULT");
        Object fReload = Enum.valueOf((Class<Enum>) instFieldCls, "RELOAD_MULT");
        Object fDmg = Enum.valueOf((Class<Enum>) instFieldCls, "DAMAGE_MULT");
        Object fBuild = Enum.valueOf((Class<Enum>) instFieldCls, "BUILD_SPEED_MULT");

        assertNull(applyInst.invoke(null, u1, fMaxHp, 5000f), "maxHealth edit");
        assertNull(applyInst.invoke(null, u1, fHp, 4500f), "health edit");
        assertNull(applyInst.invoke(null, u1, fShield, 1200f), "shield edit");
        assertNull(applyInst.invoke(null, u1, fArmor, 55f), "armorOverride edit");
        assertNull(applyInst.invoke(null, u1, fSpeed, 3.5f), "speedMultiplier edit");
        assertNull(applyInst.invoke(null, u1, fReload, 2.5f), "reloadMultiplier edit");
        assertNull(applyInst.invoke(null, u1, fDmg, 4.0f), "damageMultiplier edit");
        assertNull(applyInst.invoke(null, u1, fBuild, 5.0f), "buildSpeedMultiplier edit");
        assertNull(applyAi.invoke(null, u1, "miner"), "AI preset edit");

        // Bounds rejection check.
        assertNotNull(applyInst.invoke(null, u1, fSpeed, Float.NaN), "NaN rejected");
        assertNotNull(applyInst.invoke(null, u1, fSpeed, -1f), "Negative speed rejected");

        // Verify Instance #1 changed while Instance #2 AND UnitTypes.dagger stayed completely untouched!
        assertEquals(5000f, u1.maxHealth(), 0.01f, "u1 maxHealth updated");
        assertEquals(4500f, u1.health(), 0.01f, "u1 health updated");
        assertEquals(1200f, u1.shield(), 0.01f, "u1 shield updated");
        assertEquals(3.5f, u1.speedMultiplier(), 0.01f, "u1 speedMultiplier updated");

        assertEquals(origU2Hp, u2.health(), 0.01f, "Sibling u2 health MUST be untouched");
        assertEquals(origU2Shield, u2.shield(), 0.01f, "Sibling u2 shield MUST be untouched");
        assertEquals(origU2SpeedMult, u2.speedMultiplier(), 0.01f, "Sibling u2 speedMultiplier MUST be untouched");
        assertEquals(origTypeHp, UnitTypes.dagger.health, 0.01f, "Shared UnitTypes.dagger MUST be untouched");

        // Per-instance reset restores u1 cleanly.
        assertTrue((Boolean) resetInst.invoke(null, u1), "resetInstance succeeds");
        assertEquals(origU2Hp, u1.health(), 0.01f, "u1 health restored");
        assertEquals(origU2Shield, u1.shield(), 0.01f, "u1 shield restored");
        assertEquals(origU2SpeedMult, u1.speedMultiplier(), 0.01f, "u1 speedMultiplier restored");

        // Clean world switch clears tracked instance snapshots.
        applyInst.invoke(null, u1, fShield, 777f);
        assertEquals(1, engineCls.getMethod("trackedInstanceCount").invoke(null), "Tracked 1 instance before reset");
        engineCls.getMethod("onWorldReset").invoke(null);
        assertEquals(0, engineCls.getMethod("trackedInstanceCount").invoke(null), "World reset clears tracked instances");
        u1.remove();
        u2.remove();
        System.out.println("[OK] Single-unit instance isolation & world reset passed.");
    }

    private static void testSecondModSharedProjectileCopyOnWrite(Class<?> engineCls, Class<?> bulletFieldCls) throws Exception {
        System.out.println("[TEST] Second mod with shared projectile — copy-on-write clone & rollback...");
        BulletType shared = new BasicBulletType(6f, 50f);
        Weapon modAWeapon = new Weapon("hackustry-reborn-test-w");
        modAWeapon.bullet = shared;
        Weapon modBWeapon = new Weapon("other-mod-test-w");
        modBWeapon.bullet = shared;

        Seq<Weapon> pool = Seq.with(modAWeapon, modBWeapon);
        Object fDmg = Enum.valueOf((Class<Enum>) bulletFieldCls, "DAMAGE");
        Method apply = engineCls.getMethod("applyWeaponBulletEdit", Weapon.class, bulletFieldCls, float.class, Seq.class);
        Method rollback = engineCls.getMethod("rollbackWeaponBullet", Weapon.class);

        assertNull(apply.invoke(null, modAWeapon, fDmg, 999f, pool), "Shared bullet edit succeeds via clone");
        assertTrue(modAWeapon.bullet != modBWeapon.bullet, "Shared BulletType MUST be cloned copy-on-write");
        assertEquals(999f, modAWeapon.bullet.damage, 0.01f, "Edited weapon sees new damage 999");
        assertEquals(50f, modBWeapon.bullet.damage, 0.01f, "Second-mod weapon sharing original bullet stays 50");
        assertEquals(50f, shared.damage, 0.01f, "Original shared bullet instance untouched");

        assertTrue((Boolean) rollback.invoke(null, modAWeapon), "Rollback restores original BulletType reference");
        assertTrue(modAWeapon.bullet == shared && modAWeapon.bullet.damage == 50f, "Exact original BulletType restored");
        System.out.println("[OK] Shared projectile copy-on-write & rollback passed.");
    }

    private static void testProtectedFootprintAndPresetCompatibility(Class<?> engineCls, Class<?> reflCls) throws Exception {
        System.out.println("[TEST] Protected IDs/serializer, live-world footprint lock, preset compatibility & rollback...");
        resetWorld(24, 24);
        Vars.state.rules = new Rules();
        Vars.state.set(GameState.State.playing);

        // Live-world footprint check: Blocks.duo.size must be blocked while in-game.
        Field sizeField = Block.class.getField("size");
        Object sizeDiff = reflCls.getMethod("previewWrite", Content.class, Field.class, String.class).invoke(null, Blocks.duo, sizeField, "3");
        assertTrue(!sizeDiff.getClass().getField("valid").getBoolean(sizeDiff), "Footprint 'size' blocked in live world");

        // Protected field check: id/name/localizedName.
        Field nameField = MappableContent.class.getField("name");
        Object nameDiff = reflCls.getMethod("previewWrite", Content.class, Field.class, String.class).invoke(null, Blocks.duo, nameField, "evil");
        assertTrue(!nameDiff.getClass().getField("valid").getBoolean(nameDiff), "Protected 'name' rejected");

        // Preset JSON with missing content, conflicting edits, unsupported field, protected field, and valid edit.
        String presetJson = """
            {
              "name": "CompatTest",
              "entries": [
                { "contentId": "ghost-mod-unit", "field": "health", "value": "999" },
                { "contentId": "dagger", "field": "health", "value": "250" },
                { "contentId": "dagger", "field": "health", "value": "400" },
                { "contentId": "dagger", "field": "nonexistentField", "value": "1" },
                { "contentId": "duo", "field": "size", "value": "3" }
              ]
            }
            """;
        float origDaggerHp = UnitTypes.dagger.health;
        Object preset = engineCls.getMethod("parsePresetJson", String.class).invoke(null, presetJson);
        Object report = engineCls.getMethod("buildCompatibilityReport", preset.getClass()).invoke(null, preset);

        assertTrue(((Seq<?>) report.getClass().getField("missingContent").get(report)).size == 1, "Reports 1 missing content");
        assertTrue(((Seq<?>) report.getClass().getField("conflictingEdits").get(report)).size == 1, "Reports 1 conflict");
        assertTrue(((Seq<?>) report.getClass().getField("unsupportedFields").get(report)).size == 1, "Reports 1 unsupported field");
        assertTrue(((Seq<?>) report.getClass().getField("protectedOrBlocked").get(report)).size == 1, "Reports 1 live-world blocked footprint");

        engineCls.getMethod("applyPreset", preset.getClass()).invoke(null, preset);
        assertEquals(400f, UnitTypes.dagger.health, 0.01f, "Valid preset entry applied");
        assertEquals(1, Blocks.duo.size, "Blocked footprint edit did NOT mutate Blocks.duo.size");

        int rolled = (Integer) engineCls.getMethod("rollbackLastPreset").invoke(null);
        assertTrue(rolled >= 1, "Rollback restored preset field");
        assertEquals(origDaggerHp, UnitTypes.dagger.health, 0.01f, "Dagger health restored after rollback");
        System.out.println("[OK] Protected fields, live-world footprint lock, compatibility panel & rollback passed.");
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
        throw new AssertionError("EDITOR_COMPARE_TEST_FAILED: " + msg);
    }
}
