package hackustry.game;

import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.world.blocks.storage.*;

/**
 * Predicts upcoming and spawned boss waves using Mindustry v160.9 spawn semantics:
 * - SpawnGroup.canSpawn(pos) is a position filter (tile.pos() or attack-mode core.pos()).
 * - SpawnGroup.getSpawned(wave - 1) is the per-location count for displayed wave W.
 * - WaveEvent fires after Logic.runWave() increments Vars.state.wave.
 * Warns shortly before attack while respecting pauses, handles manual sends/skips,
 * suppresses duplicate alerts for the same wave, and lists all due boss types and counts.
 */
public final class WaveWarningController {
    public static final float DEFAULT_LEAD_TICKS = 15f * 60f;

    @FunctionalInterface
    public interface WarningSink {
        void warn(String message, int wave, boolean immediate);
    }

    private final IntSet warnedWaves = new IntSet();
    private WarningSink sink;

    public void setSink(WarningSink sink) {
        this.sink = sink;
    }

    public void reset() {
        warnedWaves.clear();
    }

    public boolean hasWarned(int displayedWave) {
        return warnedWaves.contains(displayedWave);
    }

    public static float leadTicks(Rules rules) {
        if (rules == null || rules.waveSpacing <= 0f) return DEFAULT_LEAD_TICKS;
        return Math.min(DEFAULT_LEAD_TICKS, Math.max(60f, rules.waveSpacing * 0.5f));
    }

    /**
     * Checks whether the upcoming wave timer has entered the pre-attack warning window.
     * Skips firing new warnings while paused or waiting for enemies.
     */
    public void update(boolean externallyPaused) {
        if (!Vars.state.isGame()) {
            reset();
            return;
        }
        Rules rules = Vars.state.rules;
        if (rules == null || !rules.waves || rules.spawns == null || Vars.state.gameOver) return;
        if (Vars.state.isPaused() || externallyPaused) return;
        if (!rules.waveTimer || (Vars.logic != null && Vars.logic.isWaitingWave())) return;

        int upcomingWave = Vars.state.wave;
        if (upcomingWave < 1 || warnedWaves.contains(upcomingWave)) return;

        float lead = leadTicks(rules);
        if (Vars.state.wavetime <= 0f || Vars.state.wavetime > lead) return;

        OrderedMap<UnitType, Integer> due = dueBossCounts(rules.spawns, upcomingWave);
        if (due.isEmpty()) return;

        warnedWaves.add(upcomingWave);
        int secs = Math.max(1, Mathf.ceil(Vars.state.wavetime / 60f));
        String msg = "BOSS INCOMING (Wave " + upcomingWave + " in " + secs + "s): " + formatBossSummary(due) + "!";
        emit(msg, upcomingWave, false);
    }

    /**
     * Called synchronously from WaveEvent with spawnedWave = Vars.state.wave - 1.
     * Fires immediately for manual sends/skips that bypassed the countdown warning,
     * and suppresses repeats when the wave was already warned.
     */
    public void onWaveSpawned(int spawnedWave) {
        if (!Vars.state.isGame() || spawnedWave < 1) return;
        Rules rules = Vars.state.rules;
        if (rules == null || rules.spawns == null) return;
        if (warnedWaves.contains(spawnedWave)) return;

        OrderedMap<UnitType, Integer> due = dueBossCounts(rules.spawns, spawnedWave);
        if (due.isEmpty()) return;

        warnedWaves.add(spawnedWave);
        String msg = "BOSS WAVE (Wave " + spawnedWave + "): " + formatBossSummary(due) + "!";
        emit(msg, spawnedWave, true);
    }

    private void emit(String message, int wave, boolean immediate) {
        if (sink != null) {
            sink.warn(message, wave, immediate);
        }
    }

    /** Counts eligible spawn positions (Blocks.spawn markers + attack-mode enemy cores) matching group.canSpawn(pos). */
    public static int countEligibleSpawns(SpawnGroup group) {
        if (group == null || group.type == null || Vars.state == null || Vars.state.rules == null || Vars.spawner == null) {
            return 0;
        }
        Rules rules = Vars.state.rules;
        int count = 0;

        if (group.type.flying) {
            // Mirrors WaveSpawner.eachFlyerSpawn(group.spawn, ...).
            for (var tile : Vars.spawner.getSpawns()) {
                if (tile != null && group.canSpawn(tile.pos())) count++;
            }
            if (rules.wavesSpawnAtCores && rules.attackMode && Vars.state.teams.isActive(rules.waveTeam)) {
                for (Building core : rules.waveTeam.data().cores) {
                    if (core != null && group.canSpawn(core.pos())) count++;
                }
            }
        } else {
            // Mirrors WaveSpawner.eachGroundSpawn(group.spawn, ...).
            if (Vars.state.hasSpawns()) {
                for (var tile : Vars.spawner.getSpawns()) {
                    if (tile != null && group.canSpawn(tile.pos())) count++;
                }
            }
            if (rules.wavesSpawnAtCores
                && rules.attackMode
                && Vars.state.teams.isActive(rules.waveTeam)
                && !Vars.state.teams.playerCores().isEmpty()) {
                Building targetCore = Vars.state.teams.playerCores().first();
                for (CoreBlock.CoreBuild core : rules.waveTeam.cores()) {
                    if (core != null && group.canSpawn(core.pos()) && canGroundSpawnFromCore(core, targetCore)) {
                        count++;
                    }
                }
            }
        }
        return count;
    }

    private static boolean canGroundSpawnFromCore(CoreBlock.CoreBuild core, Building targetCore) {
        if (core.commandPos != null) return true;
        if (Vars.world == null) return false;
        Vec2 offset = new Vec2().set(targetCore).sub(core);
        offset.limit(16f + (core.block.size * Vars.tilesize) / 2f * Mathf.sqrt2);
        int w = Vars.world.width();
        int h = Vars.world.height();
        for (int step = 0; step < 30; step++) {
            int tx = World.toTile(core.x + offset.x);
            int ty = World.toTile(core.y + offset.y);
            boolean[] blocked = {false};
            Geometry.circle(tx, ty, w, h, 3, (cx, cy) -> {
                if (Vars.world.solid(cx, cy)) blocked[0] = true;
            });
            if (!blocked[0]) return true;
            offset.setLength(offset.len() + 8.8f);
        }
        return false;
    }

    /** Total units spawned by one group on displayedWave (uses wave - 1 and campaign difficulty scaling). */
    public static int countSpawnedForWave(SpawnGroup group, int displayedWave) {
        if (group == null || group.type == null || displayedWave < 1) return 0;
        int perLocation = group.getSpawned(displayedWave - 1);
        if (perLocation <= 0) return 0;
        if (Vars.state != null && Vars.state.isCampaign() && Vars.state.getPlanet() != null && Vars.state.getPlanet().campaignRules != null) {
            float mult = Vars.state.getPlanet().campaignRules.difficulty.enemySpawnMultiplier;
            perLocation = Math.max(1, group.effect == StatusEffects.boss
                ? (int) (perLocation * mult)
                : Mathf.round(perLocation * mult));
        }
        int locations = countEligibleSpawns(group);
        return perLocation * locations;
    }

    /** Aggregates every explicit boss type and total unit count due on displayedWave. */
    public static OrderedMap<UnitType, Integer> dueBossCounts(Seq<SpawnGroup> spawns, int displayedWave) {
        OrderedMap<UnitType, Integer> result = new OrderedMap<>();
        if (spawns == null || displayedWave < 1) return result;
        for (SpawnGroup group : spawns) {
            if (group == null || !BossTracker.isBossType(group.type)) continue;
            int total = countSpawnedForWave(group, displayedWave);
            if (total <= 0) continue;
            result.put(group.type, result.get(group.type, 0) + total);
        }
        return result;
    }

    public static String formatBossSummary(OrderedMap<UnitType, Integer> due) {
        StringBuilder sb = new StringBuilder();
        for (UnitType type : due.orderedKeys()) {
            int count = due.get(type, 0);
            if (count <= 0) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(type.localizedName).append(" x").append(count);
        }
        return sb.toString();
    }
}
