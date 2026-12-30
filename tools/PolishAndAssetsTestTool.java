import arc.*;
import arc.backend.headless.*;
import arc.files.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.*;
import mindustry.mod.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.world.*;
import mindustry.world.blocks.production.*;
import mindustry.world.blocks.units.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/**
 * Headless Mindustry v160.9 regression test suite for Part 18 —
 * Polish visuals, audio and mobile controls.
 */
public final class PolishAndAssetsTestTool {
    private static final String MOD_ID = "hackustry-reborn";

    private PolishAndAssetsTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: PolishAndAssetsTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-polish-assets");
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
                    runAllTests(modJar);
                    System.out.println("POLISH_ASSETS_TESTS_OK");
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

    private static void runAllTests(File modJar) throws Exception {
        Class<?> fxCls = modClass("hackustry.game.VisualAudioSettings");
        Class<?> qCls = modClass("hackustry.game.VisualAudioSettings$QualityPreset");
        Class<?> cueCls = modClass("hackustry.game.VisualAudioSettings$CueKind");
        Class<?> uiCls = modClass("hackustry.ui.UiHelper");

        testSpritesAndBundlePresentInJar(modJar);
        testQualityPresetsHeadlessSafetyAndRateLimits(fxCls, qCls, cueCls);
        testRefineryAndShipyardStates(fxCls);
        testNarrowWidthLayout(uiCls);
    }

    private static void testSpritesAndBundlePresentInJar(File modJar) throws Exception {
        System.out.println("[TEST] Zero missing sprites & complete bundle keys inside built JAR...");
        Set<String> entries = new HashSet<>();
        Properties props = new Properties();
        try (ZipFile zf = new ZipFile(modJar)) {
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry ze = en.nextElement();
                entries.add(ze.getName());
                if ("bundles/bundle.properties".equals(ze.getName())) {
                    try (InputStream is = zf.getInputStream(ze)) {
                        props.load(is);
                    }
                }
            }
        }
        String[] requiredKeys = {
            "hackustry.fx.header", "hackustry.fx.quality", "hackustry.fx.reducedMotion",
            "hackustry.fx.screenShake", "hackustry.fx.flashes", "hackustry.fx.volume",
            "hackustry.ui.hudScale", "hackustry.ui.compact",
            "hackustry.cue.discovery", "hackustry.cue.blocked", "hackustry.cue.charge",
            "hackustry.cue.shield", "hackustry.cue.sector"
        };
        for (String k : requiredKeys) {
            String v = props.getProperty(k);
            assertTrue(v != null && !v.trim().isEmpty(), "Missing bundle key: " + k);
        }

        String[] requiredSprites = {
            "sprites/blocks/hackium-crucible.png",
            "sprites/blocks/chronos-synthesizer.png",
            "sprites/blocks/singularity-forge.png",
            "sprites/blocks/omega-factory.png",
            "sprites/units/warden-prime.png",
            "sprites/units/abyssal-archon.png",
            "sprites/units/singularity-overlord.png",
            "sprites/items/hackium.png",
            "sprites/liquids/chrono-fluid.png",
            "sprites/status/chrono-freeze.png"
        };
        for (String sp : requiredSprites) {
            assertTrue(entries.contains(sp), "Missing sprite in JAR: " + sp);
        }
        System.out.println("[OK] Sprites & bundle verified (entries=" + entries.size() + ", keys=" + requiredKeys.length + ").");
    }

    private static void testQualityPresetsHeadlessSafetyAndRateLimits(Class<?> fxCls, Class<?> qCls, Class<?> cueCls) throws Exception {
        System.out.println("[TEST] Quality presets (LOW..ULTRA), warningsAlwaysVisible, headless cue no-op & rate limiting...");
        for (String q : new String[]{"LOW", "MEDIUM", "HIGH", "ULTRA"}) {
            fxCls.getMethod("setQuality", qCls).invoke(null, enumVal(qCls, q));
            assertTrue((Boolean) fxCls.getMethod("warningsAlwaysVisible").invoke(null), "Warnings stay visible on " + q);
        }
        fxCls.getMethod("setReducedMotion", boolean.class).invoke(null, true);
        assertEquals(0f, (Float) fxCls.getMethod("decorativeParticleScale").invoke(null), 0.001f, "Reduced motion zeroes decorative particles");
        assertTrue((Boolean) fxCls.getMethod("warningsAlwaysVisible").invoke(null), "Warnings stay visible even with reducedMotion");
        fxCls.getMethod("setReducedMotion", boolean.class).invoke(null, false);

        // Headless emitCue must NEVER attempt audio/graphics calls (returns false!).
        Object disc = enumVal(cueCls, "DISCOVERY");
        assertTrue(!(Boolean) fxCls.getMethod("emitCueAt", cueCls, String.class, long.class).invoke(null, disc, "test", 1000L),
            "emitCueAt is strict NO-OP in headless");

        // Rate limiting helper: 1st allowed, immediate 2nd blocked, 3rd after cooldown allowed.
        fxCls.getMethod("resetCueRateLimits").invoke(null);
        assertTrue((Boolean) fxCls.getMethod("allowCueRateLimit", cueCls, long.class).invoke(null, disc, 1000L), "1st cue allowed");
        assertTrue(!(Boolean) fxCls.getMethod("allowCueRateLimit", cueCls, long.class).invoke(null, disc, 1200L), "Repeat within cooldown blocked");
        assertTrue((Boolean) fxCls.getMethod("allowCueRateLimit", cueCls, long.class).invoke(null, disc, 2000L), "Cue after cooldown allowed");
        System.out.println("[OK] Presets, headless no-op & rate limiting passed.");
    }

    private static void testRefineryAndShipyardStates(Class<?> fxCls) throws Exception {
        System.out.println("[TEST] Refinery & shipyard 4-state classifier (IDLE/PROCESSING/MISSING_INPUT/OUTPUT_BLOCKED)...");
        Vars.logic.reset();
        Vars.world.beginMapLoad();
        Tiles tiles = Vars.world.resize(24, 24);
        for (int x = 0; x < 24; x++) for (int y = 0; y < 24; y++) tiles.set(x, y, new Tile(x, y, Blocks.sand, Blocks.air, Blocks.air));
        Vars.world.endMapLoad();

        Block crucible = Vars.content.block("hackustry-reborn-hackium-crucible");
        Tile ct = Vars.world.tile(8, 8);
        ct.setBlock(crucible, Team.sharded, 0);
        GenericCrafter.GenericCrafterBuild cb = (GenericCrafter.GenericCrafterBuild) ct.build;

        // 1. Missing input (no items, eff=0)
        cb.efficiency = 0f; cb.progress = 0f;
        assertEquals("MISSING_INPUT", fxCls.getMethod("classifyCrafter", GenericCrafter.GenericCrafterBuild.class).invoke(null, cb).toString(), "Empty crucible classified MISSING_INPUT");

        // 2. Processing (eff=1, progress=0.5)
        cb.efficiency = 1f; cb.progress = 0.5f;
        assertEquals("PROCESSING", fxCls.getMethod("classifyCrafter", GenericCrafter.GenericCrafterBuild.class).invoke(null, cb).toString(), "Active crucible classified PROCESSING");

        // 3. Output blocked (output item full)
        cb.items.set(Vars.content.item("hackustry-reborn-omega-alloy"), crucible.itemCapacity);
        assertEquals("OUTPUT_BLOCKED", fxCls.getMethod("classifyCrafter", GenericCrafter.GenericCrafterBuild.class).invoke(null, cb).toString(), "Full crucible classified OUTPUT_BLOCKED");

        // 4. Shipyard IDLE when no plan selected
        Block yard = Vars.content.block("hackustry-reborn-omega-factory");
        Tile yt = Vars.world.tile(14, 14);
        yt.setBlock(yard, Team.sharded, 0);
        UnitFactory.UnitFactoryBuild yb = (UnitFactory.UnitFactoryBuild) yt.build;
        yb.currentPlan = -1;
        assertEquals("IDLE", fxCls.getMethod("classifyFactory", UnitFactory.UnitFactoryBuild.class).invoke(null, yb).toString(), "Shipyard with no plan classified IDLE");
        System.out.println("[OK] Refinery & shipyard 4-state classification passed.");
    }

    private static void testNarrowWidthLayout(Class<?> uiCls) throws Exception {
        System.out.println("[TEST] Narrowest supported display width (320px) & HUD scale clamping...");
        float dw320 = (Float) uiCls.getMethod("dialogWidthFor", float.class, boolean.class, float.class).invoke(null, 320f, true, 1.3f);
        float wd320 = (Float) uiCls.getMethod("wideDialogWidthFor", float.class, boolean.class, float.class).invoke(null, 320f, true, 1.3f);
        assertTrue(dw320 > 200f && dw320 <= 320f, "Compact 320px dialog fits screen: " + dw320);
        assertTrue(wd320 > 200f && wd320 <= 320f, "Compact 320px wide dialog fits screen: " + wd320);
        System.out.println("[OK] Narrow 320px clamping passed (dialog=" + dw320 + ", wide=" + wd320 + ").");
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

    private static void assertEquals(float expected, float actual, float eps, String msg) {
        if (Float.isNaN(actual) || Math.abs(expected - actual) > eps) {
            fail(msg + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    private static void fail(String msg) { throw new AssertionError("POLISH_ASSETS_TEST_FAILED: " + msg); }
}