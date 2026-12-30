import arc.*;
import arc.backend.headless.*;
import arc.files.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.entities.bullet.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.io.*;
import mindustry.mod.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.world.*;
import mindustry.world.blocks.defense.*;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.blocks.environment.*;
import mindustry.world.blocks.production.*;
import mindustry.world.blocks.storage.*;
import mindustry.world.meta.*;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;

/**
 * Headless Mindustry v160.9 regression test suite for Part 05 — Repair item stats, walls and storage.
 */
public final class ItemWallStorageTestTool {
    private static final String MOD_ID = "hackustry-reborn";

    private record ItemSpec(
        String id, String name, float explosiveness, float flammability,
        float radioactivity, float charge, int hardness, float cost
    ) {}

    private static final ItemSpec[] EXPECTED_ITEMS = {
        new ItemSpec("hackustry-reborn-hackium", "Hackium", 0.5f, 0f, 0f, 1.5f, 9, 0.2f),
        new ItemSpec("hackustry-reborn-voidite", "Voidite", 1.2f, 0f, 1.5f, 0.8f, 10, 0.2f),
        new ItemSpec("hackustry-reborn-chronos-shard", "Chronos Shard", 0.2f, 0f, 0.2f, 2.0f, 9, 0.2f),
        new ItemSpec("hackustry-reborn-omega-alloy", "Omega Alloy", 0.8f, 0f, 0.4f, 1.8f, 10, 0.1f),
        new ItemSpec("hackustry-reborn-quantum-core-item", "Quantum Matrix", 0f, 0f, 0f, 2.5f, 10, 0.1f),
        new ItemSpec("hackustry-reborn-glitch-dust", "Glitch Dust", 3.5f, 1.5f, 0.6f, 3.0f, 8, 0.2f),
        new ItemSpec("hackustry-reborn-aether-crystal", "Aether Crystal", 0f, 0f, 0f, 1.2f, 8, 0.2f),
        new ItemSpec("hackustry-reborn-null-ingot", "Null Ingot", 0f, 0f, 0f, 0f, 12, 0.1f)
    };

    private ItemWallStorageTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: ItemWallStorageTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-items-walls-storage");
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
                    System.out.println("ITEM_WALL_STORAGE_TESTS_OK");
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
        Class<?> reflectBuildCls = modClass("hackustry.content.HackusatedBuildBase$ReflectWallBuild");
        Class<?> storageBuildCls = modClass("hackustry.content.HackusatedBuildBase$InvincibleStorageBuild");

        testAllItemStatsAndStarterMining();
        testLaserTurretWidths();
        testPhaseMirrorWall(reflectBuildCls);
        testCoreLinkedVaults(dataDir, storageBuildCls);
    }

    private static void testAllItemStatsAndStarterMining() {
        System.out.println("[TEST] All 8 custom item stats and starter ore mining...");
        int maxHardness = 0;
        for (ItemSpec spec : EXPECTED_ITEMS) {
            Item item = Vars.content.item(spec.id);
            assertNotNull(item, "Missing item: " + spec.id);
            assertEquals(spec.name, item.localizedName, spec.id + " localizedName");
            assertEquals(spec.explosiveness, item.explosiveness, 0.0001f, spec.id + " explosiveness");
            assertEquals(spec.flammability, item.flammability, 0.0001f, spec.id + " flammability");
            assertEquals(spec.radioactivity, item.radioactivity, 0.0001f, spec.id + " radioactivity");
            assertEquals(spec.charge, item.charge, 0.0001f, spec.id + " charge");
            assertEquals(spec.hardness, item.hardness, spec.id + " hardness");
            assertEquals(spec.cost, item.cost, 0.0001f, spec.id + " cost");
            assertEquals(5f, item.healthScaling, 0.0001f, spec.id + " healthScaling");
            maxHardness = Math.max(maxHardness, item.hardness);
        }

        // Verify Hackium specifically as requested.
        Item hackium = Vars.content.item("hackustry-reborn-hackium");
        assertEquals(9, hackium.hardness, "Hackium hardness");
        assertEquals(1.5f, hackium.charge, 0.0001f, "Hackium charge");
        assertEquals(0.2f, hackium.cost, 0.0001f, "Hackium cost");

        // Verify starter mining capability on Hackusis Prime.
        Planet planet = Vars.content.planet("hackustry-reborn-hackusis-prime");
        assertNotNull(planet, "Hackusis Prime missing");
        CoreBlock starterCore = (CoreBlock) planet.defaultCore;
        assertNotNull(starterCore, "Hackusis Prime defaultCore missing");
        UnitType starterUnit = starterCore.unitType;
        assertNotNull(starterUnit, "Starter core unit missing");
        assertTrue(starterUnit.mineTier >= maxHardness,
            "Starter unit " + starterUnit.name + " mineTier=" + starterUnit.mineTier + " must mine max ore hardness=" + maxHardness);
        assertTrue(starterUnit.mineTier >= hackium.hardness, "Starter unit must mine Hackium");

        OreBlock oreHackium = (OreBlock) Vars.content.block("hackustry-reborn-ore-hackium");
        OreBlock oreAether = (OreBlock) Vars.content.block("hackustry-reborn-ore-aether-crystal");
        assertNotNull(oreHackium, "ore-hackium missing");
        assertNotNull(oreAether, "ore-aether-crystal missing");
        assertEquals(hackium, oreHackium.itemDrop, "ore-hackium drops Hackium");
        assertTrue(starterUnit.mineTier >= oreHackium.itemDrop.hardness, "Starter unit mines ore-hackium");
        assertTrue(starterUnit.mineTier >= oreAether.itemDrop.hardness, "Starter unit mines ore-aether-crystal");

        Drill qDrill = (Drill) Vars.content.block("hackustry-reborn-hackusated-drill");
        assertTrue(qDrill.tier >= maxHardness, "Quantum Drill must mine all custom ores");
        System.out.println("[OK] All 8 item stats and starter mining passed (maxHardness=" + maxHardness + ", starterMineTier=" + starterUnit.mineTier + ").");
    }

    private static void testLaserTurretWidths() {
        System.out.println("[TEST] Custom laser turret widths (catches shadowed this.width = width bug)...");
        assertLaserWidth("hackustry-reborn-hackusated-turret", 22f);
        assertLaserWidth("hackustry-reborn-one-shot-turret", 18f);
        assertLaserWidth("hackustry-reborn-meltdown-omega", 38f);
        System.out.println("[OK] Custom laser turret widths passed.");
    }

    private static void assertLaserWidth(String id, float expectedWidth) {
        PowerTurret pt = (PowerTurret) Vars.content.block(id);
        assertNotNull(pt, "Missing turret: " + id);
        LaserBulletType lb = (LaserBulletType) pt.shootType;
        assertNotNull(lb, "Expected LaserBulletType for " + id);
        assertEquals(expectedWidth, lb.width, 0.001f, id + " LaserBulletType.width");
    }

    private static void testPhaseMirrorWall(Class<?> reflectBuildCls) throws Exception {
        System.out.println("[TEST] Phase Mirror Wall reflection, exceptions, lightning, indestructibility, anti-recursion...");
        Wall reflectWall = (Wall) Vars.content.block("hackustry-reborn-reflect-wall");
        assertNotNull(reflectWall, "reflect-wall missing");
        reflectWall.stats.toMap().clear();
        reflectWall.setStats();
        StatCat deflectCat = Stat.baseDeflectChance.category;
        assertTrue(reflectWall.stats.toMap().containsKey(deflectCat), "reflect-wall deflect stat category missing");
        assertTrue(reflectWall.stats.toMap().get(deflectCat).containsKey(Stat.baseDeflectChance),
            "reflect-wall must report baseDeflectChance stat");
        assertEquals(0f, reflectWall.chanceDeflect, 0.0001f, "Vanilla damage-divided chanceDeflect should be 0 (handled by ReflectWallBuild)");

        resetWorld(32, 32);
        Vars.world.tile(10, 10).setBlock(reflectWall, Team.sharded, 0);
        Vars.world.tile(20, 10).setBlock(reflectWall, Team.crux, 0);
        Vars.world.endMapLoad();
        Vars.state.set(GameState.State.playing);

        Wall.WallBuild wall = (Wall.WallBuild) Vars.world.tile(10, 10).build;
        Wall.WallBuild enemyWall = (Wall.WallBuild) Vars.world.tile(20, 10).build;
        assertTrue(reflectBuildCls.isInstance(wall), "reflect-wall must build ReflectWallBuild");
        Method clearHistory = reflectBuildCls.getMethod("clearReflectionHistory");
        Method reflectionCount = reflectBuildCls.getMethod("reflectionCount", Bullet.class);
        Method isReflectable = reflectBuildCls.getMethod("isReflectable", Bullet.class);
        clearHistory.invoke(null);

        // Indestructibility checks.
        wall.damage(1_000_000_000f);
        wall.damagePierce(1_000_000_000f);
        wall.damageContinuous(1_000_000_000f);
        wall.kill();
        assertTrue(!wall.dead(), "Phase Mirror Wall must survive damage and kill()");
        assertEquals(wall.maxHealth(), wall.health(), 0.01f, "Phase Mirror Wall health restored");

        // 1) High-damage reflectable projectile: 20/20 must reflect (vanilla chanceDeflect=1f gives ~0.0001%!).
        int lightningBefore = countDamageLightning(Team.sharded);
        BasicBulletType highDmgBullet = new BasicBulletType(6f, 1_000_000f);
        for (int i = 0; i < 20; i++) {
            Bullet b = highDmgBullet.create(null, Team.crux, wall.x - 10f, wall.y, 0f);
            assertNotNull(b, "Bullet creation failed");
            assertTrue((Boolean) isReflectable.invoke(null, b), "High-damage BasicBulletType must be reflectable");
            float oldVx = b.vel.x;
            assertTrue(oldVx > 0.1f, "Bullet should travel +X toward wall");

            boolean absorbed = wall.collision(b);
            assertTrue(!absorbed, "Eligible bullet #" + i + " must be reflected (return false), not absorbed");
            assertTrue(b.vel.x < 0f && Math.abs(b.vel.x + oldVx) < 0.01f, "Bullet vel.x must invert on X-face impact");
            assertEquals(Team.sharded, b.team, "Reflected bullet team must switch to wall team");
            assertEquals(wall, b.owner, "Reflected bullet owner must become wall");
            assertEquals(1, reflectionCount.invoke(null, b), "reflectionCount must be 1");

            // Anti-recursion: same wall ignores re-collision.
            float vxAfter = b.vel.x;
            assertTrue(!wall.collision(b), "Same wall must ignore its own reflected bullet");
            assertEquals(vxAfter, b.vel.x, 0.001f, "Same wall must NOT flip bullet velocity back");
            assertEquals(1, reflectionCount.invoke(null, b), "reflectionCount must stay 1 on same wall");

            // Anti-recursion: opposing enemy Phase Mirror Wall absorbs instead of ping-ponging infinitely.
            assertTrue(enemyWall.collision(b), "Opposing mirror wall must absorb already-reflected bullet");
            assertEquals(1, reflectionCount.invoke(null, b), "reflectionCount must remain bounded at 1");
            b.remove();
        }
        int lightningAfter = countDamageLightning(Team.sharded);
        assertTrue(lightningAfter > lightningBefore,
            "Counter-lightning (Bullets.damageLightning) must spawn on enemy projectile impact");

        // 2) Unsupported non-reflectable projectile exceptions.
        BulletType[] nonReflectables = {
            new LaserBulletType(500f),
            new ContinuousLaserBulletType(500f),
            new PointBulletType() {{ damage = 500f; speed = 10f; }},
            new LightningBulletType() {{ damage = 500f; }},
            new BasicBulletType(6f, 500f) {{ reflectable = false; }}
        };
        for (BulletType bt : nonReflectables) {
            Bullet b = bt.create(null, Team.crux, wall.x - 10f, wall.y, 0f);
            assertNotNull(b, "Failed to create " + bt.getClass().getSimpleName());
            float origVx = b.vel.x;
            float origVy = b.vel.y;
            assertTrue(!(Boolean) isReflectable.invoke(null, b), bt.getClass().getSimpleName() + " must NOT be reflectable");
            assertTrue(wall.collision(b), bt.getClass().getSimpleName() + " must be absorbed (return true)");
            assertEquals(Team.crux, b.team, bt.getClass().getSimpleName() + " team must stay crux");
            assertEquals(origVx, b.vel.x, 0.001f, bt.getClass().getSimpleName() + " vel.x unchanged");
            assertEquals(origVy, b.vel.y, 0.001f, bt.getClass().getSimpleName() + " vel.y unchanged");
            b.remove();
        }

        // 3) Stationary projectile (vel.len() <= 0.1f) must be absorbed, not reflected.
        Bullet slow = new BasicBulletType(0.05f, 100f).create(null, Team.crux, wall.x - 4f, wall.y, 0f);
        assertTrue(!(Boolean) isReflectable.invoke(null, slow), "Stationary bullet must NOT be reflectable");
        assertTrue(wall.collision(slow), "Stationary bullet must be absorbed");
        assertEquals(Team.crux, slow.team, "Stationary bullet team unchanged");
        slow.remove();

        // Wall still alive after everything.
        assertTrue(!wall.dead(), "Phase Mirror Wall still alive after all projectile tests");
        clearHistory.invoke(null);
        Vars.logic.reset();
        System.out.println("[OK] Phase Mirror Wall tests passed (counter-lightning bullets=" + (lightningAfter - lightningBefore) + ").");
    }

    private static void testCoreLinkedVaults(File dataDir, Class<?> storageBuildCls) throws Exception {
        System.out.println("[TEST] Core-linked Chrono Vault (2x2, 100K) and Singularity Vault (3x3, 10M), second core, reload, detach...");
        StorageBlock chronoVault = (StorageBlock) Vars.content.block("hackustry-reborn-chrono-vault");
        StorageBlock infiniteVault = (StorageBlock) Vars.content.block("hackustry-reborn-infinite-vault");
        assertNotNull(chronoVault, "chrono-vault missing");
        assertNotNull(infiniteVault, "infinite-vault missing");
        assertTrue(chronoVault.coreMerge && infiniteVault.coreMerge, "Both vaults must have coreMerge=true");

        resetWorld(40, 40);
        // Place standalone Chrono Vault first and seed it with 500 copper.
        Vars.world.tile(6, 10).setBlock(chronoVault, Team.sharded, 0);
        // Place standalone Singularity Vault adjacent to where the core will be (10,10 is coreShard 3x3).
        Vars.world.tile(13, 10).setBlock(infiniteVault, Team.sharded, 0);
        Vars.world.endMapLoad();
        Vars.state.set(GameState.State.playing);

        Building standaloneChrono = Vars.world.tile(6, 10).build;
        Building standaloneInf = Vars.world.tile(13, 10).build;
        assertTrue(storageBuildCls.isInstance(standaloneChrono), "chronoVault must build InvincibleStorageBuild");
        assertTrue(storageBuildCls.isInstance(standaloneInf), "infiniteVault must build InvincibleStorageBuild");
        assertTrue(standaloneChrono instanceof StorageBlock.StorageBuild, "chronoVault must extend StorageBuild");
        assertTrue(standaloneInf instanceof StorageBlock.StorageBuild, "infiniteVault must extend StorageBuild");

        StorageBlock.StorageBuild sChrono = (StorageBlock.StorageBuild) standaloneChrono;
        StorageBlock.StorageBuild sInf = (StorageBlock.StorageBuild) standaloneInf;
        assertEquals(100_000, sChrono.getMaximumAccepted(Items.copper), "Standalone chronoVault cap");
        assertEquals(10_000_000, sInf.getMaximumAccepted(Items.copper), "Standalone infiniteVault cap");
        sChrono.items.set(Items.copper, 500);
        sInf.items.set(Items.copper, 1_200);
        assertEquals(500, sChrono.items.get(Items.copper), "Standalone chronoVault inventory");
        assertEquals(1_200, sInf.items.get(Items.copper), "Standalone infiniteVault inventory");

        // Place coreShard (3x3, cap 4000) at (10,10) so it touches Singularity Vault (3x3 at 13,10 -> occupies 12..14, 9..11).
        // Core at (10,10) occupies (9..11, 9..11). Let's place core first with 3000 copper, then attach both vaults!
        resetWorld(40, 40);
        Vars.world.tile(10, 10).setBlock(Blocks.coreShard, Team.sharded, 0);
        Vars.world.endMapLoad();
        Vars.state.set(GameState.State.playing);
        CoreBlock.CoreBuild core1 = (CoreBlock.CoreBuild) Vars.world.tile(10, 10).build;
        int baseCap = Blocks.coreShard.itemCapacity;
        assertEquals(baseCap, core1.storageCapacity, "Base core capacity");
        core1.items.set(Items.copper, 3_000);

        // Attach 2x2 Chrono Vault on left edge (core x=9..11, y=9..11; 2x2 at (7,10) occupies x=7..8, y=10..11).
        Tile chronoTile = Vars.world.tile(7, 10);
        chronoTile.setBlock(chronoVault, Team.sharded, 0);
        // Attach 3x3 Singularity Vault on right edge (center (13,10) occupies x=12..14, y=9..11).
        Tile infTile = Vars.world.tile(13, 10);
        infTile.setBlock(infiniteVault, Team.sharded, 0);
        // Pre-seed before proximity update? Let's verify merge via tile placement with item add first.
        StorageBlock.StorageBuild cv = (StorageBlock.StorageBuild) chronoTile.build;
        StorageBlock.StorageBuild iv = (StorageBlock.StorageBuild) infTile.build;
        cv.onProximityUpdate();
        iv.onProximityUpdate();
        core1.onProximityUpdate();

        assertEquals(core1, cv.linkedCore, "chronoVault must link to core1");
        assertEquals(core1, iv.linkedCore, "infiniteVault must link to core1");
        assertEquals(baseCap + 100_000 + 10_000_000, core1.storageCapacity, "core1 storageCapacity must include both vaults");
        assertEquals(core1.items, cv.items, "chronoVault must share core1 ItemModule");
        assertEquals(core1.items, iv.items, "infiniteVault must share core1 ItemModule");
        assertEquals(core1.getMaximumAccepted(Items.copper), cv.getMaximumAccepted(Items.copper), "chronoVault getMaximumAccepted delegates to linkedCore");
        assertEquals(core1.getMaximumAccepted(Items.copper), iv.getMaximumAccepted(Items.copper), "infiniteVault getMaximumAccepted delegates to linkedCore");

        // Vault handles incoming item directly into shared core storage.
        assertTrue(cv.acceptItem(null, Items.copper), "chronoVault accepts copper for linked core");
        cv.handleItem(null, Items.copper);
        assertEquals(3_001, core1.items.get(Items.copper), "Item inserted into chronoVault enters core1");

        // Indestructibility check on vaults.
        cv.damage(1_000_000_000f);
        cv.kill();
        iv.damage(1_000_000_000f);
        iv.kill();
        assertTrue(!cv.dead() && !iv.dead(), "Vaults must remain indestructible");

        // Verify placing a pre-filled Chrono Vault merges its inventory into the core (via non-generating proximity update).
        Tile chronoTile2 = Vars.world.tile(10, 12);
        chronoTile2.setBlock(chronoVault, Team.sharded, 0);
        StorageBlock.StorageBuild cv2 = (StorageBlock.StorageBuild) chronoTile2.build;
        // Simulate vault having held 500 items before touching core1.
        cv2.items = new mindustry.world.modules.ItemModule();
        cv2.items.set(Items.lead, 500);
        core1.onProximityUpdate();
        assertEquals(core1, cv2.linkedCore, "cv2 must link to core1");
        assertEquals(500, core1.items.get(Items.lead), "cv2 pre-existing lead must merge into core1");
        assertEquals(baseCap + 200_000 + 10_000_000, core1.storageCapacity, "core1 cap with 3 linked vaults");

        // Save and reload: linkedCore, capacity, and inventory must survive.
        Fi saveFile = new Fi(new File(dataDir, "vault-core-test.msav"));
        SaveIO.save(saveFile);
        Vars.logic.reset();
        SaveIO.load(saveFile);
        Vars.state.set(GameState.State.playing);

        CoreBlock.CoreBuild reloadedCore1 = (CoreBlock.CoreBuild) Vars.world.tile(10, 10).build;
        StorageBlock.StorageBuild rCv = (StorageBlock.StorageBuild) Vars.world.tile(7, 10).build;
        StorageBlock.StorageBuild rIv = (StorageBlock.StorageBuild) Vars.world.tile(13, 10).build;
        StorageBlock.StorageBuild rCv2 = (StorageBlock.StorageBuild) Vars.world.tile(10, 12).build;
        assertEquals(reloadedCore1, rCv.linkedCore, "Reloaded chronoVault stays linked");
        assertEquals(reloadedCore1, rIv.linkedCore, "Reloaded infiniteVault stays linked");
        assertEquals(reloadedCore1, rCv2.linkedCore, "Reloaded cv2 stays linked");
        assertEquals(baseCap + 200_000 + 10_000_000, reloadedCore1.storageCapacity, "Reloaded storageCapacity preserved");
        assertEquals(3_001, reloadedCore1.items.get(Items.copper), "Reloaded copper preserved");
        assertEquals(500, reloadedCore1.items.get(Items.lead), "Reloaded lead preserved");

        // Add a second core (coreFoundation 4x4, cap 9000) elsewhere on the map: shared core inventory preserved.
        Tile core2Tile = Vars.world.tile(28, 28);
        core2Tile.setBlock(Blocks.coreFoundation, Team.sharded, 0);
        CoreBlock.CoreBuild core2 = (CoreBlock.CoreBuild) core2Tile.build;
        core2.onProximityUpdate();
        assertEquals(reloadedCore1.items, core2.items, "Second core shares ItemModule with first core");
        assertEquals(3_001, core2.items.get(Items.copper), "Second core sees merged vault copper");
        assertEquals(500, core2.items.get(Items.lead), "Second core sees merged vault lead");

        // Detach/deconstruct infiniteVault and cv2: capacity updates cleanly (includes core2's 9000 cap) and legitimate inventory is preserved.
        int core2Cap = Blocks.coreFoundation.itemCapacity;
        Vars.world.tile(13, 10).setBlock(Blocks.air);
        Vars.world.tile(10, 12).setBlock(Blocks.air);
        reloadedCore1.onProximityUpdate();
        assertEquals(baseCap + core2Cap + 100_000, reloadedCore1.storageCapacity, "Capacity drops after deconstructing 2 vaults");
        assertEquals(3_001, reloadedCore1.items.get(Items.copper), "Copper preserved after deconstruction");
        assertEquals(500, reloadedCore1.items.get(Items.lead), "Lead preserved after deconstruction");

        // Detach remaining chronoVault when core holds 8000 copper — fits inside combined core1+core2 capacity (13000) cleanly.
        reloadedCore1.items.set(Items.copper, 8_000);
        Vars.world.tile(7, 10).setBlock(Blocks.air);
        reloadedCore1.onProximityUpdate();
        assertEquals(baseCap + core2Cap, reloadedCore1.storageCapacity, "Capacity returns to combined core1+core2 capacity after removing last vault");
        assertEquals(8_000, reloadedCore1.items.get(Items.copper), "Inventory preserved cleanly within combined core capacity");

        // Also verify removing the core while a vault is attached: vault unlinks cleanly and preserves shared inventory.
        Vars.world.tile(7, 10).setBlock(chronoVault, Team.sharded, 0);
        StorageBlock.StorageBuild reattached = (StorageBlock.StorageBuild) Vars.world.tile(7, 10).build;
        reloadedCore1.onProximityUpdate();
        assertEquals(reloadedCore1, reattached.linkedCore, "Reattached vault links to core1");
        reloadedCore1.items.set(Items.copper, 2_500);
        Vars.world.tile(10, 10).setBlock(Blocks.air);
        assertNull(reattached.linkedCore, "Vault must unlink cleanly when core1 is removed");
        int vaultShare = reattached.items.get(Items.copper);
        int core2Share = core2.items.get(Items.copper);
        assertTrue(vaultShare > 0 && core2Share > 0, "Mindustry detachStorage should split share between detached vault and core2 (vault=" + vaultShare + ", core2=" + core2Share + ")");
        assertEquals(2_500, vaultShare + core2Share, "Total team copper must be 100% conserved across detached vault + core2");

        // Single-core detach cap check: remove core2, attach chronoVault with 8000 copper (> coreShard 4000), then remove vault.
        Vars.world.tile(28, 28).setBlock(Blocks.air);
        Vars.world.tile(10, 10).setBlock(Blocks.coreShard, Team.sharded, 0);
        CoreBlock.CoreBuild soloCore = (CoreBlock.CoreBuild) Vars.world.tile(10, 10).build;
        soloCore.onProximityUpdate();
        assertEquals(soloCore, reattached.linkedCore, "Vault links to soloCore");
        soloCore.items.set(Items.copper, 8_000);
        Vars.world.tile(7, 10).setBlock(Blocks.air);
        soloCore.onProximityUpdate();
        assertEquals(baseCap, soloCore.storageCapacity, "Solo core returns to base capacity after vault removal");
        assertTrue(soloCore.items.get(Items.copper) >= baseCap && soloCore.items.get(Items.copper) <= 8_000,
            "Solo core inventory obeys engine storage rules after vault removal (got " + soloCore.items.get(Items.copper) + ")");

        Vars.logic.reset();
        System.out.println("[OK] Core-linked Chrono Vault & Singularity Vault tests passed.");
    }

    private static int countDamageLightning(Team team) {
        final int[] count = {0};
        Groups.bullet.each(b -> {
            if (b != null && b.team == team && b.type == Bullets.damageLightning && Math.abs(b.damage - 5000f) < 0.01f) {
                count[0]++;
            }
        });
        return count[0];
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
        Vars.state.rules = new Rules();
        Vars.state.rules.waves = false;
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
        throw new AssertionError("ITEM_WALL_STORAGE_TEST_FAILED: " + msg);
    }
}
