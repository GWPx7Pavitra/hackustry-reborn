package hackustry.game;

import arc.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import hackustry.content.*;
import mindustry.*;
import mindustry.game.*;
import mindustry.type.*;

/**
 * Post-campaign endgame destination engine for Beyond Singularity — "Aetheris Shard" moon (Part 21).
 *
 * - Unlocks immediately for players who already cleared Null Singularity (zero campaign replay required!).
 * - Drives 3 distinct endgame missions with readable failure conditions & viable recovery paths.
 * - Supports replayable seeded expeditions with optional modifiers, encounter log, results comparison,
 *   Gravity Anchor mastery reward unlock, optional endless mode, and clean return to Hackusis Prime.
 */
public final class BeyondSingularityEngine {
    public static final String KEY_ENDGAME_UNLOCKED = "hackustry-reborn.bs.unlocked";
    public static final String KEY_MASTERY_ANCHOR = "hackustry-reborn.bs.gravityAnchorUnlocked";
    public static final String TAG_RUN = "hackustry.bs.run";
    public static final String TAG_MISSION_PROGRESS = "hackustry.bs.progress";
    public static final String TAG_LOG = "hackustry.bs.log";
    public static final String TAG_ENDLESS = "hackustry.bs.endless";

    public enum Modifier {
        LOW_GRAVITY("Low Gravity", "Units & hazards drift 30% further."),
        DOUBLE_DEBRIS("Double Debris", "2x orbital debris frequency for bonus mastery score."),
        IRON_MAN("No Assists", "Disables assisted refills during expedition run.");

        public final String title;
        public final String desc;
        Modifier(String title, String desc) { this.title = title; this.desc = desc; }
    }

    public static final class MoonMissionDef {
        public final int sectorId;
        public final String presetId;
        public final String title;
        public final String objective;
        public final String failureCondition;
        public final String recoveryPath;

        MoonMissionDef(int sectorId, String presetId, String title, String objective, String failureCondition, String recoveryPath) {
            this.sectorId = sectorId;
            this.presetId = presetId;
            this.title = title;
            this.objective = objective;
            this.failureCondition = failureCondition;
            this.recoveryPath = recoveryPath;
        }
    }

    public static final class RunResult {
        public final long seed;
        public final String route;
        public final float durationSec;
        public final int assistsUsed;
        public final String modifiers;
        public final boolean cleared;

        public RunResult(long seed, String route, float durationSec, int assistsUsed, String modifiers, boolean cleared) {
            this.seed = seed;
            this.route = route;
            this.durationSec = durationSec;
            this.assistsUsed = assistsUsed;
            this.modifiers = modifiers;
            this.cleared = cleared;
        }
    }

    private static final Seq<MoonMissionDef> MISSIONS = Seq.with(
        new MoonMissionDef(0, "orbital-wreck", "1. Orbital Station Wreck",
            "Salvage the damaged orbital station while dodging incoming debris warnings.",
            "Failure: Player core destroyed or station collapse timer hits 0.",
            "Recovery: Emergency salvage beacon buys +60s and drops starter alloy on retry."),
        new MoonMissionDef(1, "relay-corridor", "2. Relay Corridor",
            "Route active power between distant relays while escorting supply convoys.",
            "Failure: Both relays lose power simultaneously or convoy fleet wiped.",
            "Recovery: Rebuild power link / deploy emergency solar bank to restore relay flow."),
        new MoonMissionDef(2, "singularity-fracture", "3. Singularity Fracture",
            "Redirect the moving gravitational hazard into the fortified enemy complex.",
            "Failure: Gravitational hazard drifts onto the player core.",
            "Recovery: Use a powered Gravity Anchor (180/s power) to repulse and re-aim the anomaly.")
    );

    private static long activeSeed = 21001L;
    private static final ObjectSet<Modifier> activeModifiers = new ObjectSet<>();
    private static final Seq<String> encounterLog = new Seq<>();
    private static boolean endlessEnabled = false;
    private static float hazardX = 48f, hazardY = 48f;
    private static float missionProgress = 0f; // 0..100
    private static float elapsedRunSec = 0f;
    private static int assistsUsed = 0;
    private static boolean missionFailed = false;
    private static boolean missionCleared = false;
    private static RunResult lastResult = null;
    private static RunResult prevResult = null;

    private BeyondSingularityEngine() {}

    public static Seq<MoonMissionDef> missions() { return MISSIONS; }
    public static Seq<String> encounterLog() { return encounterLog; }
    public static long activeSeed() { return activeSeed; }
    public static boolean isEndlessEnabled() { return endlessEnabled; }
    public static void setEndlessEnabled(boolean on) { endlessEnabled = on; persistCurrentRules(); }
    public static float missionProgress() { return missionProgress; }
    public static float hazardX() { return hazardX; }
    public static float hazardY() { return hazardY; }
    public static boolean isMissionFailed() { return missionFailed; }
    public static boolean isMissionCleared() { return missionCleared; }
    public static RunResult lastResult() { return lastResult; }
    public static RunResult previousResult() { return prevResult; }

    /**
     * Grants immediate access to Aetheris Shard when Null Singularity is already captured
     * (migrated cleared campaign) — no replay needed!
     */
    public static boolean syncEndgameUnlock(boolean nullSingularityCaptured) {
        if (nullSingularityCaptured || PlayModePolicy.currentMode() == PlayModePolicy.Mode.UNRESTRICTED) {
            if (Core.settings != null) Core.settings.put(KEY_ENDGAME_UNLOCKED, true);
            if (HackusatedPlanets.aetherisShard != null) {
                HackusatedPlanets.aetherisShard.accessible = true;
                HackusatedPlanets.aetherisShard.visible = true;
            }
            if (HackusatedPlanets.orbitalWreck != null) {
                HackusatedPlanets.orbitalWreck.alwaysUnlocked = true;
            }
            return true;
        }
        return isEndgameUnlocked();
    }

    public static boolean isEndgameUnlocked() {
        if (PlayModePolicy.currentMode() == PlayModePolicy.Mode.UNRESTRICTED) return true;
        if (Core.settings != null && Core.settings.getBool(KEY_ENDGAME_UNLOCKED, false)) return true;
        return HackusatedPlanets.nullSingularity != null
            && HackusatedPlanets.nullSingularity.sector != null
            && HackusatedPlanets.nullSingularity.sector.isCaptured();
    }

    public static boolean isGravityAnchorMasteryUnlocked() {
        return PlayModePolicy.currentMode() == PlayModePolicy.Mode.UNRESTRICTED
            || (Core.settings != null && Core.settings.getBool(KEY_MASTERY_ANCHOR, false));
    }

    public static void unlockGravityAnchorReward() {
        if (Core.settings != null) Core.settings.put(KEY_MASTERY_ANCHOR, true);
        if (HackusatedBlocks.gravityAnchor != null) HackusatedBlocks.gravityAnchor.unlock();
        logEvent("Unlocked mastery reward: Gravity Anchor (2x2, 180/s power).");
    }

    public static void startSeededRun(long seed, Seq<Modifier> mods) {
        activeSeed = seed;
        activeModifiers.clear();
        if (mods != null) activeModifiers.addAll(mods);
        encounterLog.clear();
        missionProgress = 0f;
        elapsedRunSec = 0f;
        assistsUsed = 0;
        missionFailed = false;
        missionCleared = false;
        Rand r = new Rand(seed);
        hazardX = r.random(36f, 60f);
        hazardY = r.random(36f, 60f);
        logEvent("Started Beyond Singularity expedition (seed=" + seed + ", mods=" + activeModifiers.size + ").");
        persistCurrentRules();
    }

    public static void advanceProgress(float deltaPct, float simDt) {
        if (missionFailed || missionCleared) return;
        elapsedRunSec += Math.max(0f, simDt);
        missionProgress = Mathf.clamp(missionProgress + deltaPct, 0f, 100f);
        if (missionProgress >= 100f) {
            completeRun("Direct Moon Route");
        }
        persistCurrentRules();
    }

    /** Redirects the moving gravitational hazard (Singularity Fracture) toward (targetX, targetY). */
    public static void redirectHazardToward(float targetX, float targetY, float strength) {
        float dx = targetX - hazardX, dy = targetY - hazardY;
        float len = Mathf.dst(dx, dy);
        if (len > 0.01f) {
            float mult = activeModifiers.contains(Modifier.LOW_GRAVITY) ? 1.3f : 1.0f;
            hazardX += (dx / len) * strength * mult;
            hazardY += (dy / len) * strength * mult;
            logEvent("Redirected gravity hazard to (" + Math.round(hazardX) + "," + Math.round(hazardY) + ").");
            persistCurrentRules();
        }
    }

    public static void failRun(String reason) {
        missionFailed = true;
        logEvent("Run failed: " + reason);
        prevResult = lastResult;
        lastResult = new RunResult(activeSeed, "Failed", elapsedRunSec, assistsUsed, modifierSummary(), false);
        persistCurrentRules();
    }

    public static void retryRun() {
        startSeededRun(activeSeed, activeModifiers.toSeq());
        logEvent("Retried mission with recovery beacon ready.");
    }

    public static void completeRun(String route) {
        missionCleared = true;
        missionProgress = 100f;
        unlockGravityAnchorReward();
        prevResult = lastResult;
        lastResult = new RunResult(activeSeed, route, elapsedRunSec, assistsUsed, modifierSummary(), true);
        logEvent("Expedition cleared (" + route + ", " + Strings.fixed(elapsedRunSec, 1) + "s)!");
        persistCurrentRules();
    }

    public static String compareLastTwoRuns() {
        if (prevResult == null || lastResult == null) return "Complete or retry two runs to compare.";
        return "Time: " + Strings.fixed(prevResult.durationSec, 1) + "s -> " + Strings.fixed(lastResult.durationSec, 1) + "s"
            + " | Route: " + prevResult.route + " -> " + lastResult.route
            + " | Assists: " + prevResult.assistsUsed + " -> " + lastResult.assistsUsed;
    }

    public static void recordAssistUsed() {
        if (activeModifiers.contains(Modifier.IRON_MAN)) return;
        assistsUsed++;
        persistCurrentRules();
    }

    private static String modifierSummary() {
        if (activeModifiers.isEmpty()) return "None";
        StringBuilder sb = new StringBuilder();
        for (Modifier m : activeModifiers) {
            if (sb.length() > 0) sb.append(",");
            sb.append(m.title);
        }
        return sb.toString();
    }

    private static void logEvent(String msg) {
        encounterLog.add(msg);
        if (encounterLog.size > 24) encounterLog.remove(0);
    }

    public static void persistCurrentRules() {
        if (Vars.state != null && Vars.state.rules != null) persistToRules(Vars.state.rules);
    }

    public static void persistToRules(Rules rules) {
        if (rules == null || rules.tags == null) return;
        rules.tags.put(TAG_RUN, activeSeed + "|" + Strings.fixed(elapsedRunSec, 2) + "|"
            + assistsUsed + "|" + (missionFailed ? "1" : "0") + "|" + (missionCleared ? "1" : "0")
            + "|" + Strings.fixed(hazardX, 1) + "|" + Strings.fixed(hazardY, 1));
        rules.tags.put(TAG_MISSION_PROGRESS, Strings.fixed(missionProgress, 1));
        rules.tags.put(TAG_LOG, encounterLog.toString(";"));
        rules.tags.put(TAG_ENDLESS, endlessEnabled ? "1" : "0");
    }

    public static void onWorldLoaded(Rules rules) {
        encounterLog.clear();
        if (rules == null || rules.tags == null) return;
        String raw = rules.tags.get(TAG_RUN, "");
        if (!raw.isEmpty()) {
            String[] p = raw.split("\\|");
            if (p.length >= 7) {
                try {
                    activeSeed = Long.parseLong(p[0]);
                    elapsedRunSec = Float.parseFloat(p[1]);
                    assistsUsed = Integer.parseInt(p[2]);
                    missionFailed = "1".equals(p[3]);
                    missionCleared = "1".equals(p[4]);
                    hazardX = Float.parseFloat(p[5]);
                    hazardY = Float.parseFloat(p[6]);
                } catch (Throwable ignored) {}
            }
        }
        try { missionProgress = Float.parseFloat(rules.tags.get(TAG_MISSION_PROGRESS, "0")); } catch (Throwable ignored) {}
        endlessEnabled = "1".equals(rules.tags.get(TAG_ENDLESS, "0"));
        String rawLog = rules.tags.get(TAG_LOG, "");
        if (!rawLog.isEmpty()) {
            for (String s : rawLog.split(";")) if (!s.trim().isEmpty()) encounterLog.add(s.trim());
        }
    }

    public static void clearForTests() {
        encounterLog.clear();
        activeModifiers.clear();
        missionProgress = 0f;
        elapsedRunSec = 0f;
        assistsUsed = 0;
        missionFailed = false;
        missionCleared = false;
        endlessEnabled = false;
        lastResult = null;
        prevResult = null;
        if (Core.settings != null) {
            Core.settings.remove(KEY_ENDGAME_UNLOCKED);
            Core.settings.remove(KEY_MASTERY_ANCHOR);
        }
    }
}
