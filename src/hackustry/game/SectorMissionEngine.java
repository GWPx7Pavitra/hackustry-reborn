package hackustry.game;

import arc.struct.*;
import hackustry.content.*;
import hackustry.world.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.type.*;
import mindustry.world.blocks.storage.*;

/**
 * Single authoritative mission definition & state tracker for all 5 Hackusis Prime sectors (Part 15).
 * Drives both live HUD objectives AND {@code CampaignGuideDialog} entries from identical definitions.
 *
 * Preserves existing sector IDs (0..4), existing progress, and keeps Aether Bastion strictly optional.
 * All per-world state persists in {@code rules.tags} ({@code hackustry.msn.*}) with duplicate-reward guards.
 */
public final class SectorMissionEngine {
    public static final String TAG_CHOICE = "hackustry.msn.choice";
    public static final String TAG_OUTCOME = "hackustry.msn.outcome";
    public static final String TAG_OPTIONAL_DONE = "hackustry.msn.optDone";
    public static final String TAG_CLAIMED = "hackustry.msn.claimed";
    public static final String TAG_PYLONS_DOWN = "hackustry.msn.pylons";
    public static final String TAG_RELAYS_DOWN = "hackustry.msn.relays";
    public static final String TAG_CORE_DOWN = "hackustry.msn.coreDown";
    public static final String TAG_BOSS_DOWN = "hackustry.msn.bossDown";
    public static final String TAG_COMPLETED = "hackustry.msn.completed";
    public static final String TAG_LOST = "hackustry.msn.lost";

    public enum VictoryKind {
        SURVIVE_WAVES("Survive Waves"),
        WAVES_AND_BOSS("Survive Waves + Defeat Boss"),
        DESTROY_BASE_AND_BOSS("Destroy Base + Defeat Boss"),
        RELAYS_BASE_AND_BOSS("Break Relays + Destroy Base + Defeat Boss");

        public final String label;

        VictoryKind(String label) { this.label = label; }
    }

    public static final class MissionDef {
        public final int sectorId;
        public final String presetId;
        public final String title;
        public final boolean optionalSector;
        public final String difficultyLabel;
        public final VictoryKind victoryKind;
        public final String unlockCondition;
        public final String resources;
        public final String primaryGoal;
        public final String optionalGoal;
        public final String decisionLabel;
        public final String choiceAId, choiceALabel;
        public final String choiceBId, choiceBLabel;
        public final String threatSummary;
        public final String recoveryNote;

        MissionDef(int sectorId, String presetId, String title, boolean optionalSector,
                   String difficultyLabel, VictoryKind victoryKind, String unlockCondition,
                   String resources, String primaryGoal, String optionalGoal,
                   String decisionLabel, String choiceAId, String choiceALabel,
                   String choiceBId, String choiceBLabel, String threatSummary, String recoveryNote) {
            this.sectorId = sectorId;
            this.presetId = presetId;
            this.title = title;
            this.optionalSector = optionalSector;
            this.difficultyLabel = difficultyLabel;
            this.victoryKind = victoryKind;
            this.unlockCondition = unlockCondition;
            this.resources = resources;
            this.primaryGoal = primaryGoal;
            this.optionalGoal = optionalGoal;
            this.decisionLabel = decisionLabel;
            this.choiceAId = choiceAId;
            this.choiceALabel = choiceALabel;
            this.choiceBId = choiceBId;
            this.choiceBLabel = choiceBLabel;
            this.threatSummary = threatSummary;
            this.recoveryNote = recoveryNote;
        }

        public SectorPreset preset() {
            return switch (sectorId) {
                case 0 -> HackusatedPlanets.quantumLanding;
                case 1 -> HackusatedPlanets.chronoCanyons;
                case 2 -> HackusatedPlanets.aetherBastion;
                case 3 -> HackusatedPlanets.voidTrench;
                case 4 -> HackusatedPlanets.nullSingularity;
                default -> null;
            };
        }
    }

    public static final class MissionView {
        public final MissionDef def;
        public final String currentObjective;
        public final String optionalStatus;
        public final String missingItems;
        public final String outcome;
        public final boolean completed;
        public final boolean rewardsClaimed;

        MissionView(MissionDef def, String currentObjective, String optionalStatus, String missingItems,
                    String outcome, boolean completed, boolean rewardsClaimed) {
            this.def = def;
            this.currentObjective = currentObjective;
            this.optionalStatus = optionalStatus;
            this.missingItems = missingItems;
            this.outcome = outcome;
            this.completed = completed;
            this.rewardsClaimed = rewardsClaimed;
        }
    }

    public static final class ActionResult {
        public final boolean ok;
        public final String message;

        ActionResult(boolean ok, String msg) { this.ok = ok; this.message = msg; }
        static ActionResult ok(String msg) { return new ActionResult(true, msg); }
        static ActionResult fail(String msg) { return new ActionResult(false, msg); }
    }

    private static final Seq<MissionDef> DEFS = new Seq<>();
    private static final ObjectSet<String> claimedRewards = new ObjectSet<>();

    private static int activeSectorId = -1;
    private static String choice = "";
    private static String outcome = "";
    private static boolean optionalDone = false;
    private static int pylonsDown = 0;
    private static int relaysDown = 0;
    private static boolean coreDown = false;
    private static boolean bossDown = false;
    private static boolean completed = false;
    private static boolean lost = false;

    private SectorMissionEngine() {}

    public static void ensureDefinitions() {
        if (!DEFS.isEmpty()) return;
        DEFS.add(new MissionDef(
            0, "quantum-landing", "1. Quantum Landing", false,
            "Diff 1 | Win Wave 10", VictoryKind.SURVIVE_WAVES,
            "Start unlocked",
            "Hackium, Aether Crystal, Hyper Coolant, Molten Hackium",
            "Learn Hackium Crucible, deploy Survey Beacon & survive to Wave 10.",
            "Optional: Resolve the NE derelict cache (can capture sector without taking it).",
            "NE Cache Choice", "freeze", "Freeze Charge", "reinforce", "Reinforce Home",
            "Light waves + optional NE ruin cache",
            "If starter cache is blocked, sector capture completes purely by surviving Wave 10."
        ));
        DEFS.add(new MissionDef(
            1, "chrono-canyons", "2. Chrono Canyons", false,
            "Diff 3 | Win Wave 15", VictoryKind.WAVES_AND_BOSS,
            "Capture Quantum Landing",
            "Chronos Shard, Glitch Dust, Chrono Fluid",
            "Choose Chrono Fluid use, interrupt Warden's charge, survive Wave 15 & defeat Warden Prime.",
            "Optional: Interrupt Warden Prime charge before beam fires (+20 Chronos Shard).",
            "Chrono Fluid Allocation", "production", "Production Boost", "time-field", "Defensive Time Field",
            "Guarded Sentinel outpost + Warden Prime boss wave (w10/15)",
            "If Chrono Fluid pool is unreachable, spending 30 Chronos Shards unlocks the same choice."
        ));
        DEFS.add(new MissionDef(
            2, "aether-bastion", "3. Aether Bastion (Optional)", true,
            "Diff 4 | Win Wave 18", VictoryKind.SURVIVE_WAVES,
            "Optional side sector (Void Trench does NOT require this)",
            "Omega Alloy, Omega Serum springs",
            "Survive 18 heavy air/ground raid waves (skipping keeps main route open).",
            "Optional: Rescue the air-raid convoy (Repair vs Fortify Home).",
            "Air Raid Convoy", "repair-convoy", "Repair Convoy (+Crown / Escort)", "fortify-home", "Fortify Home (+50 Alloy)",
            "Optional side sector — heavy air & ground raids + Sentinel outpost",
            "If convoy is lost or missed, sector capture continues via wave 18 defense."
        ));
        DEFS.add(new MissionDef(
            3, "void-trench", "4. Void Trench", false,
            "Diff 6 | Attack", VictoryKind.DESTROY_BASE_AND_BOSS,
            "Capture Chrono Canyons (Aether Bastion optional)",
            "Voidite, Void Plasma, Null Sludge hazards",
            "Drain hazardous crossing OR fly over AA; destroy twin bases & Abyssal Archon.",
            "Optional: Destroy both visible Archon support pylons (+40 Voidite & Void Engine).",
            "Crossing Strategy", "drain", "Drain Crossing (35 Voidite)", "air-strike", "Airborne Assault",
            "Twin Sentinel fortresses + 2 support pylons + Abyssal Archon",
            "If support pylons are missing in an older save, direct boss & core assault remains valid."
        ));
        DEFS.add(new MissionDef(
            4, "null-singularity", "5. Null Singularity", false,
            "Diff 9 | Attack (Citadel)", VictoryKind.RELAYS_BASE_AND_BOSS,
            "Capture Void Trench",
            "Null Ingot, Quantum Matrix",
            "Breach shield relays, endure reinforcements, destroy Citadel core & defeat Singularity Overlord.",
            "Optional: Clear both shield relays before final boss spawn (+50 Null Ingot).",
            "Final Approach", "relay-breach", "Breach Shield Relays", "direct-push", "Direct Citadel Push",
            "Multi-layered Citadel relays + reinforcement pressure + 500M HP Overlord",
            "If relays are absent, direct core/boss assault works cleanly."
        ));
    }

    public static Seq<MissionDef> definitions() {
        ensureDefinitions();
        return DEFS;
    }

    public static MissionDef definitionForSector(int sectorId) {
        ensureDefinitions();
        for (MissionDef d : DEFS) if (d.sectorId == sectorId) return d;
        return null;
    }

    public static MissionDef definitionForRules(Rules rules) {
        if (rules == null || rules.sector == null) return null;
        SectorPreset p = rules.sector.preset;
        if (p == null) return null;
        for (MissionDef d : definitions()) {
            if (d.preset() == p) return d;
        }
        return null;
    }

    public static boolean isOptionalSector(int sectorId) {
        MissionDef d = definitionForSector(sectorId);
        return d != null && d.optionalSector;
    }

    /** True if the main campaign route allows launching targetSector even if Aether Bastion is skipped. */
    public static boolean canProceedMainRoute(boolean qlCaptured, boolean chronoCaptured, boolean aetherCaptured, boolean voidCaptured, int targetSectorId) {
        return switch (targetSectorId) {
            case 0 -> true;
            case 1 -> qlCaptured;
            case 2 -> chronoCaptured; // Optional side branch
            case 3 -> chronoCaptured; // Void Trench skips Aether Bastion cleanly!
            case 4 -> voidCaptured;
            default -> true;
        };
    }

    public static ActionResult chooseOption(int sectorId, String choiceId, Team team) {
        if (!PlayModePolicy.isHostAuthorized()) return ActionResult.fail("Host-only action.");
        MissionDef def = definitionForSector(sectorId);
        if (def == null) return ActionResult.fail("Unknown mission sector: " + sectorId);
        if (!choice.isEmpty()) return ActionResult.fail("Decision already locked: " + choice);
        if (!def.choiceAId.equals(choiceId) && !def.choiceBId.equals(choiceId)) {
            return ActionResult.fail("Invalid choice '" + choiceId + "' for " + def.title);
        }
        boolean free = PlayModePolicy.currentMode() == PlayModePolicy.Mode.UNRESTRICTED;
        CoreBlock.CoreBuild core = team != null ? team.core() : null;

        // Apply sensible per-sector choice costs & rewards (strictly once!).
        String key = "choice:" + sectorId;
        if (!claimedRewards.contains(key)) {
            if (sectorId == 1) {
                if ("production".equals(choiceId) && core != null) {
                    core.items.add(HackusatedItems.chronosShard, 20);
                } else if ("time-field".equals(choiceId) && core != null) {
                    core.items.add(HackusatedItems.glitchDust, 15);
                }
            } else if (sectorId == 2) {
                if ("repair-convoy".equals(choiceId)) {
                    if (!free && (core == null || core.items.get(Items.copper) < 40 || core.items.get(Items.titanium) < 25)) {
                        return ActionResult.fail("Repair Convoy needs 40 Copper + 25 Titanium.");
                    }
                    if (!free && core != null) {
                        core.items.remove(Items.copper, 40);
                        core.items.remove(Items.titanium, 25);
                    }
                    if (core != null) core.items.add(HackusatedItems.omegaAlloy, 35);
                    grantArtifactOnce("quantum-crown");
                    if (Vars.world != null && HackusatedUnits.aegisGuardian != null) {
                        HackusatedUnits.aegisGuardian.spawn(team, (core != null ? core.x : 80f) + 24f, core != null ? core.y : 80f);
                    }
                    optionalDone = true;
                } else {
                    if (core != null) core.items.add(HackusatedItems.omegaAlloy, 50);
                    optionalDone = true;
                }
            } else if (sectorId == 3 && "drain".equals(choiceId)) {
                if (!free && (core == null || core.items.get(HackusatedItems.voidite) < 35)) {
                    return ActionResult.fail("Drain Crossing needs 35 Voidite.");
                }
                if (!free && core != null) core.items.remove(HackusatedItems.voidite, 35);
            }
            claimedRewards.add(key);
        }

        choice = choiceId;
        persistCurrentRules();
        return ActionResult.ok(def.title + " decision recorded: " + choiceId);
    }

    public static ActionResult recordChargeInterrupted(Team team) {
        if (activeSectorId != 1) return ActionResult.fail("Interrupt challenge belongs to Chrono Canyons.");
        if (optionalDone) return ActionResult.fail("Already credited.");
        optionalDone = true;
        String key = "opt:1:interrupt";
        if (claimedRewards.add(key) && team != null && team.core() != null) {
            team.core().items.add(HackusatedItems.chronosShard, 20);
        }
        persistCurrentRules();
        return ActionResult.ok("Warden Prime charge interrupted! +20 Chronos Shard.");
    }

    public static ActionResult recordPylonDestroyed(Team team) {
        pylonsDown = Math.min(2, pylonsDown + 1);
        if (activeSectorId == 3 && pylonsDown >= 2 && !optionalDone) {
            optionalDone = true;
            String key = "opt:3:pylons";
            if (claimedRewards.add(key)) {
                if (team != null && team.core() != null) team.core().items.add(HackusatedItems.voidite, 40);
                grantArtifactOnce("void-engine");
            }
        }
        persistCurrentRules();
        return ActionResult.ok("Support pylon destroyed (" + pylonsDown + "/2).");
    }

    public static ActionResult recordRelayDestroyed(Team team) {
        relaysDown = Math.min(2, relaysDown + 1);
        if (activeSectorId == 4 && relaysDown >= 2 && !optionalDone) {
            optionalDone = true;
            String key = "opt:4:relays";
            if (claimedRewards.add(key) && team != null && team.core() != null) {
                team.core().items.add(HackusatedItems.nullIngot, 50);
            }
        }
        persistCurrentRules();
        return ActionResult.ok("Citadel shield relay destroyed (" + relaysDown + "/2).");
    }

    /** Null Singularity intentional outcome resolution for early core kill vs boss defeat. */
    public static String recordCoreDestroyed() {
        coreDown = true;
        if (activeSectorId == 4 && !bossDown) {
            outcome = "early-breach";
        } else if (activeSectorId == 4 && bossDown) {
            outcome = "victory";
            completed = true;
        }
        persistCurrentRules();
        return outcome;
    }

    public static String recordBossDefeated() {
        bossDown = true;
        if (activeSectorId == 4 && !coreDown) {
            outcome = "boss-slain";
        } else if (activeSectorId == 4 && coreDown) {
            outcome = "victory";
            completed = true;
        }
        persistCurrentRules();
        return outcome;
    }

    public static ActionResult recordSectorCaptured(boolean lateCapture, Team team) {
        if (completed) {
            return ActionResult.ok("Returning to completed sector — rewards already claimed.");
        }
        completed = true;
        lost = false;
        if (outcome.isEmpty()) outcome = lateCapture ? "late-capture" : "captured";
        String key = "cap:" + activeSectorId;
        if (claimedRewards.add(key) && team != null && team.core() != null) {
            if (activeSectorId == 0) team.core().items.add(HackusatedItems.omegaAlloy, 20);
            else if (activeSectorId == 1) team.core().items.add(HackusatedItems.chronosShard, 30);
            else if (activeSectorId == 2) team.core().items.add(HackusatedItems.omegaAlloy, 40);
            else if (activeSectorId == 3) team.core().items.add(HackusatedItems.voidite, 40);
            else if (activeSectorId == 4) team.core().items.add(HackusatedItems.nullIngot, 100);
        }
        persistCurrentRules();
        return ActionResult.ok("Sector captured (" + outcome + ")! Mission reward granted once.");
    }

    public static void recordSectorLost() {
        lost = true;
        outcome = "lost";
        // Reset only encounter-scoped flags for clean retry; keep claimedRewards to block farming!
        pylonsDown = 0;
        relaysDown = 0;
        coreDown = false;
        bossDown = false;
        persistCurrentRules();
    }

    public static MissionView evaluate(Rules rules, Team team, boolean includeSpoilers) {
        MissionDef def = definitionForRules(rules);
        if (def == null) return null;
        if (completed) {
            return new MissionView(def, "COMPLETED (" + outcome + ") — replayable (rewards claimed).",
                optionalDone ? "Optional complete" : "Optional skipped", null, outcome, true, true);
        }
        if (lost) {
            return new MissionView(def, "Sector lost — retry when ready (earned rewards preserved).",
                "Previous choice: " + (choice.isEmpty() ? "none" : choice), null, outcome, false, !claimedRewards.isEmpty());
        }
        String obj;
        String opt;
        String missing = null;
        if (def.sectorId == 0) {
            OnboardingGoalTracker.GoalState ql = OnboardingGoalTracker.evaluate(rules, team);
            obj = ql.goal.title + " | " + def.victoryKind.label;
            opt = ql.choice != OnboardingGoalTracker.CacheChoice.NONE ? "Optional cache done (" + ql.choice.id + ")" : "Optional NE cache (skip allowed)";
            missing = ql.nextIngredient;
        } else if (def.sectorId == 1) {
            obj = choice.isEmpty() ? "Choose Chrono Fluid allocation (" + def.victoryKind.label + ")" : "Prepare interrupt & defeat Warden Prime (" + choice + ")";
            opt = optionalDone ? "Charge interrupted (+20 Chronos)" : "Optional: Interrupt Warden charge";
        } else if (def.sectorId == 2) {
            obj = "Survive Wave 18 (Optional sector — safe to skip)";
            opt = optionalDone ? "Convoy resolved (" + choice + ")" : "Optional: Repair Convoy vs Fortify Home";
            if (!optionalDone) missing = "40 Cu + 25 Ti to repair convoy";
        } else if (def.sectorId == 3) {
            String pyl = includeSpoilers ? ("Pylons " + pylonsDown + "/2") : (pylonsDown > 0 ? "Pylons " + pylonsDown + "/2" : "Undiscovered support relays");
            obj = (choice.isEmpty() ? "Pick crossing (Drain vs Air)" : "Crossing: " + choice) + " | " + pyl;
            opt = optionalDone ? "Both pylons cleared" : "Optional: Disable Archon support pylons";
            if (choice.isEmpty()) missing = "35 Voidite (for Drain path)";
        } else {
            String rel = includeSpoilers ? ("Relays " + relaysDown + "/2") : (relaysDown > 0 ? "Relays " + relaysDown + "/2" : "Undiscovered shield relays");
            String state = outcome.isEmpty() ? ("Core:" + (coreDown ? "DOWN" : "UP") + " Boss:" + (bossDown ? "DOWN" : "UP")) : outcome;
            obj = rel + " | " + state;
            opt = optionalDone ? "Shield relays breached" : "Optional: Clear relays before Overlord";
        }
        return new MissionView(def, obj, opt, missing, outcome, false, claimedRewards.contains("cap:" + def.sectorId));
    }

    public static String choice() { return choice; }
    public static String outcome() { return outcome; }
    public static boolean isOptionalDone() { return optionalDone; }
    public static boolean isCompleted() { return completed; }
    public static boolean isLost() { return lost; }
    public static int pylonsDown() { return pylonsDown; }
    public static int relaysDown() { return relaysDown; }
    public static boolean isCoreDown() { return coreDown; }
    public static boolean isBossDown() { return bossDown; }
    public static int activeSectorId() { return activeSectorId; }

    private static void grantArtifactOnce(String id) {
        if (!ExpeditionEngine.discoveredArtifacts().contains(id)) {
            ExpeditionEngine.discoveredArtifacts().add(id);
            ExpeditionEngine.persistCurrentRules();
        }
    }

    public static void persistCurrentRules() {
        if (Vars.state != null && Vars.state.rules != null) persistToRules(Vars.state.rules);
    }

    public static void persistToRules(Rules rules) {
        if (rules == null || rules.tags == null) return;
        rules.tags.put(TAG_CHOICE, choice);
        rules.tags.put(TAG_OUTCOME, outcome);
        rules.tags.put(TAG_OPTIONAL_DONE, optionalDone ? "1" : "0");
        rules.tags.put(TAG_CLAIMED, claimedRewards.toSeq().toString(","));
        rules.tags.put(TAG_PYLONS_DOWN, String.valueOf(pylonsDown));
        rules.tags.put(TAG_RELAYS_DOWN, String.valueOf(relaysDown));
        rules.tags.put(TAG_CORE_DOWN, coreDown ? "1" : "0");
        rules.tags.put(TAG_BOSS_DOWN, bossDown ? "1" : "0");
        rules.tags.put(TAG_COMPLETED, completed ? "1" : "0");
        rules.tags.put(TAG_LOST, lost ? "1" : "0");
    }

    public static void onWorldLoaded(Rules rules) {
        ensureDefinitions();
        clearTransient();
        MissionDef def = definitionForRules(rules);
        activeSectorId = def != null ? def.sectorId : -1;
        if (rules == null || rules.tags == null) return;
        choice = rules.tags.get(TAG_CHOICE, "");
        outcome = rules.tags.get(TAG_OUTCOME, "");
        optionalDone = "1".equals(rules.tags.get(TAG_OPTIONAL_DONE, "0"));
        coreDown = "1".equals(rules.tags.get(TAG_CORE_DOWN, "0"));
        bossDown = "1".equals(rules.tags.get(TAG_BOSS_DOWN, "0"));
        completed = "1".equals(rules.tags.get(TAG_COMPLETED, "0"));
        lost = "1".equals(rules.tags.get(TAG_LOST, "0"));
        try { pylonsDown = Integer.parseInt(rules.tags.get(TAG_PYLONS_DOWN, "0")); } catch (Throwable ignored) {}
        try { relaysDown = Integer.parseInt(rules.tags.get(TAG_RELAYS_DOWN, "0")); } catch (Throwable ignored) {}
        String raw = rules.tags.get(TAG_CLAIMED, "");
        if (!raw.isEmpty()) {
            for (String s : raw.split(",")) if (!s.trim().isEmpty()) claimedRewards.add(s.trim());
        }
    }

    public static void onWorldReset() {
        clearTransient();
    }

    private static void clearTransient() {
        activeSectorId = -1;
        choice = "";
        outcome = "";
        optionalDone = false;
        pylonsDown = 0;
        relaysDown = 0;
        coreDown = false;
        bossDown = false;
        completed = false;
        lost = false;
        claimedRewards.clear();
    }
}
