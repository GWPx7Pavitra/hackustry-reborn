package hackustry.content;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import arc.util.io.*;
import hackustry.content.HackusatedBuildBase.*;
import static hackustry.content.HackusatedBuildBase.*;
import hackustry.game.*;
import hackustry.io.*;
import hackustry.ui.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.entities.bullet.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import mindustry.world.*;
import mindustry.world.blocks.*;
import mindustry.world.blocks.defense.*;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.blocks.distribution.*;
import mindustry.world.blocks.heat.*;
import mindustry.world.blocks.liquid.*;
import mindustry.world.blocks.power.*;
import mindustry.world.blocks.production.*;
import mindustry.world.blocks.sandbox.*;
import mindustry.world.blocks.storage.*;
import mindustry.world.blocks.units.*;
import mindustry.world.draw.*;
import mindustry.world.meta.*;

/** 60 special Hackusated cheat blocks (v3.0 Mega Suite) across 7 categories. */
public final class HackusatedBlocks {
    public static final String VIS_PREFIX = "hackustry-reborn.block.";

    /** Public inspection hook for tests & migration diagnostics across custom-serialized Hackustry buildings. */
    public interface SavedStateInfo {
        String missingContentId();
        String savedStateSummary();
    }

    public static final class BlockEntry {
        public final String id, title, categoryLabel, tagline;
        public final Block block;
        BlockEntry(String id, String title, String categoryLabel, String tagline, Block block) {
            this.id = id;
            this.title = title;
            this.categoryLabel = categoryLabel;
            this.tagline = tagline;
            this.block = block;
        }
    }

    // Cores & Storage (6)
    public static CoreBlock hackusatedCore, miniCore, nexusCore;
    public static Block chronoVault, infiniteVault, coreFiller;
    // Defense, Walls & DPS Testing (11)
    public static Wall hackusatedWall, hackusatedWallLarge, hackusatedWallHuge, hackusatedWallMega, reflectWall, regenWall;
    public static Wall dpsWall1, dpsWall2, dpsWall3;
    public static ForceProjector hackusatedDome, globalDome;
    // Support, Healing, Overdrive & Builders (9)
    public static MendProjector hackusatedMender;
    public static Block globalMender, repairTower;
    public static OverdriveProjector hackusatedOverdrive;
    public static Block adjOverdrive, chronoBuffer, chronoDebuffer, buildTower, globalRadar;
    // Enemy Control & Chaos (9)
    public static Block enemyFreezer, enemyDisarmer, enemyEraser, hypnoTower, teamChanger;
    public static Block waveSkipper, killSwitch, blackHolePuller, chronoRepulsor;
    // OP Turrets & Super-Weapons (8)
    public static PowerTurret hackusatedTurret, oneShotTurret, mustDieTurret, freezeTurret, lightningSpire, healBeamTurret, meltdownOmega;
    public static PointDefenseTurret pointEraser;
    // Logistics, Teleporters, Sources & Voids (11)
    public static Conveyor hackusatedConveyor;
    public static ItemSource hackusatedSource, turboItemSource;
    public static LiquidSource turboLiquidSource;
    public static PowerSource turboPowerSource;
    public static Battery superBattery;
    public static HeatProducer cheatHeatSource;
    public static Block chronoUnloader, chronoPusher, omniVoid, itemConverter;
    // Production & Spawners (7 — includes starter Campaign Hackium Drill)
    public static Drill hackiumDrill, hackusatedDrill, megaDrill;
    public static Block chronoOreTiler, chronoLiquidTiler, hackusatedSpawner, waveSpawnerPad;
    // Starter Campaign Defense (1)
    public static ItemTurret hackiumBlaster;
    // Destructible Enemy Sentinel Security Blocks (3) — breachable in fortresses & buildable by players!
    public static Wall sentinelWall;
    public static PowerTurret sentinelTurret;
    public static ForceProjector sentinelDome;
    // Progression Refineries & Ship Fabricator (4)
    public static GenericCrafter hackiumCrucible, chronosSynthesizer, singularityForge;
    public static UnitFactory omegaFactory;
    // Part 07 Economy, Onboarding Beacon & Liquid Benefits (6)
    public static Block surveyBeacon, liquidAugmenter, stasisTrap, gravityAnchor;
    public static Pump hackiumPump;
    public static Conduit hackiumConduit;
    public static LiquidTurret voidPlasmaCannon;

    private static final Seq<BlockEntry> entries = new Seq<>();
    private static final ObjectMap<Block, BlockBaseline> modeBaselines = new ObjectMap<>();
    private static final ObjectSet<String> CAMPAIGN_ALLOWED_IDS = ObjectSet.with(
        "mini-core", "hackusated-core", "nexus-core",
        "chrono-vault", "infinite-vault",
        "hackusated-wall", "hackusated-wall-large", "hackusated-wall-huge", "hackusated-wall-mega",
        "hackusated-conveyor", "hackium-blaster", "hackium-drill",
        "hackusated-drill", "mega-drill",
        "hackium-crucible", "chronos-synthesizer", "singularity-forge", "omega-factory",
        "gravity-anchor",
        "survey-beacon", "hackium-pump", "hackium-conduit", "liquid-augmenter", "void-plasma-cannon", "stasis-trap",
        "sentinel-wall", "sentinel-turret", "sentinel-dome"
    );

    private static final class BlockBaseline {
        final int health;
        final ItemStack[] requirements;
        final float buildCostMultiplier;
        final int envEnabled;
        final ObjectSet<Planet> shownPlanets;

        BlockBaseline(Block b) {
            this.health = b.health;
            this.requirements = b.requirements != null ? b.requirements : ItemStack.empty;
            this.buildCostMultiplier = b.buildCostMultiplier;
            this.envEnabled = b.envEnabled;
            this.shownPlanets = new ObjectSet<>(b.shownPlanets);
        }
    }

    public static volatile boolean omegaCoreAutoRefill = true;
    public static volatile boolean omegaCoreAuraHeal = true;
    private static volatile boolean masterVisible = true;
    private static volatile PlayModePolicy.Mode appliedPlayMode = PlayModePolicy.Mode.LEGACY;

    private HackusatedBlocks() {}

    public static Seq<BlockEntry> allEntries() { return entries; }

    public static boolean isCampaignAllowedBlock(String id) {
        return id != null && CAMPAIGN_ALLOWED_IDS.contains(id);
    }

    public static boolean isBlockEnabled(String id) {
        return Core.settings.getBool(VIS_PREFIX + id, true);
    }

    public static void setBlockEnabled(String id, boolean enabled) {
        Core.settings.put(VIS_PREFIX + id, enabled);
        applyVisibility();
    }

    public static boolean isMasterVisible() {
        return masterVisible;
    }

    public static void setMasterVisible(boolean visible) {
        masterVisible = visible;
        applyVisibility();
    }

    public static void setAllBlocksEnabled(boolean enabled) {
        for (BlockEntry entry : entries) Core.settings.put(VIS_PREFIX + entry.id, enabled);
        applyVisibility();
    }

    public static void applyVisibility() {
        boolean unrestricted = (appliedPlayMode == PlayModePolicy.Mode.UNRESTRICTED);
        boolean restricted = (appliedPlayMode == PlayModePolicy.Mode.CAMPAIGN || appliedPlayMode == PlayModePolicy.Mode.ASSISTED);
        Planet currentPlanet = (Vars.state != null) ? Vars.state.getPlanet() : null;
        for (BlockEntry entry : entries) {
            Block b = entry.block;
            boolean show;
            if (restricted) {
                show = CAMPAIGN_ALLOWED_IDS.contains(entry.id) && isBlockEnabled(entry.id);
            } else {
                show = masterVisible && isBlockEnabled(entry.id);
            }
            b.inEditor = show;
            b.buildVisibility = show ? BuildVisibility.shown : BuildVisibility.hidden;

            BlockBaseline base = modeBaselines.get(b);
            if (unrestricted && show) {
                // Mindustry v160.9 filters PlacementFragment via Block.isOnPlanet(state.getPlanet())
                // and Block.supportsEnv(rules.env). Because Hackustry's tech tree attaches blocks
                // under Hackusis Prime, shownPlanets excludes Serpulo/Erekir unless expanded here!
                b.envEnabled = Env.any;
                if (!b.shownPlanets.isEmpty()) {
                    b.shownPlanets.add(Planets.serpulo);
                    b.shownPlanets.add(Planets.erekir);
                    if (currentPlanet != null) b.shownPlanets.add(currentPlanet);
                }
            } else if (base != null) {
                b.envEnabled = base.envEnabled;
                b.shownPlanets.clear();
                b.shownPlanets.addAll(base.shownPlanets);
            }
        }
        if (!Vars.headless && Vars.ui != null && Vars.ui.hudfrag != null && Vars.ui.hudfrag.blockfrag != null
                && Vars.state != null && Vars.state.isGame()) {
            Vars.ui.hudfrag.blockfrag.rebuild();
        }
    }

    public static void applyPlayMode(PlayModePolicy.Mode mode) {
        if (mode == null) mode = PlayModePolicy.Mode.LEGACY;
        appliedPlayMode = mode;
        boolean restricted = (mode == PlayModePolicy.Mode.CAMPAIGN || mode == PlayModePolicy.Mode.ASSISTED);
        for (BlockEntry entry : entries) {
            Block b = entry.block;
            BlockBaseline base = modeBaselines.get(b);
            if (base == null) {
                base = new BlockBaseline(b);
                modeBaselines.put(b, base);
            }
            if (mode == PlayModePolicy.Mode.UNRESTRICTED) {
                b.health = base.health;
                b.requirements = ItemStack.empty;
                b.buildCostMultiplier = 0f;
            } else if (!restricted) {
                b.health = base.health;
                b.requirements = base.requirements;
                b.buildCostMultiplier = base.buildCostMultiplier;
            } else {
                b.buildCostMultiplier = 1f;
                b.health = campaignHealth(entry.id, base.health);
                b.requirements = campaignCost(entry.id);
            }
        }
        applyVisibility();
    }

    private static int campaignHealth(String id, int orig) {
        return switch (id) {
            case "mini-core" -> 1_500;
            case "hackusated-core" -> 4_500;
            case "nexus-core" -> 12_000;
            case "chrono-vault" -> 900;
            case "infinite-vault" -> 2_000;
            case "hackusated-wall" -> 600;
            case "hackusated-wall-large" -> 2_400;
            case "hackusated-wall-huge" -> 5_400;
            case "hackusated-wall-mega" -> 9_600;
            case "hackusated-conveyor" -> 90;
            case "hackium-blaster" -> 400;
            case "hackium-drill" -> 320;
            case "hackusated-drill" -> 600;
            case "mega-drill" -> 1_400;
            case "hackium-crucible" -> 600;
            case "chronos-synthesizer" -> 700;
            case "singularity-forge" -> 1_200;
            case "omega-factory" -> 1_100;
            case "survey-beacon" -> 450;
            case "hackium-pump" -> 280;
            case "hackium-conduit" -> 90;
            case "liquid-augmenter" -> 400;
            case "void-plasma-cannon" -> 550;
            case "stasis-trap" -> 420;
            case "sentinel-wall", "sentinel-turret", "sentinel-dome" -> orig;
            default -> 450;
        };
    }

    private static ItemStack[] campaignCost(String id) {
        return switch (id) {
            case "mini-core" -> ItemStack.with(Items.copper, 80, Items.lead, 60);
            case "hackusated-core" -> ItemStack.with(HackusatedItems.hackium, 120, HackusatedItems.aetherCrystal, 80, HackusatedItems.chronosShard, 40);
            case "nexus-core" -> ItemStack.with(HackusatedItems.omegaAlloy, 300, HackusatedItems.voidite, 200, HackusatedItems.nullIngot, 120, HackusatedItems.quantumCoreItem, 120);
            case "chrono-vault" -> ItemStack.with(HackusatedItems.hackium, 40, HackusatedItems.aetherCrystal, 25);
            case "infinite-vault" -> ItemStack.with(HackusatedItems.quantumCoreItem, 80, HackusatedItems.nullIngot, 40);
            case "hackusated-wall" -> ItemStack.with(HackusatedItems.hackium, 6);
            case "hackusated-wall-large" -> ItemStack.with(HackusatedItems.hackium, 24);
            case "hackusated-wall-huge" -> ItemStack.with(HackusatedItems.aetherCrystal, 54);
            case "hackusated-wall-mega" -> ItemStack.with(HackusatedItems.omegaAlloy, 96);
            case "hackusated-conveyor" -> ItemStack.with(Items.copper, 1, HackusatedItems.hackium, 1);
            case "hackium-blaster" -> ItemStack.with(Items.copper, 30, HackusatedItems.hackium, 10);
            case "hackium-drill" -> ItemStack.with(Items.copper, 25, Items.lead, 15);
            case "hackusated-drill" -> ItemStack.with(HackusatedItems.hackium, 30, HackusatedItems.aetherCrystal, 20);
            case "mega-drill" -> ItemStack.with(HackusatedItems.omegaAlloy, 80, HackusatedItems.voidite, 40);
            case "hackium-crucible" -> ItemStack.with(HackusatedItems.hackium, 40, HackusatedItems.aetherCrystal, 25);
            case "chronos-synthesizer" -> ItemStack.with(HackusatedItems.chronosShard, 50, HackusatedItems.glitchDust, 40);
            case "singularity-forge" -> ItemStack.with(HackusatedItems.voidite, 80, HackusatedItems.omegaAlloy, 60);
            case "omega-factory" -> ItemStack.with(HackusatedItems.hackium, 80, HackusatedItems.omegaAlloy, 40);
            case "survey-beacon" -> ItemStack.with(HackusatedItems.omegaAlloy, 10, HackusatedItems.hackium, 10);
            case "hackium-pump" -> ItemStack.with(Items.copper, 20, Items.lead, 15, HackusatedItems.hackium, 8);
            case "hackium-conduit" -> ItemStack.with(Items.copper, 2, HackusatedItems.hackium, 1);
            case "liquid-augmenter" -> ItemStack.with(HackusatedItems.hackium, 25, HackusatedItems.aetherCrystal, 15);
            case "void-plasma-cannon" -> ItemStack.with(HackusatedItems.hackium, 35, HackusatedItems.omegaAlloy, 20);
            case "stasis-trap" -> ItemStack.with(HackusatedItems.hackium, 25, HackusatedItems.chronosShard, 20);
            case "sentinel-wall" -> ItemStack.with(HackusatedItems.voidite, 30);
            case "sentinel-turret" -> ItemStack.with(HackusatedItems.voidite, 80);
            case "sentinel-dome" -> ItemStack.with(HackusatedItems.voidite, 90);
            default -> ItemStack.with(HackusatedItems.nullIngot, 999);
        };
    }

    private static void reg(String id, String title, String cat, String tagline, Block block) {
        entries.add(new BlockEntry(id, title, cat, tagline, block));
    }

    private static void baseBlock(Block b, String name, String desc, Category cat, int sz) {
        b.localizedName = name;
        b.description = desc;
        b.category = cat;
        b.requirements = ItemStack.empty;
        b.buildCostMultiplier = 0f;
        b.alwaysUnlocked = true;
        b.buildVisibility = BuildVisibility.shown;
        b.inEditor = true;
        b.size = sz;
        b.scaledHealth = -1f;
        b.health = 100_000_000;
    }

    public static void load() {
        entries.clear();

        // ================= 1. CORES & STORAGE (6) =================
        hackusatedCore = makeCore("hackusated-core", "Omega Core", "Place-anywhere 4x4 core spawning custom Omega Prime ship. 1M cap, +1000 unit cap, auto-refill & aura heal.", 4, 1_000_000, 1000, HackusatedUnits.omegaPrime, 320f, CYAN);
        reg("hackusated-core", "Omega Core", "Core", "4x4 core spawning Omega Prime ship (1M cap, +1000 unit cap)", hackusatedCore);

        miniCore = makeCore("mini-core", "Chrono Micro Core", "Tiny 1x1 place-anywhere core spawning custom Chrono Sprite drone. 100K cap, +100 unit cap.", 1, 100_000, 100, HackusatedUnits.chronoSprite, 160f, CYAN);
        reg("mini-core", "Chrono Micro Core", "Core", "1x1 micro core spawning Chrono Sprite drone", miniCore);

        nexusCore = makeCore("nexus-core", "Hyperion Nexus Core", "Colossal 5x5 core spawning Hyperion Sovereign dreadnought. 10M cap, +5000 unit cap, 60-tile aura heal.", 5, 10_000_000, 5000, HackusatedUnits.hyperionSovereign, 480f, GOLD);
        reg("nexus-core", "Hyperion Nexus Core", "Core", "5x5 mega core spawning Hyperion Sovereign (10M cap, +5000 units)", nexusCore);

        chronoVault = new StorageBlock("chrono-vault") {
            {
                baseBlock(this, "Chrono Vault", "2x2 invincible core-linked storage vault holding 100,000 of each item.", Category.effect, 2);
                itemCapacity = 100_000;
                coreMerge = true;
                buildType = () -> new InvincibleStorageBuild(this);
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("chrono-vault", "Chrono Vault", "Core", "2x2 invincible core-linked vault (100K cap)", chronoVault);

        infiniteVault = new StorageBlock("infinite-vault") {
            {
                baseBlock(this, "Singularity Vault", "3x3 invincible core-linked storage vault holding 10,000,000 of each item.", Category.effect, 3);
                itemCapacity = 10_000_000;
                coreMerge = true;
                buildType = () -> new InvincibleStorageBuild(this);
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("infinite-vault", "Singularity Vault", "Core", "3x3 invincible core-linked vault (10M cap)", infiniteVault);

        coreFiller = new Block("core-filler") {
            {
                baseBlock(this, "Smart Core Filler", "1x1 block: tap to instantly fill team cores with 1M of all items (including custom items!).", Category.effect, 1);
                configurable = true;
                update = true;
                solid = false;
                buildType = () -> new InvincibleBuilding() {
                    @Override public void draw() {
                        boolean allowed = PlayModePolicy.isAllowed(PlayModePolicy.Action.ALL_ITEM_REFILL);
                        if (!allowed) Draw.color(0.58f, 0.60f, 0.68f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        if (!allowed) {
                            Draw.color(Color.valueOf("ff3b5c"), 0.85f);
                            Fill.circle(x, y, 1.4f);
                        } else {
                            Draw.color(CYAN, 0.45f + 0.35f * Mathf.absin(Time.time, 8f, 1f));
                            Lines.stroke(1.1f);
                            Lines.square(x, y, 3.0f);
                        }
                        Draw.reset();
                    }

                    @Override
                    public void buildConfiguration(Table t) {
                        if (Vars.net.client()) return;
                        if (!PlayModePolicy.isAllowed(PlayModePolicy.Action.ALL_ITEM_REFILL)) {
                            t.add("[gold]Disabled in " + PlayModePolicy.currentMode().title + " mode.[]").pad(6f);
                            return;
                        }
                        t.button("Fill All Cores", Icon.box, () -> {
                            if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.ALL_ITEM_REFILL)) return;
                            for (CoreBlock.CoreBuild c : team.cores()) {
                                for (Item item : Vars.content.items()) c.items.set(item, c.storageCapacity);
                            }
                            UiHelper.toastOk("Filled all " + team.name + " cores!");
                        }).size(180f, 44f);
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("core-filler", "Smart Core Filler", "Core", "1x1 tap-to-fill all team cores instantly", coreFiller);

        // ================= 2. DEFENSE, WALLS & DPS (11) =================
        hackusatedWall = makeWall("hackusated-wall", "Hackusated Wall", "Indestructible 1x1 armor wall.", 1, false, 0f);
        reg("hackusated-wall", "Hackusated Wall", "Defense", "1x1 indestructible armor wall", hackusatedWall);

        hackusatedWallLarge = makeWall("hackusated-wall-large", "Large Hackusated Wall", "Indestructible 2x2 fortress wall.", 2, false, 0f);
        reg("hackusated-wall-large", "Large Hackusated Wall", "Defense", "2x2 indestructible fortress wall", hackusatedWallLarge);

        hackusatedWallHuge = makeWall("hackusated-wall-huge", "Huge Hackusated Wall", "Indestructible 3x3 bastion wall.", 3, false, 0f);
        reg("hackusated-wall-huge", "Huge Hackusated Wall", "Defense", "3x3 indestructible bastion wall", hackusatedWallHuge);

        hackusatedWallMega = makeWall("hackusated-wall-mega", "Mega Hackusated Wall", "Indestructible 4x4 titan wall.", 4, false, 0f);
        reg("hackusated-wall-mega", "Mega Hackusated Wall", "Defense", "4x4 indestructible titan wall", hackusatedWallMega);

        reflectWall = makeWall("reflect-wall", "Phase Mirror Wall", "Indestructible 2x2 wall reflecting eligible projectiles (100%, excludes beams/lightning/hitscan) and firing counter lightning.", 2, true, 1f);
        reg("reflect-wall", "Phase Mirror Wall", "Defense", "2x2 100% eligible projectile reflection + lightning", reflectWall);

        regenWall = new Wall("regen-wall") {
            {
                baseBlock(this, "Nano Regen Wall", "2x2 indestructible wall that continuously heals all nearby allies.", Category.defense, 2);
                update = true;
                absorbLasers = true;
                buildType = () -> new InvincibleWallBuild(this) {
                    float timer = 0f;
                    @Override public void updateTile() {
                        super.updateTile();
                        timer += Time.delta;
                        if (!Vars.net.client() && timer >= 20f) {
                            timer = 0f;
                            if (Vars.indexer != null) Vars.indexer.eachBlock(this, 96f, Building::damaged, b -> b.heal(b.maxHealth() * 0.25f));
                        }
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("regen-wall", "Nano Regen Wall", "Defense", "2x2 wall healing nearby structures", regenWall);

        dpsWall1 = makeDpsWall("dps-wall-1", "DPS Test Wall (1x1)", 1);
        reg("dps-wall-1", "DPS Test Wall (1x1)", "Defense", "1x1 floating live DPS meter wall", dpsWall1);
        dpsWall2 = makeDpsWall("dps-wall-2", "DPS Test Wall (2x2)", 2);
        reg("dps-wall-2", "DPS Test Wall (2x2)", "Defense", "2x2 floating live DPS meter wall", dpsWall2);
        dpsWall3 = makeDpsWall("dps-wall-3", "DPS Test Wall (3x3)", 3);
        reg("dps-wall-3", "DPS Test Wall (3x3)", "Defense", "3x3 floating live DPS meter wall", dpsWall3);

        hackusatedDome = makeDome("hackusated-dome", "Aegis Force Dome", "Massive 35-tile 1B HP force shield dome with instant recharge.", 3, 280f, 1_000_000_000f);
        reg("hackusated-dome", "Aegis Force Dome", "Defense", "3x3 1B HP shield dome (35 tiles)", hackusatedDome);

        globalDome = makeDome("global-dome", "Planetary Force Dome", "Colossal 90-tile 10B HP shield dome protecting your whole base.", 4, 720f, 10_000_000_000f);
        reg("global-dome", "Planetary Force Dome", "Defense", "4x4 10B HP shield dome (90 tiles)", globalDome);

        // ================= 3. SUPPORT, HEAL, OVERDRIVE & BUILD (9) =================
        hackusatedMender = new MendProjector("hackusated-mender") {
            {
                baseBlock(this, "Quantum Mender", "Full-heal 100% repair pulse across 40 tiles, 4x/sec, zero power.", Category.effect, 2);
                range = 320f;
                healPercent = 100f;
                reload = 15f;
                useTime = 1f;
                hasPower = false;
                consumesPower = false;
                buildType = () -> new MendBuild() {
                    @Override public void updateTile() { efficiency = 1f; super.updateTile(); stayAlive(this); }
                    @Override public void draw() {
                        Draw.rect(block.region, x, y);
                        Draw.color(CYAN, 0.25f + 0.2f * Mathf.absin(Time.time, 6f, 1f));
                        Lines.stroke(1.5f);
                        Lines.circle(x, y, 7f + Mathf.absin(Time.time, 6f, 1.5f));
                        Draw.reset();
                    }
                    @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
                    @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
                    @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
                    @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
                    @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
                    @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("hackusated-mender", "Quantum Mender", "Support", "2x2 100% heal beacon (40 tiles)", hackusatedMender);

        globalMender = new Block("global-mender") {
            {
                baseBlock(this, "Global Chrono Mender", "2x2 tower healing EVERY damaged friendly building across the ENTIRE map.", Category.effect, 2);
                update = true;
                buildType = () -> new InvincibleBuilding() {
                    float timer = 0f;
                    float flash = 0f;
                    @Override public void updateTile() {
                        super.updateTile();
                        flash = Math.max(0f, flash - Time.delta * 0.05f);
                        timer += Time.delta;
                        if (!Vars.net.client() && timer >= 20f) {
                            timer = 0f;
                            for (Building b : team.data().buildings) {
                                if (b != null && b.damaged()) {
                                    b.heal(b.maxHealth());
                                    flash = 1f;
                                }
                            }
                        }
                    }
                    @Override public void draw() {
                        if (flash <= 0.05f) Draw.color(0.72f, 0.74f, 0.80f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        if (flash > 0.05f) {
                            Draw.color(Color.valueOf("7cff9b"), 0.7f * flash);
                            Lines.stroke(1.5f);
                            Lines.circle(x, y, 6f + (1f - flash) * 10f);
                            Draw.reset();
                        }
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("global-mender", "Global Chrono Mender", "Support", "2x2 heals every ally building map-wide", globalMender);

        repairTower = new Block("repair-tower") {
            {
                baseBlock(this, "Global Repair Spire", "2x2 spire repairing ALL friendly units across the entire map.", Category.effect, 2);
                update = true;
                buildType = () -> new InvincibleBuilding() {
                    float timer = 0f;
                    float flash = 0f;
                    @Override public void updateTile() {
                        super.updateTile();
                        flash = Math.max(0f, flash - Time.delta * 0.05f);
                        timer += Time.delta;
                        if (!Vars.net.client() && timer >= 15f) {
                            timer = 0f;
                            Groups.unit.each(u -> {
                                if (u != null && u.team() == team && !u.dead()) {
                                    if (u.health() < u.maxHealth() || u.shield() < u.maxHealth()) flash = 1f;
                                    u.health(u.maxHealth());
                                    if (u.shield() < u.maxHealth()) u.shield(u.maxHealth());
                                }
                            });
                        }
                    }
                    @Override public void draw() {
                        if (flash <= 0.05f) Draw.color(0.72f, 0.74f, 0.80f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        if (flash > 0.05f) {
                            Draw.color(CYAN, 0.7f * flash);
                            Lines.stroke(1.5f);
                            Lines.circle(x, y, 6f + (1f - flash) * 10f);
                            Draw.reset();
                        }
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("repair-tower", "Global Repair Spire", "Support", "2x2 heals & shields all ally units map-wide", repairTower);

        hackusatedOverdrive = new OverdriveProjector("hackusated-overdrive") {
            {
                baseBlock(this, "Hyper Overdrive", "1000% speed boost across 45 tiles with no phase or power needed.", Category.effect, 2);
                range = 360f;
                speedBoost = 10f;
                hasBoost = false;
                reload = 15f;
                hasPower = false;
                consumesPower = false;
                buildType = () -> new OverdriveBuild() {
                    @Override public void updateTile() { efficiency = 1f; super.updateTile(); stayAlive(this); }
                    @Override public void draw() {
                        Draw.rect(block.region, x, y);
                        Draw.color(GOLD, 0.25f + 0.25f * Mathf.absin(Time.time, 5f, 1f));
                        Lines.stroke(1.6f);
                        Lines.poly(x, y, 4, 8f + Mathf.absin(Time.time, 5f, 1.5f), Time.time * 2f);
                        Draw.reset();
                    }
                    @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
                    @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
                    @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
                    @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
                    @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
                    @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("hackusated-overdrive", "Hyper Overdrive", "Support", "2x2 1000% boost across 45 tiles", hackusatedOverdrive);

        adjOverdrive = new Block("adj-overdrive") {
            {
                baseBlock(this, "Adjustable Overdrive", "2x2 projector — click to tune nearby building speed from 0.1x slow-mo up to 50x turbo!", Category.effect, 2);
                update = true;
                configurable = true;
                buildType = AdjOverdriveBuild::new;
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("adj-overdrive", "Adjustable Overdrive", "Support", "2x2 click to set 0.1x–50x boost", adjOverdrive);

        chronoBuffer = makeStatusTower("chrono-buffer", "Allied Status Buffer", "Applies any chosen buff status effect to friendly units in 45 tiles.", true, HackusatedStatuses.omegaOverdrive);
        reg("chrono-buffer", "Allied Status Buffer", "Support", "2x2 configurable ally buff aura", chronoBuffer);

        chronoDebuffer = makeStatusTower("chrono-debuffer", "Enemy Status Debuffer", "Applies any chosen debuff status effect to enemy units in 45 tiles.", false, HackusatedStatuses.nullDrain);
        reg("chrono-debuffer", "Enemy Status Debuffer", "Support", "2x2 configurable enemy debuff aura", chronoDebuffer);

        buildTower = new Block("chrono-build-tower") {
            {
                baseBlock(this, "Global Build Tower", "2x2 tower that speeds up construction and rebuilds across the whole map.", Category.effect, 2);
                update = true;
                buildType = () -> new InvincibleBuilding() {
                    float timer = 0f;
                    float flash = 0f;
                    @Override public void updateTile() {
                        super.updateTile();
                        flash = Math.max(0f, flash - Time.delta * 0.06f);
                        timer += Time.delta;
                        if (!Vars.net.client() && timer >= 6f) {
                            timer = 0f;
                            for (Building b : team.data().buildings) {
                                if (b instanceof mindustry.world.blocks.ConstructBlock.ConstructBuild cb) {
                                    cb.progress = 1f;
                                    flash = 1f;
                                }
                            }
                        }
                    }
                    @Override public void draw() {
                        if (flash <= 0.05f) Draw.color(0.72f, 0.74f, 0.80f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        if (flash > 0.05f) {
                            Draw.color(GOLD, 0.7f * flash);
                            Lines.stroke(1.4f);
                            Lines.square(x, y, 7f + (1f - flash) * 7f);
                            Draw.reset();
                        }
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("chrono-build-tower", "Global Build Tower", "Support", "2x2 instantly finishes construction plans", buildTower);

        globalRadar = new Block("global-radar") {
            {
                baseBlock(this, "Global Omniscience Radar", "2x2 radar clearing fog of war across a colossal 200-tile radius.", Category.effect, 2);
                fogRadius = 200;
                update = true;
                buildType = () -> new InvincibleBuilding() {
                    @Override public void draw() {
                        Draw.rect(block.region, x, y);
                        float ang = Time.time * 2.5f;
                        Draw.color(CYAN, 0.35f);
                        Lines.stroke(1.2f);
                        Lines.circle(x, y, 6.5f);
                        Draw.color(CYAN, 0.85f);
                        Lines.lineAngle(x, y, ang, 6.5f);
                        Draw.reset();
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("global-radar", "Global Omniscience Radar", "Support", "2x2 clears fog of war globally", globalRadar);

        // ================= 4. ENEMY CONTROL & CHAOS (9) =================
        enemyFreezer = makeAuraBlock("enemy-freezer", "Chrono Stasis Tower", "Freezes all enemy units within 50 tiles solid.", 2, 400f, u -> u.apply(HackusatedStatuses.chronoFreeze, 120f));
        reg("enemy-freezer", "Chrono Stasis Tower", "Control", "2x2 freezes enemies in 50 tiles", enemyFreezer);

        enemyDisarmer = makeAuraBlock("enemy-disarmer", "EMP Nullifier", "Disarms all enemy units within 50 tiles.", 2, 400f, u -> u.apply(HackusatedStatuses.pacified, 120f));
        reg("enemy-disarmer", "EMP Nullifier", "Control", "2x2 disarms enemies in 50 tiles", enemyDisarmer);

        enemyEraser = makeAuraBlock("enemy-eraser", "Void Eraser", "Instantly vaporizes any enemy unit entering 40 tiles.", 2, 320f, Unit::kill);
        reg("enemy-eraser", "Void Eraser", "Control", "2x2 vaporizes enemies in 40 tiles", enemyEraser);

        hypnoTower = new Block("hypno-tower") {
            {
                baseBlock(this, "Mind-Control Beacon", "3x3 psychic tower converting enemy units in 35 tiles to YOUR team!", Category.effect, 3);
                update = true;
                buildType = () -> new InvincibleBuilding() {
                    float timer = 0f;
                    float flash = 0f;
                    @Override public void updateTile() {
                        super.updateTile();
                        flash = Math.max(0f, flash - Time.delta * 0.05f);
                        timer += Time.delta;
                        if (!Vars.net.client() && timer >= 15f) {
                            timer = 0f;
                            tmpNearbyTargets.clear();
                            mindustry.entities.Units.nearbyEnemies(team, x, y, 280f, u -> {
                                if (u != null && !u.dead()) tmpNearbyTargets.add(u);
                            });
                            for (int i = 0; i < tmpNearbyTargets.size; i++) {
                                Unit u = tmpNearbyTargets.get(i);
                                if (!BossEncounterController.interceptInstantCheat(u, "Mind-Control Beacon", team)) {
                                    u.team(team);
                                    flash = 1f;
                                }
                            }
                            tmpNearbyTargets.clear();
                        }
                    }
                    @Override public void draw() {
                        if (flash <= 0.05f) Draw.color(0.75f, 0.72f, 0.82f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        Draw.color(flash > 0.05f ? GOLD : MAGENTA, flash > 0.05f ? 0.75f * flash : 0.30f);
                        Lines.stroke(1.5f);
                        Lines.circle(x, y, 10f + (flash > 0.05f ? (1f - flash) * 12f : Mathf.absin(Time.time, 6f, 2f)));
                        Draw.reset();
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("hypno-tower", "Mind-Control Beacon", "Control", "3x3 flips enemies to your team", hypnoTower);

        teamChanger = new Block("team-changer") {
            {
                baseBlock(this, "Team Changer Pad", "2x2 pad — click to choose a team; nearby units switch to that team.", Category.effect, 2);
                update = true;
                configurable = true;
                solid = false;
                buildType = TeamChangerBuild::new;
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("team-changer", "Team Changer Pad", "Control", "2x2 converts nearby units to chosen team", teamChanger);

        waveSkipper = new Block("wave-skipper") {
            {
                baseBlock(this, "Wave Skipper Switch", "1x1 switch — tap to immediately launch the next wave.", Category.effect, 1);
                configurable = true;
                solid = false;
                buildType = () -> new InvincibleBuilding() {
                    @Override public void buildConfiguration(Table t) {
                        if (Vars.net.client()) return;
                        if (!PlayModePolicy.isAllowed(PlayModePolicy.Action.WORLD_CHEATS)) {
                            t.add("[gold]Disabled in " + PlayModePolicy.currentMode().title + " mode.[]").pad(6f);
                            return;
                        }
                        t.button("Spawn Wave", Icon.play, () -> {
                            if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.WORLD_CHEATS)) return;
                            int sentWave = Vars.state.wave;
                            Vars.logic.runWave();
                            UiHelper.toastOk("Spawned wave " + sentWave);
                        }).size(160f, 42f);
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("wave-skipper", "Wave Skipper Switch", "Control", "1x1 tap to trigger next wave", waveSkipper);

        killSwitch = new Block("kill-switch") {
            {
                baseBlock(this, "Doomsday Kill Switch", "1x1 switch — tap to obliterate every enemy unit on the map.", Category.effect, 1);
                configurable = true;
                solid = false;
                buildType = () -> new InvincibleBuilding() {
                    @Override public void buildConfiguration(Table t) {
                        if (Vars.net.client()) return;
                        if (!PlayModePolicy.isAllowed(PlayModePolicy.Action.WORLD_CHEATS)) {
                            t.add("[gold]Disabled in " + PlayModePolicy.currentMode().title + " mode.[]").pad(6f);
                            return;
                        }
                        t.button("Kill All Enemies", Icon.cancel, () -> {
                            if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.WORLD_CHEATS)) return;
                            Seq<Unit> enemies = new Seq<>();
                            Groups.unit.each(u -> { if (u != null && u.team() != team && !u.dead()) enemies.add(u); });
                            for (Unit u : enemies) {
                                if (!BossEncounterController.interceptInstantCheat(u, "Doomsday Kill Switch", team)) {
                                    u.kill();
                                }
                            }
                            UiHelper.toastOk("Vaporized " + enemies.size + " enemies!");
                        }).size(180f, 42f);
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("kill-switch", "Doomsday Kill Switch", "Control", "1x1 tap to erase all enemies map-wide", killSwitch);

        blackHolePuller = makeAuraBlock("black-hole-puller", "Gravity Well", "Pulls all enemy units within 45 tiles tightly into its center.", 2, 360f, (u, b) -> {
            float dx = b.x - u.x, dy = b.y - u.y;
            float dist = Mathf.dst(dx, dy);
            if (dist > 4f) u.impulse(dx / dist * 400f, dy / dist * 400f);
        });
        reg("black-hole-puller", "Gravity Well", "Control", "2x2 pulls enemies into a singularity", blackHolePuller);

        chronoRepulsor = makeAuraBlock("chrono-repulsor", "Shock Repulsor", "Blasts enemy units away across 45 tiles.", 2, 360f, (u, b) -> {
            float dx = u.x - b.x, dy = u.y - b.y;
            float dist = Mathf.dst(dx, dy);
            if (dist > 1f) u.impulse(dx / dist * 600f, dy / dist * 600f);
        });
        reg("chrono-repulsor", "Shock Repulsor", "Control", "2x2 blasts enemies across the map", chronoRepulsor);

        // ================= 5. OP TURRETS & SUPER-WEAPONS (9 — incl. Campaign starter blaster) =================
        hackiumBlaster = new ItemTurret("hackium-blaster") {
            {
                baseBlock(this, "Hackium Blaster", "Affordable 1x1 Campaign starter turret firing Copper, Hackium, or Aether Crystal rounds.", Category.turret, 1);
                health = 400;
                range = 190f;
                reload = 14f;
                rotateSpeed = 8f;
                inaccuracy = 2f;
                maxAmmo = 20;
                targetAir = true;
                targetGround = true;
                hasPower = false;
                consumesPower = false;
                drawer = new DrawDefault();
                requirements = ItemStack.with(Items.copper, 30, HackusatedItems.hackium, 10);
                buildCostMultiplier = 1f;
                ammo(
                    Items.copper, new BasicBulletType(6f, 22f) {{
                        width = 6f; height = 8f; lifetime = 36f;
                        frontColor = Color.valueOf("ffd65c"); backColor = Color.valueOf("cc8a44");
                    }},
                    HackusatedItems.hackium, new BasicBulletType(7f, 45f) {{
                        width = 7f; height = 10f; lifetime = 32f;
                        frontColor = Color.white; backColor = CYAN;
                    }},
                    HackusatedItems.aetherCrystal, new BasicBulletType(7f, 38f) {{
                        width = 7f; height = 10f; lifetime = 32f;
                        frontColor = Color.white; backColor = Color.valueOf("78cdff");
                    }}
                );
                buildType = () -> new ItemTurretBuild() {
                    @Override public void draw() {
                        Draw.z(Layer.turret);
                        Drawf.shadow(block.region, x - (block.size / 2f), y - (block.size / 2f), rotation - 90f);
                        Draw.rect(block.region, x, y, rotation - 90f);
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("hackium-blaster", "Hackium Blaster", "Turret", "1x1 affordable Campaign starter turret", hackiumBlaster);

        hackusatedTurret = makeLaserTurret("hackusated-turret", "Oblivion Turret", "Twin-rail 1M damage piercing cyan-magenta laser across 80 tiles.", 3, 640f, 6f, 1_000_000f, 22f, new Color[]{MAGENTA.cpy().a(0.45f), CYAN, Color.white});
        reg("hackusated-turret", "Oblivion Turret", "Turret", "3x3 1M piercing orbital laser (80 tiles)", hackusatedTurret);

        oneShotTurret = makeLaserTurret("one-shot-turret", "One-Shot Delete Cannon", "Instant-delete 100M damage hitscan beam across 90 tiles.", 2, 720f, 4f, 100_000_000f, 18f, new Color[]{Color.valueOf("ff2a55aa"), Color.valueOf("ff809a"), Color.white});
        reg("one-shot-turret", "One-Shot Delete Cannon", "Turret", "2x2 100M instant-kill beam (90 tiles)", oneShotTurret);

        mustDieTurret = new PowerTurret("must-die-turret") {
            {
                baseBlock(this, "Annihilator Artillery", "3x3 rapid homing plasma volley wiping entire enemy waves.", Category.turret, 3);
                range = 760f;
                reload = 3f;
                rotateSpeed = 120f;
                targetAir = true;
                targetGround = true;
                hasPower = false;
                consumesPower = false;
                drawer = new DrawDefault();
                shootType = new BasicBulletType(12f, 5_000_000f) {{
                    splashDamage = 2_000_000f;
                    splashDamageRadius = 110f;
                    homingPower = 0.35f;
                    homingRange = 640f;
                    lifetime = 90f;
                    width = 16f;
                    height = 20f;
                    frontColor = GOLD;
                    backColor = MAGENTA;
                    collidesAir = true;
                    collidesGround = true;
                }};
                buildType = () -> makeTurretBuild(this);
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("must-die-turret", "Annihilator Artillery", "Turret", "3x3 homing 5M plasma wave wiper", mustDieTurret);

        pointEraser = new PointDefenseTurret("point-eraser") {
            {
                baseBlock(this, "Omega Point Defense", "2x2 turret vaporizing every enemy bullet in 50-tile radius.", Category.turret, 2);
                range = 400f;
                reload = 1f;
                retargetTime = 1f;
                bulletDamage = 100_000_000f;
                hasPower = false;
                consumesPower = false;
                buildType = () -> new PointDefenseBuild() {
                    @Override public void updateTile() { efficiency = 1f; super.updateTile(); stayAlive(this); }
                    @Override public void draw() { Draw.rect(block.region, x, y, rotation - 90f); }
                    @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
                    @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
                    @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
                    @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
                    @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
                    @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("point-eraser", "Omega Point Defense", "Turret", "2x2 deletes enemy bullets in 50 tiles", pointEraser);

        freezeTurret = new PowerTurret("freeze-turret") {
            {
                baseBlock(this, "Cryo-Stasis Cannon", "2x2 turret applying Chrono Freeze to entire enemy swarms.", Category.turret, 2);
                range = 560f;
                reload = 4f;
                targetAir = true;
                targetGround = true;
                hasPower = false;
                consumesPower = false;
                drawer = new DrawDefault();
                shootType = new BasicBulletType(14f, 50_000f) {{
                    splashDamage = 10_000f;
                    splashDamageRadius = 140f;
                    status = HackusatedStatuses.chronoFreeze;
                    statusDuration = 300f;
                    lifetime = 60f;
                    frontColor = Color.valueOf("98f5ff");
                    backColor = Color.valueOf("2da6ff");
                    collidesAir = true;
                    collidesGround = true;
                }};
                buildType = () -> makeTurretBuild(this);
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("freeze-turret", "Cryo-Stasis Cannon", "Turret", "2x2 splash Chrono Freeze cannon", freezeTurret);

        lightningSpire = new PowerTurret("lightning-spire") {
            {
                baseBlock(this, "Tempest Tesla Spire", "3x3 spire unleashing relentless cyan-gold lightning storms.", Category.turret, 3);
                range = 520f;
                reload = 2f;
                targetAir = true;
                targetGround = true;
                hasPower = false;
                consumesPower = false;
                drawer = new DrawDefault();
                shootType = new LightningBulletType() {{
                    damage = 500_000f;
                    lightningLength = 42;
                    lightningColor = GOLD;
                }};
                buildType = () -> makeTurretBuild(this);
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("lightning-spire", "Tempest Tesla Spire", "Turret", "3x3 rapid 500K lightning storm spire", lightningSpire);

        healBeamTurret = new PowerTurret("heal-beam-turret") {
            {
                baseBlock(this, "Sanctuary Beam Turret", "2x2 supportive turret firing friendly repair beams (and hurting enemies).", Category.turret, 2);
                range = 480f;
                reload = 3f;
                targetAir = true;
                targetGround = true;
                targetHealing = true;
                hasPower = false;
                consumesPower = false;
                drawer = new DrawDefault();
                shootType = new LaserBulletType(500_000f) {{
                    length = 480f;
                    width = 12f;
                    healPercent = 100f;
                    collidesTeam = true;
                    collidesAir = true;
                    collidesGround = true;
                    colors = new Color[]{Color.valueOf("40ffaa88"), CYAN, Color.white};
                }};
                buildType = () -> makeTurretBuild(this);
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("heal-beam-turret", "Sanctuary Beam Turret", "Turret", "2x2 full-heal friendly laser turret", healBeamTurret);

        meltdownOmega = makeLaserTurret("meltdown-omega", "Omega Meltdown", "Colossal 4x4 annihilation beam piercing 110 tiles with 50M damage.", 4, 880f, 3f, 50_000_000f, 38f, new Color[]{MAGENTA.cpy().a(0.65f), CYAN, Color.white});
        reg("meltdown-omega", "Omega Meltdown", "Turret", "4x4 50M screen-crossing laser beam", meltdownOmega);

        // ================= 6. LOGISTICS, TELEPORTERS & SOURCES (11) =================
        hackusatedConveyor = new Conveyor("hackusated-conveyor") {{
            baseBlock(this, "Hackusated Conveyor", "Ultra-fast invincible conveyor and unit railgun.", Category.distribution, 1);
            speed = 1.25f;
            displayedSpeed = 9999f;
            pushUnits = true;
            solid = false;
            buildType = () -> new ConveyorBuild() {
                @Override public void draw() { super.draw(); VisualAudioSettings.drawConveyorChevron(x, y, rotation); }
                @Override public void updateTile() { super.updateTile(); stayAlive(this); }
                @Override public void damage(float d) { if (!isInvincible()) super.damage(d); }
                @Override public void damage(float d, boolean e) { if (!isInvincible()) super.damage(d, e); }
                @Override public void damage(Team s, float d) { if (!isInvincible()) super.damage(s, d); }
                @Override public void damage(Bullet b, Team s, float d) { if (!isInvincible()) super.damage(b, s, d); }
                @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
                @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
            };
        }};
        reg("hackusated-conveyor", "Hackusated Conveyor", "Logistics", "1x1 ultra-fast conveyor & unit railgun", hackusatedConveyor);

        hackusatedSource = makeItemSource("hackusated-source", "Omni Source", "Configurable infinite item source (10k items/sec).", 10000);
        reg("hackusated-source", "Omni Source", "Logistics", "1x1 infinite item source (10k/sec)", hackusatedSource);

        turboItemSource = makeItemSource("turbo-item-source", "Hyper Item Source", "36x turbocharged infinite item source (360k items/sec!).", 360000);
        reg("turbo-item-source", "Hyper Item Source", "Logistics", "1x1 36x turbo item source", turboItemSource);

        turboLiquidSource = new LiquidSource("turbo-liquid-source") {
            {
                baseBlock(this, "Hyper Liquid Source", "1x1 infinite liquid source outputting any vanilla or mod liquid.", Category.liquid, 1);
                buildType = () -> new LiquidSourceBuild() {
                    @Override public void updateTile() {
                        if (!PlayModePolicy.isAllowed(PlayModePolicy.Action.BUILD_INFINITE_SOURCES)) return;
                        if (source != null) {
                            liquids.add(source, liquidCapacity);
                            dumpLiquid(source);
                        }
                        stayAlive(this);
                    }
                    @Override public void draw() {
                        boolean allowed = PlayModePolicy.isAllowed(PlayModePolicy.Action.BUILD_INFINITE_SOURCES);
                        if (!allowed || source == null) Draw.color(0.65f, 0.67f, 0.74f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        if (!allowed) {
                            Draw.color(Color.valueOf("ff3b5c"), 0.85f);
                            Fill.circle(x, y, 1.5f);
                            Draw.reset();
                        } else if (source != null) {
                            Draw.color(source.color, 0.92f);
                            Fill.circle(x, y, 2.4f);
                            Draw.color(source.color, 0.35f + 0.35f * Mathf.absin(Time.time, 6f, 1f));
                            Lines.stroke(1.0f);
                            Lines.circle(x, y, 3.2f);
                            Draw.reset();
                        }
                    }
                    @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
                    @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
                    @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
                    @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
                    @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
                    @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("turbo-liquid-source", "Hyper Liquid Source", "Logistics", "1x1 infinite liquid source", turboLiquidSource);

        turboPowerSource = new PowerSource("turbo-power-source") {
            {
                baseBlock(this, "Singularity Power Source", "1x1 node generating 600B power/sec (finite NaN-safe) with 100 links.", Category.power, 1);
                powerProduction = 10_000_000_000f;
                maxNodes = 100;
                laserRange = 40f;
                buildType = () -> new PowerSourceBuild() {
                    @Override public void updateTile() {
                        if (!PlayModePolicy.isAllowed(PlayModePolicy.Action.BUILD_INFINITE_SOURCES)) return;
                        super.updateTile();
                        stayAlive(this);
                    }
                    @Override public void draw() {
                        boolean allowed = PlayModePolicy.isAllowed(PlayModePolicy.Action.BUILD_INFINITE_SOURCES);
                        if (!allowed) Draw.color(0.55f, 0.57f, 0.64f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        if (!allowed) {
                            Draw.color(Color.valueOf("ff3b5c"), 0.85f);
                            Fill.circle(x, y, 1.4f);
                        } else {
                            Draw.color(GOLD, 0.45f + 0.45f * Mathf.absin(Time.time, 5f, 1f));
                            Lines.stroke(1.1f);
                            Lines.circle(x, y, 2.8f + Mathf.absin(Time.time, 5f, 0.6f));
                        }
                        Draw.reset();
                    }
                    @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
                    @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
                    @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
                    @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
                    @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
                    @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("turbo-power-source", "Singularity Power Source", "Logistics", "1x1 600B power/sec + 100 links", turboPowerSource);

        superBattery = new Battery("super-battery") {
            {
                baseBlock(this, "Omega Battery", "2x2 battery storing 100B power.", Category.power, 2);
                consumePowerBuffered(100_000_000_000f);
                drawer = new DrawDefault();
                buildType = () -> new BatteryBuild() {
                    @Override public void updateTile() { super.updateTile(); stayAlive(this); }
                    @Override public void draw() {
                        float charge = (power != null) ? Mathf.clamp(power.status) : 0f;
                        if (charge < 0.02f) Draw.color(0.60f, 0.62f, 0.70f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        if (charge >= 0.02f) {
                            Color col = charge >= 0.75f ? CYAN : (charge >= 0.30f ? GOLD : Color.valueOf("ff6b4a"));
                            float h = 10f * charge;
                            Draw.color(col, 0.85f);
                            Fill.rect(x, y - 5f + h * 0.5f, 3.2f, h);
                            if (charge >= 0.90f) {
                                Draw.color(Color.white, 0.35f + 0.35f * Mathf.absin(Time.time, 6f, 1f));
                                Lines.stroke(1.1f);
                                Lines.square(x, y, 6.5f);
                            }
                            Draw.reset();
                        }
                    }
                    @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
                    @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
                    @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
                    @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
                    @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
                    @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("super-battery", "Omega Battery", "Logistics", "2x2 100B power storage battery", superBattery);

        cheatHeatSource = new HeatProducer("cheat-heat-source") {
            {
                baseBlock(this, "Supernova Heat Source", "1x1 radiator outputting 10,000 heat constantly for Erekir machines.", Category.power, 1);
                heatOutput = 10_000f;
                drawer = new DrawDefault();
                buildType = () -> new HeatProducerBuild() {
                    @Override public void updateTile() {
                        heat = PlayModePolicy.isAllowed(PlayModePolicy.Action.BUILD_INFINITE_SOURCES) ? 10_000f : 0f;
                        stayAlive(this);
                    }
                    @Override public void draw() {
                        boolean on = heat > 0.1f;
                        if (!on) Draw.color(0.55f, 0.58f, 0.66f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        if (on) {
                            Draw.color(Color.valueOf("ff8833"), 0.55f + 0.4f * Mathf.absin(Time.time, 5f, 1f));
                            Fill.circle(x, y, 2.2f);
                            Lines.stroke(1.0f);
                            Lines.circle(x, y, 3.2f);
                            Draw.reset();
                        }
                    }
                    @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
                    @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
                    @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
                    @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
                    @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
                    @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("cheat-heat-source", "Supernova Heat Source", "Logistics", "1x1 free 10,000 heat source", cheatHeatSource);

        chronoUnloader = new Block("chrono-unloader") {
            {
                baseBlock(this, "Chrono Global Unloader", "1x1 teleporter pulling any selected item directly out of your Core globally!", Category.distribution, 1);
                update = true;
                configurable = true;
                hasItems = true;
                itemCapacity = 100;
                buildType = ChronoUnloaderBuild::new;
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("chrono-unloader", "Chrono Global Unloader", "Logistics", "1x1 pulls items from Core anywhere", chronoUnloader);

        chronoPusher = new Block("chrono-pusher") {
            {
                baseBlock(this, "Chrono Global Pusher", "1x1 teleporter warping all incoming conveyor items directly into your Core!", Category.distribution, 1);
                update = true;
                hasItems = true;
                itemCapacity = 100;
                buildType = () -> new InvincibleBuilding() {
                    float warpFlash = 0f;
                    @Override public void updateTile() { super.updateTile(); warpFlash = Math.max(0f, warpFlash - Time.delta * 0.08f); }
                    @Override public boolean acceptItem(Building source, Item item) { return PlayModePolicy.isAllowed(PlayModePolicy.Action.BUILD_INFINITE_SOURCES) && team.core() != null; }
                    @Override public void handleItem(Building source, Item item) {
                        CoreBlock.CoreBuild core = team.core();
                        if (core != null) { core.items.add(item, 1); warpFlash = 1f; }
                    }
                    @Override public void draw() {
                        boolean allowed = PlayModePolicy.isAllowed(PlayModePolicy.Action.BUILD_INFINITE_SOURCES) && team.core() != null;
                        if (!allowed || warpFlash < 0.05f) Draw.color(0.72f, 0.74f, 0.80f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        if (!allowed) {
                            Draw.color(Color.valueOf("ff3b5c"), 0.85f);
                            Fill.circle(x, y, 1.4f);
                        } else if (warpFlash >= 0.05f) {
                            Draw.color(CYAN, 0.85f * warpFlash);
                            Lines.stroke(1.2f);
                            Lines.square(x, y, 3.5f - warpFlash * 1.5f);
                        }
                        Draw.reset();
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("chrono-pusher", "Chrono Global Pusher", "Logistics", "1x1 warps incoming items into Core", chronoPusher);

        omniVoid = new Block("omni-void") {
            {
                baseBlock(this, "Omni Void", "1x1 singularity sink permanently deleting incoming items AND liquids.", Category.distribution, 1);
                hasItems = true;
                hasLiquids = true;
                liquidCapacity = 1000f;
                update = true;
                buildType = () -> new InvincibleBuilding() {
                    float eatFlash = 0f;
                    @Override public void updateTile() { super.updateTile(); eatFlash = Math.max(0f, eatFlash - Time.delta * 0.08f); }
                    @Override public boolean acceptItem(Building source, Item item) { return true; }
                    @Override public void handleItem(Building source, Item item) { eatFlash = 1f; }
                    @Override public boolean acceptLiquid(Building source, Liquid liquid) { return true; }
                    @Override public void handleLiquid(Building source, Liquid liquid, float amount) { if (amount > 0.01f) eatFlash = 1f; }
                    @Override public void draw() {
                        if (eatFlash < 0.05f) Draw.color(0.70f, 0.68f, 0.78f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        if (eatFlash >= 0.05f) {
                            Draw.color(MAGENTA, 0.85f * eatFlash);
                            Lines.stroke(1.2f);
                            Lines.circle(x, y, 1.2f + eatFlash * 2.5f);
                            Draw.reset();
                        }
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("omni-void", "Omni Void", "Logistics", "1x1 deletes both items and liquids", omniVoid);

        itemConverter = new Block("item-converter") {
            {
                baseBlock(this, "Chrono Item Transmuter", "2x2 factory conjuring any chosen vanilla or mod item freely.", Category.crafting, 2);
                update = true;
                configurable = true;
                hasItems = true;
                itemCapacity = 1000;
                buildType = ItemConverterBuild::new;
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("item-converter", "Chrono Item Transmuter", "Logistics", "2x2 freely transmutes any item", itemConverter);

        // ================= 7. PRODUCTION & SPAWNERS (7 — incl. Campaign starter drill) =================
        hackiumDrill = new Drill("hackium-drill") {
            {
                baseBlock(this, "Hackium Drill", "2x2 Campaign starter drill capable of mining Copper, Lead, Hackium, Aether Crystal, and mid-tier ores without power.", Category.production, 2);
                health = 320;
                tier = 10;
                drillTime = 180f;
                itemCapacity = 20;
                hasPower = false;
                consumesPower = false;
                drawSpinSprite = false;
                drawRim = false;
                requirements = ItemStack.with(Items.copper, 25, Items.lead, 15);
                buildCostMultiplier = 1f;
                buildType = () -> new DrillBuild() {
                    @Override public void draw() {
                        boolean full = items != null && items.total() >= block.itemCapacity;
                        boolean active = warmup > 0.05f;
                        if (!active && !full) {
                            Draw.color(0.62f, 0.64f, 0.70f);
                        } else {
                            Draw.color();
                        }
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        drawDefaultCracks();
                        if (full) {
                            float pulse = 0.55f + 0.45f * Mathf.absin(Time.time, 5f, 1f);
                            Draw.color(GOLD, pulse);
                            Lines.stroke(1.5f);
                            Lines.square(x, y, block.size * Vars.tilesize * 0.44f);
                            Draw.reset();
                        } else if (active) {
                            Color oreCol = dominantItem != null ? dominantItem.color : CYAN;
                            Draw.color(oreCol, 0.35f + 0.45f * Mathf.clamp(warmup));
                            Lines.stroke(1.3f);
                            Lines.poly(x, y, 4, block.size * 2.5f, -Time.time * (3f + 4f * warmup));
                            Draw.color(oreCol, 0.6f * Mathf.clamp(progress));
                            Fill.circle(x, y, 1.4f + 1.6f * Mathf.clamp(progress));
                            Draw.reset();
                        }
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("hackium-drill", "Hackium Drill", "Production", "2x2 starter drill (mines up to hardness 10)", hackiumDrill);

        hackusatedDrill = makeDrill("hackusated-drill", "Quantum Drill", "Mines every ore tier instantly with zero power or coolant.", 2, 500);
        reg("hackusated-drill", "Quantum Drill", "Production", "2x2 tier-99 instant universal drill", hackusatedDrill);

        megaDrill = makeDrill("mega-drill", "Planet-Cracker Drill", "Colossal 4x4 tier-99 drill holding 5,000 ore.", 4, 5000);
        reg("mega-drill", "Planet-Cracker Drill", "Production", "4x4 tier-99 drill (5000 cap)", megaDrill);

        chronoOreTiler = new Block("chrono-ore-tiler") {
            {
                baseBlock(this, "Ore Tiler", "1x1 block — pick an ore item to paint the 5x5 floor around it with that ore!", Category.production, 1);
                configurable = true;
                update = true;
                solid = false;
                buildType = () -> new InvincibleBuilding() {
                    Item chosen = null;
                    @Override public void buildConfiguration(Table t) {
                        ItemSelection.buildTable(chronoOreTiler, t, Vars.content.items(), () -> chosen, item -> {
                            chosen = item;
                            paintOre(item);
                        });
                    }
                    private void paintOre(Item item) {
                        if (Vars.net.client() || item == null) return;
                        if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.WORLD_CHEATS)) return;
                        Block oreBlock = Vars.content.blocks().find(b -> b instanceof mindustry.world.blocks.environment.OverlayFloor && b.itemDrop == item);
                        if (oreBlock == null) {
                            UiHelper.toastWarn("No ore overlay exists for " + item.localizedName);
                            return;
                        }
                        Seq<arc.math.geom.Point2> coords = WorldEditEngine.previewBrushTiles(
                            WorldEditEngine.BrushShape.SQUARE, tileX(), tileY(), tileX(), tileY(), 2, null);
                        var res = WorldEditEngine.paintTiles(coords, oreBlock, WorldEditEngine.CatalogKind.ORE,
                            "Ore Tiler: " + item.localizedName, true);
                        if (res.ok) UiHelper.toastOk(res.message); else UiHelper.toastWarn(res.message);
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("chrono-ore-tiler", "Ore Tiler", "Production", "1x1 paints 5x5 ore veins", chronoOreTiler);

        chronoLiquidTiler = new Block("chrono-liquid-tiler") {
            {
                baseBlock(this, "Liquid Floor Tiler", "1x1 block — pick a liquid to turn the 5x5 surrounding floor into that liquid pool!", Category.production, 1);
                configurable = true;
                update = true;
                solid = false;
                buildType = () -> new InvincibleBuilding() {
                    Liquid chosen = null;
                    @Override public void buildConfiguration(Table t) {
                        ItemSelection.buildTable(chronoLiquidTiler, t, Vars.content.liquids(), () -> chosen, liq -> {
                            chosen = liq;
                            paintLiq(liq);
                        });
                    }
                    private void paintLiq(Liquid liq) {
                        if (Vars.net.client() || liq == null) return;
                        if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.WORLD_CHEATS)) return;
                        Block floor = Vars.content.blocks().find(b -> b instanceof mindustry.world.blocks.environment.Floor f && f.isLiquid && f.liquidDrop == liq);
                        if (floor == null) {
                            UiHelper.toastWarn("No liquid floor exists for " + liq.localizedName);
                            return;
                        }
                        Seq<arc.math.geom.Point2> coords = new Seq<>();
                        for (int dx = -2; dx <= 2; dx++) {
                            for (int dy = -2; dy <= 2; dy++) {
                                if (dx == 0 && dy == 0) continue;
                                coords.add(new arc.math.geom.Point2(tileX() + dx, tileY() + dy));
                            }
                        }
                        var res = WorldEditEngine.paintTiles(coords, floor, WorldEditEngine.CatalogKind.POOL,
                            "Liquid Tiler: " + liq.localizedName, true);
                        if (res.ok) UiHelper.toastOk(res.message); else UiHelper.toastWarn(res.message);
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("chrono-liquid-tiler", "Liquid Floor Tiler", "Production", "1x1 paints 5x5 liquid pools", chronoLiquidTiler);

        hackusatedSpawner = new Block("hackusated-spawner") {
            {
                baseBlock(this, "Unit Portal", "3x3 pad — tap to spawn ANY vanilla or custom Hackusated unit for any team in batches!", Category.units, 3);
                update = true;
                solid = false;
                configurable = true;
                buildType = () -> new UnitPortalBuild(false);
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("hackusated-spawner", "Unit Portal", "Spawner", "3x3 spawns any unit for any team", hackusatedSpawner);

        waveSpawnerPad = new Block("wave-spawner-pad") {
            {
                baseBlock(this, "Enemy Wave Tester Pad", "2x2 pad — tap to spawn DPS test bosses (Reign, Corvus, Toxopid, Eclipse, DPS Dummy)!", Category.units, 2);
                update = true;
                solid = false;
                configurable = true;
                buildType = () -> new UnitPortalBuild(true);
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("wave-spawner-pad", "Enemy Wave Tester Pad", "Spawner", "2x2 instant boss & DPS dummy spawner", waveSpawnerPad);

        // ================= 8. SENTINEL SECURITY BLOCKS (3 — DESTRUCTIBLE!) =================
        sentinelWall = new Wall("sentinel-wall") {
            {
                baseBlock(this, "Sentinel Bastion Wall", "Heavy destructible crimson security armor (500K HP). Guards enemy vaults and boss citadels!", Category.defense, 2);
                health = 500_000;
                absorbLasers = true;
                armor = 40f;
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("sentinel-wall", "Sentinel Bastion Wall", "Defense", "2x2 destructible 500K HP security armor", sentinelWall);

        sentinelTurret = new PowerTurret("sentinel-turret") {
            {
                baseBlock(this, "Sentinel Rail Defense", "Heavy destructible security laser cannon firing 500K crimson-magenta beams.", Category.turret, 3);
                health = 250_000;
                armor = 30f;
                range = 520f;
                reload = 30f;
                rotateSpeed = 8f;
                targetAir = true;
                targetGround = true;
                hasPower = false;
                consumesPower = false;
                drawer = new DrawDefault();
                shootSound = Sounds.shootBeamPlasma;
                shootType = new LaserBulletType(500_000f) {{
                    length = 520f;
                    width = 18f;
                    lifetime = 16f;
                    collidesAir = true;
                    collidesGround = true;
                    colors = new Color[]{Color.valueOf("ff2e5566"), Color.valueOf("ff4fd8"), Color.white};
                }};
                buildType = () -> new PowerTurretBuild() {
                    @Override public float getAmmoFraction() { return 1f; }
                    @Override public void updateTile() { efficiency = 1f; super.updateTile(); }
                    @Override public void draw() {
                        Draw.z(Layer.turret);
                        Drawf.shadow(block.region, x - (block.size / 2f), y - (block.size / 2f), rotation - 90f);
                        Draw.rect(block.region, x, y, rotation - 90f);
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("sentinel-turret", "Sentinel Rail Defense", "Turret", "3x3 destructible 500K security laser", sentinelTurret);

        sentinelDome = new ForceProjector("sentinel-dome") {
            {
                baseBlock(this, "Sentinel Security Dome", "Destructible crimson barrier shield (5M HP) protecting enemy vaults & citadels.", Category.effect, 3);
                health = 400_000;
                armor = 35f;
                radius = 220f;
                sides = 8;
                shieldHealth = 5_000_000f;
                cooldownNormal = 180f;
                cooldownLiquid = 180f;
                cooldownBrokenBase = 20f;
                consumeCoolant = false;
                hasPower = false;
                consumesPower = false;
                buildType = () -> new ForceBuild() {
                    @Override public void updateTile() { efficiency = 1f; super.updateTile(); }
                    @Override public void draw() {
                        if (broken) {
                            Draw.color(0.55f, 0.50f, 0.55f);
                            Draw.rect(block.region, x, y);
                            Draw.color(Color.valueOf("ff3b5c"), 0.5f + 0.45f * Mathf.absin(Time.time, 5f, 1f));
                            Lines.stroke(1.6f);
                            Lines.poly(x, y, 8, block.size * 3.2f, Time.time * 1.2f);
                            Draw.reset();
                        } else {
                            float hpFrac = block instanceof ForceProjector fp && fp.shieldHealth > 0f
                                ? Mathf.clamp(1f - buildup / fp.shieldHealth) : 1f;
                            Draw.rect(block.region, x, y);
                            Draw.color(Color.valueOf("ff3858"), 0.25f + 0.45f * hpFrac);
                            Lines.stroke(1.8f);
                            Lines.poly(x, y, 8, block.size * 3.4f, Time.time * 0.7f);
                            Draw.reset();
                        }
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("sentinel-dome", "Sentinel Security Dome", "Defense", "3x3 destructible 5M HP security shield", sentinelDome);

        // ================= 9. PROGRESSION REFINERIES & SHIP FABRICATOR (4) =================
        hackiumCrucible = new GenericCrafter("hackium-crucible") {
            {
                baseBlock(this, "Hackium Crucible", "2x2 refinery fusing Hackium + Aether Crystal into Omega Alloy.", Category.crafting, 2);
                craftTime = 45f;
                consumeItems(ItemStack.with(HackusatedItems.hackium, 2, HackusatedItems.aetherCrystal, 1));
                outputItem = new ItemStack(HackusatedItems.omegaAlloy, 2);
                drawer = new DrawDefault();
                buildType = () -> new GenericCrafterBuild() {
                    @Override public void draw() {
                        Draw.rect(block.region, x, y);
                        VisualAudioSettings.drawMachineOverlay(x, y, block.size * Vars.tilesize,
                            VisualAudioSettings.classifyCrafter(this), progress);
                    }
                    @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
                    @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
                    @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
                    @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
                    @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
                    @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("hackium-crucible", "Hackium Crucible", "Factory", "2x2 refines Hackium + Aether -> Omega Alloy", hackiumCrucible);

        chronosSynthesizer = new GenericCrafter("chronos-synthesizer") {
            {
                baseBlock(this, "Chronos Synthesizer", "2x2 synthesizer forging Chronos Shard + Glitch Dust into Quantum Matrix.", Category.crafting, 2);
                craftTime = 50f;
                consumeItems(ItemStack.with(HackusatedItems.chronosShard, 2, HackusatedItems.glitchDust, 2));
                outputItem = new ItemStack(HackusatedItems.quantumCoreItem, 2);
                drawer = new DrawDefault();
                buildType = () -> new GenericCrafterBuild() {
                    @Override public void draw() {
                        Draw.rect(block.region, x, y);
                        VisualAudioSettings.drawMachineOverlay(x, y, block.size * Vars.tilesize,
                            VisualAudioSettings.classifyCrafter(this), progress);
                    }
                    @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
                    @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
                    @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
                    @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
                    @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
                    @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("chronos-synthesizer", "Chronos Synthesizer", "Factory", "2x2 crafts Chronos + Glitch -> Quantum Matrix", chronosSynthesizer);

        singularityForge = new GenericCrafter("singularity-forge") {
            {
                baseBlock(this, "Singularity Forge", "3x3 endgame foundry forging Voidite + Omega Alloy into Null Ingot.", Category.crafting, 3);
                craftTime = 60f;
                consumeItems(ItemStack.with(HackusatedItems.voidite, 3, HackusatedItems.omegaAlloy, 2));
                outputItem = new ItemStack(HackusatedItems.nullIngot, 2);
                drawer = new DrawDefault();
                buildType = () -> new GenericCrafterBuild() {
                    @Override public void draw() {
                        Draw.rect(block.region, x, y);
                        VisualAudioSettings.drawMachineOverlay(x, y, block.size * Vars.tilesize,
                            VisualAudioSettings.classifyCrafter(this), progress);
                    }
                    @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
                    @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
                    @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
                    @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
                    @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
                    @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("singularity-forge", "Singularity Forge", "Factory", "3x3 forges Voidite + Omega Alloy -> Null Ingot", singularityForge);

        omegaFactory = new UnitFactory("omega-factory") {
            {
                baseBlock(this, "Omega Ship Fabricator", "3x3 progression shipyard constructing custom Hackusated OP ships from custom ores.", Category.units, 3);
                plans = Seq.with(
                    new UnitPlan(HackusatedUnits.chronoSprite, 60f * 4f, ItemStack.with(HackusatedItems.hackium, 25, HackusatedItems.aetherCrystal, 15)),
                    new UnitPlan(HackusatedUnits.omegaPrime, 60f * 8f, ItemStack.with(HackusatedItems.omegaAlloy, 40, HackusatedItems.quantumCoreItem, 20)),
                    new UnitPlan(HackusatedUnits.nanoFabricator, 60f * 6f, ItemStack.with(HackusatedItems.chronosShard, 35, HackusatedItems.hackium, 30)),
                    new UnitPlan(HackusatedUnits.voidReaper, 60f * 8f, ItemStack.with(HackusatedItems.voidite, 45, HackusatedItems.glitchDust, 35)),
                    new UnitPlan(HackusatedUnits.aegisGuardian, 60f * 10f, ItemStack.with(HackusatedItems.aetherCrystal, 80, HackusatedItems.omegaAlloy, 50)),
                    new UnitPlan(HackusatedUnits.tempestAngel, 60f * 9f, ItemStack.with(HackusatedItems.chronosShard, 60, HackusatedItems.omegaAlloy, 40)),
                    new UnitPlan(HackusatedUnits.glitchSeraph, 60f * 9f, ItemStack.with(HackusatedItems.glitchDust, 80, HackusatedItems.voidite, 40))
                );
                buildType = () -> new UnitFactoryBuild() {
                    @Override public void draw() {
                        Draw.rect(block.region, x, y);
                        float prog = (currentPlan >= 0 && currentPlan < plans.size && plans.get(currentPlan).time > 0f)
                            ? progress / plans.get(currentPlan).time : 0f;
                        VisualAudioSettings.drawMachineOverlay(x, y, block.size * Vars.tilesize,
                            VisualAudioSettings.classifyFactory(this), prog);
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
            @Override public void drawPlanRegion(mindustry.entities.units.BuildPlan plan, Eachable<mindustry.entities.units.BuildPlan> list) {
                Draw.rect(region, plan.drawx(), plan.drawy());
            }
        };
        reg("omega-factory", "Omega Ship Fabricator", "Factory", "3x3 constructs custom OP ships from ores", omegaFactory);

        // ================= 10. ONBOARDING BEACON, PUMPS, PIPES & LIQUID BENEFITS (6) =================
        surveyBeacon = new Block("survey-beacon") {
            {
                baseBlock(this, "Survey Beacon", "2x2 beacon using 10 Omega Alloy to triangulate the northeast derelict cache and unlock the Freeze Charge vs Reinforce Home choice.", Category.effect, 2);
                health = 450;
                configurable = true;
                update = true;
                requirements = ItemStack.with(HackusatedItems.omegaAlloy, 10, HackusatedItems.hackium, 10);
                buildCostMultiplier = 1f;
                buildType = () -> new InvincibleBuilding() {
                    private float checkTimer = 30f;
                    private int beaconState = 0; // 0=idle/complete, 1=activate, 2=choice, 3=freeze ready

                    @Override public void updateTile() {
                        super.updateTile();
                        checkTimer += Time.delta;
                        if (checkTimer >= 30f && Vars.state != null && Vars.state.rules != null) {
                            checkTimer = 0f;
                            OnboardingGoalTracker.GoalState st = OnboardingGoalTracker.evaluate(Vars.state.rules, team);
                            if (st.goal == OnboardingGoalTracker.Goal.ACTIVATE_BEACON) beaconState = 1;
                            else if (st.goal == OnboardingGoalTracker.Goal.CACHE_CHOICE) beaconState = 2;
                            else if (st.freezeCharges > 0) beaconState = 3;
                            else beaconState = 0;
                        }
                    }

                    @Override public void draw() {
                        if (beaconState == 0) Draw.color(0.75f, 0.78f, 0.84f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        if (beaconState == 1) {
                            Draw.color(GOLD, 0.45f + 0.45f * Mathf.absin(Time.time, 8f, 1f));
                            Lines.stroke(1.4f);
                            Lines.circle(x, y, 5.5f + Mathf.absin(Time.time, 8f, 1.5f));
                        } else if (beaconState == 2) {
                            Draw.color(CYAN, 0.5f + 0.45f * Mathf.absin(Time.time, 5f, 1f));
                            Lines.stroke(1.6f);
                            Lines.circle(x, y, 6.5f + Mathf.absin(Time.time, 5f, 2f));
                        } else if (beaconState == 3) {
                            Draw.color(Color.valueOf("78cdff"), 0.75f);
                            Lines.stroke(1.5f);
                            Lines.poly(x, y, 6, 6.2f, Time.time * 1.5f);
                        } else {
                            Draw.color(Color.valueOf("7cff9b"), 0.8f);
                            Fill.circle(x, y, 1.6f);
                        }
                        Draw.reset();
                    }

                    @Override
                    public void buildConfiguration(Table t) {
                        if (Vars.net.client()) {
                            t.add("[gold]Host-only action[]").pad(6f);
                            return;
                        }
                        OnboardingGoalTracker.GoalState st = OnboardingGoalTracker.evaluate(Vars.state.rules, team);
                        Table card = new Table(Tex.pane);
                        card.margin(8f);
                        card.defaults().pad(3f);
                        if (st.goal == OnboardingGoalTracker.Goal.ACTIVATE_BEACON) {
                            card.add("Activate Beacon (10 Omega Alloy)").row();
                            card.button("Activate & Scan NE Cache", Icon.zoom, () -> {
                                if (OnboardingGoalTracker.activateBeacon(Vars.state.rules, team)) {
                                    UiHelper.toastOk("Beacon locked onto NE cache!");
                                } else {
                                    UiHelper.toastWarn("Requires 10 Omega Alloy in core.");
                                }
                            }).size(220f, 42f);
                        } else if (st.goal == OnboardingGoalTracker.Goal.CACHE_CHOICE) {
                            card.add("Cache: " + Math.round(st.distanceTiles) + " tiles " + OnboardingGoalTracker.cardinal(st.bearingDeg) + " (" + Math.round(st.bearingDeg) + " deg)").row();
                            card.button("Take Freeze Charge (1x)", Icon.pause, () -> {
                                if (OnboardingGoalTracker.chooseCacheOption(Vars.state.rules, team, OnboardingGoalTracker.CacheChoice.FREEZE_CHARGE)) {
                                    UiHelper.toastOk("Recovered 1x Chrono Freeze Charge!");
                                }
                            }).size(220f, 40f).row();
                            card.button("Reinforce Home (+Supplies)", Icon.defense, () -> {
                                if (OnboardingGoalTracker.chooseCacheOption(Vars.state.rules, team, OnboardingGoalTracker.CacheChoice.REINFORCE_HOME)) {
                                    UiHelper.toastOk("Home reinforced (+120 Cu, +80 Pb, +40 Hk, +30 Ae).");
                                }
                            }).size(220f, 40f);
                        } else if (st.freezeCharges > 0) {
                            card.button("Use Freeze Charge (" + st.freezeCharges + " left)", Icon.pause, () -> {
                                int frozen = OnboardingGoalTracker.useFreezeCharge(Vars.state.rules, team);
                                if (frozen >= 0) UiHelper.toastOk("Chrono Froze " + frozen + " enemies for 10s!");
                            }).size(230f, 42f);
                        } else {
                            card.add("[lime]Survey complete.[]").pad(4f);
                        }
                        t.add(card);
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("survey-beacon", "Survey Beacon", "Support", "2x2 triangulates NE cache & unlocks early choice", surveyBeacon);

        hackiumPump = new Pump("hackium-pump") {
            TextureRegion frameRegion;
            {
                baseBlock(this, "Hackium Pump", "2x2 accessible pump extracting custom liquids from pools (no power required).", Category.liquid, 2);
                health = 280;
                pumpAmount = 0.2f;
                liquidCapacity = 40f;
                hasPower = false;
                consumesPower = false;
                drawer = new DrawDefault();
                requirements = ItemStack.with(Items.copper, 20, Items.lead, 15, HackusatedItems.hackium, 8);
                buildCostMultiplier = 1f;
                buildType = () -> new PumpBuild() {
                    private float bladeRot = 0f;
                    @Override public void updateTile() {
                        super.updateTile();
                        float frac = (liquids != null && liquidCapacity > 0f)
                            ? Mathf.clamp(liquids.currentAmount() / liquidCapacity) : 0f;
                        if (liquidDrop != null && (warmup > 0.05f || frac > 0.02f)) {
                            bladeRot += Time.delta * (1.5f + 5f * Math.max(warmup, frac));
                        }
                    }
                    @Override public void draw() {
                        float amt = liquids != null ? liquids.currentAmount() : 0f;
                        float frac = liquidCapacity > 0f ? Mathf.clamp(amt / liquidCapacity) : 0f;
                        Liquid liq = liquidDrop != null ? liquidDrop : (liquids != null ? liquids.current() : null);
                        boolean hasLiq = liq != null && frac >= 0.02f;
                        boolean active = liquidDrop != null && (warmup > 0.05f || hasLiq);

                        if (!active) Draw.color(0.70f, 0.72f, 0.78f);
                        Draw.rect(frameRegion != null ? frameRegion : block.region, x, y);
                        Draw.color();

                        if (hasLiq) {
                            // 3 clear fill tiers: low (0.02-0.40), mid (0.40-0.80), full (>=0.80)
                            float fillR = frac >= 0.80f ? 6.0f : (frac >= 0.40f ? 4.8f : 3.2f);
                            float fillA = frac >= 0.80f ? 0.92f : (frac >= 0.40f ? 0.72f : 0.48f);
                            Draw.color(liq.color, fillA);
                            Fill.circle(x, y, fillR);
                            if (frac >= 0.80f) {
                                Draw.color(Color.white, 0.45f + 0.35f * Mathf.absin(Time.time, 6f, 1f));
                                Lines.stroke(1.0f);
                                Lines.circle(x, y, fillR + 0.4f);
                            }
                        }

                        // Spinning 3-blade impeller (slate when idle, liquid-tinted when active)
                        Color bladeCol = hasLiq ? liq.color.cpy().lerp(Color.white, 0.45f) : Color.valueOf("5a6778");
                        Draw.color(bladeCol, active ? 0.95f : 0.65f);
                        Lines.stroke(1.5f);
                        for (int i = 0; i < 3; i++) {
                            float ang = bladeRot + i * 120f;
                            Lines.lineAngle(x, y, ang, 4.6f);
                        }
                        Draw.color(active ? GOLD : Color.valueOf("667080"));
                        Fill.circle(x, y, 1.3f);
                        Draw.reset();
                    }
                };
            }
            @Override public void load() {
                super.load();
                frameRegion = Core.atlas.find(name + "-frame", region);
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("hackium-pump", "Hackium Pump", "Logistics", "2x2 power-free pump for custom pools", hackiumPump);

        hackiumConduit = new Conduit("hackium-conduit") {
            TextureRegion frameRegion;
            {
                baseBlock(this, "Hackium Conduit", "1x1 leak-free pipe carrying custom liquids to augmenters, cannons, and traps.", Category.liquid, 1);
                health = 90;
                liquidCapacity = 20f;
                requirements = ItemStack.with(Items.copper, 2, HackusatedItems.hackium, 1);
                buildCostMultiplier = 1f;
                buildType = () -> new ConduitBuild() {
                    @Override public void draw() {
                        float rot = rotdeg();
                        float ca = Mathf.cosDeg(rot);
                        float sa = Mathf.sinDeg(rot);
                        Draw.rect(frameRegion != null ? frameRegion : block.region, x, y, rot);

                        if (liquids != null && liquids.currentAmount() >= 0.02f) {
                            Liquid liq = liquids.current();
                            float frac = Mathf.clamp(liquids.currentAmount() / liquidCapacity);
                            // Distinct multi-state channel width & brightness by fill level:
                            // empty (<0.02) = dark hollow glass | low (0.02-0.35) | mid (0.35-0.75) | full (>=0.75)
                            float stroke;
                            float alpha;
                            if (frac < 0.35f) {
                                stroke = 1.1f;
                                alpha = 0.62f;
                            } else if (frac < 0.75f) {
                                stroke = 2.0f;
                                alpha = 0.84f;
                            } else {
                                stroke = 2.9f;
                                alpha = 0.98f;
                            }
                            Draw.color(liq.color, alpha);
                            Lines.stroke(stroke);
                            Lines.line(x - ca * 4.0f, y - sa * 4.0f, x + ca * 4.0f, y + sa * 4.0f);

                            // Animated flow pulse racing in conduit direction (faster when fuller)
                            float speed = 0.04f + 0.08f * frac;
                            float phase = ((Time.time * speed) % 1f) - 0.5f;
                            float px = x + ca * (phase * 6.5f);
                            float py = y + sa * (phase * 6.5f);
                            Draw.color(liq.color.cpy().lerp(Color.white, frac >= 0.75f ? 0.70f : 0.40f), 0.75f + 0.25f * frac);
                            Fill.circle(px, py, frac >= 0.75f ? 1.25f : (frac >= 0.35f ? 0.95f : 0.65f));
                            if (frac >= 0.75f) {
                                float phase2 = (((Time.time * speed) + 0.5f) % 1f) - 0.5f;
                                Fill.circle(x + ca * (phase2 * 6.5f), y + sa * (phase2 * 6.5f), 1.1f);
                            }
                            Draw.reset();
                        }
                    }
                };
            }
            @Override public void load() {
                super.load();
                frameRegion = Core.atlas.find(name + "-frame", region);
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
            @Override public void drawPlanRegion(mindustry.entities.units.BuildPlan plan, Eachable<mindustry.entities.units.BuildPlan> list) {
                Draw.rect(frameRegion != null ? frameRegion : region, plan.drawx(), plan.drawy(), plan.rotation * 90f);
            }
        };
        reg("hackium-conduit", "Hackium Conduit", "Logistics", "1x1 conduit for custom liquids", hackiumConduit);

        liquidAugmenter = new Block("liquid-augmenter") {
            {
                baseBlock(this, "Liquid Augmenter", "2x2 optional utility consuming 4.8 liquid/s (non-stacking cap): Hyper Coolant (1.25x throughput), Molten Hackium (+1 Omega Alloy/2s at active Crucible), Chrono Fluid (+0.02 build progress/0.25s), Omega Serum (+40 HP repair/0.5s).", Category.effect, 2);
                health = 400;
                update = true;
                hasLiquids = true;
                liquidCapacity = 60f;
                requirements = ItemStack.with(HackusatedItems.hackium, 25, HackusatedItems.aetherCrystal, 15);
                buildCostMultiplier = 1f;
                buildType = () -> new InvincibleBuilding() {
                    private static final float DRAIN_PER_TICK = 0.08f; // 4.8 liquid/sec visible cost
                    private float cycleTimer = 0f;

                    @Override public boolean acceptLiquid(Building source, Liquid liquid) {
                        return liquid == HackusatedLiquids.hyperCoolant
                            || liquid == HackusatedLiquids.liquidHackium
                            || liquid == HackusatedLiquids.chronoFluid
                            || liquid == HackusatedLiquids.omegaSerum;
                    }

                    @Override public void updateTile() {
                        super.updateTile();
                        if (Vars.net.client() || liquids == null) return;
                        Liquid cur = liquids.current();
                        float avail = liquids.get(cur);
                        float cost = DRAIN_PER_TICK * Time.delta;
                        if (cur == null || avail < cost) return;
                        liquids.remove(cur, cost);
                        cycleTimer += Time.delta;

                        if (cur == HackusatedLiquids.hyperCoolant) {
                            if (cycleTimer >= 15f) {
                                cycleTimer = 0f;
                                if (Vars.indexer != null) {
                                    // Mindustry applyBoost uses max(), avoiding multiplicative runaway stacking.
                                    Vars.indexer.eachBlock(this, 64f, b -> b.block.canOverdrive, b -> b.applyBoost(1.25f, 30f));
                                }
                            }
                        } else if (cur == HackusatedLiquids.liquidHackium) {
                            if (cycleTimer >= 120f) {
                                cycleTimer = 0f;
                                if (Vars.indexer != null) {
                                    Vars.indexer.eachBlock(this, 64f, b -> b.block == hackiumCrucible && b.efficiency > 0f, b -> {
                                        if (b.items != null && b.items.get(HackusatedItems.omegaAlloy) < b.block.itemCapacity) {
                                            b.items.add(HackusatedItems.omegaAlloy, 1);
                                        }
                                    });
                                }
                            }
                        } else if (cur == HackusatedLiquids.chronoFluid) {
                            if (cycleTimer >= 15f) {
                                cycleTimer = 0f;
                                for (Building b : team.data().buildings) {
                                    if (b instanceof mindustry.world.blocks.ConstructBlock.ConstructBuild cb && cb.within(x, y, 120f)) {
                                        cb.progress = Math.min(1f, cb.progress + 0.02f);
                                    }
                                }
                            }
                        } else if (cur == HackusatedLiquids.omegaSerum) {
                            if (cycleTimer >= 30f) {
                                cycleTimer = 0f;
                                if (Vars.indexer != null) {
                                    Vars.indexer.eachBlock(this, 96f, Building::damaged, b -> b.heal(40f));
                                }
                            }
                        }
                    }

                    @Override public void draw() {
                        float amt = liquids != null ? liquids.currentAmount() : 0f;
                        float frac = liquidCapacity > 0f ? Mathf.clamp(amt / liquidCapacity) : 0f;
                        Liquid cur = liquids != null ? liquids.current() : null;
                        boolean active = cur != null && frac >= 0.02f;
                        if (!active) Draw.color(0.62f, 0.64f, 0.72f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        if (active) {
                            float barH = 10f * frac;
                            Draw.color(cur.color, 0.7f + 0.3f * frac);
                            Fill.rect(x - 5.2f, y - 5f + barH * 0.5f, 1.8f, barH);
                            Fill.rect(x + 5.2f, y - 5f + barH * 0.5f, 1.8f, barH);
                            Lines.stroke(1.4f);
                            Draw.color(cur.color, 0.5f + 0.45f * Mathf.absin(Time.time, frac >= 0.75f ? 5f : 10f, 1f));
                            Lines.circle(x, y, 3.0f + 1.5f * frac);
                            Draw.reset();
                        }
                    }
                };
            }
            @Override public void setStats() {
                super.setStats();
                stats.add(Stat.input, 4.8f, StatUnit.liquidSecond);
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("liquid-augmenter", "Liquid Augmenter", "Support", "2x2 capped utility (4.8 liquid/s, 4 optional liquids)", liquidAugmenter);

        voidPlasmaCannon = new LiquidTurret("void-plasma-cannon") {
            {
                baseBlock(this, "Void Plasma Cannon", "2x2 turret burning 6.0 Void Plasma/s for shield-breaking rounds (4x shield damage).", Category.turret, 2);
                health = 550;
                range = 240f;
                reload = 20f;
                ammoPerShot = 2; // 2 liquid every 20 ticks = 6.0/s
                liquidCapacity = 40f;
                targetAir = true;
                targetGround = true;
                hasPower = false;
                consumesPower = false;
                drawer = new DrawDefault();
                requirements = ItemStack.with(HackusatedItems.hackium, 35, HackusatedItems.omegaAlloy, 20);
                buildCostMultiplier = 1f;
                BasicBulletType plasmaRound = new BasicBulletType(8f, 120f);
                plasmaRound.shieldDamageMultiplier = 4.0f;
                plasmaRound.width = 10f;
                plasmaRound.height = 14f;
                plasmaRound.lifetime = 34f;
                plasmaRound.frontColor = Color.white;
                plasmaRound.backColor = MAGENTA;
                plasmaRound.collidesAir = true;
                plasmaRound.collidesGround = true;
                ammo(HackusatedLiquids.voidPlasma, plasmaRound);
                buildType = () -> new LiquidTurretBuild() {
                    @Override public void draw() {
                        float amt = liquids != null ? liquids.get(HackusatedLiquids.voidPlasma) : 0f;
                        float frac = liquidCapacity > 0f ? Mathf.clamp(amt / liquidCapacity) : 0f;
                        boolean loaded = amt >= ammoPerShot;
                        Draw.z(Layer.turret);
                        Drawf.shadow(block.region, x - (block.size / 2f), y - (block.size / 2f), rotation - 90f);
                        if (!loaded) Draw.color(0.68f, 0.68f, 0.76f);
                        Draw.rect(block.region, x, y, rotation - 90f);
                        Draw.color();
                        if (frac >= 0.02f) {
                            Draw.color(HackusatedLiquids.voidPlasma.color, loaded ? 0.92f : 0.55f);
                            Fill.rect(x - 6f + 6f * frac, y - 6.5f, 12f * frac, 1.8f);
                            Draw.reset();
                        }
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("void-plasma-cannon", "Void Plasma Cannon", "Turret", "2x2 shield-breaker (6.0 Void Plasma/s, 4x shield dmg)", voidPlasmaCannon);

        stasisTrap = new Block("stasis-trap") {
            {
                baseBlock(this, "Null Stasis Trap", "2x2 area trap consuming 4.8 Null Sludge/s to inflict Chrono Freeze (1.5s) on nearby enemies.", Category.effect, 2);
                health = 420;
                update = true;
                hasLiquids = true;
                liquidCapacity = 40f;
                requirements = ItemStack.with(HackusatedItems.hackium, 25, HackusatedItems.chronosShard, 20);
                buildCostMultiplier = 1f;
                buildType = () -> new InvincibleBuilding() {
                    private static final float DRAIN_PER_TICK = 0.08f;
                    private float timer = 0f;

                    @Override public boolean acceptLiquid(Building source, Liquid liquid) {
                        return liquid == HackusatedLiquids.nullSludge;
                    }

                    @Override public void updateTile() {
                        super.updateTile();
                        if (Vars.net.client() || liquids == null) return;
                        float cost = DRAIN_PER_TICK * Time.delta;
                        if (liquids.get(HackusatedLiquids.nullSludge) < cost) return;
                        liquids.remove(HackusatedLiquids.nullSludge, cost);
                        timer += Time.delta;
                        if (timer >= 20f) {
                            timer = 0f;
                            Groups.unit.each(u -> {
                                if (u != null && u.team() != team && !u.dead() && u.within(x, y, 96f)) {
                                    u.apply(HackusatedStatuses.chronoFreeze, 90f);
                                }
                            });
                        }
                    }

                    @Override public void draw() {
                        float amt = liquids != null ? liquids.get(HackusatedLiquids.nullSludge) : 0f;
                        float frac = liquidCapacity > 0f ? Mathf.clamp(amt / liquidCapacity) : 0f;
                        boolean armed = frac >= 0.02f;
                        if (!armed) Draw.color(0.60f, 0.62f, 0.70f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        if (armed) {
                            Color c = HackusatedLiquids.nullSludge.color;
                            Draw.color(c, 0.45f + 0.5f * frac);
                            Lines.stroke(frac >= 0.75f ? 1.8f : 1.2f);
                            Lines.circle(x, y, 3.5f + 2.5f * frac);
                            if (frac >= 0.75f) {
                                float wave = (Time.time * 0.14f) % 1f;
                                Draw.color(CYAN, (1f - wave) * 0.65f);
                                Lines.stroke(1.1f);
                                Lines.circle(x, y, 4f + wave * 8f);
                            }
                            Draw.reset();
                        }
                    }
                };
            }
            @Override public void setStats() {
                super.setStats();
                stats.add(Stat.input, 4.8f, StatUnit.liquidSecond);
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("stasis-trap", "Null Stasis Trap", "Control", "2x2 slow trap (4.8 Null Sludge/s)", stasisTrap);

        // Part 21 Mastery Reward Buildable: Gravity Anchor (2x2, 180/s power, redirects gravity hazards!)
        gravityAnchor = new Block("gravity-anchor") {
            {
                baseBlock(this, "Gravity Anchor", "2x2 endgame mastery tool (180/s power). Redirects moving gravitational hazards & gently pushes hostiles away from your core (r=280). Stops when unpowered; cannot move cores or full-HP bosses.", Category.effect, 2);
                health = 900;
                update = true;
                solid = true;
                hasPower = true;
                consumesPower = true;
                consumePower(3f); // 3 * 60 = 180 power/s
                requirements = ItemStack.with(HackusatedItems.omegaAlloy, 60, HackusatedItems.voidite, 40, HackusatedItems.nullIngot, 25);
                buildCostMultiplier = 1f;
                buildType = () -> new Building() {
                    float timer = 0f;
                    @Override public void updateTile() {
                        if (efficiency <= 0.1f) return;
                        timer += Time.delta;
                        if (!Vars.net.client() && timer >= 12f) {
                            timer = 0f;
                            tmpNearbyTargets.clear();
                            mindustry.entities.Units.nearbyEnemies(team, x, y, 280f, u -> {
                                if (u != null && !u.dead() && u.within(x, y, 280f)) tmpNearbyTargets.add(u);
                            });
                            for (int i = 0; i < tmpNearbyTargets.size; i++) {
                                Unit u = tmpNearbyTargets.get(i);
                                if (u == null || u.dead()) continue;
                                // Cannot shove full-HP bosses (counterplay limit).
                                if (hackustry.game.BossTracker.isBossType(u.type()) && u.health() >= u.maxHealth() * 0.99f) continue;
                                float d = Mathf.dst(x, y, u.x(), u.y());
                                if (d > 1f) {
                                    float push = hackustry.game.BossTracker.isBossType(u.type()) ? 1.5f : 5.5f;
                                    u.impulse((u.x() - x) / d * push, (u.y() - y) / d * push);
                                }
                            }
                            tmpNearbyTargets.clear();
                        }
                    }
                    @Override public void draw() {
                        if (efficiency <= 0.1f) {
                            Draw.color(0.50f, 0.52f, 0.60f);
                            Draw.rect(block.region, x, y);
                            Draw.color(Color.valueOf("ff3b5c"), 0.85f);
                            Fill.circle(x, y, 1.8f);
                            Draw.reset();
                            return;
                        }
                        Draw.rect(block.region, x, y);
                        if (Vars.headless) return;
                        boolean fullPow = efficiency >= 0.85f;
                        Draw.color(fullPow ? CYAN : GOLD, 0.45f + 0.25f * efficiency);
                        Lines.stroke(1.5f);
                        Lines.circle(x, y, 14f + Mathf.absin(Time.time, 8f, 3f));
                        if (fullPow) {
                            Draw.color(MAGENTA, 0.40f);
                            Lines.stroke(1.1f);
                            Lines.circle(x, y, 10f - Mathf.absin(Time.time, 8f, 2f));
                        }
                        Draw.reset();
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
        reg("gravity-anchor", "Gravity Anchor", "Control", "2x2 redirects gravity hazards (180/s power)", gravityAnchor);
    }

    public static void applyProgressionMode(boolean progression) {
        for (BlockEntry entry : entries) {
            if (!progression) {
                entry.block.alwaysUnlocked = true;
            } else {
                // Starters unlocked on Hackusis Prime landing; rest unlock through real TechTree!
                entry.block.alwaysUnlocked = (entry.block == miniCore
                    || entry.block == hackusatedWall
                    || entry.block == hackusatedConveyor
                    || entry.block == hackiumBlaster
                    || entry.block == hackiumDrill
                    || entry.block == hackiumPump
                    || entry.block == hackiumConduit);
            }
        }
    }

    // ================ FACTORY HELPERS ================
    private static CoreBlock makeCore(String id, String name, String desc, int sz, int cap, int unitMod, UnitType ship, float auraRange, Color ringCol) {
        return new CoreBlock(id) {
            {
                baseBlock(this, name, desc, Category.effect, sz);
                itemCapacity = cap;
                unitCapModifier = unitMod;
                unitType = ship;
                requiresCoreZone = false;
                isFirstTier = false;
                update = true;
                buildType = () -> new CheatCoreBuild(this, auraRange, ringCol);
            }
            @Override public boolean canPlaceOn(Tile tile, Team team, int rotation) { return tile != null; }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
    }

    private static Wall makeWall(String id, String name, String desc, int sz, boolean deflect, float deflectChance) {
        return new Wall(id) {
            {
                baseBlock(this, name, desc, Category.defense, sz);
                update = true;
                absorbLasers = true;
                if (deflect) {
                    // ReflectWallBuild performs guaranteed (damage-independent) deflection for eligible projectiles.
                    chanceDeflect = 0f;
                    lightningChance = 1f;
                    lightningDamage = 5000f;
                    lightningLength = 16;
                    lightningColor = CYAN;
                }
                buildType = deflect ? () -> new ReflectWallBuild(this) : () -> new InvincibleWallBuild(this);
            }
            @Override
            public void setStats() {
                super.setStats();
                if (deflect) {
                    stats.add(Stat.baseDeflectChance, 100f, StatUnit.percent);
                }
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
    }

    private static Wall makeDpsWall(String id, String name, int sz) {
        return new Wall(id) {
            {
                baseBlock(this, name, "Indestructible DPS meter wall displaying live floating damage/sec.", Category.defense, sz);
                update = true;
                absorbLasers = true;
                buildType = () -> new DpsWallBuild(this);
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
    }

    private static ForceProjector makeDome(String id, String name, String desc, int sz, float rad, float shieldHp) {
        return new ForceProjector(id) {
            {
                baseBlock(this, name, desc, Category.effect, sz);
                radius = rad;
                sides = 8;
                shieldHealth = shieldHp;
                cooldownNormal = 1000f;
                cooldownLiquid = 1000f;
                cooldownBrokenBase = 0.01f;
                consumeCoolant = false;
                hasPower = false;
                consumesPower = false;
                buildType = () -> new ForceBuild() {
                    @Override public void updateTile() { efficiency = 1f; buildup = 0f; broken = false; super.updateTile(); stayAlive(this); }
                    @Override public void draw() {
                        float hpFrac = block instanceof ForceProjector fp && fp.shieldHealth > 0f
                            ? Mathf.clamp(1f - buildup / fp.shieldHealth) : 1f;
                        if (broken) Draw.color(0.58f, 0.56f, 0.64f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        Draw.color(broken ? Color.valueOf("ff5a64") : CYAN, broken ? 0.55f : (0.25f + 0.35f * hpFrac + 0.15f * Mathf.absin(Time.time, 7f, 1f)));
                        Lines.stroke(1.8f);
                        Lines.poly(x, y, 6, block.size * 3.5f, Time.time * 0.8f);
                        Draw.reset();
                    }
                    @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
                    @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
                    @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
                    @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
                    @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
                    @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
    }

    private static Block makeStatusTower(String blockId, String name, String desc, boolean allies, StatusEffect def) {
        return new Block(blockId) {
            {
                baseBlock(this, name, desc, Category.effect, 2);
                update = true;
                configurable = true;
                buildType = () -> new StatusTowerBuild(blockId, allies, def);
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
    }

    private static Block makeAuraBlock(String id, String name, String desc, int sz, float range, arc.func.Cons<Unit> act) {
        return makeAuraBlock(id, name, desc, sz, range, (u, b) -> act.get(u));
    }

    private static final Seq<Unit> tmpNearbyTargets = new Seq<>();

    private static Block makeAuraBlock(String id, String name, String desc, int sz, float range, arc.func.Cons2<Unit, Building> act) {
        return new Block(id) {
            {
                baseBlock(this, name, desc, Category.effect, sz);
                update = true;
                buildType = () -> new InvincibleBuilding() {
                    float timer = 0f;
                    float flash = 0f;
                    @Override public void updateTile() {
                        super.updateTile();
                        flash = Math.max(0f, flash - Time.delta * 0.06f);
                        timer += Time.delta;
                        if (!Vars.net.client() && timer >= 6f) {
                            timer = 0f;
                            tmpNearbyTargets.clear();
                            mindustry.entities.Units.nearbyEnemies(team, x, y, range, u -> {
                                if (u != null && !u.dead() && u.within(x, y, range)) tmpNearbyTargets.add(u);
                            });
                            for (int i = 0; i < tmpNearbyTargets.size; i++) {
                                Unit u = tmpNearbyTargets.get(i);
                                if (u != null && !u.dead()) { act.get(u, this); flash = 1f; }
                            }
                            tmpNearbyTargets.clear();
                        }
                    }
                    @Override public void draw() {
                        if (flash <= 0.05f) Draw.color(0.72f, 0.74f, 0.82f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        if (flash > 0.05f) {
                            Draw.color(MAGENTA, 0.75f * flash);
                            Lines.stroke(1.5f);
                            Lines.circle(x, y, 6f + (1f - flash) * 10f);
                            Draw.reset();
                        }
                    }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
    }

    private static PowerTurret makeLaserTurret(String id, String name, String desc, int sz, float rng, float rld, float dmg, float widthVal, Color[] cols) {
        return new PowerTurret(id) {
            {
                baseBlock(this, name, desc, Category.turret, sz);
                range = rng;
                reload = rld;
                rotateSpeed = 120f;
                recoil = 0f;
                cooldownTime = 1f;
                targetAir = true;
                targetGround = true;
                hasPower = false;
                consumesPower = false;
                drawer = new DrawDefault();
                shootSound = Sounds.shootBeamPlasma;
                LaserBulletType bullet = new LaserBulletType(dmg);
                bullet.length = rng;
                bullet.width = widthVal;
                bullet.lifetime = 16f;
                bullet.collidesAir = true;
                bullet.collidesGround = true;
                bullet.colors = cols;
                shootType = bullet;
                buildType = () -> makeTurretBuild(this);
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
    }

    private static Building makeTurretBuild(PowerTurret parent) {
        return parent.new PowerTurretBuild() {
            @Override public float getAmmoFraction() { return 1f; }
            @Override public void updateTile() { efficiency = 1f; super.updateTile(); stayAlive(this); }
            @Override public void draw() {
                Draw.z(Layer.turret);
                Drawf.shadow(block.region, x - (block.size / 2f), y - (block.size / 2f), rotation - 90f);
                Draw.rect(block.region, x, y, rotation - 90f);
            }
            @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
            @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
            @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
            @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
            @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
            @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
        };
    }

    private static ItemSource makeItemSource(String id, String name, String desc, int ips) {
        return new ItemSource(id) {
            {
                baseBlock(this, name, desc, Category.distribution, 1);
                itemsPerSecond = ips;
                buildType = () -> new ItemSourceBuild() {
                    @Override public void updateTile() {
                        if (!PlayModePolicy.isAllowed(PlayModePolicy.Action.BUILD_INFINITE_SOURCES)) return;
                        super.updateTile();
                        stayAlive(this);
                    }
                    @Override public void draw() {
                        boolean allowed = PlayModePolicy.isAllowed(PlayModePolicy.Action.BUILD_INFINITE_SOURCES);
                        if (!allowed || outputItem == null) Draw.color(0.65f, 0.67f, 0.74f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        if (!allowed) {
                            Draw.color(Color.valueOf("ff3b5c"), 0.85f);
                            Fill.circle(x, y, 1.5f);
                            Draw.reset();
                        } else if (outputItem != null) {
                            Draw.color(outputItem.color, 0.92f);
                            Fill.square(x, y, 2.3f, 45f);
                            Draw.color(outputItem.color, 0.35f + 0.3f * Mathf.absin(Time.time, 6f, 1f));
                            Lines.stroke(0.9f);
                            Lines.square(x, y, 3.2f, 45f);
                            Draw.reset();
                        }
                    }
                    @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
                    @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
                    @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
                    @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
                    @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
                    @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
    }

    private static Drill makeDrill(String id, String name, String desc, int sz, int cap) {
        return new Drill(id) {
            {
                baseBlock(this, name, desc, Category.production, sz);
                tier = 99;
                drillTime = 1f;
                itemCapacity = cap;
                rotateSpeed = 24f;
                drawSpinSprite = false;
                drawRim = false;
                hasPower = false;
                consumesPower = false;
                buildType = () -> new DrillBuild() {
                    @Override public void updateTile() { efficiency = 1f; super.updateTile(); stayAlive(this); }
                    @Override public void draw() {
                        boolean full = items != null && items.total() >= block.itemCapacity;
                        boolean active = warmup > 0.05f;
                        if (!active && !full) Draw.color(0.65f, 0.67f, 0.74f);
                        Draw.rect(block.region, x, y);
                        Draw.color();
                        if (full) {
                            Draw.color(GOLD, 0.55f + 0.4f * Mathf.absin(Time.time, 5f, 1f));
                            Lines.stroke(1.6f);
                            Lines.square(x, y, block.size * Vars.tilesize * 0.44f);
                            Draw.reset();
                        } else if (active) {
                            Color oreCol = dominantItem != null ? dominantItem.color : MAGENTA;
                            Draw.color(oreCol, 0.45f + 0.35f * Mathf.clamp(warmup));
                            Lines.stroke(1.4f);
                            Lines.poly(x, y, 4, block.size * 3f, -Time.time * 6f);
                            Draw.reset();
                        }
                    }
                    @Override public void damage(float d) { if (isInvincible()) stayAlive(this); else super.damage(d); }
                    @Override public void damage(Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(s, d); }
                    @Override public void damage(Bullet b, Team s, float d) { if (isInvincible()) stayAlive(this); else super.damage(b, s, d); }
                    @Override public void kill() { if (isInvincible()) stayAlive(this); else super.kill(); }
                    @Override public void killed() { if (isInvincible()) stayAlive(this); else super.killed(); }
                    @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
                };
            }
            @Override public TextureRegion[] icons() { return new TextureRegion[]{region}; }
        };
    }

    /** Versioned build for Adjustable Overdrive (0.1x–50x). */
    public static class AdjOverdriveBuild extends InvincibleBuilding implements SavedStateInfo {
        public float mult = LegacySaveFormat.DEFAULT_OVERDRIVE;
        private float timer = 0f;

        @Override public void draw() {
            Draw.rect(block.region, x, y);
            Color col = mult < 0.99f ? CYAN : (mult > 1.01f ? (mult >= 10f ? MAGENTA : GOLD) : Color.valueOf("7c8899"));
            float speed = Math.max(0.4f, Math.min(8f, mult * 0.5f));
            Draw.color(col, 0.45f + 0.35f * Mathf.absin(Time.time, 6f, 1f));
            Lines.stroke(1.5f);
            Lines.poly(x, y, 4, 6.5f, mult < 0.99f ? -Time.time * speed : Time.time * speed);
            Draw.reset();
        }

        @Override public void updateTile() {
            super.updateTile();
            timer += Time.delta;
            if (!Vars.net.client() && timer >= 10f) {
                timer = 0f;
                if (Vars.indexer != null) {
                    Vars.indexer.eachBlock(this, 360f, b -> b.block.canOverdrive, b -> b.applyBoost(mult, 40f));
                }
            }
        }

        @Override public void buildConfiguration(Table t) {
            Table card = new Table(Tex.pane);
            card.margin(6f);
            Label lbl = card.add("Speed: " + Strings.fixed(mult, 1) + "x").color(GOLD).padBottom(4f).get();
            card.row();
            float[] presets = {0.1f, 0.5f, 1f, 3f, 5f, 10f, 25f, 50f};
            Table row = new Table();
            for (int i = 0; i < presets.length; i++) {
                float p = presets[i];
                row.button(p + "x", () -> {
                    mult = p;
                    lbl.setText("Speed: " + Strings.fixed(mult, 1) + "x");
                }).size(54f, 32f).pad(2f);
                if (i == 3) row.row();
            }
            card.add(row);
            t.add(card);
        }

        @Override public String missingContentId() { return null; }
        @Override public String savedStateSummary() { return "mult=" + Strings.fixed(mult, 2); }
        @Override public byte version() { return LegacySaveFormat.CURRENT_BUILDING_REVISION; }

        @Override public void write(Writes write) {
            super.write(write);
            write.f(LegacySaveFormat.clampOverdrive(mult));
        }

        @Override public void read(Reads read, byte revision) {
            super.read(read, revision);
            if (revision >= 1) {
                mult = LegacySaveFormat.clampOverdrive(read.f());
            } else {
                LegacySaveFormat.Mode mode = LegacySaveFormat.requireLegacyMode("adj-overdrive");
                mult = mode == LegacySaveFormat.Mode.V4_EMPTY
                    ? LegacySaveFormat.DEFAULT_OVERDRIVE
                    : LegacySaveFormat.clampOverdrive(read.f());
            }
        }
    }

    /** Versioned build for Team Changer Pad. */
    public static class TeamChangerBuild extends InvincibleBuilding implements SavedStateInfo {
        public Team target = Team.sharded;
        private float timer = 0f;
        private float flash = 0f;

        @Override public void draw() {
            Draw.rect(block.region, x, y);
            Color col = target != null ? target.color : CYAN;
            Draw.color(col, flash > 0.05f ? 0.95f : 0.65f);
            Lines.stroke(1.6f);
            Lines.circle(x, y, 5.5f + flash * 4f);
            Draw.reset();
        }

        @Override public void updateTile() {
            super.updateTile();
            flash = Math.max(0f, flash - Time.delta * 0.06f);
            timer += Time.delta;
            if (!Vars.net.client() && timer >= 15f) {
                timer = 0f;
                tmpNearbyTargets.clear();
                mindustry.entities.Units.nearby(null, x, y, 56f, u -> {
                    if (u != null && !u.dead() && u.team() != target && u.within(x, y, 56f)) tmpNearbyTargets.add(u);
                });
                for (int i = 0; i < tmpNearbyTargets.size; i++) {
                    Unit u = tmpNearbyTargets.get(i);
                    if (!BossEncounterController.interceptInstantCheat(u, "Team Changer Pad", target)) {
                        u.team(target);
                        flash = 1f;
                    }
                }
                tmpNearbyTargets.clear();
            }
        }

        @Override public void buildConfiguration(Table t) {
            Table row = new Table(Tex.pane);
            row.margin(4f);
            Team[] ts = {Team.sharded, Team.crux, Team.malis, Team.green, Team.blue, Team.derelict};
            for (Team tm : ts) {
                TextButton b = row.button(tm.name, Styles.togglet, () -> target = tm).size(66f, 32f).pad(2f).get();
                b.update(() -> b.setChecked(target == tm));
            }
            t.add(row);
        }

        @Override public String missingContentId() { return null; }
        @Override public String savedStateSummary() { return "target=" + (target != null ? target.id : Team.sharded.id); }
        @Override public byte version() { return LegacySaveFormat.CURRENT_BUILDING_REVISION; }

        @Override public void write(Writes write) {
            super.write(write);
            write.b((target != null ? target : Team.sharded).id);
        }

        @Override public void read(Reads read, byte revision) {
            super.read(read, revision);
            if (revision >= 1) {
                target = LegacySaveFormat.safeTeam(read.b() & 0xFF, Team.sharded);
            } else {
                LegacySaveFormat.Mode mode = LegacySaveFormat.requireLegacyMode("team-changer");
                target = mode == LegacySaveFormat.Mode.V4_EMPTY
                    ? Team.sharded
                    : LegacySaveFormat.safeTeam(read.b() & 0xFF, Team.sharded);
            }
        }
    }

    /** Versioned build for Chrono Global Unloader (preserves missing mod item IDs without substitution). */
    public static class ChronoUnloaderBuild extends InvincibleBuilding implements SavedStateInfo {
        public Item selected = null;
        public String missingItemName = null;

        @Override public void updateTile() {
            super.updateTile();
            if (!PlayModePolicy.isAllowed(PlayModePolicy.Action.BUILD_INFINITE_SOURCES)) return;
            CoreBlock.CoreBuild core = team.core();
            if (selected != null && core != null && core.items.get(selected) > 0) {
                if (items.get(selected) < block.itemCapacity) {
                    core.items.remove(selected, 1);
                    items.add(selected, 1);
                }
                dump(selected);
            }
        }

        @Override public void buildConfiguration(Table t) {
            if (missingItemName != null) {
                t.add("[scarlet]Missing item: " + missingItemName + " (preserved)[]").padBottom(4f).row();
            }
            ItemSelection.buildTable(chronoUnloader, t, Vars.content.items(), () -> selected, i -> {
                selected = i;
                missingItemName = null;
            });
        }

        @Override public void draw() {
            boolean allowed = PlayModePolicy.isAllowed(PlayModePolicy.Action.BUILD_INFINITE_SOURCES);
            if (!allowed || selected == null) Draw.color(0.65f, 0.67f, 0.74f);
            Draw.rect(block.region, x, y);
            Draw.color();
            if (!allowed) {
                Draw.color(Color.valueOf("ff3b5c"), 0.85f);
                Fill.circle(x, y, 1.4f);
                Draw.reset();
            } else if (selected != null) {
                Draw.color(selected.color, 0.92f);
                Fill.square(x, y, 2.2f);
                Draw.color(selected.color, 0.35f + 0.3f * Mathf.absin(Time.time, 6f, 1f));
                Lines.stroke(0.9f);
                Lines.square(x, y, 3.2f);
                Draw.reset();
            }
        }

        @Override public String missingContentId() { return missingItemName; }
        @Override public String savedStateSummary() {
            return "item=" + (missingItemName != null ? "MISSING:" + missingItemName : (selected != null ? selected.name : ""));
        }
        @Override public byte version() { return LegacySaveFormat.CURRENT_BUILDING_REVISION; }

        @Override public void write(Writes write) {
            super.write(write);
            write.str(missingItemName != null ? missingItemName : (selected != null ? selected.name : ""));
        }

        @Override public void read(Reads read, byte revision) {
            super.read(read, revision);
            if (revision == 0 && LegacySaveFormat.requireLegacyMode("chrono-unloader") == LegacySaveFormat.Mode.V4_EMPTY) {
                selected = null;
                missingItemName = null;
                return;
            }
            String nm = LegacySaveFormat.readBoundedUtf(read, "chrono-unloader.selected");
            if (nm.isEmpty()) {
                selected = null;
                missingItemName = null;
            } else {
                Item resolved = Vars.content.item(nm);
                selected = resolved;
                missingItemName = resolved == null ? nm : null;
            }
        }
    }

    /** Versioned build for Chrono Item Transmuter (preserves missing mod item IDs without substitution). */
    public static class ItemConverterBuild extends InvincibleBuilding implements SavedStateInfo {
        public Item out = null;
        public String missingOutName = null;

        @Override public void updateTile() {
            super.updateTile();
            if (!PlayModePolicy.isAllowed(PlayModePolicy.Action.BUILD_INFINITE_SOURCES)) return;
            if (out != null) {
                items.set(out, block.itemCapacity);
                for (int i = 0; i < 8; i++) dump(out);
            }
        }

        @Override public void buildConfiguration(Table t) {
            if (missingOutName != null) {
                t.add("[scarlet]Missing item: " + missingOutName + " (preserved)[]").padBottom(4f).row();
            }
            ItemSelection.buildTable(itemConverter, t, Vars.content.items(), () -> out, i -> {
                out = i;
                missingOutName = null;
            });
        }

        @Override public void draw() {
            boolean allowed = PlayModePolicy.isAllowed(PlayModePolicy.Action.BUILD_INFINITE_SOURCES);
            if (!allowed || out == null) Draw.color(0.65f, 0.67f, 0.74f);
            Draw.rect(block.region, x, y);
            Draw.color();
            if (!allowed) {
                Draw.color(Color.valueOf("ff3b5c"), 0.85f);
                Fill.circle(x, y, 1.6f);
                Draw.reset();
            } else if (out != null) {
                Draw.color(out.color, 0.92f);
                Fill.square(x, y, 3.2f, 45f);
                Draw.color(out.color, 0.35f + 0.3f * Mathf.absin(Time.time, 6f, 1f));
                Lines.stroke(1.1f);
                Lines.square(x, y, 4.6f, 45f);
                Draw.reset();
            }
        }

        @Override public String missingContentId() { return missingOutName; }
        @Override public String savedStateSummary() {
            return "item=" + (missingOutName != null ? "MISSING:" + missingOutName : (out != null ? out.name : ""));
        }
        @Override public byte version() { return LegacySaveFormat.CURRENT_BUILDING_REVISION; }

        @Override public void write(Writes write) {
            super.write(write);
            write.str(missingOutName != null ? missingOutName : (out != null ? out.name : ""));
        }

        @Override public void read(Reads read, byte revision) {
            super.read(read, revision);
            if (revision == 0 && LegacySaveFormat.requireLegacyMode("item-converter") == LegacySaveFormat.Mode.V4_EMPTY) {
                out = null;
                missingOutName = null;
                return;
            }
            String nm = LegacySaveFormat.readBoundedUtf(read, "item-converter.out");
            if (nm.isEmpty()) {
                out = null;
                missingOutName = null;
            } else {
                Item resolved = Vars.content.item(nm);
                out = resolved;
                missingOutName = resolved == null ? nm : null;
            }
        }
    }

    /** Versioned build for Allied/Enemy Status Towers (preserves missing mod status IDs without substitution). */
    public static class StatusTowerBuild extends InvincibleBuilding implements SavedStateInfo {
        private final String blockId;
        private final boolean allies;
        private final StatusEffect defaultEffect;
        public StatusEffect effect;
        public String missingEffectName = null;
        private float timer = 0f;
        private float flash = 0f;

        public StatusTowerBuild(String blockId, boolean allies, StatusEffect defaultEffect) {
            this.blockId = blockId;
            this.allies = allies;
            this.defaultEffect = defaultEffect;
            this.effect = defaultEffect;
        }

        @Override public void updateTile() {
            super.updateTile();
            flash = Math.max(0f, flash - Time.delta * 0.05f);
            timer += Time.delta;
            if (!Vars.net.client() && timer >= 20f && effect != null) {
                timer = 0f;
                Groups.unit.each(u -> {
                    if (u == null || u.dead() || !u.within(x, y, 360f)) return;
                    if ((allies && u.team() == team) || (!allies && u.team() != team)) {
                        u.apply(effect, 120f);
                        flash = 1f;
                    }
                });
            }
        }

        @Override public void draw() {
            if (effect == null) Draw.color(0.65f, 0.67f, 0.74f);
            Draw.rect(block.region, x, y);
            Draw.color();
            if (effect != null) {
                Color col = effect.color != null ? effect.color : (allies ? CYAN : MAGENTA);
                Draw.color(col, flash > 0.05f ? 0.85f * flash : 0.40f);
                Lines.stroke(1.5f);
                Lines.circle(x, y, 5.5f + (flash > 0.05f ? (1f - flash) * 8f : Mathf.absin(Time.time, 8f, 1.2f)));
                Draw.reset();
            }
        }

        @Override public void buildConfiguration(Table t) {
            if (missingEffectName != null) {
                t.add("[scarlet]Missing status: " + missingEffectName + " (preserved)[]").padBottom(4f).row();
            }
            Table pane = new Table(Tex.pane);
            pane.margin(4f);
            int i = 0;
            for (StatusEffect s : Vars.content.statusEffects()) {
                if (s == StatusEffects.none) continue;
                TextButton b = pane.button(s.localizedName, Styles.togglet, () -> {
                    effect = s;
                    missingEffectName = null;
                }).size(116f, 30f).pad(1f).get();
                b.update(() -> b.setChecked(effect == s));
                if (++i % 3 == 0) pane.row();
            }
            ScrollPane sp = new ScrollPane(pane);
            t.add(sp).size(370f, 180f);
        }

        @Override public String missingContentId() { return missingEffectName; }
        @Override public String savedStateSummary() {
            return "effect=" + (missingEffectName != null ? "MISSING:" + missingEffectName : (effect != null ? effect.name : ""));
        }
        @Override public byte version() { return LegacySaveFormat.CURRENT_BUILDING_REVISION; }

        @Override public void write(Writes write) {
            super.write(write);
            write.str(missingEffectName != null ? missingEffectName : (effect != null ? effect.name : ""));
        }

        @Override public void read(Reads read, byte revision) {
            super.read(read, revision);
            if (revision == 0 && LegacySaveFormat.requireLegacyMode(blockId) == LegacySaveFormat.Mode.V4_EMPTY) {
                effect = defaultEffect;
                missingEffectName = null;
                return;
            }
            String nm = LegacySaveFormat.readBoundedUtf(read, blockId + ".effect");
            if (nm.isEmpty()) {
                effect = defaultEffect;
                missingEffectName = null;
            } else {
                StatusEffect resolved = Vars.content.statusEffect(nm);
                effect = resolved;
                missingEffectName = resolved == null ? nm : null;
            }
        }
    }

    /** Shared interactive unit portal spawner (used by Unit Portal and Enemy Wave Tester Pad). */
    public static class UnitPortalBuild extends InvincibleBuilding implements SavedStateInfo {
        private final boolean enemyPreset;
        public Team spawnTeam = null;
        public int spawnCount = 1;

        public UnitPortalBuild(boolean enemyPreset) {
            this.enemyPreset = enemyPreset;
        }

        public Team explicitSpawnTeam() {
            return spawnTeam;
        }

        public Team effectiveSpawnTeam() {
            return spawnTeam != null ? spawnTeam : (enemyPreset ? Team.crux : team);
        }

        public int spawnCount() {
            return spawnCount;
        }

        @Override public String missingContentId() { return null; }
        @Override public String savedStateSummary() {
            return "explicitTeam=" + (spawnTeam != null ? spawnTeam.id : "default")
                + ",effectiveTeam=" + effectiveSpawnTeam().id
                + ",count=" + spawnCount;
        }

        @Override
        public void draw() {
            Draw.rect(block.region, x, y);
            Draw.color(enemyPreset ? Color.valueOf("ff5a64") : CYAN, 0.45f);
            Lines.stroke(1.6f);
            Lines.circle(x, y, block.size * 3f + Mathf.absin(Time.time, 5f, 1.5f));
            Draw.color(MAGENTA, 0.4f);
            Lines.poly(x, y, 6, block.size * 2.3f, -Time.time * 3f);
            Draw.reset();
        }

        @Override
        public void buildConfiguration(Table table) {
            if (Vars.net.client()) { table.add("[scarlet]Host/SP only[]").pad(6f); return; }
            if (!PlayModePolicy.isAllowed(PlayModePolicy.Action.FREE_PORTALS)) {
                table.add("[gold]Disabled in " + PlayModePolicy.currentMode().title + " mode.[]").pad(6f);
                return;
            }

            Table card = new Table(Tex.pane);
            card.margin(6f);
            card.defaults().pad(2f);

            Table teamRow = new Table();
            Team[] teams = {team, Team.crux, Team.malis, Team.green, Team.blue};
            String[] names = {"Ally", "Crux", "Malis", "Green", "Blue"};
            for (int i = 0; i < teams.length; i++) {
                final Team t = teams[i];
                TextButton btn = teamRow.button(names[i], Styles.togglet, () -> spawnTeam = t).size(56f, 32f).pad(1f).get();
                btn.update(() -> btn.setChecked(effectiveSpawnTeam() == t));
            }
            card.add(teamRow).row();

            Table qtyRow = new Table();
            for (int q : new int[]{1, 3, 5, 10}) {
                final int fq = q;
                TextButton btn = qtyRow.button("x" + q, Styles.togglet, () -> spawnCount = fq).size(54f, 30f).pad(1f).get();
                btn.update(() -> btn.setChecked(spawnCount == fq));
            }
            card.add(qtyRow).row();

            Table quick = new Table();
            UnitType[] favs = enemyPreset
                ? new UnitType[]{HackusatedUnits.dpsDummy, UnitTypes.reign, UnitTypes.corvus, UnitTypes.toxopid, UnitTypes.eclipse}
                : new UnitType[]{HackusatedUnits.omegaPrime, HackusatedUnits.hyperionSovereign, HackusatedUnits.voidReaper, HackusatedUnits.aegisGuardian, HackusatedUnits.singularityTitan};
            for (UnitType ut : favs) {
                quick.button(b -> b.image(ut.uiIcon).size(26f), Styles.clearNonei, () -> spawnUnits(ut))
                    .size(38f).tooltip("Spawn " + ut.localizedName);
            }
            card.add(quick).row();
            card.button("Pick Any Unit...", Icon.units, this::openUnitPicker).size(220f, 40f).row();
            card.button("Army Designer...", Icon.settings, () -> new ArmyDesignerDialog(x, y, effectiveSpawnTeam()).show()).size(220f, 40f).row();
            table.add(card);
        }

        private void openUnitPicker() {
            BaseDialog d = new BaseDialog("Unit Portal Spawner");
            d.addCloseButton();
            float width = UiHelper.dialogWidth();
            final String[] query = {""};
            Table grid = new Table();
            Table searchRow = new Table();
            searchRow.image(Icon.zoom).padRight(6f).color(Pal.accent);
            searchRow.field("", val -> {
                query[0] = val == null ? "" : val.trim().toLowerCase();
                rebuildUnitGrid(grid, query[0], d);
            }).growX().get().setMessageText("Search units (incl. custom OP ships)...");
            d.cont.add(searchRow).width(width).padBottom(8f).row();
            d.cont.pane(grid).width(width).growY().row();
            rebuildUnitGrid(grid, "", d);
            d.show();
        }

        private void rebuildUnitGrid(Table grid, String query, BaseDialog dialog) {
            grid.clear();
            int cols = Vars.mobile ? 2 : 3;
            float bw = Math.max(150f, (UiHelper.dialogWidth() - 40f) / cols);
            grid.defaults().size(bw, 56f).pad(3f);
            int count = 0;
            for (UnitType type : Vars.content.units()) {
                if (type == null || type == UnitTypes.block || type.internal) continue;
                if (!query.isEmpty() && !type.localizedName.toLowerCase().contains(query) && !type.name.toLowerCase().contains(query)) continue;
                grid.button(b -> {
                    b.left();
                    b.image(type.uiIcon).size(28f).padRight(8f);
                    b.add(type.localizedName).ellipsis(true).growX().left();
                }, () -> { spawnUnits(type); dialog.hide(); });
                if (++count % cols == 0) grid.row();
            }
        }

        private void spawnUnits(UnitType type) {
            if (Vars.net.client() || !Vars.state.isGame()) return;
            if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.FREE_PORTALS)) return;
            Team target = effectiveSpawnTeam();
            for (int i = 0; i < spawnCount; i++) type.spawn(target, x + Mathf.range(8f), y + Mathf.range(8f));
            UiHelper.toastOk("Spawned " + spawnCount + "x " + type.localizedName + " (" + target.name + ")");
        }

        @Override public byte version() {
            return LegacySaveFormat.CURRENT_BUILDING_REVISION;
        }

        @Override public void write(Writes write) {
            super.write(write);
            write.bool(spawnTeam != null);
            write.b(spawnTeam != null ? spawnTeam.id : 0);
            write.i(LegacySaveFormat.clampSpawnCount(spawnCount));
        }

        @Override public void read(Reads read, byte revision) {
            super.read(read, revision);
            if (revision >= 1) {
                boolean hasExplicit = read.bool();
                int rawTeam = read.b() & 0xFF;
                spawnTeam = hasExplicit ? LegacySaveFormat.safeTeam(rawTeam, enemyPreset ? Team.crux : team) : null;
                spawnCount = LegacySaveFormat.clampSpawnCount(read.i());
            } else {
                LegacySaveFormat.Mode mode = LegacySaveFormat.requireLegacyMode(enemyPreset ? "wave-spawner-pad" : "hackusated-spawner");
                if (mode == LegacySaveFormat.Mode.V4_EMPTY) {
                    spawnTeam = null;
                    spawnCount = LegacySaveFormat.DEFAULT_SPAWN_COUNT;
                } else {
                    int rawTeam = read.b() & 0xFF;
                    spawnTeam = LegacySaveFormat.safeTeam(rawTeam, enemyPreset ? Team.crux : team);
                    spawnCount = LegacySaveFormat.clampSpawnCount(read.i());
                }
            }
        }
    }
}
