package hackustry.game;

import arc.math.*;
import arc.struct.*;
import arc.util.*;
import hackustry.content.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.storage.*;

/**
 * Reusable dynamic event scheduler with seeded timing, safe-zone clamping, boss-intro suppression,
 * warning/active/quiet lifecycle, cleanup, persistence in {@code rules.tags}, and host-only
 * single-claim reward guards (Part 14).
 *
 * Extensible via {@link #registerEventType(EventDef)} so storms, corruption fronts, and
 * temporary portals can be added later without duplicating scheduler logic.
 */
public final class DynamicEventEngine {
    public static final String TAG_SEED = "hackustry.evt.seed";
    public static final String TAG_NEXT_IN = "hackustry.evt.nextIn";
    public static final String TAG_QUIET = "hackustry.evt.quiet";
    public static final String TAG_ACTIVE = "hackustry.evt.active";
    public static final String TAG_CLAIMED = "hackustry.evt.claimed";
    public static final String TAG_SEQ = "hackustry.evt.seq";

    public static final float CORE_SAFE_RADIUS_TILES = 28f;
    public static final float DEFAULT_MIN_INTERVAL = 75f;
    public static final float DEFAULT_MAX_INTERVAL = 120f;
    public static final float DEFAULT_QUIET_PERIOD = 40f;

    public enum Phase {
        IDLE("idle"),
        WARNING("warning"),
        ACTIVE("active"),
        RESOLVED("resolved"),
        EXPIRED("expired");

        public final String id;

        Phase(String id) { this.id = id; }

        public static Phase fromId(String s) {
            for (Phase p : values()) if (p.id.equalsIgnoreCase(s)) return p;
            return IDLE;
        }
    }

    public static final class EventDef {
        public final String id;
        public final String title;
        public final float warningSec;
        public final float durationSec;
        public final String decisionSummary;
        public final String riskSummary;
        public final String rewardSummary;
        public final String ignoredOutcome;
        public final String primaryActionLabel;
        public final String altActionLabel;

        public EventDef(String id, String title, float warningSec, float durationSec,
                        String decisionSummary, String riskSummary, String rewardSummary,
                        String ignoredOutcome, String primaryActionLabel, String altActionLabel) {
            this.id = id;
            this.title = title;
            this.warningSec = warningSec;
            this.durationSec = durationSec;
            this.decisionSummary = decisionSummary;
            this.riskSummary = riskSummary;
            this.rewardSummary = rewardSummary;
            this.ignoredOutcome = ignoredOutcome;
            this.primaryActionLabel = primaryActionLabel;
            this.altActionLabel = altActionLabel;
        }
    }

    public static final class ActiveEvent {
        public final String instanceId;
        public final EventDef def;
        public final int tx;
        public final int ty;
        public Phase phase;
        public float timerSec;
        public String outcome;
        public boolean rewardClaimed;
        public String claimedBy;
        public final Seq<Unit> spawnedUnits = new Seq<>();

        ActiveEvent(String instanceId, EventDef def, int tx, int ty, Phase phase, float timerSec,
                    String outcome, boolean rewardClaimed, String claimedBy) {
            this.instanceId = instanceId;
            this.def = def;
            this.tx = tx;
            this.ty = ty;
            this.phase = phase;
            this.timerSec = timerSec;
            this.outcome = outcome == null ? "" : outcome;
            this.rewardClaimed = rewardClaimed;
            this.claimedBy = claimedBy == null ? "" : claimedBy;
        }
    }

    public static final class EventResult {
        public final boolean ok;
        public final String message;

        EventResult(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }

        static EventResult ok(String msg) { return new EventResult(true, msg); }
        static EventResult fail(String msg) { return new EventResult(false, msg); }
    }

    private static final Seq<EventDef> REGISTRY = new Seq<>();
    private static final ObjectMap<String, EventDef> BY_ID = new ObjectMap<>();
    private static final ObjectSet<String> claimedInstanceIds = new ObjectSet<>();

    private static long seed = 14001L;
    private static int seqCounter = 0;
    private static float nextEventInSec = 90f;
    private static float quietRemainingSec = 0f;
    private static ActiveEvent active = null;
    private static String lastOutcomeSummary = "";

    private DynamicEventEngine() {}

    public static void ensureDefaults() {
        if (!REGISTRY.isEmpty()) return;
        registerEventType(new EventDef(
            "resource-meteor", "Resource Meteor", 15f, 40f,
            "Intercept mid-air (20 Titanium) or wait to harvest ground impact.",
            "Unshielded structures near impact (r=6) take minor shock damage (never core).",
            "+40 Omega Alloy & +25 Hackium (or ore patch on harvest).",
            "Lands harmlessly as smaller remnant ore; bonus alloy forfeited.",
            "Intercept", "Harvest"
        ));
        registerEventType(new EventDef(
            "shielded-convoy", "Shielded Enemy Convoy", 15f, 45f,
            "Engage shielded raiders OR divert with 50 Silicon decoy.",
            "Escaped convoy leaves outer pressure; combat risks frontline units.",
            "+50 Titanium, +30 Omega Alloy & Singularity Fragment artifact.",
            "Convoy escapes; reward forfeited cleanly.",
            "Engage", "Divert (50 Si)"
        ));
        registerEventType(new EventDef(
            "distress-signal", "Distress Signal", 15f, 45f,
            "Mount rescue (30 Cu + 20 Pb) OR quickly salvage the wreck.",
            "Rescue triggers a small 2-unit ambush near the beacon.",
            "Rescue: Aegis Guardian + 25 Aether + Ancient Blueprint. Salvage: +45 Pb, +25 Ti.",
            "Signal fades out; survivor ship lost.",
            "Rescue", "Salvage"
        ));
    }

    public static void registerEventType(EventDef def) {
        if (def == null) return;
        if (!BY_ID.containsKey(def.id)) REGISTRY.add(def);
        BY_ID.put(def.id, def);
    }

    public static Seq<EventDef> registeredTypes() {
        ensureDefaults();
        return REGISTRY;
    }

    public static ActiveEvent activeEvent() {
        return active;
    }

    public static float nextEventInSec() {
        return nextEventInSec;
    }

    public static float quietRemainingSec() {
        return quietRemainingSec;
    }

    public static String lastOutcomeSummary() {
        return lastOutcomeSummary;
    }

    public static boolean isBossIntroWindow() {
        if (Vars.state == null || !Vars.state.isGame()) return false;
        if (Vars.state.rules != null && Vars.state.rules.spawns != null) {
            int upcoming = Vars.state.wave - 1;
            for (SpawnGroup g : Vars.state.rules.spawns) {
                if (g == null || g.type == null || !BossTracker.isBossType(g.type)) continue;
                if (g.getSpawned(upcoming) > 0 || g.getSpawned(upcoming + 1) > 0) return true;
            }
        }
        return false;
    }

    public static boolean isSafeEventTile(int tx, int ty, Team playerTeam) {
        if (Vars.world == null || !Vars.world.tiles.in(tx, ty)) return false;
        Tile t = Vars.world.tile(tx, ty);
        if (t == null || t.floor().isLiquid) return false;
        Team pt = playerTeam != null ? playerTeam : Team.sharded;
        for (CoreBlock.CoreBuild core : pt.cores()) {
            if (Mathf.dst(tx, ty, core.tileX(), core.tileY()) < CORE_SAFE_RADIUS_TILES) return false;
        }
        return true;
    }

    private static int[] pickSafeLocation(Rand rand, Team playerTeam) {
        if (Vars.world == null) return new int[]{60, 60};
        int w = Vars.world.width(), h = Vars.world.height();
        int margin = Math.min(12, Math.max(2, Math.min(w, h) / 6));
        for (int i = 0; i < 400; i++) {
            int x = rand.random(margin, Math.max(margin, w - margin - 1));
            int y = rand.random(margin, Math.max(margin, h - margin - 1));
            if (isSafeEventTile(x, y, playerTeam)) return new int[]{x, y};
        }
        return new int[]{Math.min(w - 2, Math.max(1, w - margin)), Math.min(h - 2, Math.max(1, h - margin))};
    }

    /** Unrestricted-only immediate trigger for testing any registered event type. */
    public static EventResult forceTrigger(String typeId, long customSeed, Team playerTeam) {
        ensureDefaults();
        if (!PlayModePolicy.isHostAuthorized()) return EventResult.fail("Host-only action.");
        if (PlayModePolicy.currentMode() != PlayModePolicy.Mode.UNRESTRICTED) {
            return EventResult.fail("Manual event trigger requires Unrestricted mode.");
        }
        EventDef def = BY_ID.get(typeId);
        if (def == null) return EventResult.fail("Unknown event type: " + typeId);
        if (active != null) forceEndActive("replaced");
        seed = customSeed;
        return spawnEvent(def, new Rand(seed + seqCounter), playerTeam);
    }

    public static EventResult forceEndActive(String outcome) {
        if (active == null) return EventResult.fail("No active dynamic event.");
        cleanupActive(Phase.EXPIRED, outcome != null ? outcome : "ended");
        return EventResult.ok("Ended event (" + lastOutcomeSummary + ").");
    }

    private static EventResult spawnEvent(EventDef def, Rand rand, Team playerTeam) {
        int[] loc = pickSafeLocation(rand, playerTeam);
        String id = def.id + "-" + (++seqCounter);
        active = new ActiveEvent(id, def, loc[0], loc[1], Phase.WARNING, def.warningSec, "", false, "");
        persistCurrentRules();
        return EventResult.ok("Incoming event: " + def.title + " near (" + loc[0] + "," + loc[1] + ") in " + Math.round(def.warningSec) + "s.");
    }

    /** Ticks scheduler timers, warning -> active -> expiry transitions, quiet period & cleanup. */
    public static String tick(float simDeltaSeconds, Team playerTeam) {
        ensureDefaults();
        if (simDeltaSeconds <= 0f || Vars.state == null || !Vars.state.isGame()) return null;
        if (!PlayModePolicy.isHostAuthorized()) return null;

        if (active != null) {
            active.timerSec -= simDeltaSeconds;
            if (active.phase == Phase.WARNING && active.timerSec <= 0f) {
                active.phase = Phase.ACTIVE;
                active.timerSec = active.def.durationSec;
                onEventActivated(active, playerTeam);
                persistCurrentRules();
                return "EVENT ACTIVE: " + active.def.title + " at (" + active.tx + "," + active.ty + ")!";
            }
            if (active.phase == Phase.ACTIVE && active.timerSec <= 0f) {
                String ignored = switch (active.def.id) {
                    case "shielded-convoy" -> "escaped";
                    case "distress-signal" -> "lost";
                    default -> "landed-ignored";
                };
                cleanupActive(Phase.EXPIRED, ignored);
                return "Event expired (" + ignored + "): " + lastOutcomeSummary;
            }
            return null;
        }

        if (quietRemainingSec > 0f) {
            quietRemainingSec = Math.max(0f, quietRemainingSec - simDeltaSeconds);
            return null;
        }

        nextEventInSec -= simDeltaSeconds;
        if (nextEventInSec <= 0f) {
            if (isBossIntroWindow()) {
                nextEventInSec = 15f; // Defer cleanly until after boss intro!
                return null;
            }
            Rand r = new Rand(seed + seqCounter * 7919L);
            EventDef picked = REGISTRY.get(r.random(REGISTRY.size - 1));
            nextEventInSec = r.random(DEFAULT_MIN_INTERVAL, DEFAULT_MAX_INTERVAL);
            return spawnEvent(picked, r, playerTeam).message;
        }
        return null;
    }

    private static void onEventActivated(ActiveEvent ev, Team playerTeam) {
        if (Vars.world == null) return;
        if ("shielded-convoy".equals(ev.def.id)) {
            Unit u = UnitTypes.zenith.spawn(Team.crux, ev.tx * Vars.tilesize, ev.ty * Vars.tilesize);
            u.shield(5000f);
            ev.spawnedUnits.add(u);
        } else if ("resource-meteor".equals(ev.def.id)) {
            Tile t = Vars.world.tile(ev.tx, ev.ty);
            if (t != null && !t.floor().isLiquid && !(t.block() instanceof CoreBlock)) {
                t.setOverlay(HackusatedEnvironment.oreOmegaAlloy);
            }
        }
    }

    /** Host-authorized decision handler guaranteeing a reward can ONLY be claimed once per event instance. */
    public static EventResult resolveDecision(String instanceId, boolean primaryChoice, String actorId, Team playerTeam) {
        if (!PlayModePolicy.isHostAuthorized()) {
            return EventResult.fail("Rewards are granted by the host only.");
        }
        if (active == null || !active.instanceId.equals(instanceId)) {
            return EventResult.fail("Event is no longer active.");
        }
        if (claimedInstanceIds.contains(instanceId) || active.rewardClaimed) {
            return EventResult.fail("Reward already claimed" + (active.claimedBy.isEmpty() ? "." : " by " + active.claimedBy + "."));
        }
        boolean free = PlayModePolicy.currentMode() == PlayModePolicy.Mode.UNRESTRICTED;
        CoreBlock.CoreBuild core = playerTeam != null ? playerTeam.core() : null;
        String outcome;
        String rewardMsg;

        switch (active.def.id) {
            case "resource-meteor" -> {
                if (primaryChoice) {
                    if (!free && (core == null || core.items.get(Items.titanium) < 20)) {
                        return EventResult.fail("Intercept needs 20 Titanium in core.");
                    }
                    if (!free && core != null) core.items.remove(Items.titanium, 20);
                    if (core != null) {
                        core.items.add(HackusatedItems.omegaAlloy, 40);
                        core.items.add(HackusatedItems.hackium, 25);
                    }
                    outcome = "intercepted";
                    rewardMsg = "+40 Omega Alloy, +25 Hackium";
                } else {
                    if (core != null) core.items.add(HackusatedItems.omegaAlloy, 20);
                    outcome = "harvested";
                    rewardMsg = "+20 Omega Alloy (ground impact harvested)";
                }
            }
            case "shielded-convoy" -> {
                if (primaryChoice) {
                    if (core != null) {
                        core.items.add(Items.titanium, 50);
                        core.items.add(HackusatedItems.omegaAlloy, 30);
                    }
                    grantArtifactOnce("singularity-fragment");
                    outcome = "engaged-victory";
                    rewardMsg = "+50 Titanium, +30 Omega Alloy + Singularity Fragment";
                } else {
                    if (!free && (core == null || core.items.get(Items.silicon) < 50)) {
                        return EventResult.fail("Divert requires 50 Silicon.");
                    }
                    if (!free && core != null) core.items.remove(Items.silicon, 50);
                    if (core != null) core.items.add(Items.titanium, 20);
                    outcome = "diverted";
                    rewardMsg = "Convoy diverted (+20 Titanium)";
                }
            }
            case "distress-signal" -> {
                if (primaryChoice) {
                    if (!free && (core == null || core.items.get(Items.copper) < 30 || core.items.get(Items.lead) < 20)) {
                        return EventResult.fail("Rescue needs 30 Copper + 20 Lead.");
                    }
                    if (!free && core != null) {
                        core.items.remove(Items.copper, 30);
                        core.items.remove(Items.lead, 20);
                    }
                    if (core != null) core.items.add(HackusatedItems.aetherCrystal, 25);
                    if (Vars.world != null && HackusatedUnits.aegisGuardian != null) {
                        HackusatedUnits.aegisGuardian.spawn(playerTeam, active.tx * Vars.tilesize, active.ty * Vars.tilesize);
                    }
                    grantArtifactOnce("ancient-blueprint");
                    outcome = "rescued";
                    rewardMsg = "Aegis Guardian + 25 Aether Crystal + Ancient Blueprint";
                } else {
                    if (core != null) {
                        core.items.add(Items.lead, 45);
                        core.items.add(Items.titanium, 25);
                    }
                    outcome = "salvaged";
                    rewardMsg = "+45 Lead, +25 Titanium";
                }
            }
            default -> {
                outcome = primaryChoice ? "resolved-primary" : "resolved-alt";
                rewardMsg = "Event resolved";
            }
        }

        claimedInstanceIds.add(instanceId);
        active.rewardClaimed = true;
        active.claimedBy = actorId == null ? "host" : actorId;
        cleanupActive(Phase.RESOLVED, outcome);
        return EventResult.ok("Resolved (" + outcome + "): " + rewardMsg);
    }

    private static void grantArtifactOnce(String artifactId) {
        if (!ExpeditionEngine.discoveredArtifacts().contains(artifactId)) {
            ExpeditionEngine.discoveredArtifacts().add(artifactId);
            ExpeditionEngine.persistCurrentRules();
        }
    }

    private static void cleanupActive(Phase endPhase, String outcome) {
        if (active == null) return;
        for (Unit u : active.spawnedUnits) {
            if (u != null && u.isAdded() && !u.dead()) u.remove();
        }
        active.spawnedUnits.clear();
        active.phase = endPhase;
        active.outcome = outcome;
        lastOutcomeSummary = active.def.title + " -> " + outcome;
        active = null;
        quietRemainingSec = DEFAULT_QUIET_PERIOD;
        persistCurrentRules();
    }

    public static void persistCurrentRules() {
        if (Vars.state != null && Vars.state.rules != null) persistToRules(Vars.state.rules);
    }

    public static void persistToRules(Rules rules) {
        if (rules == null || rules.tags == null) return;
        rules.tags.put(TAG_SEED, String.valueOf(seed));
        rules.tags.put(TAG_SEQ, String.valueOf(seqCounter));
        rules.tags.put(TAG_NEXT_IN, Strings.fixed(nextEventInSec, 2));
        rules.tags.put(TAG_QUIET, Strings.fixed(quietRemainingSec, 2));
        rules.tags.put(TAG_CLAIMED, claimedInstanceIds.toSeq().toString(","));
        if (active != null) {
            rules.tags.put(TAG_ACTIVE, active.instanceId + "|" + active.def.id + "|"
                + active.tx + "|" + active.ty + "|" + active.phase.id + "|"
                + Strings.fixed(active.timerSec, 2) + "|" + (active.rewardClaimed ? "1" : "0") + "|" + active.claimedBy);
        } else {
            rules.tags.remove(TAG_ACTIVE);
        }
    }

    public static void onWorldLoaded(Rules rules) {
        ensureDefaults();
        active = null;
        claimedInstanceIds.clear();
        if (rules == null || rules.tags == null) return;
        try { seed = Long.parseLong(rules.tags.get(TAG_SEED, "14001")); } catch (Throwable ignored) {}
        try { seqCounter = Integer.parseInt(rules.tags.get(TAG_SEQ, "0")); } catch (Throwable ignored) {}
        try { nextEventInSec = Float.parseFloat(rules.tags.get(TAG_NEXT_IN, "90")); } catch (Throwable ignored) {}
        try { quietRemainingSec = Float.parseFloat(rules.tags.get(TAG_QUIET, "0")); } catch (Throwable ignored) {}
        String rawClaimed = rules.tags.get(TAG_CLAIMED, "");
        if (!rawClaimed.isEmpty()) {
            for (String c : rawClaimed.split(",")) if (!c.trim().isEmpty()) claimedInstanceIds.add(c.trim());
        }
        String rawAct = rules.tags.get(TAG_ACTIVE, "");
        if (!rawAct.isEmpty()) {
            String[] p = rawAct.split("\\|", -1);
            if (p.length >= 6) {
                EventDef def = BY_ID.get(p[1]);
                if (def != null) {
                    active = new ActiveEvent(
                        p[0], def,
                        parseInt(p[2], 40), parseInt(p[3], 40),
                        Phase.fromId(p[4]), parseFloat(p[5], 15f),
                        "", p.length > 6 && "1".equals(p[6]), p.length > 7 ? p[7] : ""
                    );
                }
            }
        }
    }

    public static void onWorldReset() {
        if (active != null) {
            for (Unit u : active.spawnedUnits) {
                if (u != null && u.isAdded() && !u.dead()) u.remove();
            }
        }
        active = null;
        quietRemainingSec = 0f;
        claimedInstanceIds.clear();
        lastOutcomeSummary = "";
    }

    private static int parseInt(String s, int fb) {
        try { return Integer.parseInt(s); } catch (Throwable ignored) { return fb; }
    }

    private static float parseFloat(String s, float fb) {
        try { return Float.parseFloat(s); } catch (Throwable ignored) { return fb; }
    }
}
