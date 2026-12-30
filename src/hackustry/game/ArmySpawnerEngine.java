package hackustry.game;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import arc.util.serialization.*;
import mindustry.*;
import mindustry.ai.types.*;
import mindustry.core.*;
import mindustry.entities.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.world.*;

import java.util.*;

/**
 * Headless-testable Army Spawner & Wave Timeline engine (Part 10).
 * Supports mixed squads, source-mod filters, deterministic seeded formations
 * (line, circle, grid, wedge, random), terrain/naval/occupancy/no-spawn/unit-cap
 * validation with nearest valid fallback, tick-spread wave timelines with explicit
 * stop/pause/cancel & live-unit budget, named templates, and per-test tag cleanup.
 */
public final class ArmySpawnerEngine {
    public static final String KEY_TEMPLATES = "hackustry-reborn.army.templates";
    public static final int DEFAULT_LIVE_BUDGET = 120;
    public static final int DEFAULT_BATCH_PER_TICK = 6;

    public enum Formation {
        LINE, CIRCLE, GRID, WEDGE, RANDOM
    }

    public enum Order {
        ATTACK, DEFEND, HOLD, MINE
    }

    public enum QuantityMode {
        TOTAL, PER_MARKER
    }

    public static final class SquadEntry {
        public final String unitId;
        public int count;

        public SquadEntry(String unitId, int count) {
            this.unitId = unitId;
            this.count = Math.max(0, count);
        }
    }

    public static final class ArmyTemplate {
        public String name = "Custom Squad";
        public final Seq<SquadEntry> squad = new Seq<>();
        public int factionId = Team.crux.id;
        public Formation formation = Formation.GRID;
        public float spacing = 24f;
        public float facingDeg = 0f;
        public long seed = 42L;
        public Order order = Order.ATTACK;
        public String statusId = "";
        public float statusDurationSec = 0f;
        public QuantityMode quantityMode = QuantityMode.TOTAL;
        public float originX = 0f;
        public float originY = 0f;
        public Rect noSpawnZone = null;

        public String toJson() {
            Jval root = Jval.newObject();
            root.put("version", 1);
            root.put("name", name);
            root.put("factionId", factionId);
            root.put("formation", formation.name());
            root.put("spacing", spacing);
            root.put("facingDeg", facingDeg);
            root.put("seed", seed);
            root.put("order", order.name());
            root.put("statusId", statusId == null ? "" : statusId);
            root.put("statusDurationSec", statusDurationSec);
            root.put("quantityMode", quantityMode.name());
            Jval arr = Jval.newArray();
            for (SquadEntry e : squad) {
                Jval o = Jval.newObject();
                o.put("unitId", e.unitId);
                o.put("count", e.count);
                arr.add(o);
            }
            root.put("squad", arr);
            return root.toString(Jval.Jformat.formatted);
        }

        public static ArmyTemplate fromJson(String raw) {
            Jval root = Jval.read(raw);
            ArmyTemplate t = new ArmyTemplate();
            t.name = root.getString("name", "Imported Squad");
            t.factionId = root.getInt("factionId", Team.crux.id);
            t.formation = parseEnum(Formation.class, root.getString("formation", "GRID"), Formation.GRID);
            t.spacing = Math.max(4f, root.getFloat("spacing", 24f));
            t.facingDeg = root.getFloat("facingDeg", 0f);
            t.seed = root.getLong("seed", 42L);
            t.order = parseEnum(Order.class, root.getString("order", "ATTACK"), Order.ATTACK);
            t.statusId = root.getString("statusId", "");
            t.statusDurationSec = Math.max(0f, root.getFloat("statusDurationSec", 0f));
            t.quantityMode = parseEnum(QuantityMode.class, root.getString("quantityMode", "TOTAL"), QuantityMode.TOTAL);
            if (root.has("squad") && root.get("squad").isArray()) {
                for (Jval item : root.get("squad").asArray()) {
                    t.squad.add(new SquadEntry(item.getString("unitId", ""), item.getInt("count", 1)));
                }
            }
            return t;
        }
    }

    public static final class PlannedSpawn {
        public final String unitId;
        public final UnitType unitType;
        public final float x;
        public final float y;
        public final float facingDeg;
        public final boolean valid;
        public final String reason;
        public final float suggestedX;
        public final float suggestedY;

        PlannedSpawn(String unitId, UnitType unitType, float x, float y, float facingDeg,
                     boolean valid, String reason, float suggestedX, float suggestedY) {
            this.unitId = unitId;
            this.unitType = unitType;
            this.x = x;
            this.y = y;
            this.facingDeg = facingDeg;
            this.valid = valid;
            this.reason = reason;
            this.suggestedX = suggestedX;
            this.suggestedY = suggestedY;
        }
    }

    public static final class FormationPreview {
        public final Seq<PlannedSpawn> spawns = new Seq<>();
        public final Seq<String> missingUnits = new Seq<>();
        public int validCount;
        public int invalidCount;
        public int requestedTotal;
    }

    public static final class SpawnResult {
        public final String tag;
        public int actualSpawned;
        public int skippedInvalid;
        public int capped;
        public final Seq<String> missingUnits = new Seq<>();

        SpawnResult(String tag) {
            this.tag = tag;
        }
    }

    public static final class TimelineJob {
        public final String id;
        public final String tag;
        public final ArmyTemplate template;
        public final Seq<Vec2> markers;
        public float delayRemainingSec;
        public final float intervalSec;
        public float intervalTimerSec;
        public int remainingReps; // 0 means stop when queue drained (or negative = repeat until stopped)
        public final int liveUnitBudget;
        public final float bossHpMult;
        public final float bossShieldMult;
        public final int batchPerTick;
        public boolean paused;
        public boolean cancelled;
        public boolean finished;
        public int spawnedTotal;
        public int skippedInvalid;
        public int capped;
        public final Seq<PlannedSpawn> pendingQueue = new Seq<>();

        TimelineJob(String id, String tag, ArmyTemplate template, Seq<Vec2> markers,
                    float startDelaySec, float intervalSec, int repetitions, int liveUnitBudget,
                    float bossHpMult, float bossShieldMult, int batchPerTick) {
            this.id = id;
            this.tag = tag;
            this.template = template;
            this.markers = markers != null ? new Seq<>(markers) : new Seq<>();
            this.delayRemainingSec = Math.max(0f, startDelaySec);
            this.intervalSec = Math.max(0.1f, intervalSec);
            this.intervalTimerSec = 0f;
            this.remainingReps = repetitions;
            this.liveUnitBudget = Math.max(1, liveUnitBudget);
            this.bossHpMult = Math.max(0.1f, bossHpMult);
            this.bossShieldMult = Math.max(0f, bossShieldMult);
            this.batchPerTick = Math.max(1, batchPerTick);
        }
    }

    private static final ObjectMap<String, Seq<Unit>> taggedUnits = new ObjectMap<>();
    private static final Seq<TimelineJob> jobs = new Seq<>();
    private static FormationPreview activePreview = null;
    private static int nextJobId = 1;

    private ArmySpawnerEngine() {}

    public static void onWorldReset() {
        jobs.clear();
        taggedUnits.clear();
        activePreview = null;
    }

    public static void setActivePreview(FormationPreview preview) {
        activePreview = preview;
    }

    public static FormationPreview activePreview() {
        return activePreview;
    }

    public static void drawActivePreview() {
        if (Vars.headless || activePreview == null) return;
        for (PlannedSpawn ps : activePreview.spawns) {
            if (ps.valid) {
                Draw.color(Color.valueOf("3df5e6"), 0.75f);
                Lines.circle(ps.x, ps.y, 4f);
            } else {
                Draw.color(Color.valueOf("ff4455"), 0.85f);
                Lines.line(ps.x - 4f, ps.y - 4f, ps.x + 4f, ps.y + 4f);
                Lines.line(ps.x - 4f, ps.y + 4f, ps.x + 4f, ps.y - 4f);
                if (!Float.isNaN(ps.suggestedX)) {
                    Draw.color(Color.valueOf("ffd65c"), 0.7f);
                    Lines.line(ps.x, ps.y, ps.suggestedX, ps.suggestedY);
                    Lines.circle(ps.suggestedX, ps.suggestedY, 3f);
                }
            }
        }
        Draw.reset();
    }

    /** Generates deterministic formation preview with terrain/naval/occupancy/no-spawn checks. */
    public static FormationPreview buildPreview(ArmyTemplate tpl, Seq<Vec2> markers) {
        FormationPreview prev = new FormationPreview();
        if (tpl == null) return prev;
        Team team = Team.get(Mathf.clamp(tpl.factionId, 0, Team.all.length - 1));
        Seq<Vec2> anchors = (markers != null && !markers.isEmpty())
            ? markers
            : Seq.with(new Vec2(tpl.originX, tpl.originY));

        // Build expanded unit list and detect missing unit IDs safely.
        Seq<UnitType> baseUnits = new Seq<>();
        Seq<String> baseIds = new Seq<>();
        for (SquadEntry e : tpl.squad) {
            if (e == null || e.count <= 0) continue;
            UnitType ut = findUnitType(e.unitId);
            if (ut == null) {
                if (!prev.missingUnits.contains(e.unitId)) prev.missingUnits.add(e.unitId);
                continue;
            }
            for (int i = 0; i < e.count; i++) {
                baseUnits.add(ut);
                baseIds.add(e.unitId);
            }
        }

        if (baseUnits.isEmpty()) return prev;
        Rand rng = new Rand(tpl.seed);

        if (tpl.quantityMode == QuantityMode.PER_MARKER) {
            for (Vec2 anchor : anchors) {
                Seq<Vec2> offsets = computeOffsets(tpl.formation, baseUnits.size, tpl.spacing, tpl.facingDeg, rng);
                for (int i = 0; i < baseUnits.size; i++) {
                    addPlanned(prev, baseIds.get(i), baseUnits.get(i),
                        anchor.x + offsets.get(i).x, anchor.y + offsets.get(i).y,
                        tpl.facingDeg, team, tpl.noSpawnZone);
                }
            }
        } else {
            // TOTAL mode: distribute the squad total evenly across markers without multiplying!
            int total = baseUnits.size;
            int mCount = anchors.size;
            int basePer = total / mCount;
            int rem = total % mCount;
            int cursor = 0;
            for (int m = 0; m < mCount && cursor < total; m++) {
                int take = basePer + (m < rem ? 1 : 0);
                if (take <= 0) continue;
                Vec2 anchor = anchors.get(m);
                Seq<Vec2> offsets = computeOffsets(tpl.formation, take, tpl.spacing, tpl.facingDeg, rng);
                for (int j = 0; j < take; j++) {
                    addPlanned(prev, baseIds.get(cursor), baseUnits.get(cursor),
                        anchor.x + offsets.get(j).x, anchor.y + offsets.get(j).y,
                        tpl.facingDeg, team, tpl.noSpawnZone);
                    cursor++;
                }
            }
        }
        prev.requestedTotal = prev.spawns.size;
        return prev;
    }

    private static void addPlanned(FormationPreview prev, String id, UnitType ut,
                                   float x, float y, float facing, Team team, Rect noSpawn) {
        String reason = validateSpawn(ut, x, y, team, noSpawn);
        boolean ok = reason == null;
        float sx = x, sy = y;
        if (!ok) {
            Vec2 alt = findNearestValid(ut, x, y, team, noSpawn);
            sx = alt != null ? alt.x : Float.NaN;
            sy = alt != null ? alt.y : Float.NaN;
            prev.invalidCount++;
        } else {
            prev.validCount++;
        }
        prev.spawns.add(new PlannedSpawn(id, ut, x, y, facing, ok, reason, sx, sy));
    }

    public static Seq<Vec2> computeOffsets(Formation form, int count, float spacing, float facingDeg, Rand rng) {
        Seq<Vec2> out = new Seq<>(count);
        if (count <= 0) return out;
        float cos = Mathf.cosDeg(facingDeg);
        float sin = Mathf.sinDeg(facingDeg);
        float perpX = -sin;
        float perpY = cos;
        int cols = Math.max(1, Mathf.ceil(Mathf.sqrt(count)));

        for (int i = 0; i < count; i++) {
            float lx = 0f, ly = 0f;
            switch (form) {
                case LINE -> {
                    float off = (i - (count - 1) / 2f) * spacing;
                    lx = perpX * off;
                    ly = perpY * off;
                }
                case CIRCLE -> {
                    float radius = Math.max(spacing, (count * spacing) / (Mathf.PI2));
                    float ang = i * (360f / count) + facingDeg;
                    lx = Mathf.cosDeg(ang) * radius;
                    ly = Mathf.sinDeg(ang) * radius;
                }
                case GRID -> {
                    int row = i / cols;
                    int col = i % cols;
                    float rx = (col - (cols - 1) / 2f) * spacing;
                    float ry = -row * spacing;
                    lx = perpX * rx + cos * ry;
                    ly = perpY * rx + sin * ry;
                }
                case WEDGE -> {
                    if (i == 0) {
                        lx = 0f;
                        ly = 0f;
                    } else {
                        int rank = (i + 1) / 2;
                        float side = (i % 2 == 1) ? -1f : 1f;
                        float back = -rank * spacing;
                        float across = side * rank * spacing;
                        lx = cos * back + perpX * across;
                        ly = sin * back + perpY * across;
                    }
                }
                case RANDOM -> {
                    float spread = Math.max(spacing, spacing * Mathf.sqrt(count) * 0.75f);
                    lx = (rng.nextFloat() * 2f - 1f) * spread;
                    ly = (rng.nextFloat() * 2f - 1f) * spread;
                }
            }
            out.add(new Vec2(lx, ly));
        }
        return out;
    }

    /** Returns null if valid, or human-readable rejection reason. */
    public static String validateSpawn(UnitType ut, float wx, float wy, Team team, Rect noSpawn) {
        if (ut == null) return "Missing unit type";
        if (Vars.world == null || Vars.world.tiles == null) return "No world loaded";
        int tx = World.toTile(wx);
        int ty = World.toTile(wy);
        if (!Vars.world.tiles.in(tx, ty)) return "Out of map bounds";
        if (noSpawn != null && noSpawn.contains(wx, wy)) return "Inside no-spawn zone";
        Tile tile = Vars.world.tile(tx, ty);
        if (tile == null) return "Invalid tile";
        if (!ut.flying) {
            if (ut.naval) {
                if (!tile.floor().isLiquid) return "Naval unit requires liquid terrain";
                if (tile.solid() || tile.build != null) return "Occupied/solid tile";
            } else {
                if (tile.floor().isLiquid) return "Ground unit blocked by liquid terrain";
                if (tile.solid() || tile.build != null) return "Blocked by solid block or building";
            }
        }
        return null;
    }

    public static Vec2 findNearestValid(UnitType ut, float wx, float wy, Team team, Rect noSpawn) {
        if (Vars.world == null || Vars.world.tiles == null) return null;
        int ox = World.toTile(wx);
        int oy = World.toTile(wy);
        for (int r = 1; r <= 24; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dy = -r; dy <= r; dy++) {
                    if (Math.max(Math.abs(dx), Math.abs(dy)) != r) continue;
                    int tx = ox + dx;
                    int ty = oy + dy;
                    if (!Vars.world.tiles.in(tx, ty)) continue;
                    float cx = tx * Vars.tilesize;
                    float cy = ty * Vars.tilesize;
                    if (validateSpawn(ut, cx, cy, team, noSpawn) == null) {
                        return new Vec2(cx, cy);
                    }
                }
            }
        }
        return null;
    }

    public static SpawnResult spawnImmediate(ArmyTemplate tpl, Seq<Vec2> markers, String tag) {
        String safeTag = (tag == null || tag.isEmpty()) ? "army-" + (nextJobId++) : tag;
        SpawnResult res = new SpawnResult(safeTag);
        if (!PlayModePolicy.isHostAuthorized() || !PlayModePolicy.isAllowed(PlayModePolicy.Action.FREE_PORTALS)) {
            return res;
        }
        FormationPreview prev = buildPreview(tpl, markers);
        res.missingUnits.addAll(prev.missingUnits);
        Team team = Team.get(Mathf.clamp(tpl.factionId, 0, Team.all.length - 1));
        StatusEffect status = tpl.statusId != null && !tpl.statusId.isEmpty() ? Vars.content.statusEffect(tpl.statusId) : null;

        for (PlannedSpawn ps : prev.spawns) {
            if (!ps.valid) {
                res.skippedInvalid++;
                continue;
            }
            if (!canSpawnUnderCap(team)) {
                res.capped++;
                continue;
            }
            Unit u = spawnOne(ps, team, tpl.order, status, tpl.statusDurationSec, 1f, 1f, safeTag);
            if (u != null) res.actualSpawned++;
        }
        return res;
    }

    public static TimelineJob scheduleTimeline(
        ArmyTemplate tpl, Seq<Vec2> markers, float startDelaySec, float intervalSec,
        int repetitions, int liveUnitBudget, float bossHpMult, float bossShieldMult,
        int batchPerTick, String tag
    ) {
        if (!PlayModePolicy.isHostAuthorized() || !PlayModePolicy.isAllowed(PlayModePolicy.Action.FREE_PORTALS)) {
            return null;
        }
        String id = "job-" + (nextJobId++);
        String safeTag = (tag == null || tag.isEmpty()) ? id : tag;
        TimelineJob job = new TimelineJob(id, safeTag, tpl, markers, startDelaySec, intervalSec,
            repetitions, liveUnitBudget, bossHpMult, bossShieldMult, batchPerTick);
        jobs.add(job);
        return job;
    }

    public static void tick(float deltaSeconds) {
        if (!PlayModePolicy.isHostAuthorized() || deltaSeconds <= 0f) return;
        for (int i = jobs.size - 1; i >= 0; i--) {
            TimelineJob job = jobs.get(i);
            if (job.cancelled || job.finished) {
                job.pendingQueue.clear();
                continue;
            }
            if (job.paused) continue;

            if (job.delayRemainingSec > 0f) {
                job.delayRemainingSec -= deltaSeconds;
                continue;
            }

            // Enqueue next wave batch when interval expires and repetitions remain.
            if (job.pendingQueue.isEmpty()) {
                boolean hasMore = job.remainingReps > 0 || job.remainingReps < 0;
                if (!hasMore) {
                    job.finished = true;
                    continue;
                }
                if (job.intervalTimerSec <= 0f) {
                    FormationPreview prev = buildPreview(job.template, job.markers);
                    job.pendingQueue.addAll(prev.spawns);
                    if (job.remainingReps > 0) job.remainingReps--;
                    job.intervalTimerSec = job.intervalSec;
                } else {
                    job.intervalTimerSec -= deltaSeconds;
                    continue;
                }
            }

            // Drain up to batchPerTick units per tick, respecting live-unit budget and cap.
            Team team = Team.get(Mathf.clamp(job.template.factionId, 0, Team.all.length - 1));
            StatusEffect status = job.template.statusId != null && !job.template.statusId.isEmpty()
                ? Vars.content.statusEffect(job.template.statusId) : null;
            int processed = 0;
            while (!job.pendingQueue.isEmpty() && processed < job.batchPerTick) {
                if (liveCountForTag(job.tag) >= job.liveUnitBudget || !canSpawnUnderCap(team)) {
                    job.capped++;
                    job.pendingQueue.remove(0);
                    processed++;
                    continue;
                }
                PlannedSpawn ps = job.pendingQueue.remove(0);
                if (!ps.valid) {
                    job.skippedInvalid++;
                } else {
                    Unit u = spawnOne(ps, team, job.template.order, status, job.template.statusDurationSec,
                        job.bossHpMult, job.bossShieldMult, job.tag);
                    if (u != null) job.spawnedTotal++;
                }
                processed++;
            }
        }
    }

    public static Seq<TimelineJob> allJobs() {
        return jobs;
    }

    public static boolean cancelJob(String jobId) {
        if (!PlayModePolicy.isHostAuthorized()) return false;
        for (TimelineJob j : jobs) {
            if (j.id.equals(jobId)) {
                j.cancelled = true;
                j.pendingQueue.clear();
                return true;
            }
        }
        return false;
    }

    public static void setJobPaused(String jobId, boolean paused) {
        for (TimelineJob j : jobs) {
            if (j.id.equals(jobId)) j.paused = paused;
        }
    }

    public static void stopAllJobs() {
        for (TimelineJob j : jobs) {
            j.cancelled = true;
            j.pendingQueue.clear();
        }
    }

    /** Removes ONLY units created under the specified test tag. Host-authorized and idempotent. */
    public static int cleanupTag(String tag) {
        if (!PlayModePolicy.isHostAuthorized() || tag == null) return 0;
        Seq<Unit> list = taggedUnits.remove(tag);
        if (list == null) return 0;
        int removed = 0;
        for (Unit u : list) {
            if (u != null && !u.dead()) {
                u.remove();
                removed++;
            }
        }
        return removed;
    }

    public static int liveCountForTag(String tag) {
        Seq<Unit> list = taggedUnits.get(tag);
        if (list == null) return 0;
        int live = 0;
        for (int i = list.size - 1; i >= 0; i--) {
            Unit u = list.get(i);
            if (u == null || u.dead()) list.remove(i);
            else live++;
        }
        return live;
    }

    private static boolean canSpawnUnderCap(Team team) {
        if (Vars.state == null || Vars.state.rules == null || Vars.state.rules.disableUnitCap) return true;
        return team.data().unitCount < Units.getCap(team);
    }

    private static Unit spawnOne(PlannedSpawn ps, Team team, Order order, StatusEffect status,
                                 float statusDurationSec, float bossHpMult, float bossShieldMult, String tag) {
        Unit u = ps.unitType.spawn(team, ps.x, ps.y);
        if (u == null) return null;
        u.rotation(ps.facingDeg);
        if (BossTracker.isBossType(ps.unitType)) {
            u.maxHealth(u.maxHealth() * bossHpMult);
            u.health(u.maxHealth());
            u.shield(u.shield() * bossShieldMult);
        }
        switch (order) {
            case MINE -> u.controller(new MinerAI());
            case DEFEND -> u.controller(new BuilderAI());
            case HOLD -> u.vel.setZero();
            case ATTACK -> { /* keep default combat AI */ }
        }
        if (status != null && statusDurationSec > 0f) {
            u.apply(status, statusDurationSec * 60f);
        }
        Seq<Unit> list = taggedUnits.get(tag);
        if (list == null) {
            list = new Seq<>();
            taggedUnits.put(tag, list);
        }
        list.add(u);
        return u;
    }

    public static void saveNamedTemplate(ArmyTemplate tpl) {
        if (Core.settings == null || tpl == null || tpl.name == null || tpl.name.trim().isEmpty()) return;
        Jval map = readTemplatesMap();
        map.put(tpl.name.trim(), Jval.read(tpl.toJson()));
        Core.settings.put(KEY_TEMPLATES, map.toString(Jval.Jformat.plain));
    }

    public static Seq<String> listNamedTemplates() {
        Seq<String> out = new Seq<>();
        for (var e : readTemplatesMap().asObject()) out.add(e.key);
        out.sort();
        return out;
    }

    public static ArmyTemplate loadNamedTemplate(String name) {
        Jval map = readTemplatesMap();
        return map.has(name) ? ArmyTemplate.fromJson(map.get(name).toString(Jval.Jformat.plain)) : null;
    }

    private static Jval readTemplatesMap() {
        if (Core.settings == null) return Jval.newObject();
        try {
            Jval v = Jval.read(Core.settings.getString(KEY_TEMPLATES, "{}"));
            return v.isObject() ? v : Jval.newObject();
        } catch (Throwable ignored) {
            return Jval.newObject();
        }
    }

    private static UnitType findUnitType(String id) {
        if (id == null || id.isEmpty() || Vars.content == null) return null;
        for (UnitType ut : Vars.content.units()) {
            if (ut != null && id.equals(ut.name)) return ut;
        }
        return null;
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> cls, String raw, E fallback) {
        try {
            return Enum.valueOf(cls, raw.trim().toUpperCase(Locale.ROOT));
        } catch (Throwable ignored) {
            return fallback;
        }
    }
}
