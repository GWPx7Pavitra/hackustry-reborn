package hackustry.game;

import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import hackustry.content.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.world.*;

import java.util.*;

/**
 * Reusable multi-phase boss encounter controller (Part 16).
 *
 * Tracks each live boss independently by unit ID, drives readable attack patterns,
 * distinct telegraph shapes, counters, temporary hazards/summons cleanup, mid-charge
 * persistence in {@code rules.tags}, Campaign cheat conversion (instant delete / mind control
 * -> temporary stagger/interrupt), and practice-spawn reward isolation.
 */
public final class BossEncounterController {
    public static final String TAG_STATE = "hackustry.boss.state";
    public static final float STAGGER_SEC = 4f;
    public static final float WARDEN_CHARGE_SEC = 3.5f;
    public static final float ARCHON_TELEPORT_SEC = 2.5f;
    public static final float ARCHON_PYLON_HEAL_PER_SEC = 800_000f;
    public static final float ARCHON_VULN_SEC = 10f;
    public static final float OVERLORD_ORBITAL_SEC = 3.0f;
    public static final float HAZARD_MAX_TARGET_PCT = 0.25f;

    public enum HazardShape {
        BEAM_LINE,
        TELEPORT_RING,
        PLASMA_POOL,
        ORBITAL_RING,
        GRAVITY_WELL
    }

    public static final class HazardZone {
        public final int ownerId;
        public final HazardShape shape;
        public final float x, y;
        public final float endX, endY;
        public final float radius;
        public float remainingSec;
        public final float totalSec;

        HazardZone(int ownerId, HazardShape shape, float x, float y, float endX, float endY, float radius, float durationSec) {
            this.ownerId = ownerId;
            this.shape = shape;
            this.x = x;
            this.y = y;
            this.endX = endX;
            this.endY = endY;
            this.radius = radius;
            this.remainingSec = durationSec;
            this.totalSec = durationSec;
        }
    }

    public static final class EncounterState {
        public final int unitId;
        public final Unit unit;
        public final String bossTypeName;
        public boolean practiceSpawn;
        public int phase = 1;
        public String phaseLabel = "Phase 1";
        public String counterHint = "";
        public int thresholdsMask = 0; // bit 1=75%/70%, bit 2=50%, bit 4=25%
        public float actionCooldownSec = 4f;
        public float chargeSec = 0f;
        public float staggerSec = 0f;
        public float vulnerableSec = 0f;
        public boolean standaloneNoPylons = true;
        public final Seq<Point2> activePylons = new Seq<>();
        public final Seq<Unit> ownedSummons = new Seq<>();
        public int reinforcementsSpawned = 0;

        EncounterState(int unitId, Unit unit, String bossTypeName) {
            this.unitId = unitId;
            this.unit = unit;
            this.bossTypeName = bossTypeName;
        }

        public boolean isStaggered() { return staggerSec > 0f; }
        public boolean isVulnerable() { return vulnerableSec > 0f; }
        public boolean isCharging() { return chargeSec > 0f; }
    }

    private static final IntMap<EncounterState> encounters = new IntMap<>();
    private static final Seq<HazardZone> hazards = new Seq<>();
    private static final ObjectSet<String> rewardedBossKeys = new ObjectSet<>();
    private static final ObjectMap<String, String> savedSnapshots = new ObjectMap<>();
    private static final IntSet practiceIds = new IntSet();
    private static final Seq<Point2> registeredArchonPylons = new Seq<>();
    private static String lastNotice = "";
    private static long lastCueMs = 0L;

    private BossEncounterController() {}

    public static IntMap<EncounterState> encounters() {
        return encounters;
    }

    public static Seq<HazardZone> hazards() {
        return hazards;
    }

    public static EncounterState stateFor(Unit unit) {
        return unit == null ? null : encounters.get(unit.id());
    }

    public static String lastNotice() {
        return lastNotice;
    }

    /** Marks a manually spawned boss so defeating it never grants campaign mission victory rewards. */
    public static void markPracticeSpawn(Unit boss) {
        if (boss == null) return;
        practiceIds.add(boss.id());
        EncounterState st = encounters.get(boss.id());
        if (st != null) st.practiceSpawn = true;
    }

    /** Registers destructible Abyssal Archon support pylon coordinates (optional; standalone works with 0). */
    public static void registerArchonPylons(Seq<Point2> pylons) {
        registeredArchonPylons.clear();
        if (pylons != null) registeredArchonPylons.addAll(pylons);
    }

    public static void clearArchonPylons() {
        registeredArchonPylons.clear();
    }

    /**
     * Converts instant deletion or permanent mind control into a temporary stagger/interrupt
     * when playing Campaign (or Assisted). Returns true if intercepted; false if Unrestricted
     * should proceed with the full cheat!
     */
    public static boolean interceptInstantCheat(Unit boss, String sourceLabel, Team actorTeam) {
        if (boss == null || !BossTracker.isBossType(boss.type())) return false;
        if (PlayModePolicy.currentMode() == PlayModePolicy.Mode.UNRESTRICTED) return false;

        EncounterState st = ensureEncounter(boss);
        boolean interrupted = interruptBoss(boss, actorTeam);
        st.staggerSec = Math.max(st.staggerSec, STAGGER_SEC);
        lastNotice = "Campaign: " + sourceLabel + " converted to " + Math.round(STAGGER_SEC) + "s stagger"
            + (interrupted ? " + charge interrupt!" : " on " + boss.type().localizedName + ".");
        playCue(Sounds.blockExplodeElectric);
        return true;
    }

    /** Interrupts an active beam charge or teleport telegraph and applies stagger. */
    public static boolean interruptBoss(Unit boss, Team actorTeam) {
        if (boss == null) return false;
        EncounterState st = ensureEncounter(boss);
        boolean wasCharging = st.chargeSec > 0f;
        st.chargeSec = 0f;
        st.staggerSec = Math.max(st.staggerSec, STAGGER_SEC);
        removeHazardsOwnedBy(boss.id());
        if (wasCharging && HackusatedUnits.wardenPrime == boss.type()) {
            SectorMissionEngine.recordChargeInterrupted(actorTeam != null ? actorTeam : Team.sharded);
        }
        persistCurrentRules();
        return wasCharging;
    }

    public static EncounterState ensureEncounter(Unit boss) {
        EncounterState st = encounters.get(boss.id());
        if (st != null) return st;
        st = new EncounterState(boss.id(), boss, boss.type().name);
        st.practiceSpawn = practiceIds.contains(boss.id());
        // Restore saved mid-charge snapshot if present for this boss type.
        String snap = savedSnapshots.remove(boss.type().name);
        if (snap != null) {
            applySnapshot(st, snap);
        }
        initEncounterDefaults(st);
        encounters.put(boss.id(), st);
        return st;
    }

    private static void initEncounterDefaults(EncounterState st) {
        if (st.bossTypeName.equals(nameOf(HackusatedUnits.wardenPrime))) {
            st.phaseLabel = "Directional Shield";
            st.counterHint = "Flank shield; interrupt narrowing beam charge!";
        } else if (st.bossTypeName.equals(nameOf(HackusatedUnits.abyssalArchon))) {
            st.activePylons.clear();
            st.activePylons.addAll(registeredArchonPylons);
            st.standaloneNoPylons = st.activePylons.isEmpty();
            st.phaseLabel = st.standaloneNoPylons ? "Void Storm (Standalone)" : "Pylon Tethered (" + st.activePylons.size + ")";
            st.counterHint = st.standaloneNoPylons ? "Dodge teleport ring & plasma pools!" : "Break both pylons for damage window!";
        } else if (st.bossTypeName.equals(nameOf(HackusatedUnits.singularityOverlord))) {
            st.phaseLabel = "Orbital Barrage (>75%)";
            st.counterHint = "Dodge expanding orbital rings; capture outposts to weaken!";
        }
    }

    public static void tick(float simDt, Team playerTeam) {
        if (simDt <= 0f || Vars.state == null || !Vars.state.isGame()) return;

        // 1. Prune dead, detached, or team-converted (captured!) bosses and clean up ALL owned hazards/summons.
        IntSeq toRemove = new IntSeq();
        for (var e : encounters.entries()) {
            EncounterState st = e.value;
            Unit u = st.unit;
            boolean invalid = u == null || !u.isAdded() || u.dead() || u.health() <= 0f;
            boolean captured = !invalid && (u.team() == playerTeam || u.team() == Team.derelict);
            if (invalid || captured) {
                if (u != null && u.dead() && !captured) {
                    onBossDefeated(st, playerTeam);
                }
                cleanupEncounterResources(st);
                toRemove.add(e.key);
            }
        }
        for (int i = 0; i < toRemove.size; i++) encounters.remove(toRemove.get(i));

        // 2. Discover & tick every live hostile boss independently!
        Groups.unit.each(u -> {
            if (!BossTracker.isHostileAlive(u, playerTeam)) return;
            if (!BossTracker.isBossType(u.type())) return;
            EncounterState st = ensureEncounter(u);
            tickSingleBoss(st, simDt, playerTeam);
        });

        // 3. Tick temporary hazards & expire cleanly.
        for (int i = hazards.size - 1; i >= 0; i--) {
            HazardZone hz = hazards.get(i);
            hz.remainingSec -= simDt;
            if (hz.remainingSec <= 0f) {
                hazards.remove(i);
            }
        }
    }

    private static void tickSingleBoss(EncounterState st, float simDt, Team playerTeam) {
        Unit u = st.unit;
        float hpPct = u.maxHealth() > 0f ? Mathf.clamp(u.health() / u.maxHealth(), 0f, 1f) : 0f;

        if (st.staggerSec > 0f) {
            st.staggerSec = Math.max(0f, st.staggerSec - simDt);
            st.phaseLabel = "STAGGERED (" + Strings.fixed(st.staggerSec, 1) + "s)";
            st.counterHint = "Vulnerable window — focus fire!";
            return;
        }
        if (st.vulnerableSec > 0f) {
            st.vulnerableSec = Math.max(0f, st.vulnerableSec - simDt);
        }

        if (st.bossTypeName.equals(nameOf(HackusatedUnits.wardenPrime))) {
            tickWarden(st, hpPct, simDt);
        } else if (st.bossTypeName.equals(nameOf(HackusatedUnits.abyssalArchon))) {
            tickArchon(st, simDt, playerTeam);
        } else if (st.bossTypeName.equals(nameOf(HackusatedUnits.singularityOverlord))) {
            tickOverlord(st, hpPct, simDt);
        }
    }

    private static void tickWarden(EncounterState st, float hpPct, float simDt) {
        Unit u = st.unit;
        // Single-hit multi-threshold safe handling: check every threshold independently!
        if (hpPct <= 0.70f && (st.thresholdsMask & 1) == 0) {
            st.thresholdsMask |= 1;
            st.phase = 2;
            spawnOwnedSummon(st, UnitTypes.flare, 2);
            lastNotice = "Warden Prime deployed EMP drones!";
        }
        if (st.chargeSec > 0f) {
            st.chargeSec -= simDt;
            st.phaseLabel = "CHARGING BEAM (" + Strings.fixed(Math.max(0f, st.chargeSec), 1) + "s)";
            st.counterHint = "Interrupt charge OR move off the narrowing line!";
            if (st.chargeSec <= 0f) {
                removeHazardsOwnedBy(u.id());
                st.phase = 3;
                st.actionCooldownSec = 8f;
            }
            return;
        }
        st.actionCooldownSec -= simDt;
        if (st.actionCooldownSec <= 0f) {
            st.chargeSec = WARDEN_CHARGE_SEC;
            st.phase = 3;
            float ang = u.rotation();
            float ex = u.x() + Mathf.cosDeg(ang) * 420f;
            float ey = u.y() + Mathf.sinDeg(ang) * 420f;
            hazards.add(new HazardZone(u.id(), HazardShape.BEAM_LINE, u.x(), u.y(), ex, ey, 14f, WARDEN_CHARGE_SEC));
            playCue(Sounds.acceleratorCharge);
            st.actionCooldownSec = 10f;
        } else {
            st.phaseLabel = st.phase == 2 ? "EMP Drone Escort" : "Directional Shield";
            st.counterHint = "Flank shield; prepare to interrupt beam charge!";
        }
    }

    private static void tickArchon(EncounterState st, float simDt, Team playerTeam) {
        Unit u = st.unit;
        // Check live pylons!
        if (!st.standaloneNoPylons && Vars.world != null) {
            int before = st.activePylons.size;
            for (int i = st.activePylons.size - 1; i >= 0; i--) {
                Point2 p = st.activePylons.get(i);
                Tile t = Vars.world.tile(p.x, p.y);
                if (t == null || t.build == null || t.team() != u.team()) {
                    st.activePylons.remove(i);
                    SectorMissionEngine.recordPylonDestroyed(playerTeam);
                }
            }
            if (before > 0 && st.activePylons.isEmpty()) {
                st.vulnerableSec = ARCHON_VULN_SEC;
                st.phase = 3;
                playCue(Sounds.blockExplodeElectric);
                lastNotice = "Both Archon pylons destroyed! 10s damage window!";
            }
            // Heal from each remaining intact pylon!
            if (!st.activePylons.isEmpty() && u.health() < u.maxHealth()) {
                float heal = st.activePylons.size * ARCHON_PYLON_HEAL_PER_SEC * simDt;
                u.health(Math.min(u.maxHealth(), u.health() + heal));
            }
        }

        if (st.vulnerableSec > 0f) {
            st.phaseLabel = "EXPOSED (" + Strings.fixed(st.vulnerableSec, 1) + "s)";
            st.counterHint = "Damage window open (+50% bonus window)!";
        } else if (st.standaloneNoPylons) {
            st.phaseLabel = "Void Storm (Standalone)";
            st.counterHint = "Dodge teleport ring & plasma hazards!";
        } else {
            st.phaseLabel = "Pylon Tethered (" + st.activePylons.size + ")";
            st.counterHint = "Destroy remaining support pylons to stop healing!";
        }

        st.actionCooldownSec -= simDt;
        if (st.actionCooldownSec <= 0f) {
            st.actionCooldownSec = 9f;
            float tx = u.x() + Mathf.cosDeg(u.rotation()) * 96f;
            float ty = u.y() + Mathf.sinDeg(u.rotation()) * 96f;
            hazards.add(new HazardZone(u.id(), HazardShape.TELEPORT_RING, tx, ty, tx, ty, 52f, ARCHON_TELEPORT_SEC));
            hazards.add(new HazardZone(u.id(), HazardShape.PLASMA_POOL, u.x(), u.y(), u.x(), u.y(), 64f, 5f));
            playCue(Sounds.acceleratorCharge);
        }
    }

    private static void tickOverlord(EncounterState st, float hpPct, float simDt) {
        Unit u = st.unit;
        ExpeditionEngine.OutpostState op = ExpeditionEngine.outpostState();

        // Check EVERY threshold independently so one massive hit crossing 100% -> 20% triggers all 3 cleanly once!
        if (hpPct <= 0.75f && (st.thresholdsMask & 1) == 0) {
            st.thresholdsMask |= 1;
            st.phase = Math.max(st.phase, 2);
            int count = op.seCaptured ? 2 : 4; // SE outpost reduces reinforcement wave!
            spawnOwnedSummon(st, UnitTypes.eclipse, count);
            st.reinforcementsSpawned += count;
            lastNotice = "Overlord Phase 2: Reinforcements (" + count + (op.seCaptured ? ", SE delayed" : "") + ")!";
        }
        if (hpPct <= 0.50f && (st.thresholdsMask & 2) == 0) {
            st.thresholdsMask |= 2;
            st.phase = Math.max(st.phase, 3);
            hazards.add(new HazardZone(u.id(), HazardShape.GRAVITY_WELL, u.x(), u.y(), u.x(), u.y(), 130f, 8f));
            lastNotice = "Overlord Phase 3: Gravity wells active!";
        }
        if (hpPct <= 0.25f && (st.thresholdsMask & 4) == 0) {
            st.thresholdsMask |= 4;
            st.phase = 4;
            st.vulnerableSec = 15f;
            lastNotice = "Overlord Phase 4: Weak points EXPOSED!";
        }

        if (st.phase == 1) {
            st.phaseLabel = "Orbital Strikes (>75%)";
            st.counterHint = "Dodge expanding rings" + (op.neCaptured ? " (NE weakened shield!)" : " (capture NE to cut shield)");
        } else if (st.phase == 2) {
            st.phaseLabel = "Reinforcements (<=75%)";
            st.counterHint = "Clear escorts" + (op.seCaptured ? " (SE delayed!)" : "");
        } else if (st.phase == 3) {
            st.phaseLabel = "Gravity Wells (<=50%)";
            st.counterHint = "Stay out of pull rings" + (op.swCaptured ? " (SW cut repair!)" : "");
        } else {
            st.phaseLabel = "Weak Points Exposed (<=25%)";
            st.counterHint = "Finish Overlord inside exposed window!";
        }

        st.actionCooldownSec -= simDt;
        if (st.actionCooldownSec <= 0f) {
            st.actionCooldownSec = 7f;
            hazards.add(new HazardZone(u.id(), HazardShape.ORBITAL_RING, u.x() + 64f, u.y(), u.x() + 64f, u.y(), 72f, OVERLORD_ORBITAL_SEC));
            playCue(Sounds.acceleratorCharge);
        }
    }

    private static void spawnOwnedSummon(EncounterState st, UnitType type, int count) {
        if (Vars.world == null || st.unit == null || type == null) return;
        for (int i = 0; i < count; i++) {
            float ang = i * (360f / Math.max(1, count));
            Unit s = type.spawn(st.unit.team(), st.unit.x() + Mathf.cosDeg(ang) * 48f, st.unit.y() + Mathf.sinDeg(ang) * 48f);
            if (s != null) st.ownedSummons.add(s);
        }
    }

    public static void onBossDestroyedEvent(Unit boss, Team playerTeam) {
        if (boss == null) return;
        EncounterState st = encounters.remove(boss.id());
        if (st != null) {
            onBossDefeated(st, playerTeam);
            cleanupEncounterResources(st);
        }
        practiceIds.remove(boss.id());
    }

    private static void onBossDefeated(EncounterState st, Team playerTeam) {
        // Practice spawns & wrong missions NEVER award campaign victory rewards!
        if (st.practiceSpawn) return;
        if (st.bossTypeName.equals(nameOf(HackusatedUnits.singularityOverlord))
            && SectorMissionEngine.activeSectorId() == 4) {
            String key = "mission:4:overlord";
            if (rewardedBossKeys.add(key)) {
                SectorMissionEngine.recordBossDefeated();
            }
        }
    }

    private static void cleanupEncounterResources(EncounterState st) {
        removeHazardsOwnedBy(st.unitId);
        for (Unit s : st.ownedSummons) {
            if (s != null && s.isAdded() && !s.dead()) s.remove();
        }
        st.ownedSummons.clear();
    }

    private static void removeHazardsOwnedBy(int ownerId) {
        for (int i = hazards.size - 1; i >= 0; i--) {
            if (hazards.get(i).ownerId == ownerId) hazards.remove(i);
        }
    }

    public static void drawWarnings() {
        if (Vars.headless || !VisualAudioSettings.warningsAlwaysVisible()) return;
        // Draw critical danger cues strictly OVER decorative world effects at Layer.effect + 5f!
        float prevZ = Draw.z();
        Draw.z(Layer.effect + 5f);
        float tetherPulse = VisualAudioSettings.reducedMotion() ? 1f : (0.65f + 0.35f * Mathf.absin(Time.time, 5f, 1f));
        for (EncounterState st : encounters.values()) {
            if (st.unit == null || st.unit.dead()) continue;
            // Archon pulsing magenta tethers
            for (Point2 p : st.activePylons) {
                Draw.color(Color.valueOf("d746ff"), 0.85f * tetherPulse);
                Lines.stroke(2.0f + 1.2f * tetherPulse);
                Lines.line(p.x * Vars.tilesize, p.y * Vars.tilesize, st.unit.x(), st.unit.y());
            }
        }
        for (HazardZone hz : hazards) {
            float prog = 1f - Math.max(0f, hz.remainingSec / Math.max(0.01f, hz.totalSec));
            switch (hz.shape) {
                case BEAM_LINE -> {
                    // Warden narrowing crimson-gold telegraph line
                    Draw.color(Color.valueOf("ff2e55"), 0.9f);
                    Lines.stroke(Math.max(1.5f, 10f * (1f - prog * 0.78f)));
                    Lines.line(hz.x, hz.y, hz.endX, hz.endY);
                    Draw.color(Color.valueOf("ffd65c"), 0.85f);
                    Lines.stroke(1.2f);
                    Lines.line(hz.x, hz.y, hz.endX, hz.endY);
                }
                case TELEPORT_RING -> {
                    Draw.color(Color.valueOf("d746ff"), 0.82f);
                    Lines.stroke(2.2f);
                    Lines.dashCircle(hz.x, hz.y, hz.radius);
                }
                case PLASMA_POOL -> {
                    Draw.color(Color.valueOf("ff4fd8"), VisualAudioSettings.flashes() ? 0.35f : 0.22f);
                    Fill.circle(hz.x, hz.y, hz.radius);
                }
                case ORBITAL_RING -> {
                    // Overlord expanding gold warning ring
                    Draw.color(Color.valueOf("ffd65c"), 0.9f);
                    Lines.stroke(2.6f);
                    Lines.circle(hz.x, hz.y, hz.radius * Math.max(0.2f, prog));
                }
                case GRAVITY_WELL -> {
                    Draw.color(Color.valueOf("3df5e6"), 0.75f);
                    Lines.stroke(2f);
                    Lines.circle(hz.x, hz.y, hz.radius);
                }
            }
        }
        Draw.z(prevZ);
        Draw.reset();
    }

    private static void playCue(arc.audio.Sound s) {
        if (Vars.headless || s == null) return;
        VisualAudioSettings.emitCue(VisualAudioSettings.CueKind.BOSS_CHARGE, lastNotice);
    }

    private static String nameOf(UnitType t) {
        return t != null ? t.name : "";
    }

    public static void persistCurrentRules() {
        if (Vars.state != null && Vars.state.rules != null) persistToRules(Vars.state.rules);
    }

    public static void persistToRules(Rules rules) {
        if (rules == null || rules.tags == null) return;
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (EncounterState st : encounters.values()) {
            if (!first) sb.append(";");
            sb.append(st.bossTypeName).append("|")
                .append(st.phase).append("|")
                .append(st.thresholdsMask).append("|")
                .append(Strings.fixed(st.chargeSec, 2)).append("|")
                .append(Strings.fixed(st.staggerSec, 2)).append("|")
                .append(st.practiceSpawn ? "1" : "0");
            first = false;
        }
        rules.tags.put(TAG_STATE, sb.toString());
    }

    private static void applySnapshot(EncounterState st, String snap) {
        String[] p = snap.split("\\|");
        if (p.length < 6) return;
        try {
            st.phase = Integer.parseInt(p[1]);
            st.thresholdsMask = Integer.parseInt(p[2]);
            st.chargeSec = Float.parseFloat(p[3]);
            st.staggerSec = Float.parseFloat(p[4]);
            st.practiceSpawn = "1".equals(p[5]);
        } catch (Throwable ignored) {}
    }

    public static void onWorldLoaded(Rules rules) {
        onWorldReset();
        if (rules == null || rules.tags == null) return;
        String raw = rules.tags.get(TAG_STATE, "");
        if (!raw.isEmpty()) {
            for (String entry : raw.split(";")) {
                String[] p = entry.split("\\|");
                if (p.length >= 6) savedSnapshots.put(p[0], entry);
            }
        }
    }

    public static void onWorldReset() {
        for (EncounterState st : encounters.values()) {
            cleanupEncounterResources(st);
        }
        encounters.clear();
        hazards.clear();
        practiceIds.clear();
        rewardedBossKeys.clear();
        lastNotice = "";
    }
}
