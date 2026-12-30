package hackustry.game;

import arc.*;
import arc.math.*;
import arc.struct.*;
import hackustry.content.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.distribution.*;
import mindustry.world.blocks.production.*;
import mindustry.world.blocks.storage.*;

/**
 * Single pinned onboarding goal tracker for Quantum Landing (Sector 0).
 * Persists progress strictly in {@code rules.tags} (zero binary save breakage).
 * Shows one goal at a time, highlights the next missing ingredient, explains
 * why a recipe or beacon is blocked, and handles the NE cache two-branch choice.
 */
public final class OnboardingGoalTracker {
    public static final String TAG_GOAL = "hackustry.ql.goal";
    public static final String TAG_BEACON = "hackustry.ql.beacon";
    public static final String TAG_CHOICE = "hackustry.ql.choice";
    public static final String TAG_FREEZE_CHARGE = "hackustry.ql.freezeCharge";
    public static final String TAG_PRODUCED_ALLOY = "hackustry.ql.omegaAlloySeen";

    public static final int BEACON_ALLOY_COST = 10;
    public static final int CACHE_OFFSET_X = 48;
    public static final int CACHE_OFFSET_Y = 36;

    public enum Goal {
        LOCATE_ORES("1/5 Mine Hackium & Aether Crystal"),
        CONNECT_LOGISTICS("2/5 Connect a Drill & Conveyor"),
        PRODUCE_OMEGA_ALLOY("3/5 Forge Omega Alloy in Crucible"),
        ACTIVATE_BEACON("4/5 Activate the Survey Beacon"),
        CACHE_CHOICE("5/5 Choose Your NE Cache Action"),
        COMPLETE("Milestone Complete");

        public final String title;

        Goal(String title) {
            this.title = title;
        }
    }

    public enum CacheChoice {
        NONE(""),
        FREEZE_CHARGE("freeze"),
        REINFORCE_HOME("reinforce");

        public final String id;

        CacheChoice(String id) {
            this.id = id;
        }

        public static CacheChoice fromId(String s) {
            if ("freeze".equalsIgnoreCase(s)) return FREEZE_CHARGE;
            if ("reinforce".equalsIgnoreCase(s)) return REINFORCE_HOME;
            return NONE;
        }
    }

    public static final class GoalState {
        public final Goal goal;
        public final String detail;
        public final String nextIngredient;
        public final String blockedReason;
        public final float bearingDeg;
        public final float distanceTiles;
        public final int freezeCharges;
        public final CacheChoice choice;

        GoalState(Goal goal, String detail, String nextIngredient, String blockedReason,
                  float bearingDeg, float distanceTiles, int freezeCharges, CacheChoice choice) {
            this.goal = goal;
            this.detail = detail;
            this.nextIngredient = nextIngredient;
            this.blockedReason = blockedReason;
            this.bearingDeg = bearingDeg;
            this.distanceTiles = distanceTiles;
            this.freezeCharges = freezeCharges;
            this.choice = choice;
        }
    }

    private OnboardingGoalTracker() {}

    public static boolean isQuantumLanding(Rules rules) {
        return rules != null
            && rules.sector != null
            && HackusatedPlanets.quantumLanding != null
            && rules.sector.preset == HackusatedPlanets.quantumLanding;
    }

    public static GoalState evaluate(Rules rules, Team team) {
        if (rules == null || team == null) {
            return new GoalState(Goal.COMPLETE, "Start Quantum Landing to begin guided goals.", null, null, 0f, 0f, 0, CacheChoice.NONE);
        }
        StringMap tags = rules.tags != null ? rules.tags : new StringMap();
        boolean beaconActive = "1".equals(tags.get(TAG_BEACON, "0"));
        CacheChoice choice = CacheChoice.fromId(tags.get(TAG_CHOICE, ""));
        int freezeCharges = parseInt(tags.get(TAG_FREEZE_CHARGE, "0"));
        boolean alloySeen = "1".equals(tags.get(TAG_PRODUCED_ALLOY, "0"));

        CoreBlock.CoreBuild core = team.core();
        int hackium = core != null ? core.items.get(HackusatedItems.hackium) : 0;
        int aether = core != null ? core.items.get(HackusatedItems.aetherCrystal) : 0;
        int alloy = core != null ? core.items.get(HackusatedItems.omegaAlloy) : 0;
        if (alloy > 0 && !alloySeen) {
            alloySeen = true;
            if (rules.tags != null) rules.tags.put(TAG_PRODUCED_ALLOY, "1");
        }

        boolean hasDrill = false;
        boolean hasConveyor = false;
        boolean hasCrucible = false;
        boolean hasBeacon = false;
        for (Building b : team.data().buildings) {
            if (b == null || b.block == null) continue;
            if (b.block instanceof Drill) hasDrill = true;
            if (b.block instanceof Conveyor) hasConveyor = true;
            if (b.block == HackusatedBlocks.hackiumCrucible) hasCrucible = true;
            if (b.block == HackusatedBlocks.surveyBeacon) hasBeacon = true;
        }

        float[] bearingDist = computeCacheBearing(team);

        if (choice != CacheChoice.NONE) {
            String note = choice == CacheChoice.FREEZE_CHARGE
                ? (freezeCharges > 0
                    ? "Freeze Charge ready (" + freezeCharges + "x) — activate on wave threat or push to Chrono Canyons."
                    : "Freeze Charge spent. Push toward Chrono Canyons (or build in Omega Ship Fabricator).")
                : "Home reinforced! Push to Chrono Canyons (Aether Bastion is optional).";
            return new GoalState(Goal.COMPLETE, note, null, null, bearingDist[0], bearingDist[1], freezeCharges, choice);
        }

        if (beaconActive) {
            String dir = cardinal(bearingDist[0]);
            String detail = "Beacon locked onto NE cache: " + Math.round(bearingDist[1]) + " tiles " + dir
                + " (" + Math.round(bearingDist[0]) + " deg). Choose Freeze Charge or Reinforce Home.";
            return new GoalState(Goal.CACHE_CHOICE, detail, null, null, bearingDist[0], bearingDist[1], freezeCharges, CacheChoice.NONE);
        }

        // Step 1: ensure starter ores are present in core/discovered.
        if (hackium < 2 || aether < 1) {
            if (!alloySeen && !hasCrucible) {
                String missing = hackium < 2 ? "Hackium (" + hackium + "/2)" : "Aether Crystal (" + aether + "/1)";
                String why = "Hackium Crucible blocked: needs 2 Hackium + 1 Aether Crystal per batch.";
                return new GoalState(Goal.LOCATE_ORES, "Mine starter ore patches around the landing pad.", missing, why, bearingDist[0], bearingDist[1], freezeCharges, choice);
            }
        }

        // Step 2: connect a drill and conveyor.
        if (!hasDrill || !hasConveyor) {
            String missing = !hasDrill ? "Hackium Drill (25 Cu, 15 Pb)" : "Hackusated Conveyor (1 Cu, 1 Hk)";
            String why = !hasDrill
                ? "Automation blocked: build a drill on Hackium or Aether Crystal."
                : "Delivery blocked: place a conveyor leading from the drill toward your core/crucible.";
            return new GoalState(Goal.CONNECT_LOGISTICS, "Automate ore flow into your base.", missing, why, bearingDist[0], bearingDist[1], freezeCharges, choice);
        }

        // Step 3: produce Omega Alloy in Hackium Crucible.
        if (!alloySeen || (alloy < BEACON_ALLOY_COST && !hasBeacon)) {
            String missing;
            String why;
            if (!hasCrucible) {
                missing = "Hackium Crucible (40 Hk, 25 Ae)";
                why = "Recipe blocked: place a Hackium Crucible to fuse 2 Hackium + 1 Aether -> 2 Omega Alloy.";
            } else if (hackium < 2) {
                missing = "Hackium (" + hackium + "/2)";
                why = "Crucible stalled: needs 2 Hackium per craft cycle.";
            } else if (aether < 1) {
                missing = "Aether Crystal (" + aether + "/1)";
                why = "Crucible stalled: needs 1 Aether Crystal per craft cycle.";
            } else {
                missing = "Omega Alloy (" + alloy + "/" + BEACON_ALLOY_COST + ")";
                why = "Survey Beacon requires " + BEACON_ALLOY_COST + " Omega Alloy to activate.";
            }
            return new GoalState(Goal.PRODUCE_OMEGA_ALLOY, "Produce Omega Alloy for the Survey Beacon.", missing, why, bearingDist[0], bearingDist[1], freezeCharges, choice);
        }

        // Step 4: activate the Survey Beacon.
        if (!hasBeacon) {
            String missing = alloy < BEACON_ALLOY_COST ? "Omega Alloy (" + alloy + "/" + BEACON_ALLOY_COST + ")" : "Survey Beacon (10 Alloy, 10 Hk)";
            String why = alloy < BEACON_ALLOY_COST
                ? "Survey Beacon blocked: missing " + (BEACON_ALLOY_COST - alloy) + " Omega Alloy."
                : "Build and tap the Survey Beacon to ping the NE derelict cache.";
            return new GoalState(Goal.ACTIVATE_BEACON, "Deploy and activate a Survey Beacon.", missing, why, bearingDist[0], bearingDist[1], freezeCharges, choice);
        }

        return new GoalState(Goal.ACTIVATE_BEACON,
            "Tap your Survey Beacon to triangulate the NE cache.",
            "Beacon Activation (" + BEACON_ALLOY_COST + " Omega Alloy)",
            alloy < BEACON_ALLOY_COST ? "Blocked: need " + BEACON_ALLOY_COST + " Omega Alloy in core." : null,
            bearingDist[0], bearingDist[1], freezeCharges, choice);
    }

    /** Host-authorized activation of the Survey Beacon consuming the first Omega Alloy batch. */
    public static boolean activateBeacon(Rules rules, Team team) {
        if (!PlayModePolicy.isHostAuthorized() || rules == null || team == null) return false;
        if (rules.tags == null) rules.tags = new StringMap();
        if ("1".equals(rules.tags.get(TAG_BEACON, "0"))) return true;

        CoreBlock.CoreBuild core = team.core();
        if (core == null) return false;
        if (PlayModePolicy.isProgressionEnforced()) {
            if (core.items.get(HackusatedItems.omegaAlloy) < BEACON_ALLOY_COST) return false;
            core.items.remove(HackusatedItems.omegaAlloy, BEACON_ALLOY_COST);
        }
        rules.tags.put(TAG_BEACON, "1");
        rules.tags.put(TAG_GOAL, Goal.CACHE_CHOICE.name());
        return true;
    }

    /** Host-authorized NE cache branch choice (no endgame resources granted in Sector 0). */
    public static boolean chooseCacheOption(Rules rules, Team team, CacheChoice choice) {
        if (!PlayModePolicy.isHostAuthorized() || rules == null || team == null) return false;
        if (choice == null || choice == CacheChoice.NONE) return false;
        if (rules.tags == null) rules.tags = new StringMap();
        if (!"1".equals(rules.tags.get(TAG_BEACON, "0"))) return false;
        if (CacheChoice.fromId(rules.tags.get(TAG_CHOICE, "")) != CacheChoice.NONE) return false;

        rules.tags.put(TAG_CHOICE, choice.id);
        rules.tags.put(TAG_GOAL, Goal.COMPLETE.name());
        if (choice == CacheChoice.FREEZE_CHARGE) {
            rules.tags.put(TAG_FREEZE_CHARGE, "1");
        } else {
            CoreBlock.CoreBuild core = team.core();
            if (core != null) {
                core.items.add(Items.copper, Math.min(120, Math.max(0, core.storageCapacity - core.items.get(Items.copper))));
                core.items.add(Items.lead, Math.min(80, Math.max(0, core.storageCapacity - core.items.get(Items.lead))));
                core.items.add(HackusatedItems.hackium, Math.min(40, Math.max(0, core.storageCapacity - core.items.get(HackusatedItems.hackium))));
                core.items.add(HackusatedItems.aetherCrystal, Math.min(30, Math.max(0, core.storageCapacity - core.items.get(HackusatedItems.aetherCrystal))));
            }
        }
        return true;
    }

    /** Consumes the one-use freeze charge from the NE cache choice, freezing enemy units for 10s. */
    public static int useFreezeCharge(Rules rules, Team playerTeam) {
        if (!PlayModePolicy.isHostAuthorized() || rules == null || playerTeam == null || rules.tags == null) return -1;
        int charges = parseInt(rules.tags.get(TAG_FREEZE_CHARGE, "0"));
        if (charges <= 0) return -1;
        rules.tags.put(TAG_FREEZE_CHARGE, String.valueOf(charges - 1));
        int frozen = 0;
        for (Unit u : Groups.unit) {
            if (u != null && u.team() != playerTeam && !u.dead()) {
                u.apply(HackusatedStatuses.chronoFreeze, 600f);
                frozen++;
            }
        }
        return frozen;
    }

    public static float[] computeCacheBearing(Team team) {
        float originX = 0f, originY = 0f;
        int w = Vars.world != null ? Vars.world.width() : 200;
        int h = Vars.world != null ? Vars.world.height() : 200;
        CoreBlock.CoreBuild core = team != null ? team.core() : null;
        if (core != null) {
            originX = core.tileX();
            originY = core.tileY();
        } else {
            originX = w / 2f;
            originY = h / 2f;
        }
        float cacheX = Math.min(w - 20, originX + CACHE_OFFSET_X);
        float cacheY = Math.min(h - 20, originY + CACHE_OFFSET_Y);
        float dx = cacheX - originX;
        float dy = cacheY - originY;
        float dist = Mathf.dst(dx, dy);
        // Standard math angle in degrees (0 = East, 90 = North, 180 = West, 270 = South).
        float deg = (Mathf.atan2(dy, dx) * Mathf.radiansToDegrees + 360f) % 360f;
        return new float[]{deg, dist};
    }

    public static String cardinal(float angleDeg) {
        // Arc atan2: 0=E, 90=N, 180=W, 270=S.
        float a = (angleDeg % 360f + 360f) % 360f;
        if (a >= 337.5f || a < 22.5f) return "E";
        if (a < 67.5f) return "NE";
        if (a < 112.5f) return "N";
        if (a < 157.5f) return "NW";
        if (a < 202.5f) return "W";
        if (a < 247.5f) return "SW";
        if (a < 292.5f) return "S";
        return "SE";
    }

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
