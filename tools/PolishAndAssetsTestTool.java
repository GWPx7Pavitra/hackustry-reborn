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

        // Verify EVERY SINGLE registered block, unit, item, liquid, and status sprite exists in the JAR!
        Class<?> blocksCls = modClass("hackustry.content.HackusatedBlocks");
        arc.struct.Seq<?> regEntries = (arc.struct.Seq<?>) blocksCls.getMethod("allEntries").invoke(null);
        int checkedSprites = 0;
        for (Object e : regEntries) {
            String id = (String) e.getClass().getField("id").get(e);
            assertTrue(entries.contains("sprites/blocks/" + id + ".png"), "Missing block sprite in JAR: sprites/blocks/" + id + ".png");
            checkedSprites++;
        }
        for (UnitType u : Vars.content.units()) {
            if (u.minfo != null && u.minfo.mod != null && MOD_ID.equals(u.minfo.mod.name)) {
                String shortId = u.name.replace(MOD_ID + "-", "");
                assertTrue(entries.contains("sprites/units/" + shortId + ".png"), "Missing unit sprite in JAR: sprites/units/" + shortId + ".png");
                checkedSprites++;
            }
        }
        for (Item it : Vars.content.items()) {
            if (it.minfo != null && it.minfo.mod != null && MOD_ID.equals(it.minfo.mod.name)) {
                String shortId = it.name.replace(MOD_ID + "-", "");
                assertTrue(entries.contains("sprites/items/" + shortId + ".png"), "Missing item sprite in JAR: sprites/items/" + shortId + ".png");
                checkedSprites++;
            }
        }
        for (Liquid liq : Vars.content.liquids()) {
            if (liq.minfo != null && liq.minfo.mod != null && MOD_ID.equals(liq.minfo.mod.name)) {
                String shortId = liq.name.replace(MOD_ID + "-", "");
                assertTrue(entries.contains("sprites/liquids/" + shortId + ".png"), "Missing liquid sprite in JAR: sprites/liquids/" + shortId + ".png");
                checkedSprites++;
            }
        }
        for (StatusEffect st : Vars.content.statusEffects()) {
            if (st.minfo != null && st.minfo.mod != null && MOD_ID.equals(st.minfo.mod.name)) {
                String shortId = st.name.replace(MOD_ID + "-", "");
                assertTrue(entries.contains("sprites/status/" + shortId + ".png"), "Missing status sprite in JAR: sprites/status/" + shortId + ".png");
                checkedSprites++;
            }
        }
        System.out.println("[OK] ALL registered sprites & bundle verified (entries=" + entries.size() + ", checkedSprites=" + checkedSprites + ", keys=" + requiredKeys.length + ").");

        // Verify Unrestricted mode makes enabled blocks visible & buildable on Serpulo/Erekir too,
        // even when persistent cheat-blocks starts false and TechTree restricts shownPlanets to Hackusis Prime!
        Class<?> regCls = modClass("hackustry.features.FeatureRegistry");
        Class<?> policyCls = modClass("hackustry.game.PlayModePolicy");
        Class<?> modeCls = modClass("hackustry.game.PlayModePolicy$Mode");
        Class<?> planetsCls = modClass("hackustry.content.HackusatedPlanets");
        mindustry.type.Planet hackusis = (mindustry.type.Planet) planetsCls.getField("hackusisPrime").get(null);
        Block conveyor = Vars.content.block("hackustry-reborn-hackusated-conveyor");
        Block gravity = Vars.content.block("hackustry-reborn-gravity-anchor");
        System.out.println("[INFO] Pre-fix shownPlanets on hackusated-conveyor: " + conveyor.shownPlanets + " envEnabled=" + conveyor.envEnabled);
        // Ensure TechTree-style restriction is simulated if not already set headlessly
        if (conveyor.shownPlanets.isEmpty() && hackusis != null) {
            conveyor.shownPlanets.add(hackusis);
        }

        Vars.state.rules = new Rules();
        Vars.state.rules.sector = mindustry.content.Planets.serpulo.sectors.first();
        Vars.state.set(GameState.State.playing);
        Core.settings.put("hackustry-reborn.feature.cheat-blocks", false);
        regCls.getMethod("applyAllPersisted").invoke(null);
        policyCls.getMethod("setWorldMode", modeCls, boolean.class).invoke(null, enumVal(modeCls, "UNRESTRICTED"), false);
        assertTrue((Boolean) blocksCls.getMethod("isMasterVisible").invoke(null), "Unrestricted mode enables master build-menu visibility");
        assertEquals(mindustry.world.meta.BuildVisibility.shown, gravity.buildVisibility, "Enabled block is shown in build menu in Unrestricted mode");
        assertTrue(conveyor.isOnPlanet(mindustry.content.Planets.serpulo), "Unrestricted block must be buildable on Serpulo");
        assertTrue(conveyor.isOnPlanet(mindustry.content.Planets.erekir), "Unrestricted block must be buildable on Erekir");
        assertTrue(conveyor.environmentBuildable(), "environmentBuildable() must be true on Serpulo in Unrestricted mode");
        assertTrue(conveyor.supportsEnv(mindustry.world.meta.Env.scorching | mindustry.world.meta.Env.spores), "Unrestricted block must support Erekir env");
        assertTrue(conveyor.isVisible() && conveyor.isPlaceable(), "Unrestricted block must be visible and placeable on Serpulo");
        Block conduit = Vars.content.block("hackustry-reborn-hackium-conduit");
        Block pump = Vars.content.block("hackustry-reborn-hackium-pump");
        Block blaster = Vars.content.block("hackustry-reborn-hackium-blaster");
        assertEquals(0, conduit.requirements.length, "Unrestricted hackium-conduit must not require Hackium/survival items");
        assertEquals(0, pump.requirements.length, "Unrestricted hackium-pump must not require Hackium/survival items");
        assertEquals(0, blaster.requirements.length, "Unrestricted hackium-blaster must not require Hackium/survival items");
        assertEquals(0f, conduit.buildCostMultiplier, "Unrestricted hackium-conduit buildCostMultiplier must be 0");
        // Sweep ALL 76 registered blocks in Unrestricted mode on Serpulo/Erekir!
        for (Object e : regEntries) {
            String bid = (String) e.getClass().getField("id").get(e);
            Block blk = (Block) e.getClass().getField("block").get(e);
            assertEquals(0, blk.requirements.length, "Unrestricted " + bid + " must have 0 item cost");
            assertEquals(0f, blk.buildCostMultiplier, "Unrestricted " + bid + " must have buildCostMultiplier=0");
            assertTrue(blk.isOnPlanet(mindustry.content.Planets.serpulo), "Unrestricted " + bid + " must be on Serpulo");
            assertTrue(blk.isOnPlanet(mindustry.content.Planets.erekir), "Unrestricted " + bid + " must be on Erekir");
            assertTrue(blk.supportsEnv(mindustry.world.meta.Env.scorching | mindustry.world.meta.Env.spores), "Unrestricted " + bid + " must support Erekir env");
        }
        // Verify multi-region blocks: omega-factory overrides drawPlanRegion; hackium-conduit ships all 11 native autotile sprites!
        Block factory = Vars.content.block("hackustry-reborn-omega-factory");
        assertTrue(factory.getClass().getDeclaredMethod("drawPlanRegion", mindustry.entities.units.BuildPlan.class, arc.util.Eachable.class) != null,
            "omega-factory must override drawPlanRegion");
        for (int i = 0; i < 5; i++) {
            assertTrue(entries.contains("sprites/blocks/hackium-conduit-top-" + i + ".png"), "Missing hackium-conduit-top-" + i + ".png in JAR");
            assertTrue(entries.contains("sprites/blocks/hackium-conduit-bottom-" + i + ".png"), "Missing hackium-conduit-bottom-" + i + ".png in JAR");
        }
        assertTrue(entries.contains("sprites/blocks/hackium-conduit-cap.png"), "Missing hackium-conduit-cap.png in JAR");
        assertTrue(entries.contains("sprites/blocks/hackium-pump-frame.png"), "Missing hollow-basin hackium-pump-frame.png in JAR");
        assertTrue(!entries.contains("sprites/blocks/hackium-conduit-frame.png"), "Obsolete hackium-conduit-frame.png should be removed");
        // Pixel-verify Autotiler edge orientations inside the built JAR for both Conveyor and Conduit!
        try (ZipFile jf = new ZipFile(modJar)) {
            String[][] families = {
                {"sprites/blocks/hackusated-conveyor-", "-0.png"},
                {"sprites/blocks/hackium-conduit-top-", ".png"},
                {"sprites/blocks/hackium-conduit-bottom-", ".png"}
            };
            boolean[][] expected = {
                {true, true, false, false},  // 0: straight (L,R)
                {false, true, true, false},  // 1: corner   (R,T)
                {true, true, false, true},   // 2: T-bot    (L,R,B)
                {true, true, true, true},    // 3: cross    (L,R,T,B)
                {false, true, true, true}    // 4: T-front  (R,T,B)
            };
            for (String[] fam : families) {
                for (int idx = 0; idx < 5; idx++) {
                    String path = fam[0] + idx + fam[1];
                    java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(jf.getInputStream(jf.getEntry(path)));
                    assertEquals(32, img.getWidth(), path + " width must be 32");
                    assertEquals(32, img.getHeight(), path + " height must be 32");
                    boolean hasL = false, hasR = false, hasT = false, hasB = false;
                    for (int k = 10; k < 22; k++) {
                        if ((img.getRGB(0, k) >>> 24) > 0) hasL = true;
                        if ((img.getRGB(31, k) >>> 24) > 0) hasR = true;
                        if ((img.getRGB(k, 0) >>> 24) > 0) hasT = true;
                        if ((img.getRGB(k, 31) >>> 24) > 0) hasB = true;
                    }
                    assertEquals(expected[idx][0], hasL, path + " LEFT edge mismatch");
                    assertEquals(expected[idx][1], hasR, path + " RIGHT edge mismatch");
                    assertEquals(expected[idx][2], hasT, path + " TOP edge mismatch");
                    assertEquals(expected[idx][3], hasB, path + " BOTTOM edge mismatch");
                }
            }
        }
        // Verify leaving Unrestricted restores baseline planet scope & campaign costs cleanly
        // AND keeps Aetheris Shard endgame sectors playable in Campaign mode!
        policyCls.getMethod("setWorldMode", modeCls, boolean.class).invoke(null, enumVal(modeCls, "CAMPAIGN"), false);
        assertTrue(!conveyor.isOnPlanet(mindustry.content.Planets.serpulo), "Campaign mode must restore planet restriction on Serpulo");
        assertTrue(!conveyor.isOnPlanet(mindustry.content.Planets.erekir), "Campaign mode must restore planet restriction on Erekir");
        mindustry.type.Planet aetheris = (mindustry.type.Planet) planetsCls.getField("aetherisShard").get(null);
        assertTrue(conveyor.isOnPlanet(aetheris), "Campaign mode must allow Hackustry blocks on Aetheris Shard");
        assertTrue(gravity.isOnPlanet(aetheris), "Campaign mode must allow Gravity Anchor on Aetheris Shard");
        Rules aetherisRules = new Rules();
        aetherisRules.sector = aetheris.sectors.first();
        assertTrue((Boolean) policyCls.getMethod("isHackusisSector", Rules.class).invoke(null, aetherisRules),
            "PlayModePolicy must manage Aetheris Shard sectors");
        assertTrue(conveyor.requirements.length > 0 || conduit.requirements.length > 0, "Campaign mode must restore survival item costs");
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