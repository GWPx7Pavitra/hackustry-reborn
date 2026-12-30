package hackustry.content;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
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
import mindustry.world.blocks.defense.*;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.blocks.distribution.*;
import mindustry.world.blocks.production.*;
import mindustry.world.blocks.sandbox.*;
import mindustry.world.blocks.storage.*;
import mindustry.world.draw.*;
import mindustry.world.meta.*;

/** Full suite of Hackusated cheat blocks (v2.0.0) with Nano Banana sprites and per-block visibility. */
public final class HackusatedBlocks {
    public static final String VIS_PREFIX = "hackustry-reborn.block.";

    public static final class BlockEntry {
        public final String id;
        public final String title;
        public final String categoryLabel;
        public final String tagline;
        public final Block block;

        BlockEntry(String id, String title, String categoryLabel, String tagline, Block block) {
            this.id = id;
            this.title = title;
            this.categoryLabel = categoryLabel;
            this.tagline = tagline;
            this.block = block;
        }
    }

    public static CoreBlock hackusatedCore;
    public static Block hackusatedMender;
    public static Block hackusatedOverdrive;
    public static Block hackusatedDome;
    public static Block hackusatedTurret;
    public static Block hackusatedDrill;
    public static Block hackusatedSource;
    public static Block hackusatedSpawner;
    public static Block hackusatedConveyor;
    public static Block hackusatedWall;
    public static Block hackusatedWallLarge;

    private static final Seq<BlockEntry> entries = new Seq<>();

    public static volatile boolean omegaCoreAutoRefill = true;
    public static volatile boolean omegaCoreAuraHeal = true;
    private static volatile boolean masterVisible = true;

    private HackusatedBlocks() {}

    public static Seq<BlockEntry> allEntries() {
        return entries;
    }

    public static boolean isBlockEnabled(String id) {
        return Core.settings.getBool(VIS_PREFIX + id, true);
    }

    public static void setBlockEnabled(String id, boolean enabled) {
        Core.settings.put(VIS_PREFIX + id, enabled);
        applyVisibility();
    }

    public static void setMasterVisible(boolean visible) {
        masterVisible = visible;
        applyVisibility();
    }

    public static void applyVisibility() {
        for (BlockEntry entry : entries) {
            boolean show = masterVisible && isBlockEnabled(entry.id);
            entry.block.inEditor = show;
            entry.block.buildVisibility = show ? BuildVisibility.shown : BuildVisibility.hidden;
        }
    }

    public static void setAllBlocksEnabled(boolean enabled) {
        for (BlockEntry entry : entries) {
            Core.settings.put(VIS_PREFIX + entry.id, enabled);
        }
        applyVisibility();
    }

    public static void load() {
        entries.clear();

        // 1. Flagship 4x4 Omega Core
        hackusatedCore = new CoreBlock("hackusated-core") {{
            localizedName = "Omega Core";
            description = "Placeable anywhere 4x4 cheat core: 1M item capacity, +1000 unit cap, invincible, optional auto-refill & aura heal.";
            category = Category.effect;
            requirements = ItemStack.empty;
            buildCostMultiplier = 0f;
            alwaysUnlocked = true;
            buildVisibility = BuildVisibility.shown;
            inEditor = true;
            size = 4;
            health = Integer.MAX_VALUE / 4;
            itemCapacity = 1_000_000;
            unitCapModifier = 1000;
            unitType = UnitTypes.gamma;
            requiresCoreZone = false;
            isFirstTier = false;
            update = true;

            buildType = OmegaCoreBuild::new;
        }
            @Override
            public boolean canPlaceOn(Tile tile, Team team, int rotation) {
                return tile != null;
            }

            @Override
            public TextureRegion[] icons() {
                return new TextureRegion[]{region};
            }
        };

        // 2. Quantum Mender (2x2)
        hackusatedMender = new MendProjector("hackusated-mender") {{
            localizedName = "Quantum Mender";
            description = "Full-heal 100% repair pulse across 40 tiles, 4x/sec, zero power cost, invincible.";
            category = Category.effect;
            requirements = ItemStack.empty;
            buildCostMultiplier = 0f;
            alwaysUnlocked = true;
            buildVisibility = BuildVisibility.shown;
            inEditor = true;
            size = 2;
            health = Integer.MAX_VALUE / 4;
            range = 320f;
            healPercent = 100f;
            reload = 15f;
            useTime = 1f;
            hasPower = false;
            consumesPower = false;

            buildType = QuantumMenderBuild::new;
        }
            @Override
            public TextureRegion[] icons() {
                return new TextureRegion[]{region};
            }
        };

        // 3. Hyper Overdrive (2x2)
        hackusatedOverdrive = new OverdriveProjector("hackusated-overdrive") {{
            localizedName = "Hyper Overdrive";
            description = "1000% speed boost across 45 tiles with no phase or power needed. Invincible.";
            category = Category.effect;
            requirements = ItemStack.empty;
            buildCostMultiplier = 0f;
            alwaysUnlocked = true;
            buildVisibility = BuildVisibility.shown;
            inEditor = true;
            size = 2;
            health = Integer.MAX_VALUE / 4;
            range = 360f;
            speedBoost = 10f;
            hasBoost = false;
            reload = 15f;
            hasPower = false;
            consumesPower = false;

            buildType = HyperOverdriveBuild::new;
        }
            @Override
            public TextureRegion[] icons() {
                return new TextureRegion[]{region};
            }
        };

        // 4. Aegis Force Dome (3x3)
        hackusatedDome = new ForceProjector("hackusated-dome") {{
            localizedName = "Aegis Force Dome";
            description = "Massive 35-tile near-infinite octagonal shield dome. Zero power or coolant required.";
            category = Category.effect;
            requirements = ItemStack.empty;
            buildCostMultiplier = 0f;
            alwaysUnlocked = true;
            buildVisibility = BuildVisibility.shown;
            inEditor = true;
            size = 3;
            health = Integer.MAX_VALUE / 4;
            radius = 280f;
            sides = 8;
            shieldHealth = 1_000_000_000f;
            cooldownNormal = 1000f;
            cooldownLiquid = 1000f;
            cooldownBrokenBase = 0.01f;
            consumeCoolant = false;
            hasPower = false;
            consumesPower = false;

            buildType = AegisDomeBuild::new;
        }
            @Override
            public TextureRegion[] icons() {
                return new TextureRegion[]{region};
            }
        };

        // 5. Oblivion Turret (3x3)
        hackusatedTurret = new PowerTurret("hackusated-turret") {{
            localizedName = "Oblivion Turret";
            description = "Zero-cost twin-rail orbital laser turret. 1M damage piercing beams across 80 tiles (air + ground).";
            category = Category.turret;
            requirements = ItemStack.empty;
            buildCostMultiplier = 0f;
            alwaysUnlocked = true;
            buildVisibility = BuildVisibility.shown;
            inEditor = true;
            size = 3;
            health = Integer.MAX_VALUE / 4;
            range = 640f;
            reload = 6f;
            rotateSpeed = 120f;
            recoil = 0f;
            cooldownTime = 1f;
            targetAir = true;
            targetGround = true;
            hasPower = false;
            consumesPower = false;
            drawer = new DrawDefault();
            shootSound = Sounds.shootBeamPlasma;
            shootType = new LaserBulletType(1_000_000f) {{
                length = 640f;
                width = 22f;
                lifetime = 16f;
                collidesAir = true;
                collidesGround = true;
                colors = new Color[]{
                    Color.valueOf("ff4fd866"),
                    Color.valueOf("3df5e6"),
                    Color.white
                };
            }};

            buildType = OblivionTurretBuild::new;
        }
            @Override
            public TextureRegion[] icons() {
                return new TextureRegion[]{region};
            }
        };

        // 6. Quantum Drill (2x2)
        hackusatedDrill = new Drill("hackusated-drill") {{
            localizedName = "Quantum Drill";
            description = "Mines every ore tier instantly with zero power or coolant. Invincible.";
            category = Category.production;
            requirements = ItemStack.empty;
            buildCostMultiplier = 0f;
            alwaysUnlocked = true;
            buildVisibility = BuildVisibility.shown;
            inEditor = true;
            size = 2;
            health = Integer.MAX_VALUE / 4;
            tier = 99;
            drillTime = 1f;
            itemCapacity = 500;
            rotateSpeed = 24f;
            drawSpinSprite = false;
            drawRim = false;
            hasPower = false;
            consumesPower = false;

            buildType = QuantumDrillBuild::new;
        }
            @Override
            public TextureRegion[] icons() {
                return new TextureRegion[]{region};
            }
        };

        // 7. Omni Source (1x1)
        hackusatedSource = new ItemSource("hackusated-source") {{
            localizedName = "Omni Source";
            description = "Configurable infinite item source outputting 10,000 items/sec. Invincible.";
            category = Category.distribution;
            requirements = ItemStack.empty;
            buildCostMultiplier = 0f;
            alwaysUnlocked = true;
            buildVisibility = BuildVisibility.shown;
            inEditor = true;
            size = 1;
            health = Integer.MAX_VALUE / 4;
            itemsPerSecond = 10000;

            buildType = OmniSourceBuild::new;
        }
            @Override
            public TextureRegion[] icons() {
                return new TextureRegion[]{region};
            }
        };

        // 8. Unit Portal (3x3 interactive spawner)
        hackusatedSpawner = new Block("hackusated-spawner") {{
            localizedName = "Unit Portal";
            description = "Tap/click to instantly spawn any unit for any team (ally or enemy) with zero cost.";
            category = Category.units;
            requirements = ItemStack.empty;
            buildCostMultiplier = 0f;
            alwaysUnlocked = true;
            buildVisibility = BuildVisibility.shown;
            inEditor = true;
            size = 3;
            health = Integer.MAX_VALUE / 4;
            update = true;
            solid = false;
            configurable = true;
            destructible = true;

            buildType = UnitPortalBuild::new;
        }
            @Override
            public TextureRegion[] icons() {
                return new TextureRegion[]{region};
            }
        };

        // 9. Hackusated Conveyor (1x1)
        hackusatedConveyor = new Conveyor("hackusated-conveyor") {{
            localizedName = "Hackusated Conveyor";
            description = "Ultra-fast invincible conveyor and unit railgun.";
            category = Category.distribution;
            requirements = ItemStack.empty;
            buildCostMultiplier = 0f;
            alwaysUnlocked = true;
            buildVisibility = BuildVisibility.shown;
            inEditor = true;
            health = 1_000_000;
            speed = 1.25f;
            displayedSpeed = 9999f;
            pushUnits = true;
            solid = false;

            buildType = HackusatedConveyorBuild::new;
        }};

        // 10. Hackusated Wall (1x1)
        hackusatedWall = new Wall("hackusated-wall") {{
            localizedName = "Hackusated Wall";
            description = "Indestructible 1x1 defense wall. Can still be intentionally deconstructed or erased.";
            category = Category.defense;
            requirements = ItemStack.empty;
            buildCostMultiplier = 0f;
            alwaysUnlocked = true;
            buildVisibility = BuildVisibility.shown;
            inEditor = true;
            size = 1;
            health = Integer.MAX_VALUE / 4;
            update = true;
            absorbLasers = true;

            buildType = HackusatedWallBuild::new;
        }};

        // 11. Large Hackusated Wall (2x2)
        hackusatedWallLarge = new Wall("hackusated-wall-large") {{
            localizedName = "Large Hackusated Wall";
            description = "Indestructible 2x2 fortress wall. Can still be intentionally deconstructed or erased.";
            category = Category.defense;
            requirements = ItemStack.empty;
            buildCostMultiplier = 0f;
            alwaysUnlocked = true;
            buildVisibility = BuildVisibility.shown;
            inEditor = true;
            size = 2;
            health = Integer.MAX_VALUE / 4;
            update = true;
            absorbLasers = true;

            buildType = HackusatedLargeWallBuild::new;
        }};

        entries.add(new BlockEntry("hackusated-core", "Omega Core", "Core", "4x4 place-anywhere core: 1M cap, +1000 unit cap, auto-refill & aura heal", hackusatedCore));
        entries.add(new BlockEntry("hackusated-mender", "Quantum Mender", "Support", "2x2 instant 100% heal beacon across 40 tiles (no power)", hackusatedMender));
        entries.add(new BlockEntry("hackusated-overdrive", "Hyper Overdrive", "Support", "2x2 1000% overdrive amplifier across 45 tiles (no phase/power)", hackusatedOverdrive));
        entries.add(new BlockEntry("hackusated-dome", "Aegis Force Dome", "Defense", "3x3 1B HP force shield dome across 35 tiles (instant recharge)", hackusatedDome));
        entries.add(new BlockEntry("hackusated-turret", "Oblivion Turret", "Turret", "3x3 1M DPS piercing cyan-magenta orbital laser turret", hackusatedTurret));
        entries.add(new BlockEntry("hackusated-drill", "Quantum Drill", "Production", "2x2 instant tier-99 universal drill (no power/coolant)", hackusatedDrill));
        entries.add(new BlockEntry("hackusated-source", "Omni Source", "Logistics", "1x1 infinite configurable item source (10k items/sec)", hackusatedSource));
        entries.add(new BlockEntry("hackusated-spawner", "Unit Portal", "Spawner", "3x3 click-to-spawn portal for any unit & any team", hackusatedSpawner));
        entries.add(new BlockEntry("hackusated-conveyor", "Hackusated Conveyor", "Logistics", "1x1 ultra-fast invincible conveyor & unit railgun", hackusatedConveyor));
        entries.add(new BlockEntry("hackusated-wall", "Hackusated Wall", "Defense", "1x1 indestructible bullet-absorbing armor wall", hackusatedWall));
        entries.add(new BlockEntry("hackusated-wall-large", "Large Hackusated Wall", "Defense", "2x2 indestructible fortress bulkhead wall", hackusatedWallLarge));
    }

    private static void stayAlive(Building b) {
        b.dead = false;
        b.health = b.maxHealth;
    }

    private static boolean allowRemove(Building b) {
        return Groups.isClearing || Vars.state.isMenu() || b.tile == null || b.tile.block() != b.block;
    }

    // --- 1. Omega Core Build ---
    public static class OmegaCoreBuild extends CoreBlock.CoreBuild {
        private float passiveTimer = 0f;

        public OmegaCoreBuild() {
            hackusatedCore.super();
        }

        @Override
        public void updateTile() {
            super.updateTile();
            stayAlive(this);
            if (Vars.net.client()) return;

            passiveTimer += Time.delta;
            if (passiveTimer >= 30f) {
                passiveTimer = 0f;
                if (omegaCoreAutoRefill && items != null) {
                    for (Item item : Vars.content.items()) {
                        if (items.get(item) < storageCapacity) {
                            items.set(item, storageCapacity);
                        }
                    }
                }
                if (omegaCoreAuraHeal && Vars.indexer != null) {
                    Vars.indexer.eachBlock(this, 320f, Building::damaged, b -> b.heal(b.maxHealth()));
                }
            }
        }

        @Override
        public void draw() {
            Draw.rect(block.region, x, y);
            // Subtle breathing cyan core ring overlay
            float pulse = 0.25f + 0.15f * Mathf.absin(Time.time, 8f, 1f);
            Draw.color(Color.valueOf("3df5e6"), pulse);
            Lines.stroke(2f);
            Lines.circle(x, y, 10f + Mathf.absin(Time.time, 8f, 2f));
            Draw.reset();
        }

        @Override public void damage(float d) { stayAlive(this); }
        @Override public void damage(float d, boolean e) { stayAlive(this); }
        @Override public void damage(Team s, float d) { stayAlive(this); }
        @Override public void damage(Bullet b, Team s, float d) { stayAlive(this); }
        @Override public void damagePierce(float a) { stayAlive(this); }
        @Override public void damagePierce(float a, boolean e) { stayAlive(this); }
        @Override public void damageContinuous(float a) { stayAlive(this); }
        @Override public void damageContinuousPierce(float a) { stayAlive(this); }
        @Override public void damageArmorMult(float a, float m) { stayAlive(this); }
        @Override public void damageArmorMult(float a, float m, boolean e) { stayAlive(this); }
        @Override public void damageContinuousArmorMult(float a, float m) { stayAlive(this); }
        @Override public void kill() { stayAlive(this); }
        @Override public void killed() { stayAlive(this); }

        @Override
        public void remove() {
            if (allowRemove(this)) {
                super.remove();
                return;
            }
            stayAlive(this);
        }
    }

    // --- 2. Quantum Mender Build ---
    public static class QuantumMenderBuild extends MendProjector.MendBuild {
        public QuantumMenderBuild() {
            ((MendProjector) hackusatedMender).super();
        }

        @Override
        public void updateTile() {
            efficiency = 1f;
            super.updateTile();
            stayAlive(this);
        }

        @Override
        public void draw() {
            Draw.rect(block.region, x, y);
            float pulse = 0.2f + 0.25f * Mathf.absin(Time.time, 6f, 1f);
            Draw.color(Color.valueOf("3df5e6"), pulse);
            Lines.stroke(1.5f);
            Lines.circle(x, y, 7f + Mathf.absin(Time.time, 6f, 1.5f));
            Draw.reset();
        }

        @Override public void damage(float d) { stayAlive(this); }
        @Override public void damage(float d, boolean e) { stayAlive(this); }
        @Override public void damage(Team s, float d) { stayAlive(this); }
        @Override public void damage(Bullet b, Team s, float d) { stayAlive(this); }
        @Override public void kill() { stayAlive(this); }
        @Override public void killed() { stayAlive(this); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }

    // --- 3. Hyper Overdrive Build ---
    public static class HyperOverdriveBuild extends OverdriveProjector.OverdriveBuild {
        public HyperOverdriveBuild() {
            ((OverdriveProjector) hackusatedOverdrive).super();
        }

        @Override
        public void updateTile() {
            efficiency = 1f;
            super.updateTile();
            stayAlive(this);
        }

        @Override
        public void draw() {
            Draw.rect(block.region, x, y);
            float pulse = 0.25f + 0.25f * Mathf.absin(Time.time, 5f, 1f);
            Draw.color(Color.valueOf("ffd65c"), pulse);
            Lines.stroke(1.6f);
            Lines.poly(x, y, 4, 8f + Mathf.absin(Time.time, 5f, 1.5f), Time.time * 2f);
            Draw.reset();
        }

        @Override public void damage(float d) { stayAlive(this); }
        @Override public void damage(float d, boolean e) { stayAlive(this); }
        @Override public void damage(Team s, float d) { stayAlive(this); }
        @Override public void damage(Bullet b, Team s, float d) { stayAlive(this); }
        @Override public void kill() { stayAlive(this); }
        @Override public void killed() { stayAlive(this); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }

    // --- 4. Aegis Force Dome Build ---
    public static class AegisDomeBuild extends ForceProjector.ForceBuild {
        public AegisDomeBuild() {
            ((ForceProjector) hackusatedDome).super();
        }

        @Override
        public void updateTile() {
            efficiency = 1f;
            buildup = 0f;
            broken = false;
            super.updateTile();
            stayAlive(this);
        }

        @Override
        public void draw() {
            Draw.rect(block.region, x, y);
            float pulse = 0.25f + 0.2f * Mathf.absin(Time.time, 7f, 1f);
            Draw.color(Color.valueOf("3df5e6"), pulse);
            Lines.stroke(1.8f);
            Lines.poly(x, y, 6, 11f, Time.time * 0.8f);
            Draw.reset();
        }

        @Override public void damage(float d) { stayAlive(this); }
        @Override public void damage(float d, boolean e) { stayAlive(this); }
        @Override public void damage(Team s, float d) { stayAlive(this); }
        @Override public void damage(Bullet b, Team s, float d) { stayAlive(this); }
        @Override public void kill() { stayAlive(this); }
        @Override public void killed() { stayAlive(this); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }

    // --- 5. Oblivion Turret Build ---
    public static class OblivionTurretBuild extends PowerTurret.PowerTurretBuild {
        public OblivionTurretBuild() {
            ((PowerTurret) hackusatedTurret).super();
        }

        @Override
        public float getAmmoFraction() {
            return 1f;
        }

        @Override
        public void updateTile() {
            efficiency = 1f;
            super.updateTile();
            stayAlive(this);
        }

        @Override
        public void draw() {
            Draw.z(Layer.turret);
            Drawf.shadow(block.region, x - (block.size / 2f), y - (block.size / 2f), rotation - 90f);
            Draw.rect(block.region, x, y, rotation - 90f);
        }

        @Override public void damage(float d) { stayAlive(this); }
        @Override public void damage(float d, boolean e) { stayAlive(this); }
        @Override public void damage(Team s, float d) { stayAlive(this); }
        @Override public void damage(Bullet b, Team s, float d) { stayAlive(this); }
        @Override public void kill() { stayAlive(this); }
        @Override public void killed() { stayAlive(this); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }

    // --- 6. Quantum Drill Build ---
    public static class QuantumDrillBuild extends Drill.DrillBuild {
        public QuantumDrillBuild() {
            ((Drill) hackusatedDrill).super();
        }

        @Override
        public void updateTile() {
            efficiency = 1f;
            super.updateTile();
            stayAlive(this);
        }

        @Override
        public void draw() {
            Draw.rect(block.region, x, y);
            Draw.color(Color.valueOf("ff4fd8"), 0.35f);
            Lines.stroke(1.4f);
            Lines.poly(x, y, 4, 6f, -Time.time * 6f);
            Draw.reset();
        }

        @Override public void damage(float d) { stayAlive(this); }
        @Override public void damage(float d, boolean e) { stayAlive(this); }
        @Override public void damage(Team s, float d) { stayAlive(this); }
        @Override public void damage(Bullet b, Team s, float d) { stayAlive(this); }
        @Override public void kill() { stayAlive(this); }
        @Override public void killed() { stayAlive(this); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }

    // --- 7. Omni Source Build ---
    public static class OmniSourceBuild extends ItemSource.ItemSourceBuild {
        public OmniSourceBuild() {
            ((ItemSource) hackusatedSource).super();
        }

        @Override
        public void updateTile() {
            super.updateTile();
            stayAlive(this);
        }

        @Override
        public void draw() {
            Draw.rect(block.region, x, y);
            if (outputItem != null) {
                Draw.color(outputItem.color);
                Fill.square(x, y, 2.2f, 45f);
                Draw.color();
            }
        }

        @Override public void damage(float d) { stayAlive(this); }
        @Override public void damage(float d, boolean e) { stayAlive(this); }
        @Override public void damage(Team s, float d) { stayAlive(this); }
        @Override public void damage(Bullet b, Team s, float d) { stayAlive(this); }
        @Override public void kill() { stayAlive(this); }
        @Override public void killed() { stayAlive(this); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }

    // --- 8. Unit Portal Build ---
    public static class UnitPortalBuild extends Building {
        private Team spawnTeam = null;
        private int spawnCount = 1;

        @Override
        public void updateTile() {
            stayAlive(this);
        }

        @Override
        public void draw() {
            Draw.rect(block.region, x, y);
            Draw.color(Color.valueOf("3df5e6"), 0.45f);
            Lines.stroke(1.6f);
            Lines.circle(x, y, 9f + Mathf.absin(Time.time, 5f, 1.5f));
            Draw.color(Color.valueOf("ff4fd8"), 0.4f);
            Lines.poly(x, y, 6, 7f, -Time.time * 3f);
            Draw.reset();
        }

        @Override
        public void buildConfiguration(Table table) {
            if (Vars.net.client()) {
                table.add("[scarlet]Host/SP only[]").pad(6f);
                return;
            }
            if (spawnTeam == null) spawnTeam = team;

            Table card = new Table(Tex.pane);
            card.margin(6f);
            card.defaults().pad(2f);

            // Team row
            Table teamRow = new Table();
            Team[] teams = {team, Team.crux, Team.malis, Team.green, Team.blue};
            String[] names = {"Ally", "Crux", "Malis", "Green", "Blue"};
            for (int i = 0; i < teams.length; i++) {
                final Team t = teams[i];
                TextButton btn = teamRow.button(names[i], Styles.togglet, () -> spawnTeam = t)
                    .size(56f, 32f).pad(1f).get();
                btn.update(() -> btn.setChecked(spawnTeam == t));
            }
            card.add(teamRow).row();

            // Quantity row
            Table qtyRow = new Table();
            int[] qtys = {1, 3, 5, 10};
            for (int q : qtys) {
                final int fq = q;
                TextButton btn = qtyRow.button("x" + q, Styles.togglet, () -> spawnCount = fq)
                    .size(54f, 30f).pad(1f).get();
                btn.update(() -> btn.setChecked(spawnCount == fq));
            }
            card.add(qtyRow).row();

            // Quick favorites + full picker
            Table quick = new Table();
            UnitType[] favs = {UnitTypes.gamma, UnitTypes.dagger, UnitTypes.reign, UnitTypes.corvus, UnitTypes.eclipse};
            for (UnitType ut : favs) {
                quick.button(b -> b.image(ut.uiIcon).size(26f), Styles.clearNonei, () -> spawnUnits(ut))
                    .size(38f).tooltip("Spawn " + ut.localizedName);
            }
            card.add(quick).row();

            card.button("Pick Any Unit...", Icon.units, this::openUnitPicker).size(220f, 40f).row();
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
            }).growX().get().setMessageText("Search units...");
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
                if (!query.isEmpty()
                    && !type.localizedName.toLowerCase().contains(query)
                    && !type.name.toLowerCase().contains(query)) continue;

                grid.button(b -> {
                    b.left();
                    b.image(type.uiIcon).size(28f).padRight(8f);
                    b.add(type.localizedName).ellipsis(true).growX().left();
                }, () -> {
                    spawnUnits(type);
                    dialog.hide();
                });
                count++;
                if (count % cols == 0) grid.row();
            }
        }

        private void spawnUnits(UnitType type) {
            if (Vars.net.client() || !Vars.state.isGame()) return;
            Team target = spawnTeam != null ? spawnTeam : team;
            for (int i = 0; i < spawnCount; i++) {
                float ox = Mathf.range(8f);
                float oy = Mathf.range(8f);
                type.spawn(target, x + ox, y + oy);
            }
            UiHelper.toastOk("Spawned " + spawnCount + "x " + type.localizedName + " (" + target.name + ")");
        }

        @Override public void damage(float d) { stayAlive(this); }
        @Override public void damage(float d, boolean e) { stayAlive(this); }
        @Override public void damage(Team s, float d) { stayAlive(this); }
        @Override public void damage(Bullet b, Team s, float d) { stayAlive(this); }
        @Override public void kill() { stayAlive(this); }
        @Override public void killed() { stayAlive(this); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }

    // --- 9. Hackusated Conveyor Build ---
    public static class HackusatedConveyorBuild extends Conveyor.ConveyorBuild {
        public HackusatedConveyorBuild() {
            ((Conveyor) hackusatedConveyor).super();
        }

        @Override
        public void updateTile() {
            super.updateTile();
            stayAlive(this);
        }

        @Override public void damage(float d) {}
        @Override public void damage(float d, boolean e) {}
        @Override public void damage(Team s, float d) {}
        @Override public void damage(Bullet b, Team s, float d) {}
        @Override public void damagePierce(float a) {}
        @Override public void damagePierce(float a, boolean e) {}
        @Override public void damageContinuous(float a) {}
        @Override public void damageContinuousPierce(float a) {}
        @Override public void damageArmorMult(float a, float m) {}
        @Override public void damageArmorMult(float a, float m, boolean e) {}
        @Override public void damageContinuousArmorMult(float a, float m) {}
        @Override public void kill() { stayAlive(this); }
        @Override public void killed() { stayAlive(this); }
    }

    // --- 10. Hackusated Wall Build (1x1) ---
    public static class HackusatedWallBuild extends Wall.WallBuild {
        public HackusatedWallBuild() {
            ((Wall) hackusatedWall).super();
        }

        @Override
        public void updateTile() {
            super.updateTile();
            stayAlive(this);
        }

        @Override public boolean collision(Bullet other) { return true; }
        @Override public void damage(float d) { stayAlive(this); }
        @Override public void damage(float d, boolean e) { stayAlive(this); }
        @Override public void damage(Team s, float d) { stayAlive(this); }
        @Override public void damage(Bullet b, Team s, float d) { stayAlive(this); }
        @Override public void damagePierce(float a) { stayAlive(this); }
        @Override public void damagePierce(float a, boolean e) { stayAlive(this); }
        @Override public void damageContinuous(float a) { stayAlive(this); }
        @Override public void damageContinuousPierce(float a) { stayAlive(this); }
        @Override public void damageArmorMult(float a, float m) { stayAlive(this); }
        @Override public void damageArmorMult(float a, float m, boolean e) { stayAlive(this); }
        @Override public void damageContinuousArmorMult(float a, float m) { stayAlive(this); }
        @Override public void kill() { stayAlive(this); }
        @Override public void killed() { stayAlive(this); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }

    // --- 11. Large Hackusated Wall Build (2x2) ---
    public static class HackusatedLargeWallBuild extends Wall.WallBuild {
        public HackusatedLargeWallBuild() {
            ((Wall) hackusatedWallLarge).super();
        }

        @Override
        public void updateTile() {
            super.updateTile();
            stayAlive(this);
        }

        @Override public boolean collision(Bullet other) { return true; }
        @Override public void damage(float d) { stayAlive(this); }
        @Override public void damage(float d, boolean e) { stayAlive(this); }
        @Override public void damage(Team s, float d) { stayAlive(this); }
        @Override public void damage(Bullet b, Team s, float d) { stayAlive(this); }
        @Override public void damagePierce(float a) { stayAlive(this); }
        @Override public void damagePierce(float a, boolean e) { stayAlive(this); }
        @Override public void damageContinuous(float a) { stayAlive(this); }
        @Override public void damageContinuousPierce(float a) { stayAlive(this); }
        @Override public void damageArmorMult(float a, float m) { stayAlive(this); }
        @Override public void damageArmorMult(float a, float m, boolean e) { stayAlive(this); }
        @Override public void damageContinuousArmorMult(float a, float m) { stayAlive(this); }
        @Override public void kill() { stayAlive(this); }
        @Override public void killed() { stayAlive(this); }
        @Override public void remove() { if (allowRemove(this)) super.remove(); else stayAlive(this); }
    }
}
