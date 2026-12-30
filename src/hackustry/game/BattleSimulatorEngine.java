package hackustry.game;

import arc.files.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import arc.util.serialization.*;
import hackustry.content.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.io.*;
import mindustry.mod.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.storage.*;

import java.util.*;

/**
 * Disposable isolated Battle Simulator engine (Part 17).
 *
 * Reuses ArmySpawnerEngine formations, TimeControlEngine speed, and BossEncounterController
 * multi-phase encounters inside an isolated arena with snapshot-backed return to the exact
 * source world (preserving inventory, research, rules, and mission progress).
 *
 * Separates TRUE events (casualties, structures lost, first breach, winner) from APPROXIMATE
 * delta-tracked statistics (hull damage, shield-absorbed damage, healing, shield uptime),
 * and strictly avoids double-counting shield absorption as hull damage.
 */
public final class BattleSimulatorEngine {
    public static final int ARENA_SIZE = 96;
    public static final String RERUN_ACCURACY_NOTE =
        "Reruns use identical starting coordinates and seed, but Mindustry's physics and projectile jitter are not guaranteed bit-identical across runs.";

    public enum SimPhase {
        SETUP,
        PREVIEW,
        COUNTDOWN,
        RUNNING,
        PAUSED,
        FINISHED,
        ABORTED
    }

    public enum CameraMode {
        FREE("Free Camera"),
        FOLLOW_UNIT("Follow Unit"),
        CLEAN_RECORDING("Clean Recording");

        public final String label;
        CameraMode(String label) { this.label = label; }
    }

    public enum Objective {
        ELIMINATION("Elimination"),
        DESTROY_STRUCTURE("Destroy Structure"),
        SURVIVE_LIMIT("Survive Time Limit");

        public final String label;
        Objective(String label) { this.label = label; }
    }

    public static final class UnitEntry {
        public String unitId;
        public int count;

        public UnitEntry(String unitId, int count) {
            this.unitId = unitId;
            this.count = Math.max(1, count);
        }
    }

    public static final class StructureSpec {
        public final String blockId;
        public final boolean teamA;
        public final int dx;
        public final int dy;
        public final int rotation;

        public StructureSpec(String blockId, boolean teamA, int dx, int dy, int rotation) {
            this.blockId = blockId;
            this.teamA = teamA;
            this.dx = dx;
            this.dy = dy;
            this.rotation = rotation & 3;
        }
    }

    public static final class ReinforcementSpec {
        public final float atSec;
        public final boolean teamA;
        public final String unitId;
        public final int count;

        public ReinforcementSpec(float atSec, boolean teamA, String unitId, int count) {
            this.atSec = atSec;
            this.teamA = teamA;
            this.unitId = unitId;
            this.count = count;
        }
    }

    public static final class SimScenario {
        public String id;
        public String title;
        public Team teamA = Team.sharded;
        public Team teamB = Team.crux;
        public int zoneAX = 26, zoneAY = 48;
        public int zoneBX = 70, zoneBY = 48;
        public ArmySpawnerEngine.Formation formationA = ArmySpawnerEngine.Formation.LINE;
        public ArmySpawnerEngine.Formation formationB = ArmySpawnerEngine.Formation.GRID;
        public final Seq<UnitEntry> unitsA = new Seq<>();
        public final Seq<UnitEntry> unitsB = new Seq<>();
        public final Seq<StructureSpec> structures = new Seq<>();
        public final Seq<ReinforcementSpec> reinforcements = new Seq<>();
        public Objective objective = Objective.ELIMINATION;
        public float timeLimitSec = 180f;
        public long seed = 17001L;
        public final ObjectMap<String, String> requiredMods = new ObjectMap<>();

        public SimScenario copy() {
            SimScenario c = new SimScenario();
            c.id = id;
            c.title = title;
            c.teamA = teamA;
            c.teamB = teamB;
            c.zoneAX = zoneAX; c.zoneAY = zoneAY;
            c.zoneBX = zoneBX; c.zoneBY = zoneBY;
            c.formationA = formationA;
            c.formationB = formationB;
            for (UnitEntry e : unitsA) c.unitsA.add(new UnitEntry(e.unitId, e.count));
            for (UnitEntry e : unitsB) c.unitsB.add(new UnitEntry(e.unitId, e.count));
            c.structures.addAll(structures);
            c.reinforcements.addAll(reinforcements);
            c.objective = objective;
            c.timeLimitSec = timeLimitSec;
            c.seed = seed;
            for (var e : requiredMods.entries()) c.requiredMods.put(e.key, e.value);
            return c;
        }
    }

    public static final class ValidationReport {
        public final boolean ok;
        public final Seq<String> missingItems = new Seq<>();
        public final Seq<String> warnings = new Seq<>();

        ValidationReport(boolean ok, Seq<String> missing, Seq<String> warnings) {
            this.ok = ok;
            if (missing != null) this.missingItems.addAll(missing);
            if (warnings != null) this.warnings.addAll(warnings);
        }
    }

    public static final class SimResult {
        public final String scenarioTitle;
        public final long seed;
        public final String winner; // "Team A", "Team B", "Draw", "Timeout", "Aborted"
        public final float durationSec;
        // True events
        public final int casualtiesA;
        public final int casualtiesB;
        public final int structuresLostA;
        public final int structuresLostB;
        public final float timeToFirstBreachSec; // -1 if none
        // Approximate delta statistics (non-double-counted: absorbed vs hull loss tracked separately!)
        public final float hullDamageDealtA;
        public final float hullDamageDealtB;
        public final float absorbedByShieldA;
        public final float absorbedByShieldB;
        public final float healingDoneA;
        public final float healingDoneB;
        public final float shieldUptimeSecA;
        public final float shieldUptimeSecB;
        public final String accuracyNote = RERUN_ACCURACY_NOTE;

        SimResult(String scenarioTitle, long seed, String winner, float durationSec,
                  int casualtiesA, int casualtiesB, int structuresLostA, int structuresLostB, float firstBreach,
                  float dmgA, float dmgB, float absA, float absB, float healA, float healB, float upA, float upB) {
            this.scenarioTitle = scenarioTitle;
            this.seed = seed;
            this.winner = winner;
            this.durationSec = durationSec;
            this.casualtiesA = casualtiesA;
            this.casualtiesB = casualtiesB;
            this.structuresLostA = structuresLostA;
            this.structuresLostB = structuresLostB;
            this.timeToFirstBreachSec = firstBreach;
            this.hullDamageDealtA = dmgA;
            this.hullDamageDealtB = dmgB;
            this.absorbedByShieldA = absA;
            this.absorbedByShieldB = absB;
            this.healingDoneA = healA;
            this.healingDoneB = healB;
            this.shieldUptimeSecA = upA;
            this.shieldUptimeSecB = upB;
        }
    }

    private static final class UnitSnap {
        final boolean isTeamA;
        float lastHp;
        float lastShield;
        boolean alive = true;

        UnitSnap(boolean isTeamA, float hp, float shield) {
            this.isTeamA = isTeamA;
            this.lastHp = hp;
            this.lastShield = shield;
        }
    }

    private static SimPhase phase = SimPhase.SETUP;
    private static CameraMode cameraMode = CameraMode.FREE;
    private static SimScenario activeScenario = null;
    private static SimResult latestResult = null;
    private static SimResult previousResult = null;

    private static Fi sourceSnapshotFile = null;
    private static boolean hasSourceWorld = false;
    private static float countdownSec = 0f;
    private static float elapsedSec = 0f;

    // Live counters (cleared strictly on launch/retry/exit)
    private static final IntMap<UnitSnap> trackedUnits = new IntMap<>();
    private static final IntSet spawnedReinfIdx = new IntSet();
    private static int initialStructsA = 0, initialStructsB = 0;
    private static int casualtiesA = 0, casualtiesB = 0;
    private static int structsLostA = 0, structsLostB = 0;
    private static float firstBreachSec = -1f;
    private static float hullDmgDealtA = 0f, hullDmgDealtB = 0f;
    private static float absShieldA = 0f, absShieldB = 0f;
    private static float healA = 0f, healB = 0f;
    private static float shieldUpA = 0f, shieldUpB = 0f;
    private static String lastError = "";

    private BattleSimulatorEngine() {}

    public static SimPhase phase() { return phase; }
    public static CameraMode cameraMode() { return cameraMode; }
    public static void setCameraMode(CameraMode m) { if (m != null) cameraMode = m; }
    public static SimScenario activeScenario() { return activeScenario; }
    public static SimResult latestResult() { return latestResult; }
    public static SimResult previousResult() { return previousResult; }
    public static float countdownSec() { return countdownSec; }
    public static float elapsedSec() { return elapsedSec; }
    public static String lastError() { return lastError; }
    public static boolean hasSourceSnapshot() { return hasSourceWorld && sourceSnapshotFile != null && sourceSnapshotFile.exists(); }

    public static Seq<SimScenario> presets() {
        Seq<SimScenario> out = new Seq<>();

        // 1. 5 Aegis Guardians defending a factory against 2 Abyssal Archons!
        SimScenario p1 = new SimScenario();
        p1.id = "aegis-vs-archons";
        p1.title = "5 Aegis Guardians vs 2 Archons (Defend Factory)";
        p1.formationA = ArmySpawnerEngine.Formation.WEDGE;
        p1.formationB = ArmySpawnerEngine.Formation.LINE;
        p1.unitsA.add(new UnitEntry("hackustry-reborn-aegis-guardian", 5));
        p1.unitsB.add(new UnitEntry("hackustry-reborn-abyssal-archon", 2));
        p1.structures.add(new StructureSpec("hackustry-reborn-omega-factory", true, -6, 0, 0));
        p1.objective = Objective.ELIMINATION;
        p1.timeLimitSec = 180f;
        p1.seed = 17001L;
        captureInstalledMods(p1);
        out.add(p1);

        // 2. 1 Singularity Overlord vs 100 Eclipse units!
        SimScenario p2 = new SimScenario();
        p2.id = "overlord-vs-100-eclipse";
        p2.title = "1 Singularity Overlord vs 100 Eclipse";
        p2.formationA = ArmySpawnerEngine.Formation.GRID;
        p2.formationB = ArmySpawnerEngine.Formation.CIRCLE;
        p2.unitsA.add(new UnitEntry("eclipse", 100));
        p2.unitsB.add(new UnitEntry("hackustry-reborn-singularity-overlord", 1));
        p2.objective = Objective.ELIMINATION;
        p2.timeLimitSec = 180f;
        p2.seed = 17002L;
        captureInstalledMods(p2);
        out.add(p2);

        // 3. Installed-mod matchup!
        SimScenario p3 = new SimScenario();
        p3.id = "installed-mod-matchup";
        p3.title = "Installed-Mod Matchup";
        p3.formationA = ArmySpawnerEngine.Formation.LINE;
        p3.formationB = ArmySpawnerEngine.Formation.LINE;
        UnitType extraModUnit = findNonHackustryModUnit();
        if (extraModUnit != null) {
            p3.unitsA.add(new UnitEntry("hackustry-reborn-omega-prime", 1));
            p3.unitsB.add(new UnitEntry(extraModUnit.name, 3));
        } else {
            p3.unitsA.add(new UnitEntry("hackustry-reborn-omega-prime", 1));
            p3.unitsA.add(new UnitEntry("hackustry-reborn-void-reaper", 2));
            p3.unitsB.add(new UnitEntry("hackustry-reborn-warden-prime", 1));
            p3.unitsB.add(new UnitEntry("reign", 2));
        }
        p3.objective = Objective.ELIMINATION;
        p3.timeLimitSec = 150f;
        p3.seed = 17003L;
        captureInstalledMods(p3);
        out.add(p3);

        return out;
    }

    private static UnitType findNonHackustryModUnit() {
        for (UnitType u : Vars.content.units()) {
            if (u != null && u.minfo != null && u.minfo.mod != null && !"hackustry-reborn".equals(u.minfo.mod.name)) {
                return u;
            }
        }
        return null;
    }

    private static void captureInstalledMods(SimScenario s) {
        s.requiredMods.clear();
        if (Vars.mods == null) return;
        for (Mods.LoadedMod m : Vars.mods.list()) {
            if (m != null && m.meta != null) {
                s.requiredMods.put(m.name, m.meta.version != null ? m.meta.version : "unknown");
            }
        }
    }

    public static ValidationReport validate(SimScenario s) {
        Seq<String> missing = new Seq<>();
        Seq<String> warnings = new Seq<>();
        if (s == null) {
            missing.add("Scenario is null.");
            return new ValidationReport(false, missing, warnings);
        }
        for (UnitEntry e : s.unitsA) if (Vars.content.unit(e.unitId) == null) missing.add("Missing Team A unit: " + e.unitId);
        for (UnitEntry e : s.unitsB) if (Vars.content.unit(e.unitId) == null) missing.add("Missing Team B unit: " + e.unitId);
        for (StructureSpec st : s.structures) if (Vars.content.block(st.blockId) == null) missing.add("Missing structure block: " + st.blockId);
        for (ReinforcementSpec r : s.reinforcements) if (Vars.content.unit(r.unitId) == null) missing.add("Missing reinforcement unit: " + r.unitId);
        if (Vars.mods != null) {
            for (var e : s.requiredMods.entries()) {
                if (Vars.mods.getMod(e.key) == null) warnings.add("Required mod not installed: " + e.key + " (" + e.value + ")");
            }
        }
        return new ValidationReport(missing.isEmpty(), missing, warnings);
    }

    public static boolean enterPreview(SimScenario scenario) {
        ValidationReport rep = validate(scenario);
        if (!rep.ok) {
            lastError = rep.missingItems.toString("; ");
            phase = SimPhase.SETUP;
            return false;
        }
        activeScenario = scenario.copy();
        lastError = "";
        phase = SimPhase.PREVIEW;
        return true;
    }

    public static boolean startCountdown(SimScenario scenario, float seconds) {
        if (!enterPreview(scenario)) return false;
        countdownSec = Math.max(0f, seconds);
        phase = SimPhase.COUNTDOWN;
        return true;
    }

    /** Aborting during countdown NEVER alters or reloads the source world! */
    public static void abortCountdown() {
        countdownSec = 0f;
        phase = SimPhase.ABORTED;
    }

    /** Captures source world into an isolated disposable save file and launches the simulator arena. */
    public static boolean launchArena(Fi workDir) {
        if (activeScenario == null) {
            lastError = "No active scenario.";
            return false;
        }
        ValidationReport rep = validate(activeScenario);
        if (!rep.ok) {
            lastError = rep.missingItems.toString("; ");
            return false;
        }
        // Snapshot the source world ONLY once when leaving the live world (never overwrite during retries!).
        if (!hasSourceWorld && Vars.state != null && Vars.state.isGame()) {
            try {
                Fi dir = workDir != null ? workDir : WorldEditEngine.checkpointDirectory();
                dir.mkdirs();
                sourceSnapshotFile = dir.child("battle-sim-source.msav");
                SaveIO.save(sourceSnapshotFile);
                hasSourceWorld = true;
            } catch (Throwable t) {
                lastError = "Could not snapshot source world: " + t.getMessage();
                return false;
            }
        }
        resetArenaFromScenario();
        return true;
    }

    /** Resets ONLY the disposable simulator arena from the original scenario definition, keeping previousResult visible! */
    public static boolean retry() {
        if (activeScenario == null) return false;
        if (phase == SimPhase.RUNNING || phase == SimPhase.PAUSED) {
            finalizeResult("Aborted");
        }
        resetArenaFromScenario();
        return true;
    }

    private static void resetArenaFromScenario() {
        clearCounters();
        BossEncounterController.onWorldReset();
        TimeControlEngine.resetSpeed();

        Vars.logic.reset();
        Vars.world.beginMapLoad();
        Tiles tiles = Vars.world.resize(ARENA_SIZE, ARENA_SIZE);
        for (int x = 0; x < ARENA_SIZE; x++) {
            for (int y = 0; y < ARENA_SIZE; y++) {
                tiles.set(x, y, new Tile(x, y, Blocks.stone, Blocks.air, Blocks.air));
            }
        }
        Vars.world.endMapLoad();

        // Give each team a corner core so Mindustry keeps spawned units alive cleanly.
        Vars.world.tile(4, 4).setBlock(Blocks.coreShard, activeScenario.teamA, 0);
        Vars.world.tile(ARENA_SIZE - 5, ARENA_SIZE - 5).setBlock(Blocks.coreShard, activeScenario.teamB, 0);
        Vars.state.rules = new Rules();
        Vars.state.rules.waves = false;
        Vars.state.rules.unitCap = 500;
        Vars.state.rules.unitCapVariable = false;
        Vars.state.set(GameState.State.playing);

        // Place scenario structures.
        for (StructureSpec st : activeScenario.structures) {
            Block b = Vars.content.block(st.blockId);
            if (b == null) continue;
            int tx = (st.teamA ? activeScenario.zoneAX : activeScenario.zoneBX) + st.dx;
            int ty = (st.teamA ? activeScenario.zoneAY : activeScenario.zoneBY) + st.dy;
            Tile t = Vars.world.tile(tx, ty);
            if (t != null) {
                t.setBlock(b, st.teamA ? activeScenario.teamA : activeScenario.teamB, st.rotation);
                if (st.teamA) initialStructsA++; else initialStructsB++;
            }
        }

        // Spawn Team A & Team B using seeded formation offsets.
        Rand rand = new Rand(activeScenario.seed);
        spawnSide(activeScenario.unitsA, activeScenario.teamA, true, activeScenario.zoneAX, activeScenario.zoneAY, activeScenario.formationA, rand);
        spawnSide(activeScenario.unitsB, activeScenario.teamB, false, activeScenario.zoneBX, activeScenario.zoneBY, activeScenario.formationB, rand);

        elapsedSec = 0f;
        phase = SimPhase.RUNNING;
    }

    private static void spawnSide(Seq<UnitEntry> list, Team team, boolean isTeamA,
                                  int zx, int zy, ArmySpawnerEngine.Formation form, Rand rand) {
        int total = 0;
        for (UnitEntry e : list) total += e.count;
        int idx = 0;
        for (UnitEntry e : list) {
            UnitType type = Vars.content.unit(e.unitId);
            if (type == null) continue;
            for (int i = 0; i < e.count; i++) {
                float[] off = offsetFor(form, idx++, total, rand);
                float wx = Mathf.clamp((zx + off[0]) * Vars.tilesize, 16f, (ARENA_SIZE - 2) * Vars.tilesize);
                float wy = Mathf.clamp((zy + off[1]) * Vars.tilesize, 16f, (ARENA_SIZE - 2) * Vars.tilesize);
                Unit u = type.spawn(team, wx, wy);
                if (u != null) {
                    if (BossTracker.isBossType(type)) BossEncounterController.markPracticeSpawn(u);
                    trackedUnits.put(u.id(), new UnitSnap(isTeamA, u.health(), u.shield()));
                }
            }
        }
    }

    private static float[] offsetFor(ArmySpawnerEngine.Formation f, int idx, int total, Rand rand) {
        if (total <= 1) return new float[]{0f, 0f};
        return switch (f) {
            case LINE -> new float[]{0f, (idx - (total - 1) * 0.5f) * 2.2f};
            case CIRCLE -> {
                float ang = idx * (360f / total);
                float r = Math.max(4f, total * 0.45f);
                yield new float[]{Mathf.cosDeg(ang) * r, Mathf.sinDeg(ang) * r};
            }
            case WEDGE -> {
                float ang = -75f + (150f * idx) / Math.max(1, total - 1);
                yield new float[]{Mathf.cosDeg(ang) * 7f, Mathf.sinDeg(ang) * 7f};
            }
            case GRID -> {
                int cols = Math.max(1, Mathf.ceil(Mathf.sqrt(total)));
                yield new float[]{(idx % cols - cols * 0.5f) * 2.2f, (idx / cols - cols * 0.5f) * 2.2f};
            }
            case RANDOM -> new float[]{rand.range(10f), rand.range(10f)};
        };
    }

    public static void setPaused(boolean paused) {
        if (phase == SimPhase.RUNNING && paused) phase = SimPhase.PAUSED;
        else if (phase == SimPhase.PAUSED && !paused) phase = SimPhase.RUNNING;
    }

    /** Advances countdown or running battle simulation deterministically by simDt seconds. */
    public static void tick(float simDt, Fi workDir) {
        if (simDt <= 0f) return;
        if (phase == SimPhase.COUNTDOWN) {
            countdownSec -= simDt;
            if (countdownSec <= 0f) {
                countdownSec = 0f;
                launchArena(workDir);
            }
            return;
        }
        if (phase != SimPhase.RUNNING || activeScenario == null) return;

        elapsedSec += simDt;

        // Spawn scheduled reinforcements once.
        for (int i = 0; i < activeScenario.reinforcements.size; i++) {
            ReinforcementSpec r = activeScenario.reinforcements.get(i);
            if (!spawnedReinfIdx.contains(i) && elapsedSec >= r.atSec) {
                spawnedReinfIdx.add(i);
                spawnSide(Seq.with(new UnitEntry(r.unitId, r.count)),
                    r.teamA ? activeScenario.teamA : activeScenario.teamB, r.teamA,
                    r.teamA ? activeScenario.zoneAX : activeScenario.zoneBX,
                    r.teamA ? activeScenario.zoneAY : activeScenario.zoneBY,
                    ArmySpawnerEngine.Formation.LINE, new Rand(activeScenario.seed + i));
            }
        }

        // Update Boss multi-phase encounters inside arena!
        BossEncounterController.tick(simDt, activeScenario.teamA);

        // Delta-track non-double-counted hull loss vs shield absorption vs healing + casualties!
        int aliveA = 0, aliveB = 0;
        boolean shieldNowA = false, shieldNowB = false;
        for (var e : trackedUnits.entries()) {
            UnitSnap snap = e.value;
            if (!snap.alive) continue;
            Unit u = Groups.unit.getByID(e.key);
            if (u == null || !u.isAdded() || u.dead() || u.health() <= 0f) {
                snap.alive = false;
                if (snap.isTeamA) {
                    casualtiesA++;
                    if (snap.lastShield > 0f) absShieldA += snap.lastShield;
                    if (snap.lastHp > 0f) hullDmgDealtB += snap.lastHp;
                } else {
                    casualtiesB++;
                    if (snap.lastShield > 0f) absShieldB += snap.lastShield;
                    if (snap.lastHp > 0f) hullDmgDealtA += snap.lastHp;
                }
                if (firstBreachSec < 0f) firstBreachSec = elapsedSec;
                continue;
            }
            if (snap.isTeamA) aliveA++; else aliveB++;
            float curHp = u.health(), curShield = u.shield();
            if (curShield > 0f) { if (snap.isTeamA) shieldNowA = true; else shieldNowB = true; }

            // Strictly separate shield absorption from hull damage (zero double-counting!).
            if (curShield < snap.lastShield) {
                float absorbed = snap.lastShield - curShield;
                if (snap.isTeamA) absShieldA += absorbed; else absShieldB += absorbed;
            }
            if (curHp < snap.lastHp) {
                float hullLoss = snap.lastHp - curHp;
                if (snap.isTeamA) hullDmgDealtB += hullLoss; else hullDmgDealtA += hullLoss;
            } else if (curHp > snap.lastHp) {
                float healed = curHp - snap.lastHp;
                if (snap.isTeamA) healA += healed; else healB += healed;
            }
            snap.lastHp = curHp;
            snap.lastShield = curShield;
        }
        if (shieldNowA) shieldUpA += simDt;
        if (shieldNowB) shieldUpB += simDt;

        // Track structure losses for breach/objective.
        int curStructsA = countScenarioStructs(true);
        int curStructsB = countScenarioStructs(false);
        structsLostA = Math.max(structsLostA, initialStructsA - curStructsA);
        structsLostB = Math.max(structsLostB, initialStructsB - curStructsB);
        if ((structsLostA > 0 || structsLostB > 0) && firstBreachSec < 0f) firstBreachSec = elapsedSec;

        // Check objective, draw, and timeout!
        if (aliveA == 0 && aliveB == 0) {
            finalizeResult("Draw");
        } else if (activeScenario.objective == Objective.DESTROY_STRUCTURE && initialStructsB > 0 && curStructsB == 0) {
            finalizeResult("Team A");
        } else if (activeScenario.objective == Objective.DESTROY_STRUCTURE && initialStructsA > 0 && curStructsA == 0) {
            finalizeResult("Team B");
        } else if (aliveB == 0) {
            finalizeResult("Team A");
        } else if (aliveA == 0) {
            finalizeResult("Team B");
        } else if (elapsedSec >= activeScenario.timeLimitSec) {
            finalizeResult(activeScenario.objective == Objective.SURVIVE_LIMIT ? "Team A" : "Timeout");
        }
    }

    private static int countScenarioStructs(boolean isTeamA) {
        if (Vars.world == null || activeScenario == null) return 0;
        int n = 0;
        for (StructureSpec st : activeScenario.structures) {
            if (st.teamA != isTeamA) continue;
            int tx = (isTeamA ? activeScenario.zoneAX : activeScenario.zoneBX) + st.dx;
            int ty = (isTeamA ? activeScenario.zoneAY : activeScenario.zoneBY) + st.dy;
            Tile t = Vars.world.tile(tx, ty);
            if (t != null && t.build != null && t.team() == (isTeamA ? activeScenario.teamA : activeScenario.teamB)) n++;
        }
        return n;
    }

    private static void finalizeResult(String winner) {
        if (latestResult != null) previousResult = latestResult;
        latestResult = new SimResult(
            activeScenario != null ? activeScenario.title : "Scenario",
            activeScenario != null ? activeScenario.seed : 0L,
            winner, elapsedSec,
            casualtiesA, casualtiesB, structsLostA, structsLostB, firstBreachSec,
            hullDmgDealtA, hullDmgDealtB, absShieldA, absShieldB, healA, healB, shieldUpA, shieldUpB
        );
        phase = "Aborted".equals(winner) ? SimPhase.ABORTED : SimPhase.FINISHED;
    }

    /** Explicit return path restoring the exact pre-simulator source world! */
    public static boolean exitToSourceWorld() {
        if (phase == SimPhase.RUNNING || phase == SimPhase.PAUSED) {
            finalizeResult("Aborted");
        }
        BossEncounterController.onWorldReset();
        TimeControlEngine.resetSpeed();
        clearCounters();

        if (!hasSourceWorld || sourceSnapshotFile == null || !sourceSnapshotFile.exists()) {
            phase = SimPhase.SETUP;
            return false;
        }
        try {
            SaveIO.load(sourceSnapshotFile);
            Vars.state.set(GameState.State.playing);
            PlayModePolicy.onWorldLoaded(Vars.state.rules);
            ExpeditionEngine.onWorldLoaded(Vars.state.rules);
            ArtifactEngine.onWorldLoaded(Vars.state.rules);
            DynamicEventEngine.onWorldLoaded(Vars.state.rules);
            SectorMissionEngine.onWorldLoaded(Vars.state.rules);
            BossEncounterController.onWorldLoaded(Vars.state.rules);
            sourceSnapshotFile.delete();
            sourceSnapshotFile = null;
            hasSourceWorld = false;
            phase = SimPhase.SETUP;
            return true;
        } catch (Throwable t) {
            lastError = "Failed to restore source world: " + t.getMessage();
            return false;
        }
    }

    public static String compareResults(SimResult prev, SimResult curr) {
        if (prev == null || curr == null) return "Run twice to compare results.";
        return "Winner: " + prev.winner + " -> " + curr.winner
            + " | Duration: " + Strings.fixed(prev.durationSec, 1) + "s -> " + Strings.fixed(curr.durationSec, 1) + "s"
            + " | Casualties A/B: " + prev.casualtiesA + "/" + prev.casualtiesB + " -> " + curr.casualtiesA + "/" + curr.casualtiesB
            + " | Hull Dmg A: " + Math.round(prev.hullDamageDealtA) + " -> " + Math.round(curr.hullDamageDealtA)
            + " | Shield Abs A/B: " + Math.round(prev.absorbedByShieldA) + "/" + Math.round(prev.absorbedByShieldB)
            + " -> " + Math.round(curr.absorbedByShieldA) + "/" + Math.round(curr.absorbedByShieldB)
            + "\n" + RERUN_ACCURACY_NOTE;
    }

    public static String exportScenarioJson(SimScenario s) {
        if (s == null) return "{}";
        Json json = new Json(JsonWriter.OutputType.json);
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"id\": ").append(json.toJson(s.id)).append(",\n");
        sb.append("  \"title\": ").append(json.toJson(s.title)).append(",\n");
        sb.append("  \"seed\": ").append(s.seed).append(",\n");
        sb.append("  \"objective\": \"").append(s.objective.name()).append("\",\n");
        sb.append("  \"timeLimitSec\": ").append(s.timeLimitSec).append(",\n");
        sb.append("  \"formationA\": \"").append(s.formationA.name()).append("\",\n");
        sb.append("  \"formationB\": \"").append(s.formationB.name()).append("\",\n");
        sb.append("  \"requiredMods\": {");
        boolean first = true;
        for (var e : s.requiredMods.entries()) {
            if (!first) sb.append(", ");
            sb.append(json.toJson(e.key)).append(": ").append(json.toJson(e.value));
            first = false;
        }
        sb.append("},\n");
        sb.append("  \"unitsA\": [");
        for (int i = 0; i < s.unitsA.size; i++) {
            if (i > 0) sb.append(", ");
            sb.append("{\"unitId\":").append(json.toJson(s.unitsA.get(i).unitId)).append(",\"count\":").append(s.unitsA.get(i).count).append("}");
        }
        sb.append("],\n  \"unitsB\": [");
        for (int i = 0; i < s.unitsB.size; i++) {
            if (i > 0) sb.append(", ");
            sb.append("{\"unitId\":").append(json.toJson(s.unitsB.get(i).unitId)).append(",\"count\":").append(s.unitsB.get(i).count).append("}");
        }
        sb.append("]\n}");
        return sb.toString();
    }

    private static void clearCounters() {
        trackedUnits.clear();
        spawnedReinfIdx.clear();
        initialStructsA = 0; initialStructsB = 0;
        casualtiesA = 0; casualtiesB = 0;
        structsLostA = 0; structsLostB = 0;
        firstBreachSec = -1f;
        hullDmgDealtA = 0f; hullDmgDealtB = 0f;
        absShieldA = 0f; absShieldB = 0f;
        healA = 0f; healB = 0f;
        shieldUpA = 0f; shieldUpB = 0f;
    }

    public static void forceClearForTests() {
        clearCounters();
        latestResult = null;
        previousResult = null;
        activeScenario = null;
        if (sourceSnapshotFile != null && sourceSnapshotFile.exists()) sourceSnapshotFile.delete();
        sourceSnapshotFile = null;
        hasSourceWorld = false;
        phase = SimPhase.SETUP;
    }
}
