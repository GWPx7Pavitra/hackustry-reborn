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
import mindustry.game.Objectives.*;
import mindustry.gen.*;
import mindustry.mod.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.world.*;
import mindustry.world.blocks.ConstructBlock;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.blocks.liquid.*;
import mindustry.world.blocks.production.*;
import mindustry.world.blocks.storage.*;
import mindustry.world.blocks.units.*;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;

/**
 * Headless Mindustry v160.9 regression test suite for Part 07 —
 * Build the first ten minutes and factory economy.
 */
public final class EconomyAndOnboardingTestTool {
    private static final String MOD_ID = "hackustry-reborn";

    private EconomyAndOnboardingTestTool() {}

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: EconomyAndOnboardingTestTool <modJar> <workDir>");
            System.exit(2);
        }
        File modJar = new File(args[0]).getAbsoluteFile();
        File workDir = new File(args[1]).getAbsoluteFile();
        if (!modJar.isFile()) fail("Mod JAR not found: " + modJar);

        File dataDir = new File(workDir, "config-economy");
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
                    System.out.println("ECONOMY_ONBOARDING_TESTS_OK");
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
        Class<?> trackerCls = modClass("hackustry.game.OnboardingGoalTracker");
        Class<?> goalCls = modClass("hackustry.game.OnboardingGoalTracker$Goal");
        Class<?> choiceCls = modClass("hackustry.game.OnboardingGoalTracker$CacheChoice");
        Class<?> policyCls = modClass("hackustry.game.PlayModePolicy");

        testTechTreeAcyclicAndReachability();
        testStarterCacheNoEndgameLoot();
        testQuantumLandingGoalFlowAndBothBranches(trackerCls, goalCls, choiceCls, policyCls);
        testLiquidPumpsPipesAndCappedBenefits();
    }

    private static void testTechTreeAcyclicAndReachability() {
        System.out.println("[TEST] TechTree cycle detection, clean-profile reachability, fleet placement, and Aether Bastion optionality...");
        Planet planet = Vars.content.planet("hackustry-reborn-hackusis-prime");
        assertNotNull(planet, "hackusis-prime missing");
        TechTree.TechNode root = planet.techTree;
        assertNotNull(root, "hackusis-prime techTree missing");

        // Build full dependency map: child -> parents + objectives (sectors/research/produce).
        ObjectMap<UnlockableContent, TechTree.TechNode> byContent = new ObjectMap<>();
        ObjectMap<TechTree.TechNode, Seq<TechTree.TechNode>> deps = new ObjectMap<>();
        Seq<TechTree.TechNode> allNodes = new Seq<>();
        collectNodes(root, allNodes, byContent);

        for (TechTree.TechNode n : allNodes) {
            Seq<TechTree.TechNode> d = new Seq<>();
            if (n.parent != null) d.add(n.parent);
            if (n.objectives != null) {
                for (Objective obj : n.objectives) {
                    if (obj instanceof SectorComplete sc && sc.preset != null && byContent.containsKey(sc.preset)) {
                        d.add(byContent.get(sc.preset));
                    } else if (obj instanceof OnSector os && os.preset != null && byContent.containsKey(os.preset)) {
                        d.add(byContent.get(os.preset));
                    } else if (obj instanceof Research res && res.content != null && byContent.containsKey(res.content)) {
                        d.add(byContent.get(res.content));
                    } else if (obj instanceof Produce prod && prod.content != null && byContent.containsKey(prod.content)) {
                        TechTree.TechNode target = byContent.get(prod.content);
                        // Mindustry's nodeProduce(X) attaches Produce(X) onto node X itself (a self-trigger, not a cycle).
                        if (target != n) d.add(target);
                    }
                }
            }
            deps.put(n, d);
        }

        // Cycle check via 3-color DFS across ALL parent + objective edges.
        ObjectIntMap<TechTree.TechNode> state = new ObjectIntMap<>(); // 0=unvisited, 1=visiting, 2=done
        for (TechTree.TechNode n : allNodes) {
            assertNoCycle(n, deps, state, new Seq<>());
        }

        // Verify buildable ships are under omegaFactory (NOT hackusatedSpawner) and Aether Bastion is NOT required by main spine!
        TechTree.TechNode factoryNode = byContent.get(Vars.content.block("hackustry-reborn-omega-factory"));
        TechTree.TechNode crucibleNode = byContent.get(Vars.content.block("hackustry-reborn-hackium-crucible"));
        TechTree.TechNode blasterNode = byContent.get(Vars.content.block("hackustry-reborn-hackium-blaster"));
        TechTree.TechNode spawnerNode = byContent.get(Vars.content.block("hackustry-reborn-hackusated-spawner"));
        TechTree.TechNode beaconNode = byContent.get(Vars.content.block("hackustry-reborn-survey-beacon"));
        TechTree.TechNode aetherBastionNode = byContent.get(findSector("hackustry-reborn-aether-bastion"));
        TechTree.TechNode nullSingNode = byContent.get(findSector("hackustry-reborn-null-singularity"));
        TechTree.TechNode quantumMatrixNode = byContent.get(Vars.content.item("hackustry-reborn-quantum-core-item"));
        assertNotNull(factoryNode, "omega-factory node missing");
        assertNotNull(crucibleNode, "hackium-crucible node missing");
        assertNotNull(blasterNode, "hackium-blaster node missing");
        assertNotNull(spawnerNode, "hackusated-spawner node missing");
        assertNotNull(beaconNode, "survey-beacon node missing");

        for (String shipId : new String[]{"hackustry-reborn-nano-fabricator", "hackustry-reborn-aegis-guardian", "hackustry-reborn-void-reaper"}) {
            TechTree.TechNode shipNode = byContent.get(Vars.content.unit(shipId));
            assertNotNull(shipNode, shipId + " missing from TechTree");
            assertTrue(isAncestor(factoryNode, shipNode), shipId + " must sit under Omega Ship Fabricator");
            assertTrue(!isAncestor(spawnerNode, shipNode), shipId + " must NOT require unlimited spawner");
        }
        assertTrue(isAncestor(factoryNode, spawnerNode), "Unlimited spawner must sit deeper than Omega Ship Fabricator");
        assertTrue(!dependsOn(nullSingNode, aetherBastionNode, deps, new ObjectSet<>()),
            "Main spine (Null Singularity) must NOT require optional Aether Bastion");
        assertTrue(!dependsOn(quantumMatrixNode, aetherBastionNode, deps, new ObjectSet<>()),
            "Quantum Matrix must NOT require optional Aether Bastion");

        // Verify clean profile can reach refinery, armed defense, and a useful manufactured ship (Aegis Guardian) without cheats or sector-completion locks!
        for (TechTree.TechNode target : new TechTree.TechNode[]{crucibleNode, blasterNode, factoryNode, byContent.get(Vars.content.unit("hackustry-reborn-aegis-guardian"))}) {
            ObjectSet<TechTree.TechNode> visited = new ObjectSet<>();
            assertTrue(!requiresSectorComplete(target, deps, visited),
                target.content.name + " must be reachable on Sector 0 without SectorComplete locks");
        }

        // Verify UnitFactory plans include nanoFabricator, aegisGuardian, voidReaper.
        UnitFactory uf = (UnitFactory) Vars.content.block("hackustry-reborn-omega-factory");
        ObjectSet<UnitType> builtTypes = new ObjectSet<>();
        for (UnitFactory.UnitPlan plan : uf.plans) builtTypes.add(plan.unit);
        assertTrue(builtTypes.contains(Vars.content.unit("hackustry-reborn-nano-fabricator")), "omegaFactory builds Nano Fabricator");
        assertTrue(builtTypes.contains(Vars.content.unit("hackustry-reborn-aegis-guardian")), "omegaFactory builds Aegis Guardian");
        assertTrue(builtTypes.contains(Vars.content.unit("hackustry-reborn-void-reaper")), "omegaFactory builds Void Reaper");
        System.out.println("[OK] TechTree acyclic (" + allNodes.size + " nodes), clean-profile reachable, ships under omegaFactory, Aether Bastion optional.");
    }

    private static void testStarterCacheNoEndgameLoot() {
        System.out.println("[TEST] Quantum Landing NE derelict cache excludes endgame resources...");
        SectorPreset ql = findSector("hackustry-reborn-quantum-landing");
        Planet planet = Vars.content.planet("hackustry-reborn-hackusis-prime");
        Vars.logic.reset();
        Vars.world.beginMapLoad();
        Tiles tiles = Vars.world.resize(160, 160);
        WorldParams wp = new WorldParams();
        wp.seedOffset = 0;
        planet.generator.generate(tiles, ql.sector, wp);
        Vars.world.endMapLoad();

        Block oreQuantum = Vars.content.block("hackustry-reborn-ore-quantum-matrix");
        Block oreVoidite = Vars.content.block("hackustry-reborn-ore-voidite");
        Block oreNull = Vars.content.block("hackustry-reborn-ore-null-ingot");
        Block oreChronos = Vars.content.block("hackustry-reborn-ore-chronos-shard");
        int quantumCount = 0, voiditeCount = 0, nullCount = 0, chronosCount = 0;
        for (int x = 0; x < tiles.width; x++) {
            for (int y = 0; y < tiles.height; y++) {
                Block ov = tiles.getn(x, y).overlay();
                if (ov == oreQuantum) quantumCount++;
                else if (ov == oreVoidite) voiditeCount++;
                else if (ov == oreNull) nullCount++;
                else if (ov == oreChronos) chronosCount++;
            }
        }
        assertEquals(0, quantumCount, "Starter sector NE cache must NOT contain endgame Quantum Matrix ore");
        assertEquals(0, voiditeCount, "Starter sector must NOT contain endgame Voidite ore");
        assertEquals(0, nullCount, "Starter sector must NOT contain endgame Null Ingot ore");
        assertTrue(chronosCount > 0, "Starter sector NE cache should contain early-mid Chronos Shard ore");
        System.out.println("[OK] Quantum Landing NE cache verified (chronos=" + chronosCount + ", endgame=0).");
    }

    private static void testQuantumLandingGoalFlowAndBothBranches(
        Class<?> trackerCls, Class<?> goalCls, Class<?> choiceCls, Class<?> policyCls
    ) throws Exception {
        System.out.println("[TEST] Quantum Landing 1-goal-at-a-time flow, Survey Beacon bearing, Freeze Charge & Reinforce Home...");
        SectorPreset ql = findSector("hackustry-reborn-quantum-landing");
        Method evaluate = trackerCls.getMethod("evaluate", Rules.class, Team.class);
        Method activate = trackerCls.getMethod("activateBeacon", Rules.class, Team.class);
        Method choose = trackerCls.getMethod("chooseCacheOption", Rules.class, Team.class, choiceCls);
        Method useFreeze = trackerCls.getMethod("useFreezeCharge", Rules.class, Team.class);

        Object gLocate = Enum.valueOf((Class<Enum>) goalCls, "LOCATE_ORES");
        Object gLogistics = Enum.valueOf((Class<Enum>) goalCls, "CONNECT_LOGISTICS");
        Object gProduce = Enum.valueOf((Class<Enum>) goalCls, "PRODUCE_OMEGA_ALLOY");
        Object gBeacon = Enum.valueOf((Class<Enum>) goalCls, "ACTIVATE_BEACON");
        Object gChoice = Enum.valueOf((Class<Enum>) goalCls, "CACHE_CHOICE");
        Object gComplete = Enum.valueOf((Class<Enum>) goalCls, "COMPLETE");
        Object cFreeze = Enum.valueOf((Class<Enum>) choiceCls, "FREEZE_CHARGE");
        Object cReinforce = Enum.valueOf((Class<Enum>) choiceCls, "REINFORCE_HOME");

        Item hackium = Vars.content.item("hackustry-reborn-hackium");
        Item aether = Vars.content.item("hackustry-reborn-aether-crystal");
        Item alloy = Vars.content.item("hackustry-reborn-omega-alloy");
        Block miniCore = Vars.content.block("hackustry-reborn-mini-core");
        Block drill = Vars.content.block("hackustry-reborn-hackium-drill");
        Block conv = Vars.content.block("hackustry-reborn-hackusated-conveyor");
        Block crucible = Vars.content.block("hackustry-reborn-hackium-crucible");
        Block beacon = Vars.content.block("hackustry-reborn-survey-beacon");

        // Branch A: Freeze Charge.
        resetWorld(140, 140);
        Rules rA = new Rules();
        rA.sector = ql.sector;
        ql.rules.get(rA);
        Vars.state.rules = rA;
        Vars.state.set(GameState.State.playing);
        policyCls.getMethod("onWorldLoaded", Rules.class).invoke(null, rA);

        Vars.world.tile(40, 40).setBlock(miniCore, Team.sharded, 0);
        CoreBlock.CoreBuild coreA = (CoreBlock.CoreBuild) Vars.world.tile(40, 40).build;
        coreA.items.clear();

        Object st = evaluate.invoke(null, rA, Team.sharded);
        assertEquals(gLocate, st.getClass().getField("goal").get(st), "Step 1: LOCATE_ORES");
        assertNotNull(st.getClass().getField("blockedReason").get(st), "Step 1 explains why Crucible is blocked");

        coreA.items.set(hackium, 20);
        coreA.items.set(aether, 15);
        st = evaluate.invoke(null, rA, Team.sharded);
        assertEquals(gLogistics, st.getClass().getField("goal").get(st), "Step 2: CONNECT_LOGISTICS");

        Vars.world.tile(44, 40).setBlock(drill, Team.sharded, 0);
        Vars.world.tile(46, 40).setBlock(conv, Team.sharded, 0);
        st = evaluate.invoke(null, rA, Team.sharded);
        assertEquals(gProduce, st.getClass().getField("goal").get(st), "Step 3: PRODUCE_OMEGA_ALLOY");

        Vars.world.tile(48, 40).setBlock(crucible, Team.sharded, 0);
        coreA.items.set(alloy, 5);
        st = evaluate.invoke(null, rA, Team.sharded);
        assertEquals(gProduce, st.getClass().getField("goal").get(st), "Stays on PRODUCE_OMEGA_ALLOY until 10 alloy");
        assertTrue(!(Boolean) activate.invoke(null, rA, Team.sharded), "Cannot activate beacon with only 5 Omega Alloy");

        coreA.items.set(alloy, 12);
        Vars.world.tile(52, 40).setBlock(beacon, Team.sharded, 0);
        st = evaluate.invoke(null, rA, Team.sharded);
        assertEquals(gBeacon, st.getClass().getField("goal").get(st), "Step 4: ACTIVATE_BEACON");

        assertTrue((Boolean) activate.invoke(null, rA, Team.sharded), "Beacon activates with 10 Omega Alloy");
        assertEquals(2, coreA.items.get(alloy), "Beacon consumes exact 10 Omega Alloy cost");
        st = evaluate.invoke(null, rA, Team.sharded);
        assertEquals(gChoice, st.getClass().getField("goal").get(st), "Step 5: CACHE_CHOICE");
        float dist = st.getClass().getField("distanceTiles").getFloat(st);
        assertTrue(dist > 40f && dist < 80f, "Beacon gives reasonable NE cache distance (got " + dist + ")");

        // Choose Freeze Charge and spend it once on an enemy Dagger.
        assertTrue((Boolean) choose.invoke(null, rA, Team.sharded, cFreeze), "Freeze Charge choice succeeds");
        assertTrue(!(Boolean) choose.invoke(null, rA, Team.sharded, cReinforce), "Cannot claim both branches");
        st = evaluate.invoke(null, rA, Team.sharded);
        assertEquals(gComplete, st.getClass().getField("goal").get(st), "COMPLETE after Freeze choice");
        assertEquals(1, st.getClass().getField("freezeCharges").getInt(st), "1 freeze charge granted");

        Unit enemy = UnitTypes.dagger.spawn(Team.crux, 500f, 500f);
        int frozen = (Integer) useFreeze.invoke(null, rA, Team.sharded);
        assertTrue(frozen >= 1, "Freeze charge freezes enemy unit");
        assertTrue(enemy.hasEffect(Vars.content.statusEffect("hackustry-reborn-chrono-freeze")), "Enemy received Chrono Freeze");
        assertEquals(-1, useFreeze.invoke(null, rA, Team.sharded), "One-use freeze charge cannot be reused");
        enemy.remove();

        // Branch B: Reinforce Home (no endgame items granted!).
        resetWorld(140, 140);
        Rules rB = new Rules();
        rB.sector = ql.sector;
        ql.rules.get(rB);
        Vars.state.rules = rB;
        Vars.state.set(GameState.State.playing);
        policyCls.getMethod("onWorldLoaded", Rules.class).invoke(null, rB);
        Vars.world.tile(40, 40).setBlock(miniCore, Team.sharded, 0);
        CoreBlock.CoreBuild coreB = (CoreBlock.CoreBuild) Vars.world.tile(40, 40).build;
        coreB.items.clear();
        coreB.items.set(alloy, 10);
        assertTrue((Boolean) activate.invoke(null, rB, Team.sharded), "Branch B beacon activates");
        assertTrue((Boolean) choose.invoke(null, rB, Team.sharded, cReinforce), "Reinforce Home choice succeeds");
        assertEquals(120, coreB.items.get(Items.copper), "Reinforce Home grants +120 Copper");
        assertEquals(80, coreB.items.get(Items.lead), "Reinforce Home grants +80 Lead");
        assertEquals(40, coreB.items.get(hackium), "Reinforce Home grants +40 Hackium");
        assertEquals(30, coreB.items.get(aether), "Reinforce Home grants +30 Aether Crystal");
        assertEquals(0, coreB.items.get(Vars.content.item("hackustry-reborn-null-ingot")), "No Null Ingot in starter cache choice");
        assertEquals(0, coreB.items.get(Vars.content.item("hackustry-reborn-voidite")), "No Voidite in starter cache choice");
        assertEquals(0, coreB.items.get(Vars.content.item("hackustry-reborn-quantum-core-item")), "No Quantum Matrix in starter cache choice");
        System.out.println("[OK] Quantum Landing goal flow & both NE cache branches passed.");
    }

    private static void testLiquidPumpsPipesAndCappedBenefits() {
        System.out.println("[TEST] Accessible pumps/conduits and all 6 optional capped liquid benefits...");
        Pump pump = (Pump) Vars.content.block("hackustry-reborn-hackium-pump");
        Conduit conduit = (Conduit) Vars.content.block("hackustry-reborn-hackium-conduit");
        Block augmenter = Vars.content.block("hackustry-reborn-liquid-augmenter");
        LiquidTurret cannon = (LiquidTurret) Vars.content.block("hackustry-reborn-void-plasma-cannon");
        Block trap = Vars.content.block("hackustry-reborn-stasis-trap");
        Block crucible = Vars.content.block("hackustry-reborn-hackium-crucible");

        assertNotNull(pump, "hackium-pump missing");
        assertNotNull(conduit, "hackium-conduit missing");
        assertNotNull(augmenter, "liquid-augmenter missing");
        assertNotNull(cannon, "void-plasma-cannon missing");
        assertNotNull(trap, "stasis-trap missing");

        Liquid hyper = Vars.content.liquid("hackustry-reborn-hyper-coolant");
        Liquid molten = Vars.content.liquid("hackustry-reborn-liquid-hackium");
        Liquid chrono = Vars.content.liquid("hackustry-reborn-chrono-fluid");
        Liquid serum = Vars.content.liquid("hackustry-reborn-omega-serum");
        Liquid plasma = Vars.content.liquid("hackustry-reborn-void-plasma");
        Liquid sludge = Vars.content.liquid("hackustry-reborn-null-sludge");
        Item alloy = Vars.content.item("hackustry-reborn-omega-alloy");

        // Void Plasma Cannon shield-breaking round check.
        assertEquals(4.0f, cannon.ammoTypes.get(plasma).shieldDamageMultiplier, 0.001f, "Void Plasma Cannon 4x shield damage");
        assertEquals(2f, cannon.ammoPerShot, 0.001f, "Void Plasma Cannon visible liquid cost per shot");

        resetWorld(40, 40);
        Vars.state.rules = new Rules();
        Vars.state.set(GameState.State.playing);

        // Place TWO augmenters next to one crucible to verify Hyper Coolant stays capped at 1.25x (no runaway stacking!).
        Vars.world.tile(10, 10).setBlock(augmenter, Team.sharded, 0);
        Vars.world.tile(14, 10).setBlock(augmenter, Team.sharded, 0);
        Vars.world.tile(12, 10).setBlock(crucible, Team.sharded, 0);
        Vars.world.tile(12, 14).setBlock(Blocks.copperWall, Team.sharded, 0);
        Vars.world.tile(20, 20).setBlock(trap, Team.sharded, 0);
        Vars.world.endMapLoad();

        Building aug1 = Vars.world.tile(10, 10).build;
        Building aug2 = Vars.world.tile(14, 10).build;
        Building cruc = Vars.world.tile(12, 10).build;
        Building wall = Vars.world.tile(12, 14).build;
        Building trapB = Vars.world.tile(20, 20).build;
        Vars.indexer.notifyHealthChanged(wall);

        float prevDelta = Time.delta;
        try {
            // 1) Hyper Coolant: two augmenters feeding the same crucible -> still 1.25x max, NOT 1.5625x!
            aug1.liquids.add(hyper, 20f);
            aug2.liquids.add(hyper, 20f);
            Time.delta = 20f;
            aug1.updateTile();
            aug2.updateTile();
            assertEquals(1.25f, cruc.timeScale(), 0.01f, "Two Hyper Coolant augmenters must NOT stack multiplicatively");
            assertTrue(aug1.liquids.get(hyper) < 20f, "Hyper Coolant incurs visible consumption cost");

            // 2) Molten Hackium: +1 bonus Omega Alloy per 120 ticks at active crucible.
            aug1.liquids.clear();
            aug1.liquids.add(molten, 30f);
            cruc.efficiency = 1f;
            int beforeAlloy = cruc.items.get(alloy);
            Time.delta = 125f;
            aug1.updateTile();
            assertEquals(beforeAlloy + 1, cruc.items.get(alloy), "Molten Hackium adds +1 bonus Omega Alloy per cycle");

            // 3) Omega Serum: +40 HP capped repair pulse.
            aug1.liquids.clear();
            aug1.liquids.add(serum, 30f);
            wall.health(100f);
            Vars.indexer.notifyHealthChanged(wall);
            Time.delta = 35f;
            aug1.updateTile();
            assertEquals(140f, wall.health(), 0.01f, "Omega Serum heals fixed +40 HP per pulse");

            // 4) Chrono Fluid: +0.02 additive construction progress per cycle (not instant!).
            aug1.liquids.clear();
            aug1.liquids.add(chrono, 30f);
            Vars.world.tile(10, 13).setBlock(ConstructBlock.get(2), Team.sharded, 0);
            ConstructBlock.ConstructBuild cb = (ConstructBlock.ConstructBuild) Vars.world.tile(10, 13).build;
            cb.progress = 0.20f;
            Time.delta = 20f;
            aug1.updateTile();
            assertEquals(0.22f, cb.progress, 0.005f, "Chrono Fluid adds fixed +0.02 construction progress");

            // 5) Null Sludge Stasis Trap: consumes sludge & freezes nearby enemy.
            Unit enemy = UnitTypes.dagger.spawn(Team.crux, trapB.x + 16f, trapB.y);
            trapB.liquids.add(sludge, 20f);
            Time.delta = 25f;
            trapB.updateTile();
            assertTrue(enemy.hasEffect(Vars.content.statusEffect("hackustry-reborn-chrono-freeze")),
                "Null Stasis Trap inflicts Chrono Freeze on nearby enemy");
            assertTrue(trapB.liquids.get(sludge) < 20f, "Null Stasis Trap consumes Null Sludge visibly");
            enemy.remove();
        } finally {
            Time.delta = prevDelta;
        }
        System.out.println("[OK] Pumps, conduits, and all 6 capped liquid benefits passed.");
    }

    private static void collectNodes(TechTree.TechNode node, Seq<TechTree.TechNode> out, ObjectMap<UnlockableContent, TechTree.TechNode> map) {
        if (node == null) return;
        out.add(node);
        if (node.content != null) map.put(node.content, node);
        if (node.children != null) {
            for (TechTree.TechNode c : node.children) collectNodes(c, out, map);
        }
    }

    private static void assertNoCycle(
        TechTree.TechNode node, ObjectMap<TechTree.TechNode, Seq<TechTree.TechNode>> deps,
        ObjectIntMap<TechTree.TechNode> state, Seq<TechTree.TechNode> stack
    ) {
        int s = state.get(node, 0);
        if (s == 2) return;
        if (s == 1) {
            fail("Circular TechTree dependency involving " + (node.content != null ? node.content.name : "null"));
        }
        state.put(node, 1);
        stack.add(node);
        for (TechTree.TechNode d : deps.get(node)) {
            assertNoCycle(d, deps, state, stack);
        }
        stack.pop();
        state.put(node, 2);
    }

    private static boolean isAncestor(TechTree.TechNode ancestor, TechTree.TechNode node) {
        TechTree.TechNode cur = node.parent;
        while (cur != null) {
            if (cur == ancestor) return true;
            cur = cur.parent;
        }
        return false;
    }

    private static boolean dependsOn(
        TechTree.TechNode node, TechTree.TechNode target,
        ObjectMap<TechTree.TechNode, Seq<TechTree.TechNode>> deps, ObjectSet<TechTree.TechNode> seen
    ) {
        if (node == null || target == null || !seen.add(node)) return false;
        for (TechTree.TechNode d : deps.get(node)) {
            if (d == target || dependsOn(d, target, deps, seen)) return true;
        }
        return false;
    }

    private static boolean requiresSectorComplete(
        TechTree.TechNode node, ObjectMap<TechTree.TechNode, Seq<TechTree.TechNode>> deps,
        ObjectSet<TechTree.TechNode> seen
    ) {
        if (node == null || !seen.add(node)) return false;
        if (node.objectives != null) {
            for (Objective obj : node.objectives) {
                if (obj instanceof SectorComplete) return true;
            }
        }
        for (TechTree.TechNode d : deps.get(node)) {
            if (requiresSectorComplete(d, deps, seen)) return true;
        }
        return false;
    }

    private static SectorPreset findSector(String id) {
        for (SectorPreset sp : Vars.content.sectors()) {
            if (id.equals(sp.name)) return sp;
        }
        fail("SectorPreset not found: " + id);
        return null;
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
        throw new AssertionError("ECONOMY_ONBOARDING_TEST_FAILED: " + msg);
    }
}
