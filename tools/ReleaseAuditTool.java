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
import mindustry.world.blocks.environment.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/**
 * Automated Part 22 release-candidate audit tool:
 * - Boots the packaged JAR headlessly on Mindustry v160.9.
 * - Prints exact live registration totals derived from Vars.content / TechTree / mod engines.
 * - Verifies Java 17-compatible bytecode (class major version <= 61) across all mod .class files.
 * - Checks universal JAR (if passed) for Android classes.dex + required map/bundle/icon/mod.hjson assets.
 */
public final class ReleaseAuditTool {
    private static final String MOD_ID = "hackustry-reborn";

    private ReleaseAuditTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: ReleaseAuditTool <desktopJar> <workDir> [universalJar]");
            System.exit(2);
        }
        File desktopJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        File universalJar = args.length >= 3 ? new File(args[2]).getAbsoluteFile() : null;
        if (!desktopJar.isFile()) fail("Desktop JAR not found: " + desktopJar);

        File dataDir = new File(workDir, "config-release-audit");
        deleteRecursively(dataDir);
        File modsDir = new File(dataDir, "mods");
        if (!modsDir.mkdirs() && !modsDir.isDirectory()) fail("Cannot create mods dir: " + modsDir);
        try {
            java.nio.file.Files.copy(desktopJar.toPath(), new File(modsDir, "hackustry-reborn.jar").toPath(), StandardCopyOption.REPLACE_EXISTING);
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
                    auditJarBytecodeAndAssets(desktopJar, false);
                    if (universalJar != null && universalJar.isFile()) {
                        auditJarBytecodeAndAssets(universalJar, true);
                    }
                    bootHeadless(new Fi(dataDir));
                    printExactRegistrations();
                    System.out.println("RELEASE_AUDIT_OK");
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

    private static void auditJarBytecodeAndAssets(File jar, boolean expectDex) throws Exception {
        int classCount = 0, maxMajor = 0;
        boolean hasModHjson = false, hasIcon = false, hasMap = false, hasBundle = false, hasDex = false;
        int spriteCount = 0;
        try (ZipFile zf = new ZipFile(jar)) {
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry ze = en.nextElement();
                String n = ze.getName();
                if (n.equals("mod.hjson")) hasModHjson = true;
                else if (n.equals("icon.png")) hasIcon = true;
                else if (n.equals("maps/hackusis-archipelago.msav")) hasMap = true;
                else if (n.equals("bundles/bundle.properties")) hasBundle = true;
                else if (n.equals("classes.dex")) hasDex = true;
                else if (n.startsWith("sprites/") && n.endsWith(".png")) spriteCount++;
                if (n.endsWith(".class") && n.startsWith("hackustry/")) {
                    classCount++;
                    try (DataInputStream dis = new DataInputStream(zf.getInputStream(ze))) {
                        int magic = dis.readInt();
                        if (magic != 0xCAFEBABE) fail("Invalid class magic: " + n);
                        dis.readUnsignedShort(); // minor
                        int major = dis.readUnsignedShort();
                        if (major > maxMajor) maxMajor = major;
                        if (major > 61) fail("Bytecode exceeds Java 17 (major=" + major + ") in " + n);
                    }
                }
            }
        }
        if (!hasModHjson || !hasIcon || !hasMap || !hasBundle) {
            fail("Missing required asset in " + jar.getName() + " (hjson=" + hasModHjson + ", icon=" + hasIcon + ", map=" + hasMap + ", bundle=" + hasBundle + ")");
        }
        if (expectDex && !hasDex) {
            fail("Universal JAR missing Android classes.dex: " + jar);
        }
        System.out.println("JAR_AUDIT name=" + jar.getName() + " bytes=" + jar.length()
            + " classes=" + classCount + " maxMajor=" + maxMajor + " (<=61 Java17)"
            + " dex=" + hasDex + " sprites=" + spriteCount);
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

    private static void printExactRegistrations() throws Exception {
        Class<?> blocksCls = Class.forName("hackustry.content.HackusatedBlocks", true, Vars.mods.getMod(MOD_ID).loader);
        int regBlocks = ((Seq<?>) blocksCls.getMethod("allEntries").invoke(null)).size;

        int totalModBlocks = 0, envBlocks = 0, ores = 0, pools = 0;
        for (Block b : Vars.content.blocks()) {
            if (isMod(b)) {
                totalModBlocks++;
                if (b instanceof Floor) {
                    envBlocks++;
                    if (b instanceof OverlayFloor) ores++;
                    else if (((Floor) b).isLiquid) pools++;
                }
            }
        }
        int items = 0, liquids = 0, statuses = 0, units = 0, planets = 0, sectors = 0;
        for (Item x : Vars.content.items()) if (isMod(x)) items++;
        for (Liquid x : Vars.content.liquids()) if (isMod(x)) liquids++;
        for (StatusEffect x : Vars.content.statusEffects()) if (isMod(x)) statuses++;
        for (UnitType x : Vars.content.units()) if (isMod(x)) units++;
        for (Planet p : Vars.content.planets()) {
            if (isMod(p)) planets++;
        }
        for (SectorPreset sp : Vars.content.sectors()) {
            if (isMod(sp)) sectors++;
        }

        // Count Hackusis Prime TechTree nodes reachable from quantum-landing root.
        Planet prime = Vars.content.planet("hackustry-reborn-hackusis-prime");
        TechTree.TechNode root = prime != null ? prime.techTree : null;
        int treeNodes = root != null ? countNodes(root, new ObjectSet<>()) : 0;

        Class<?> artCls = Class.forName("hackustry.game.ArtifactEngine", true, Vars.mods.getMod(MOD_ID).loader);
        Class<?> evtCls = Class.forName("hackustry.game.DynamicEventEngine", true, Vars.mods.getMod(MOD_ID).loader);
        Class<?> simCls = Class.forName("hackustry.game.BattleSimulatorEngine", true, Vars.mods.getMod(MOD_ID).loader);
        int artifacts = ((Seq<?>) artCls.getMethod("catalog").invoke(null)).size;
        int events = ((Seq<?>) evtCls.getMethod("registeredTypes").invoke(null)).size;
        int simPresets = ((Seq<?>) simCls.getMethod("presets").invoke(null)).size;

        System.out.println("EXACT_COUNTS registeredBlocks=" + regBlocks + " totalModBlocks=" + totalModBlocks
            + " envBlocks=" + envBlocks + " ores=" + ores + " pools=" + pools
            + " items=" + items + " liquids=" + liquids + " statuses=" + statuses
            + " units=" + units + " planets=" + planets + " sectors=" + sectors
            + " techTreeNodes=" + treeNodes + " artifacts=" + artifacts
            + " eventTypes=" + events + " simPresets=" + simPresets);
    }

    private static int countNodes(TechTree.TechNode n, ObjectSet<TechTree.TechNode> seen) {
        if (!seen.add(n)) return 0;
        int sum = 1;
        for (TechTree.TechNode c : n.children) sum += countNodes(c, seen);
        return sum;
    }

    private static boolean isMod(mindustry.ctype.MappableContent c) {
        return c != null && c.minfo != null && c.minfo.mod != null && MOD_ID.equals(c.minfo.mod.name);
    }

    private static void deleteRecursively(File f) {
        if (!f.exists()) return;
        File[] children = f.listFiles();
        if (children != null) for (File c : children) deleteRecursively(c);
        f.delete();
    }

    private static void fail(String msg) { throw new AssertionError("RELEASE_AUDIT_FAILED: " + msg); }
}
