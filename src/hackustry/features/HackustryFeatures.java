package hackustry.features;

import arc.*;
import arc.struct.*;
import arc.util.*;
import hackustry.content.*;
import hackustry.game.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.entities.bullet.*;
import mindustry.entities.pattern.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.ui.dialogs.*;
import mindustry.world.*;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.blocks.sandbox.*;
import mindustry.world.blocks.storage.*;
import mindustry.world.blocks.units.*;
import mindustry.world.consumers.*;

/** All Hackustry toggles with exact snapshot/restore support so disabling never requires restarting. */
public final class HackustryFeatures {
    private static final class ReconstructorSnap {
        final float constructTime;
        final Consume[] consumers;
        final Consume[] optionalConsumers;
        final Consume[] nonOptionalConsumers;
        final Consume[] updateConsumers;
        final boolean hasConsumers;
        final ConsumePower consPower;
        final boolean consumesPower;

        ReconstructorSnap(Reconstructor r) {
            this.constructTime = r.constructTime;
            this.consumers = r.consumers;
            this.optionalConsumers = r.optionalConsumers;
            this.nonOptionalConsumers = r.nonOptionalConsumers;
            this.updateConsumers = r.updateConsumers;
            this.hasConsumers = r.hasConsumers;
            this.consPower = r.consPower;
            this.consumesPower = r.consumesPower;
        }

        void restore(Reconstructor r) {
            r.constructTime = constructTime;
            r.consumers = consumers;
            r.optionalConsumers = optionalConsumers;
            r.nonOptionalConsumers = nonOptionalConsumers;
            r.updateConsumers = updateConsumers;
            r.hasConsumers = hasConsumers;
            r.consPower = consPower;
            r.consumesPower = consumesPower;
        }
    }

    private static final class TurretSnap {
        final String localizedName;
        final float range;
        final float rotateSpeed;
        final float reload;
        final float inaccuracy;
        final float velocityRnd;
        final float xRand;
        final float recoil;
        final float cooldownTime;
        final boolean targetAir;
        final boolean targetGround;
        final float firstShotDelay;
        final float shotDelay;
        final ShootPattern shoot;
        final float shootDuration; // LaserTurret
        final float bulletLength; // LaserBulletType
        final boolean bulletCollidesAir;
        final boolean bulletCollidesGround;
        final BulletType powerShootType;
        final ObjectMap<Item, Float> itemBulletLifetimes = new ObjectMap<>();

        TurretSnap(Turret t) {
            this.localizedName = t.localizedName;
            this.range = t.range;
            this.rotateSpeed = t.rotateSpeed;
            this.reload = t.reload;
            this.inaccuracy = t.inaccuracy;
            this.velocityRnd = t.velocityRnd;
            this.xRand = t.xRand;
            this.recoil = t.recoil;
            this.cooldownTime = t.cooldownTime;
            this.targetAir = t.targetAir;
            this.targetGround = t.targetGround;
            this.shoot = t.shoot;
            this.firstShotDelay = t.shoot != null ? t.shoot.firstShotDelay : 0f;
            this.shotDelay = t.shoot != null ? t.shoot.shotDelay : 0f;
            this.shootDuration = t instanceof LaserTurret lt ? lt.shootDuration : 0f;

            BulletType bt = null;
            if (t instanceof PowerTurret pt && pt.shootType != null) {
                bt = pt.shootType;
            }
            this.powerShootType = bt;
            this.bulletCollidesAir = bt != null && bt.collidesAir;
            this.bulletCollidesGround = bt != null && bt.collidesGround;
            this.bulletLength = bt instanceof LaserBulletType lb ? lb.length : -1f;

            if (t instanceof ItemTurret it && it.ammoTypes != null) {
                for (ObjectMap.Entry<Item, BulletType> e : it.ammoTypes) {
                    if (e.value != null) {
                        itemBulletLifetimes.put(e.key, e.value.lifetime);
                    }
                }
            }
        }

        void restore(Turret t) {
            t.localizedName = localizedName;
            t.range = range;
            t.rotateSpeed = rotateSpeed;
            t.reload = reload;
            t.inaccuracy = inaccuracy;
            t.velocityRnd = velocityRnd;
            t.xRand = xRand;
            t.recoil = recoil;
            t.cooldownTime = cooldownTime;
            t.targetAir = targetAir;
            t.targetGround = targetGround;
            if (shoot != null) {
                shoot.firstShotDelay = firstShotDelay;
                shoot.shotDelay = shotDelay;
            }
            if (t instanceof LaserTurret lt) {
                lt.shootDuration = shootDuration;
            }
            if (powerShootType != null) {
                powerShootType.collidesAir = bulletCollidesAir;
                powerShootType.collidesGround = bulletCollidesGround;
                if (powerShootType instanceof LaserBulletType lb && bulletLength >= 0f) {
                    lb.length = bulletLength;
                }
            }
            if (t instanceof ItemTurret it && it.ammoTypes != null) {
                for (ObjectMap.Entry<Item, Float> e : itemBulletLifetimes) {
                    BulletType bt = it.ammoTypes.get(e.key);
                    if (bt != null) bt.lifetime = e.value;
                }
            }
        }
    }

    private static final class PointDefenseSnap {
        final float reload;
        final float range;
        final float rotateSpeed;
        final float bulletDamage;

        PointDefenseSnap(PointDefenseTurret p) {
            this.reload = p.reload;
            this.range = p.range;
            this.rotateSpeed = p.rotateSpeed;
            this.bulletDamage = p.bulletDamage;
        }

        void restore(PointDefenseTurret p) {
            p.reload = reload;
            p.range = range;
            p.rotateSpeed = rotateSpeed;
            p.bulletDamage = bulletDamage;
        }
    }

    private static final ObjectMap<Reconstructor, ReconstructorSnap> reconstructorSnaps = new ObjectMap<>();
    private static final ObjectIntMap<Block> cursedSizeSnaps = new ObjectIntMap<>();
    private static final ObjectMap<Turret, TurretSnap> turretSnaps = new ObjectMap<>();
    private static final ObjectFloatMap<BulletType> sharedBulletLifetimeSnaps = new ObjectFloatMap<>();
    private static final ObjectMap<PointDefenseTurret, PointDefenseSnap> pdSnaps = new ObjectMap<>();
    private static final ObjectMap<SectorPreset, Boolean> sectorUnlockSnaps = new ObjectMap<>();

    private static Float originalPowerSourceProd = null;
    private static Boolean originalDebugSelect = null;
    private static Float originalTeamBuildSpeed = null;
    private static Float originalTeamMineSpeed = null;
    private static Team boostedTeam = null;
    private static Rules boostedRules = null;

    private static boolean fastBuildActive = false;
    private static boolean godModeActive = false;
    private static boolean titleBarActive = false;
    public static volatile boolean altTeleportActive = false;
    public static volatile boolean extendedZoomActive = false;
    public static volatile float timeSpeed = 1f;
    private static Float origMinZoom, origMaxZoom, origMinZoomGame, origMaxZoomGame;

    private HackustryFeatures() {}

    public static void registerAll() {
        FeatureRegistry.clear();

        FeatureRegistry.register(
            "progression-mode",
            "Tech Tree Progression Mode",
            "ON: mine ores, breach Sentinel fortresses & conquer Sectors 1->5 to unlock OP gear. OFF: temporary Cheat Bypass (never alters earned research).",
            FeatureRegistry.Category.POLICY,
            false,
            true,
            HackustryFeatures::applyProgressionMode
        );

        FeatureRegistry.register(
            "reconstructors",
            "Instant Free Reconstructors",
            "Removes item/power/liquid costs and sets construct time near zero.",
            FeatureRegistry.Category.CHEAT,
            false,
            false,
            HackustryFeatures::applyReconstructors
        );

        FeatureRegistry.register(
            "power-sources",
            "Infinite Power Source",
            "Upgrades vanilla Power Source to produce 60B power/sec (NaN-safe).",
            FeatureRegistry.Category.CHEAT,
            false,
            false,
            HackustryFeatures::applyPowerSource
        );

        FeatureRegistry.register(
            "cursed-mode",
            "Cursed Mode",
            "Shrinks non-core block footprints by 2 (min 1x1). Reverses cleanly.",
            FeatureRegistry.Category.CHEAT,
            false,
            false,
            HackustryFeatures::applyCursedMode
        );

        FeatureRegistry.register(
            "op-turrets",
            "OP Turrets",
            "Ultra fire rate, zero inaccuracy/recoil, instant turn, huge range, air+ground.",
            FeatureRegistry.Category.CHEAT,
            false,
            false,
            HackustryFeatures::applyOpTurrets
        );

        FeatureRegistry.register(
            "cheat-blocks",
            "Show Cheat Blocks",
            "Master visibility toggle for Hackusated blocks. Preserves your individual per-block choices in Blocks Explorer.",
            FeatureRegistry.Category.CHEAT,
            false,
            true,
            HackusatedBlocks::setMasterVisible
        );

        FeatureRegistry.register(
            "omega-core-refill",
            "Omega Core Auto-Refill",
            "Automatically refills every item in placed Omega Cores up to 1,000,000.",
            FeatureRegistry.Category.CHEAT,
            false,
            true,
            on -> HackusatedBlocks.omegaCoreAutoRefill = on
        );

        FeatureRegistry.register(
            "omega-core-aura-heal",
            "Omega Core Aura Heal",
            "Passively repairs friendly damaged blocks within 40 tiles of any Omega Core.",
            FeatureRegistry.Category.CHEAT,
            false,
            true,
            on -> HackusatedBlocks.omegaCoreAuraHeal = on
        );

        FeatureRegistry.register(
            "launch-anywhere",
            "Launch Anywhere",
            "Unlocks sector presets and enables PlanetDialog debug sector selection.",
            FeatureRegistry.Category.CHEAT,
            false,
            false,
            HackustryFeatures::applyLaunchAnywhere
        );

        FeatureRegistry.register(
            "fast-build",
            "Fast Build & Mine",
            "10x build and mining speed for your team in singleplayer/host games.",
            FeatureRegistry.Category.CHEAT,
            false,
            false,
            on -> {
                fastBuildActive = on;
                if (!on) restoreTeamSpeeds();
            }
        );

        FeatureRegistry.register(
            "god-mode",
            "God Mode (Player Unit)",
            "Keeps your controlled unit at full HP with high shield in singleplayer/host.",
            FeatureRegistry.Category.CHEAT,
            false,
            false,
            on -> godModeActive = on
        );

        FeatureRegistry.register(
            "title-bar",
            "Informative Title Bar",
            "Shows Mindustry build, mod count, and live game/sector status in window title.",
            FeatureRegistry.Category.INTERFACE,
            true,
            true,
            on -> {
                titleBarActive = on;
                TitleBarUpdater.setEnabled(on);
            }
        );

        FeatureRegistry.register(
            "alt-teleport",
            "Alt + Click Teleport",
            "Hold Alt and click anywhere on the map to teleport your unit (desktop, SP/host).",
            FeatureRegistry.Category.CHEAT,
            true,
            true,
            on -> altTeleportActive = on
        );

        FeatureRegistry.register(
            "extended-zoom",
            "Extended Camera Zoom",
            "Unlocks extreme zoom-out / zoom-in camera limits across the whole map.",
            FeatureRegistry.Category.INTERFACE,
            false,
            true,
            HackustryFeatures::applyExtendedZoom
        );
    }

    public static void applyProgressionMode(boolean progression) {
        HackusatedItems.applyProgressionMode(progression);
        HackusatedLiquids.applyProgressionMode(progression);
        HackusatedStatuses.applyProgressionMode(progression);
        HackusatedUnits.applyProgressionMode(progression);
        HackusatedBlocks.applyProgressionMode(progression);
    }

    private static void applyExtendedZoom(boolean on) {
        extendedZoomActive = on;
        if (Vars.headless || Vars.renderer == null) return;
        if (origMinZoom == null) {
            origMinZoom = Vars.renderer.minZoom;
            origMaxZoom = Vars.renderer.maxZoom;
            origMinZoomGame = Vars.renderer.minZoomInGame;
            origMaxZoomGame = Vars.renderer.maxZoomInGame;
        }
        if (on) {
            Vars.renderer.minZoom = 0.25f;
            Vars.renderer.maxZoom = 32f;
            Vars.renderer.minZoomInGame = 0.25f;
            Vars.renderer.maxZoomInGame = 32f;
        } else {
            Vars.renderer.minZoom = origMinZoom;
            Vars.renderer.maxZoom = origMaxZoom;
            Vars.renderer.minZoomInGame = origMinZoomGame;
            Vars.renderer.maxZoomInGame = origMaxZoomGame;
        }
    }

    /** Computes effective game delta. Frozen 0x battles stay strictly frozen even when dialogs open. */
    public static float computeGameDelta(float rawBaseDelta, boolean isPlaying, boolean netActive, boolean hasDialog, float speed) {
        if (!isPlaying || netActive) return rawBaseDelta;
        if (!PlayModePolicy.isAllowed(PlayModePolicy.Action.TIME_CONTROL)) return rawBaseDelta;
        float clamped = Math.max(0f, speed);
        if (clamped <= 0f) return 0f;
        if (hasDialog) return rawBaseDelta;
        return rawBaseDelta * clamped;
    }

    public static void update() {
        if (Vars.headless) return;

        if (titleBarActive && Core.app.isDesktop()) {
            TitleBarUpdater.tick();
        }

        if (!Vars.state.isGame() || Vars.net.client()) {
            return;
        }

        if (Vars.state.rules != null && PlayModePolicy.currentMode() == PlayModePolicy.Mode.ASSISTED) {
            PlayModePolicy.applyAssistTeamRules(Vars.player != null ? Vars.player.team() : Vars.state.rules.defaultTeam, Vars.state.rules);
        }

        if (godModeActive && PlayModePolicy.isAllowed(PlayModePolicy.Action.TOGGLE_CHEATS) && Vars.player != null) {
            Unit u = Vars.player.unit();
            if (u != null && !u.dead()) {
                u.dead(false);
                if (u.health() < u.maxHealth()) {
                    u.health(u.maxHealth());
                }
                if (u.shield() < u.maxHealth()) {
                    u.shield(u.maxHealth());
                }
            }
        }

        if (fastBuildActive && PlayModePolicy.isAllowed(PlayModePolicy.Action.TOGGLE_CHEATS) && Vars.player != null && Vars.state.rules != null) {
            applyFastBuild(Vars.player.team(), Vars.state.rules);
        }
    }

    /** Applies or transfers the fast-build/mine boost for the active player team inside a single Rules instance. */
    public static void applyFastBuild(Team team, Rules rules) {
        if (!fastBuildActive || rules == null) return;
        if (boostedRules != null && boostedRules != rules) {
            clearTeamSpeedSnapshot();
        }
        if (boostedTeam != null && boostedTeam != team) {
            restoreTeamSpeeds(rules);
        }
        if (team != null) {
            Rules.TeamRule tr = rules.teams.get(team);
            if (boostedTeam != team) {
                originalTeamBuildSpeed = tr.buildSpeedMultiplier;
                originalTeamMineSpeed = tr.unitMineSpeedMultiplier;
                boostedTeam = team;
                boostedRules = rules;
            }
            if (tr.buildSpeedMultiplier < 10f) tr.buildSpeedMultiplier = 10f;
            if (tr.unitMineSpeedMultiplier < 10f) tr.unitMineSpeedMultiplier = 10f;
        }
    }

    public static void onWorldReset() {
        // Reset temporary speed and clear world-scoped team/preset references so nothing leaks across worlds.
        timeSpeed = 1f;
        clearTeamSpeedSnapshot();
        WorldRulePresetManager.clear();
    }

    private static void clearTeamSpeedSnapshot() {
        originalTeamBuildSpeed = null;
        originalTeamMineSpeed = null;
        boostedTeam = null;
        boostedRules = null;
    }

    private static void restoreTeamSpeeds() {
        restoreTeamSpeeds(Vars.state != null ? Vars.state.rules : null);
    }

    private static void restoreTeamSpeeds(Rules activeRules) {
        if (boostedTeam != null && boostedRules != null && activeRules == boostedRules) {
            Rules.TeamRule tr = boostedRules.teams.get(boostedTeam);
            if (originalTeamBuildSpeed != null) tr.buildSpeedMultiplier = originalTeamBuildSpeed;
            if (originalTeamMineSpeed != null) tr.unitMineSpeedMultiplier = originalTeamMineSpeed;
        }
        clearTeamSpeedSnapshot();
    }

    private static void applyReconstructors(boolean enabled) {
        if (enabled) {
            Vars.content.blocks().each(b -> {
                if (!(b instanceof Reconstructor r)) return;
                if (!reconstructorSnaps.containsKey(r)) {
                    reconstructorSnaps.put(r, new ReconstructorSnap(r));
                }
                // Keep slightly above 0 to prevent 0f / 0f = NaN in progress/fraction rendering.
                r.constructTime = 0.01f;
                r.consumers = new Consume[0];
                r.optionalConsumers = new Consume[0];
                r.nonOptionalConsumers = new Consume[0];
                r.updateConsumers = new Consume[0];
                r.hasConsumers = false;
                r.consPower = null;
                r.consumesPower = false;
            });
        } else {
            for (ObjectMap.Entry<Reconstructor, ReconstructorSnap> entry : reconstructorSnaps) {
                entry.value.restore(entry.key);
            }
            reconstructorSnaps.clear();
        }
    }

    private static void applyPowerSource(boolean enabled) {
        if (!(Blocks.powerSource instanceof PowerSource ps)) return;
        if (originalPowerSourceProd == null) {
            originalPowerSourceProd = ps.powerProduction;
        }
        // Finite 1e9 per tick (60B/sec) avoids Float.POSITIVE_INFINITY NaN issues in PowerGraph.
        ps.powerProduction = enabled ? 1_000_000_000f : originalPowerSourceProd;
    }

    private static void applyCursedMode(boolean enabled) {
        if (enabled) {
            Vars.content.blocks().each(b -> {
                if (b instanceof CoreBlock) return;
                if (!cursedSizeSnaps.containsKey(b)) {
                    cursedSizeSnaps.put(b, b.size);
                }
                int orig = cursedSizeSnaps.get(b, b.size);
                if (orig > 2) {
                    b.size = orig - 2;
                }
            });
        } else {
            for (ObjectIntMap.Entry<Block> entry : cursedSizeSnaps) {
                entry.key.size = entry.value;
            }
            cursedSizeSnaps.clear();
        }
    }

    private static void applyOpTurrets(boolean enabled) {
        if (enabled) {
            Vars.content.blocks().each(b -> {
                // Only touch vanilla turrets (matches classic Hackustry behavior)
                if (b.minfo != null && b.minfo.mod != null) return;

                if (b instanceof PointDefenseTurret pd) {
                    if (!pdSnaps.containsKey(pd)) pdSnaps.put(pd, new PointDefenseSnap(pd));
                    pd.reload = 1f;
                    pd.range = Math.max(pd.range, 600f);
                    pd.rotateSpeed = 10000f;
                    pd.bulletDamage = 10000f;
                    return;
                }

                if (!(b instanceof Turret t)) return;
                TurretSnap snap = turretSnaps.get(t);
                if (snap == null) {
                    snap = new TurretSnap(t);
                    turretSnaps.put(t, snap);
                }

                t.reload = 1f;
                t.inaccuracy = 0f;
                t.velocityRnd = 0f;
                t.xRand = 0f;
                t.recoil = 0f;
                t.cooldownTime = 1f;
                t.rotateSpeed = 10000f;
                t.targetGround = true;
                t.targetAir = true;

                if (t.shoot != null) {
                    t.shoot.firstShotDelay = 0f;
                    t.shoot.shotDelay = 0f;
                }

                if (t instanceof PowerTurret pt && pt.shootType != null) {
                    pt.shootType.collidesGround = true;
                    pt.shootType.collidesAir = true;
                    if (pt instanceof LaserTurret lt) {
                        lt.range = Math.max(snap.range, 999f);
                        lt.shootDuration = 999f;
                        if (lt.shootType instanceof LaserBulletType lb && snap.bulletLength >= 0f) {
                            lb.length = Math.max(snap.bulletLength, 999f);
                        }
                    }
                } else if (t instanceof ItemTurret it) {
                    // Always compute from the original snapshot so reapplying OP Turrets is strictly idempotent.
                    float newRange = Math.max(snap.range * 1.8f, 480f);
                    float scale = snap.range > 0f ? newRange / snap.range : 1.8f;
                    it.range = newRange;
                    if (it.ammoTypes != null) {
                        for (ObjectMap.Entry<Item, BulletType> e : it.ammoTypes) {
                            BulletType bt = e.value;
                            if (bt == null) continue;
                            float baseLife = snap.itemBulletLifetimes.get(e.key, bt.lifetime);
                            if (!sharedBulletLifetimeSnaps.containsKey(bt)) {
                                sharedBulletLifetimeSnaps.put(bt, baseLife);
                            }
                            if (baseLife > 0f) {
                                float origShared = sharedBulletLifetimeSnaps.get(bt, baseLife);
                                bt.lifetime = Math.min(origShared * scale, 600f);
                            }
                        }
                    }
                }
            });

            // Classic Hackustry fun display names (safe: never mutates internal content.name!)
            if (Blocks.scorch != null) Blocks.scorch.localizedName = "Scorch v5";
            if (Blocks.ripple != null) Blocks.ripple.localizedName = "Ripplag";
            if (Blocks.lancer != null) Blocks.lancer.localizedName = "Lancerdown";
            if (Blocks.meltdown != null) Blocks.meltdown.localizedName = "Meltlong";
            if (Blocks.foreshadow != null) Blocks.foreshadow.localizedName = "Foreshadop";
        } else {
            for (ObjectMap.Entry<Turret, TurretSnap> entry : turretSnaps) {
                entry.value.restore(entry.key);
            }
            turretSnaps.clear();

            for (ObjectFloatMap.Entry<BulletType> entry : sharedBulletLifetimeSnaps) {
                entry.key.lifetime = entry.value;
            }
            sharedBulletLifetimeSnaps.clear();

            for (ObjectMap.Entry<PointDefenseTurret, PointDefenseSnap> entry : pdSnaps) {
                entry.value.restore(entry.key);
            }
            pdSnaps.clear();
        }
    }

    private static void applyLaunchAnywhere(boolean enabled) {
        if (originalDebugSelect == null) {
            originalDebugSelect = PlanetDialog.debugSelect;
        }
        if (enabled) {
            PlanetDialog.debugSelect = true;
            Vars.content.sectors().each(sp -> {
                if (!sectorUnlockSnaps.containsKey(sp)) {
                    sectorUnlockSnaps.put(sp, sp.alwaysUnlocked);
                }
                sp.alwaysUnlocked = true;
            });
        } else {
            PlanetDialog.debugSelect = originalDebugSelect;
            for (ObjectMap.Entry<SectorPreset, Boolean> entry : sectorUnlockSnaps) {
                entry.key.alwaysUnlocked = entry.value;
            }
            sectorUnlockSnaps.clear();
        }
    }
}
