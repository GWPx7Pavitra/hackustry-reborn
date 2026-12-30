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

    /**
     * Prunes dead, removed, or converted bosses and rescans Groups.unit for active hostile bosses.
     * Returns true if the ordered list of tracked boss instances changed.
     */
    public boolean update(Team playerTeam) {
        if (!Vars.state.isGame()) {
            boolean hadAny = !active.isEmpty() || !encounterBosses.isEmpty() || !maxObservedShields.isEmpty();
            clear();
            return hadAny;
        }

        // Snapshot previous membership before rebuilding.
        Seq<Unit> prev = new Seq<>(active);
        active.clear();

        // Prune dead, detached, or converted encounter registrations.
        Seq<Unit> staleEncounters = new Seq<>();
        for (Unit u : encounterBosses) {
            if (!isHostileAlive(u, playerTeam)) {
                staleEncounters.add(u);
            }
        }
        for (Unit u : staleEncounters) {
            encounterBosses.remove(u);
            maxObservedShields.remove(u, 0f);
        }

        // Collect all live hostile bosses by explicit type or encounter registration.
        ObjectSet<Unit> seen = new ObjectSet<>();
        for (Unit u : Groups.unit) {
            if (!isHostileAlive(u, playerTeam)) continue;
            if (!isBoss(u)) continue;
            if (seen.add(u)) {
                active.add(u);
                updateObservedShield(u);
            }
        }

        // Drop observed shield records for any boss no longer active.
        Seq<Unit> staleShields = new Seq<>();
        for (ObjectFloatMap.Entry<Unit> e : maxObservedShields) {
            if (!seen.contains(e.key)) {
                staleShields.add(e.key);
            }
        }
        for (Unit u : staleShields) {
            maxObservedShields.remove(u, 0f);
        }

        // Deterministic ordering: highest maxHealth first, then ascending unit id.
        active.sort((a, b) -> {
            int cmp = Float.compare(b.maxHealth(), a.maxHealth());
            if (cmp != 0) return cmp;
            return Integer.compare(a.id(), b.id());
        });

        if (prev.size != active.size) return true;
        for (int i = 0; i < prev.size; i++) {
            if (prev.get(i) != active.get(i)) return true;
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
    }

    public static String formatHp(float value) {
        float v = Math.max(0f, value);
        if (v >= 1_000_000f) return Strings.fixed(v / 1_000_000f, 1) + "M";
        if (v >= 1_000f) return Strings.fixed(v / 1_000f, 1) + "K";
        return Strings.fixed(v, 0);
    }
}
