package hackustry.game;

import arc.struct.*;
import arc.util.*;
import hackustry.content.*;
import mindustry.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.type.*;

/**
 * Tracks active hostile bosses by explicit UnitType or encounter registration (never HP threshold).
 * Maintains per-boss observed peak shields and clears stale entries on death, team conversion,
 * invalidation, world exit, or reload.
 */
public final class BossTracker {
    private static final ObjectSet<UnitType> explicitBossTypes = new ObjectSet<>();

    private final ObjectSet<Unit> encounterBosses = new ObjectSet<>();
    private final ObjectFloatMap<Unit> maxObservedShields = new ObjectFloatMap<>();
    private final Seq<Unit> active = new Seq<>();
    // Reusable scratch collections to avoid per-frame GC churn in large battles (Part 20).
    private final Seq<Unit> tmpPrev = new Seq<>();
    private final Seq<Unit> tmpStaleEnc = new Seq<>();
    private final ObjectSet<Unit> tmpSeen = new ObjectSet<>();
    private final Seq<Unit> tmpStaleShields = new Seq<>();
    private int scanCooldownTicks = 0;

    private static void ensureDefaultTypes() {
        if (!explicitBossTypes.isEmpty()) return;
        if (HackusatedUnits.wardenPrime != null) explicitBossTypes.add(HackusatedUnits.wardenPrime);
        if (HackusatedUnits.abyssalArchon != null) explicitBossTypes.add(HackusatedUnits.abyssalArchon);
        if (HackusatedUnits.singularityOverlord != null) explicitBossTypes.add(HackusatedUnits.singularityOverlord);
    }

    public static void registerBossType(UnitType type) {
        if (type != null) {
            ensureDefaultTypes();
            explicitBossTypes.add(type);
        }
    }

    public static boolean isBossType(UnitType type) {
        if (type == null) return false;
        ensureDefaultTypes();
        return explicitBossTypes.contains(type);
    }

    public void registerEncounterBoss(Unit unit) {
        if (unit == null || unit.dead() || unit.health() <= 0f || !unit.isAdded()) return;
        encounterBosses.add(unit);
        updateObservedShield(unit);
    }

    public void unregisterEncounterBoss(Unit unit) {
        if (unit == null) return;
        encounterBosses.remove(unit);
        maxObservedShields.remove(unit, 0f);
        active.remove(unit, true);
    }

    public boolean isEncounterBoss(Unit unit) {
        return unit != null && encounterBosses.contains(unit);
    }

    public boolean isBoss(Unit unit) {
        return unit != null && (isBossType(unit.type()) || encounterBosses.contains(unit));
    }

    public static boolean isHostileAlive(Unit unit, Team playerTeam) {
        if (unit == null || !unit.isAdded() || unit.dead() || unit.health() <= 0f) return false;
        Team team = unit.team();
        if (team == null || team == Team.derelict) return false;
        return playerTeam == null || team != playerTeam;
    }

    /** Bounded-interval update: rescans Groups.unit at most every 6 ticks unless invalidated. */
    public boolean updateThrottled(Team playerTeam) {
        if (scanCooldownTicks > 0) {
            scanCooldownTicks--;
            return false;
        }
        scanCooldownTicks = 6;
        return update(playerTeam);
    }

    public void invalidateScan() {
        scanCooldownTicks = 0;
    }

    /**
     * Prunes dead, removed, or converted bosses and rescans Groups.unit for active hostile bosses.
     * Reuses internal scratch buffers to keep steady-state allocation minimal.
     * Returns true if the ordered list of tracked boss instances changed.
     */
    public boolean update(Team playerTeam) {
        if (!Vars.state.isGame()) {
            boolean hadAny = !active.isEmpty() || !encounterBosses.isEmpty() || !maxObservedShields.isEmpty();
            clear();
            return hadAny;
        }

        // Snapshot previous membership before rebuilding using reusable buffer.
        tmpPrev.clear();
        tmpPrev.addAll(active);
        active.clear();

        // Prune dead, detached, or converted encounter registrations.
        tmpStaleEnc.clear();
        for (Unit u : encounterBosses) {
            if (!isHostileAlive(u, playerTeam)) {
                tmpStaleEnc.add(u);
            }
        }
        for (int i = 0; i < tmpStaleEnc.size; i++) {
            Unit u = tmpStaleEnc.get(i);
            encounterBosses.remove(u);
            maxObservedShields.remove(u, 0f);
        }

        // Collect all live hostile bosses by explicit type or encounter registration.
        tmpSeen.clear();
        for (Unit u : Groups.unit) {
            if (!isHostileAlive(u, playerTeam)) continue;
            if (!isBoss(u)) continue;
            if (tmpSeen.add(u)) {
                active.add(u);
                updateObservedShield(u);
            }
        }

        // Drop observed shield records for any boss no longer active.
        tmpStaleShields.clear();
        for (ObjectFloatMap.Entry<Unit> e : maxObservedShields) {
            if (!tmpSeen.contains(e.key)) {
                tmpStaleShields.add(e.key);
            }
        }
        for (int i = 0; i < tmpStaleShields.size; i++) {
            maxObservedShields.remove(tmpStaleShields.get(i), 0f);
        }

        // Deterministic ordering: highest maxHealth first, then ascending unit id.
        active.sort((a, b) -> {
            int cmp = Float.compare(b.maxHealth(), a.maxHealth());
            if (cmp != 0) return cmp;
            return Integer.compare(a.id(), b.id());
        });

        if (tmpPrev.size != active.size) return true;
        for (int i = 0; i < tmpPrev.size; i++) {
            if (tmpPrev.get(i) != active.get(i)) return true;
        }
        return false;
    }

    public Seq<Unit> activeBosses() {
        return active;
    }

    public float maxObservedShield(Unit unit) {
        if (unit == null) return 0f;
        return Math.max(Math.max(0f, unit.shield()), maxObservedShields.get(unit, 0f));
    }

    private void updateObservedShield(Unit unit) {
        float shield = Math.max(0f, unit.shield());
        if (shield > maxObservedShields.get(unit, 0f)) {
            maxObservedShields.put(unit, shield);
        }
    }

    public void clear() {
        encounterBosses.clear();
        maxObservedShields.clear();
        active.clear();
        tmpPrev.clear();
        tmpStaleEnc.clear();
        tmpSeen.clear();
        tmpStaleShields.clear();
        scanCooldownTicks = 0;
    }

    public static String formatHp(float value) {
        float v = Math.max(0f, value);
        if (v >= 1_000_000f) return Strings.fixed(v / 1_000_000f, 1) + "M";
        if (v >= 1_000f) return Strings.fixed(v / 1_000f, 1) + "K";
        return Strings.fixed(v, 0);
    }
}
