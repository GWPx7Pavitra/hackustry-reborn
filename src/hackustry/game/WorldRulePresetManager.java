package hackustry.game;

import arc.struct.*;
import hackustry.world.*;
import mindustry.game.*;

/**
 * Snapshot-backed rule preset manager for Hackusis/custom singleplayer & host worlds.
 * Captures original world values before the FIRST preset is applied, tracks only the fields
 * actually modified by presets so unrelated manual edits are never clobbered, and clearly
 * separates {@link Preset#RESTORE_ORIGINAL} from {@link Preset#FACTORY_DEFAULTS}.
 */
public final class WorldRulePresetManager {
    public enum Preset {
        FACTORY_DEFAULTS,
        SANDBOX_GOD,
        BOSS_RUSH,
        ULTRA_FAST
    }

    public enum Field {
        INFINITE_RESOURCES,
        INSTANT_BUILD,
        DISABLE_UNIT_CAP,
        WAVES,
        WAVE_TIMER,
        WAVE_SPACING,
        SPAWNS,
        BUILD_SPEED_MULT,
        UNIT_BUILD_SPEED_MULT,
        UNIT_MINE_SPEED_MULT,
        SOLAR_MULT,
        UNIT_DAMAGE_MULT,
        UNIT_HEALTH_MULT,
        BLOCK_HEALTH_MULT,
        TEAM_MULTIPLIERS
    }

    private static final class TeamRuleSnap {
        final float buildSpeedMultiplier;
        final float unitBuildSpeedMultiplier;
        final float unitMineSpeedMultiplier;
        final float unitDamageMultiplier;
        final float unitHealthMultiplier;
        final float blockHealthMultiplier;

        TeamRuleSnap(Rules.TeamRule tr) {
            this.buildSpeedMultiplier = tr.buildSpeedMultiplier;
            this.unitBuildSpeedMultiplier = tr.unitBuildSpeedMultiplier;
            this.unitMineSpeedMultiplier = tr.unitMineSpeedMultiplier;
            this.unitDamageMultiplier = tr.unitDamageMultiplier;
            this.unitHealthMultiplier = tr.unitHealthMultiplier;
            this.blockHealthMultiplier = tr.blockHealthMultiplier;
        }

        void restore(Rules.TeamRule tr) {
            tr.buildSpeedMultiplier = buildSpeedMultiplier;
            tr.unitBuildSpeedMultiplier = unitBuildSpeedMultiplier;
            tr.unitMineSpeedMultiplier = unitMineSpeedMultiplier;
            tr.unitDamageMultiplier = unitDamageMultiplier;
            tr.unitHealthMultiplier = unitHealthMultiplier;
            tr.blockHealthMultiplier = blockHealthMultiplier;
        }
    }

    private static final class Snapshot {
        final Rules ownerRules;
        final boolean infiniteResources;
        final boolean instantBuild;
        final boolean disableUnitCap;
        final boolean waves;
        final boolean waveTimer;
        final float waveSpacing;
        final Seq<SpawnGroup> spawns;
        final float buildSpeedMultiplier;
        final float unitBuildSpeedMultiplier;
        final float unitMineSpeedMultiplier;
        final float solarMultiplier;
        final float unitDamageMultiplier;
        final float unitHealthMultiplier;
        final float blockHealthMultiplier;
        final IntMap<TeamRuleSnap> teamSnaps = new IntMap<>();
        final ObjectSet<Field> touched = new ObjectSet<>();

        Snapshot(Rules rules) {
            this.ownerRules = rules;
            this.infiniteResources = rules.infiniteResources;
            this.instantBuild = rules.instantBuild;
            this.disableUnitCap = rules.disableUnitCap;
            this.waves = rules.waves;
            this.waveTimer = rules.waveTimer;
            this.waveSpacing = rules.waveSpacing;
            this.spawns = copySpawns(rules.spawns);
            this.buildSpeedMultiplier = rules.buildSpeedMultiplier;
            this.unitBuildSpeedMultiplier = rules.unitBuildSpeedMultiplier;
            this.unitMineSpeedMultiplier = rules.unitMineSpeedMultiplier;
            this.solarMultiplier = rules.solarMultiplier;
            this.unitDamageMultiplier = rules.unitDamageMultiplier;
            this.unitHealthMultiplier = rules.unitHealthMultiplier;
            this.blockHealthMultiplier = rules.blockHealthMultiplier;
            for (Team team : Team.all) {
                if (team == null) continue;
                Rules.TeamRule tr = rules.teams.get(team);
                if (tr != null) {
                    teamSnaps.put(team.id, new TeamRuleSnap(tr));
                }
            }
        }
    }

    private static Snapshot snapshot = null;

    private WorldRulePresetManager() {}

    public static boolean hasSnapshot(Rules rules) {
        return snapshot != null && snapshot.ownerRules == rules;
    }

    public static void clear() {
        snapshot = null;
    }

    private static Snapshot ensureSnapshot(Rules rules) {
        if (snapshot == null || snapshot.ownerRules != rules) {
            snapshot = new Snapshot(rules);
        }
        return snapshot;
    }

    public static Seq<SpawnGroup> copySpawns(Seq<SpawnGroup> source) {
        Seq<SpawnGroup> copy = new Seq<>();
        if (source == null) return copy;
        for (SpawnGroup g : source) {
            if (g != null) copy.add(g.copy());
        }
        return copy;
    }

    public static void applyPreset(Rules rules, Preset preset) {
        if (rules == null || preset == null) return;
        Snapshot snap = ensureSnapshot(rules);
        switch (preset) {
            case FACTORY_DEFAULTS -> {
                mark(snap, Field.INFINITE_RESOURCES, Field.INSTANT_BUILD, Field.DISABLE_UNIT_CAP,
                    Field.BUILD_SPEED_MULT, Field.UNIT_BUILD_SPEED_MULT, Field.UNIT_MINE_SPEED_MULT,
                    Field.SOLAR_MULT, Field.UNIT_DAMAGE_MULT, Field.UNIT_HEALTH_MULT, Field.BLOCK_HEALTH_MULT);
                rules.infiniteResources = false;
                rules.instantBuild = false;
                rules.disableUnitCap = false;
                rules.buildSpeedMultiplier = 1f;
                rules.unitBuildSpeedMultiplier = 1f;
                rules.unitMineSpeedMultiplier = 1f;
                rules.solarMultiplier = 1f;
                rules.unitDamageMultiplier = 1f;
                rules.unitHealthMultiplier = 1f;
                rules.blockHealthMultiplier = 1f;
            }
            case SANDBOX_GOD -> {
                mark(snap, Field.INFINITE_RESOURCES, Field.INSTANT_BUILD, Field.DISABLE_UNIT_CAP,
                    Field.BUILD_SPEED_MULT, Field.UNIT_DAMAGE_MULT, Field.UNIT_HEALTH_MULT);
                rules.infiniteResources = true;
                rules.instantBuild = true;
                rules.disableUnitCap = true;
                rules.buildSpeedMultiplier = 20f;
                rules.unitDamageMultiplier = 10f;
                rules.unitHealthMultiplier = 10f;
            }
            case BOSS_RUSH -> {
                mark(snap, Field.WAVES, Field.WAVE_TIMER, Field.WAVE_SPACING, Field.SPAWNS);
                rules.waves = true;
                rules.waveTimer = true;
                rules.waveSpacing = 600f;
                rules.spawns = HackusisPlanetGenerator.buildWaves(4);
            }
            case ULTRA_FAST -> {
                mark(snap, Field.BUILD_SPEED_MULT, Field.UNIT_BUILD_SPEED_MULT,
                    Field.UNIT_MINE_SPEED_MULT, Field.SOLAR_MULT);
                rules.buildSpeedMultiplier = 50f;
                rules.unitBuildSpeedMultiplier = 50f;
                rules.unitMineSpeedMultiplier = 50f;
                rules.solarMultiplier = 20f;
            }
        }
    }

    /** Restores only the fields touched by presets back to their pre-first-preset values. */
    public static boolean restoreOriginal(Rules rules) {
        if (rules == null || snapshot == null || snapshot.ownerRules != rules) return false;
        Snapshot s = snapshot;
        for (Field f : s.touched) {
            switch (f) {
                case INFINITE_RESOURCES -> rules.infiniteResources = s.infiniteResources;
                case INSTANT_BUILD -> rules.instantBuild = s.instantBuild;
                case DISABLE_UNIT_CAP -> rules.disableUnitCap = s.disableUnitCap;
                case WAVES -> rules.waves = s.waves;
                case WAVE_TIMER -> rules.waveTimer = s.waveTimer;
                case WAVE_SPACING -> rules.waveSpacing = s.waveSpacing;
                case SPAWNS -> rules.spawns = copySpawns(s.spawns);
                case BUILD_SPEED_MULT -> rules.buildSpeedMultiplier = s.buildSpeedMultiplier;
                case UNIT_BUILD_SPEED_MULT -> rules.unitBuildSpeedMultiplier = s.unitBuildSpeedMultiplier;
                case UNIT_MINE_SPEED_MULT -> rules.unitMineSpeedMultiplier = s.unitMineSpeedMultiplier;
                case SOLAR_MULT -> rules.solarMultiplier = s.solarMultiplier;
                case UNIT_DAMAGE_MULT -> rules.unitDamageMultiplier = s.unitDamageMultiplier;
                case UNIT_HEALTH_MULT -> rules.unitHealthMultiplier = s.unitHealthMultiplier;
                case BLOCK_HEALTH_MULT -> rules.blockHealthMultiplier = s.blockHealthMultiplier;
                case TEAM_MULTIPLIERS -> {
                    for (IntMap.Entry<TeamRuleSnap> e : s.teamSnaps) {
                        Team t = Team.get(e.key);
                        if (t != null) e.value.restore(rules.teams.get(t));
                    }
                }
            }
        }
        snapshot = null;
        return true;
    }

    /**
     * Records a team's original rule multipliers into the active snapshot before an external
     * preset-style edit touches that team, so Restore Original can recover them too.
     */
    public static void markTeamMultipliersTouched(Rules rules) {
        if (rules == null) return;
        ensureSnapshot(rules).touched.add(Field.TEAM_MULTIPLIERS);
    }

    public static int touchedCount(Rules rules) {
        return hasSnapshot(rules) ? snapshot.touched.size : 0;
    }

    private static void mark(Snapshot snap, Field... fields) {
        for (Field f : fields) snap.touched.add(f);
    }
}
