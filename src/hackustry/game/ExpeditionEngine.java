package hackustry.game;

import arc.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import hackustry.content.*;
import hackustry.world.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;
import mindustry.world.blocks.storage.*;

import java.util.*;

/**
 * Reusable expedition, discovery, survey-pulse, waypoint, and outpost-consequence engine (Part 13).
 *
 * All per-world state persists strictly in {@code rules.tags} (zero binary save format breakage):
 * - Seeded optional site layouts (Abandoned Refinery, Crashed Ship, Sealed Bunker)
 * - Fog-of-war-respecting discovery (UNDISCOVERED -> BEARING_ONLY -> DISCOVERED -> RESOLVED)
 * - Repeat-claim protection across save/reload
 * - Outpost capture consequences affecting actual NW Citadel final battle mechanics:
 *   * NE Crystal Bastion -> disables 1 Citadel shield dome & Overlord spawns with 50% shield
 *   * SE Chrono Stronghold -> delays Overlord reinforcements by +3 waves (+50% wave interval)
 *   * SW Void Outpost -> cuts off Citadel repair support (Overlord HP regen drops 650 HP/s -> 0 HP/s)
 *   * Direct NW assault remains possible at all times (0/3 outposts = full boss buffs).
 */
public final class ExpeditionEngine {
    public static final String TAG_SEED = "hackustry.exp.seed";
    public static final String TAG_SITES = "hackustry.exp.sites";
    public static final String TAG_WAYPOINTS = "hackustry.exp.waypoints";
    public static final String TAG_OUTPOSTS = "hackustry.exp.outposts";
    public static final String TAG_ARTIFACTS = "hackustry.exp.artifacts";

    public static final long DEFAULT_ARCHIPELAGO_SEED = 9001L;

    public static final int CORE_X = 180;
    public static final int CORE_Y = 180;
    public static final int NE_OUTPOST_X = 288, NE_OUTPOST_Y = 288;
    public static final int SE_OUTPOST_X = 288, SE_OUTPOST_Y = 72;
    public static final int SW_OUTPOST_X = 72, SW_OUTPOST_Y = 72;
    public static final int NW_CITADEL_X = 72, NW_CITADEL_Y = 288;

    public static final int REFINERY_COPPER_COST = 40;
    public static final int REFINERY_LEAD_COST = 25;
    public static final float FULL_BOSS_REPAIR_PER_SEC = 650f;
    public static final int SE_DELAY_WAVES = 3;
    public static final float SE_INTERVAL_MULT = 1.5f;

    public enum SiteType {
        ABANDONED_REFINERY("refinery", "Abandoned Refinery", "Repair to restore local production (+15 Omega Alloy)."),
        CRASHED_SHIP("crashed-ship", "Crashed Ship", "Salvage materials (+60 Ti, +40 Si, +20 Ae) OR restore as an allied escort."),
        SEALED_BUNKER("sealed-bunker", "Sealed Bunker", "Reroute active power within 10 tiles to unseal and claim an Artifact.");

        public final String id;
        public final String title;
        public final String summary;

        SiteType(String id, String title, String summary) {
            this.id = id;
            this.title = title;
            this.summary = summary;
        }

        public static SiteType fromId(String s) {
            for (SiteType t : values()) {
                if (t.id.equalsIgnoreCase(s)) return t;
            }
            return ABANDONED_REFINERY;
        }
    }

    public enum DiscoveryState {
        UNDISCOVERED("undiscovered"),
        BEARING_ONLY("bearing"),
        DISCOVERED("discovered"),
        RESOLVED("resolved");

        public final String id;

        DiscoveryState(String id) {
            this.id = id;
        }

        public static DiscoveryState fromId(String s) {
            for (DiscoveryState st : values()) {
                if (st.id.equalsIgnoreCase(s)) return st;
            }
            return UNDISCOVERED;
        }
    }

    public static final class ExpeditionSite {
        public final String id;
        public final SiteType type;
        public final int x;
        public final int y;
        public final String artifactRewardId;
        public DiscoveryState state;
        public String choice;
        public boolean claimed;
        public float pulseBearingDeg;
        public float pulseDistTiles;

        public ExpeditionSite(String id, SiteType type, int x, int y, String artifactRewardId,
                              DiscoveryState state, String choice, boolean claimed, float bearing, float dist) {
            this.id = id;
            this.type = type;
            this.x = x;
            this.y = y;
            this.artifactRewardId = artifactRewardId == null ? "" : artifactRewardId;
            this.state = state != null ? state : DiscoveryState.UNDISCOVERED;
            this.choice = choice == null ? "" : choice;
            this.claimed = claimed;
            this.pulseBearingDeg = bearing;
            this.pulseDistTiles = dist;
        }

        public boolean showsExactCoordinates() {
            return state == DiscoveryState.DISCOVERED || state == DiscoveryState.RESOLVED;
        }
    }

    public static final class Waypoint {
        public final String name;
        public final int x;
        public final int y;

        public Waypoint(String name, int x, int y) {
            this.name = name;
            this.x = x;
            this.y = y;
        }
    }

    public static final class OutpostState {
        public boolean neCaptured;
        public boolean seCaptured;
        public boolean swCaptured;
        public boolean neDomeDisabled;
        public boolean seWavesDelayed;

        public int capturedCount() {
            return (neCaptured ? 1 : 0) + (seCaptured ? 1 : 0) + (swCaptured ? 1 : 0);
        }

        public float bossShieldMultiplier() {
            return neCaptured ? 0.5f : 1.0f;
        }

        public int reinforcementDelayWaves() {
            return seCaptured ? SE_DELAY_WAVES : 0;
        }

        public float reinforcementIntervalMultiplier() {
            return seCaptured ? SE_INTERVAL_MULT : 1.0f;
        }

        public float bossRepairPerSecond() {
            return swCaptured ? 0f : FULL_BOSS_REPAIR_PER_SEC;
        }
    }

    public static final class InteractResult {
        public final boolean ok;
        public final String message;

        InteractResult(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }

        static InteractResult ok(String msg) { return new InteractResult(true, msg); }
        static InteractResult fail(String msg) { return new InteractResult(false, msg); }
    }

    private static final String[] ARTIFACT_POOL = {
        "chronos-heart", "void-engine", "quantum-crown", "omega-reactor"
    };

    private static final int[][] MAIN_ROAD_ENDS = {
        {NE_OUTPOST_X, NE_OUTPOST_Y},
        {SE_OUTPOST_X, SE_OUTPOST_Y},
        {SW_OUTPOST_X, SW_OUTPOST_Y},
        {NW_CITADEL_X, NW_CITADEL_Y}
    };

    private static long currentSeed = DEFAULT_ARCHIPELAGO_SEED;
    private static final Seq<ExpeditionSite> sites = new Seq<>();
    private static final Seq<Waypoint> waypoints = new Seq<>();
    private static final Seq<String> artifacts = new Seq<>();
    private static final OutpostState outposts = new OutpostState();
    private static final ObjectSet<Unit> shieldScaledBosses = new ObjectSet<>();
    private static boolean neCoreSeenAlive = false;
    private static boolean seCoreSeenAlive = false;
    private static boolean swCoreSeenAlive = false;

    private ExpeditionEngine() {}

    public static long currentSeed() {
        return currentSeed;
    }

    public static Seq<ExpeditionSite> sites() {
        return sites;
    }

    public static Seq<Waypoint> waypoints() {
        return waypoints;
    }

    public static Seq<String> discoveredArtifacts() {
        return artifacts;
    }

    public static OutpostState outpostState() {
        return outposts;
    }

    public static boolean canAssaultCitadelDirectly() {
        return true;
    }

    public static float completionPercent() {
        if (sites.isEmpty()) return 0f;
        int resolved = 0;
        for (ExpeditionSite s : sites) {
            if (s.state == DiscoveryState.RESOLVED) resolved++;
        }
        return (resolved * 100f) / sites.size;
    }

    // ---- Seeded generation on Archipelago (preserving core, roads, spawns, resources & caches) ----

    public static Seq<ExpeditionSite> placeSeededSites(Tiles tiles, long seed) {
        currentSeed = seed;
        sites.clear();
        waypoints.clear();
        artifacts.clear();
        resetOutpostFlags();

        Rand rand = new Rand(seed ^ 0x5EEDBEEFL);
        SiteType[] required = {SiteType.ABANDONED_REFINERY, SiteType.CRASHED_SHIP, SiteType.SEALED_BUNKER};
        int extraCount = rand.random(0, 2); // 3 to 5 seeded sites per Archipelago expedition!
        Seq<SiteType> plan = new Seq<>();
        for (SiteType t : required) plan.add(t);
        for (int i = 0; i < extraCount; i++) {
            plan.add(SiteType.values()[rand.random(SiteType.values().length - 1)]);
        }

        int artifactIdx = 0;
        int placedIdx = 0;
        for (SiteType type : plan) {
            int[] pos = findValidSiteSpot(tiles, rand, sites);
            if (pos == null) continue;
            int sx = pos[0], sy = pos[1];
            carveSideTrail(tiles, sx, sy);
            stampSiteStructure(tiles, type, sx, sy);
            String artifact = type == SiteType.SEALED_BUNKER
                ? ARTIFACT_POOL[(artifactIdx++) % ARTIFACT_POOL.length] : "";
            float[] bd = bearingAndDist(CORE_X, CORE_Y, sx, sy);
            sites.add(new ExpeditionSite(
                type.id + "-" + (++placedIdx), type, sx, sy, artifact,
                DiscoveryState.UNDISCOVERED, "", false, bd[0], bd[1]
            ));
        }

        if (Vars.state != null && Vars.state.rules != null) {
            persistToRules(Vars.state.rules);
        }
        return new Seq<>(sites);
    }

    private static int[] findValidSiteSpot(Tiles tiles, Rand rand, Seq<ExpeditionSite> existing) {
        int margin = 24;
        for (int attempt = 0; attempt < 1500; attempt++) {
            int x = rand.random(margin, tiles.width - margin - 1);
            int y = rand.random(margin, tiles.height - margin - 1);
            if (!isCandidateSafe(tiles, x, y, existing)) continue;
            return new int[]{x, y};
        }
        // Deterministic fallback scan across quadrants if random probes got unlucky.
        for (int y = margin; y < tiles.height - margin; y += 6) {
            for (int x = margin; x < tiles.width - margin; x += 6) {
                if (isCandidateSafe(tiles, x, y, existing)) return new int[]{x, y};
            }
        }
        return null;
    }

    private static boolean isCandidateSafe(Tiles tiles, int x, int y, Seq<ExpeditionSite> existing) {
        // Keep well clear of Omega Core pad & starter resources.
        if (Mathf.dst(x, y, CORE_X, CORE_Y) < 42f) return false;
        // Keep well clear of all 4 fortresses & spawns.
        for (int[] f : MAIN_ROAD_ENDS) {
            if (Mathf.dst(x, y, f[0], f[1]) < 34f) return false;
        }
        // Keep clear of both derelict caches.
        if (Mathf.dst(x, y, 242, 242) < 22f || Mathf.dst(x, y, 118, 118) < 22f) return false;
        // Keep clear of guaranteed minimum liquid pools and ore patches.
        int[][] reserved = {
            {CORE_X - 28, CORE_Y}, {CORE_X, CORE_Y + 28},
            {CORE_X + 48, CORE_Y + 36}, {CORE_X + 48, CORE_Y - 36},
            {CORE_X - 48, CORE_Y - 36}, {CORE_X - 48, CORE_Y + 36},
            {CORE_X + 40, CORE_Y + 24}, {CORE_X + 40, CORE_Y - 24},
            {CORE_X - 40, CORE_Y - 24}, {CORE_X - 56, CORE_Y - 24},
            {CORE_X - 80, CORE_Y + 108}, {CORE_X - 108, CORE_Y + 80}
        };
        for (int[] r : reserved) {
            if (Mathf.dst(x, y, r[0], r[1]) < 16f) return false;
        }
        // Keep clear of all 4 main diagonal roads (strict clearance so verifyRoads always sees pure plating).
        for (int[] end : MAIN_ROAD_ENDS) {
            if (distPointToSegment(x, y, CORE_X, CORE_Y, end[0], end[1]) < 14f) return false;
        }
        // Keep optional sites spaced cleanly apart from each other.
        for (ExpeditionSite s : existing) {
            if (Mathf.dst(x, y, s.x, s.y) < 26f) return false;
        }
        // Verify candidate pad contains zero existing buildings, spawns, or liquid pools we'd erase.
        for (int dx = -6; dx <= 6; dx++) {
            for (int dy = -6; dy <= 6; dy++) {
                Tile t = tiles.get(x + dx, y + dy);
                if (t == null || t.build != null || t.overlay() == Blocks.spawn || t.floor().isLiquid) {
                    return false;
                }
            }
        }
        return true;
    }

    private static float distPointToSegment(float px, float py, float x1, float y1, float x2, float y2) {
        float vx = x2 - x1, vy = y2 - y1;
        float len2 = vx * vx + vy * vy;
        if (len2 <= 0.0001f) return Mathf.dst(px, py, x1, y1);
        float t = Mathf.clamp(((px - x1) * vx + (py - y1) * vy) / len2, 0f, 1f);
        return Mathf.dst(px, py, x1 + t * vx, y1 + t * vy);
    }

    private static void carveSideTrail(Tiles tiles, int sx, int sy) {
        // Connect site pad to the nearest point on the nearest main diagonal road.
        float bestDist = Float.MAX_VALUE;
        int bestX = CORE_X, bestY = CORE_Y;
        for (int[] end : MAIN_ROAD_ENDS) {
            float vx = end[0] - CORE_X, vy = end[1] - CORE_Y;
            float len2 = vx * vx + vy * vy;
            float t = Mathf.clamp(((sx - CORE_X) * vx + (sy - CORE_Y) * vy) / len2, 0.25f, 0.85f);
            int rx = Math.round(CORE_X + t * vx);
            int ry = Math.round(CORE_Y + t * vy);
            float d = Mathf.dst(sx, sy, rx, ry);
            if (d < bestDist) {
                bestDist = d;
                bestX = rx;
                bestY = ry;
            }
        }
        int steps = Math.max(Math.abs(bestX - sx), Math.abs(bestY - sy));
        for (int i = 0; i <= steps; i++) {
            float f = i / (float) Math.max(1, steps);
            int px = Math.round(Mathf.lerp(sx, bestX, f));
            int py = Math.round(Mathf.lerp(sy, bestY, f));
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    int tx = px + dx, ty = py + dy;
                    if (!tiles.in(tx, ty)) continue;
                    Tile tile = tiles.getn(tx, ty);
                    // Never disturb existing structures, spawns, core pad, or liquid pools!
                    if (tile.build != null || tile.overlay() == Blocks.spawn || tile.floor().isLiquid) continue;
                    if (Mathf.dst(tx, ty, CORE_X, CORE_Y) <= 24f) continue;
                    tile.setFloor(HackusatedEnvironment.singularityPlating);
                    tile.setBlock(Blocks.air);
                }
            }
        }
    }

    /**
     * Stamps distinct visual clues for each site type using ONLY non-counted blocks
     * (never cruxCores, spawns, sentinelDomes, sentinelTurrets, sentinelWalls, or scrapWallLarge).
     */
    private static void stampSiteStructure(Tiles tiles, SiteType type, int sx, int sy) {
        HackusisPlanetGenerator.clearPad(tiles, sx, sy, 6, HackusatedEnvironment.singularityPlating);
        switch (type) {
            case ABANDONED_REFINERY -> {
                tiles.getn(sx - 3, sy - 3).setBlock(Blocks.titaniumWall, Team.derelict, 0);
                tiles.getn(sx + 3, sy - 3).setBlock(Blocks.titaniumWall, Team.derelict, 0);
                tiles.getn(sx - 3, sy + 3).setBlock(Blocks.titaniumWall, Team.derelict, 0);
                tiles.getn(sx + 3, sy + 3).setBlock(Blocks.titaniumWall, Team.derelict, 0);
                // Derelict visual floor marker
                tiles.getn(sx, sy).setFloor((Floor) Blocks.metalFloorDamaged);
                tiles.getn(sx - 1, sy).setFloor((Floor) Blocks.metalFloorDamaged);
                tiles.getn(sx + 1, sy).setFloor((Floor) Blocks.metalFloorDamaged);
                tiles.getn(sx, sy + 2).setBlock(Blocks.siliconSmelter, Team.derelict, 0);
            }
            case CRASHED_SHIP -> {
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        tiles.getn(sx + dx, sy + dy).setFloor((Floor) Blocks.metalFloorDamaged);
                    }
                }
                tiles.getn(sx - 2, sy).setBlock(Blocks.copperWallLarge, Team.derelict, 0);
                tiles.getn(sx + 2, sy + 1).setBlock(Blocks.copperWall, Team.derelict, 0);
                tiles.getn(sx + 1, sy - 2).setBlock(Blocks.copperWall, Team.derelict, 0);
            }
            case SEALED_BUNKER -> {
                for (int dx = -2; dx <= 2; dx++) {
                    if (dx == 0) continue;
                    tiles.getn(sx + dx, sy - 2).setBlock(Blocks.titaniumWall, Team.derelict, 0);
                    tiles.getn(sx + dx, sy + 2).setBlock(Blocks.titaniumWall, Team.derelict, 0);
                }
                tiles.getn(sx, sy - 2).setBlock(Blocks.door, Team.derelict, 0);
                tiles.getn(sx - 2, sy).setBlock(Blocks.battery, Team.derelict, 0);
                tiles.getn(sx + 2, sy).setBlock(Blocks.powerNode, Team.derelict, 0);
                tiles.getn(sx, sy).setFloor((Floor) Blocks.metalFloor);
            }
        }
    }

    // ---- Fog-of-war discovery, survey pulse & custom waypoints ----

    public static boolean isTileVisible(Team team, int x, int y) {
        if (Vars.state == null || Vars.state.rules == null || !Vars.state.rules.fog) return true;
        if (Vars.fogControl == null) return true;
        return Vars.fogControl.isVisibleTile(team, x, y);
    }

    /** Reveals bearing + rough distance band BEFORE revealing exact coordinates (respects fog of war). */
    public static int triggerSurveyPulse(Team team, int originX, int originY) {
        int pinged = 0;
        for (ExpeditionSite s : sites) {
            float[] bd = bearingAndDist(originX, originY, s.x, s.y);
            s.pulseBearingDeg = bd[0];
            s.pulseDistTiles = bd[1];
            if (s.state == DiscoveryState.UNDISCOVERED) {
                s.state = DiscoveryState.BEARING_ONLY;
                pinged++;
            }
            // Only reveal exact location if fog permits seeing the site directly.
            if (s.state == DiscoveryState.BEARING_ONLY && isTileVisible(team, s.x, s.y)) {
                s.state = DiscoveryState.DISCOVERED;
            }
        }
        persistCurrentRules();
        return pinged;
    }

    /** Discovers any site visible under fog of war (or within direct player sight radius 18). */
    public static int refreshVisibility(Team team, float playerX, float playerY) {
        int newlyDiscovered = 0;
        int ptx = Math.round(playerX / Vars.tilesize);
        int pty = Math.round(playerY / Vars.tilesize);
        for (ExpeditionSite s : sites) {
            if (s.state == DiscoveryState.DISCOVERED || s.state == DiscoveryState.RESOLVED) continue;
            boolean inSight = Mathf.dst(ptx, pty, s.x, s.y) <= 18f;
            if (inSight || (Vars.state.rules != null && Vars.state.rules.fog && Vars.fogControl != null && Vars.fogControl.isVisibleTile(team, s.x, s.y))) {
                s.state = DiscoveryState.DISCOVERED;
                newlyDiscovered++;
            }
        }
        if (newlyDiscovered > 0) persistCurrentRules();
        return newlyDiscovered;
    }

    public static void markDiscovered(ExpeditionSite site) {
        if (site != null && (site.state == DiscoveryState.UNDISCOVERED || site.state == DiscoveryState.BEARING_ONLY)) {
            site.state = DiscoveryState.DISCOVERED;
            persistCurrentRules();
        }
    }

    public static boolean addWaypoint(String rawName, int x, int y) {
        String name = (rawName == null || rawName.trim().isEmpty()) ? "Waypoint" : rawName.trim().replace("|", " ").replace(";", " ");
        waypoints.add(new Waypoint(name, x, y));
        persistCurrentRules();
        return true;
    }

    public static boolean removeWaypoint(String name) {
        for (int i = 0; i < waypoints.size; i++) {
            if (waypoints.get(i).name.equals(name)) {
                waypoints.remove(i);
                persistCurrentRules();
                return true;
            }
        }
        return false;
    }

    // ---- Site interactions (with repeat-claim protection & power reroute verification) ----

    public static boolean hasPowerReroute(ExpeditionSite site, Team team) {
        if (site == null || Vars.world == null || team == null) return false;
        for (int dx = -10; dx <= 10; dx++) {
            for (int dy = -10; dy <= 10; dy++) {
                Tile t = Vars.world.tile(site.x + dx, site.y + dy);
                if (t == null || t.build == null || t.team() != team) continue;
                Building b = t.build;
                if (b.power != null && (b.power.status > 0.1f || (b.power.graph != null && b.power.graph.getPowerProduced() > 0f))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Interacts with an optional site. Refuses repeat claims cleanly even after save/reload. */
    public static InteractResult interactSite(String siteId, String branch, Team team) {
        if (!PlayModePolicy.isHostAuthorized()) return InteractResult.fail("Host-only action.");
        ExpeditionSite site = findSite(siteId);
        if (site == null) return InteractResult.fail("Site not found: " + siteId);
        if (site.claimed || site.state == DiscoveryState.RESOLVED) {
            return InteractResult.fail("Already resolved/claimed (" + site.choice + "). Repeat claims blocked.");
        }
        CoreBlock.CoreBuild core = team != null ? team.core() : null;
        boolean free = PlayModePolicy.currentMode() == PlayModePolicy.Mode.UNRESTRICTED;

        switch (site.type) {
            case ABANDONED_REFINERY -> {
                if (!free) {
                    if (core == null || core.items.get(Items.copper) < REFINERY_COPPER_COST || core.items.get(Items.lead) < REFINERY_LEAD_COST) {
                        return InteractResult.fail("Repair requires " + REFINERY_COPPER_COST + " Copper + " + REFINERY_LEAD_COST + " Lead in core.");
                    }
                    core.items.remove(Items.copper, REFINERY_COPPER_COST);
                    core.items.remove(Items.lead, REFINERY_LEAD_COST);
                }
                if (Vars.world != null) {
                    Tile st = Vars.world.tile(site.x, site.y + 2);
                    if (st != null) st.setBlock(Blocks.siliconSmelter, team, 0);
                }
                if (core != null) core.items.add(HackusatedItems.omegaAlloy, 15);
                site.state = DiscoveryState.RESOLVED;
                site.choice = "repaired";
                site.claimed = true;
                persistCurrentRules();
                return InteractResult.ok("Refinery repaired! Restored production smelter + 15 Omega Alloy.");
            }
            case CRASHED_SHIP -> {
                if ("escort".equalsIgnoreCase(branch)) {
                    if (Vars.world != null && HackusatedUnits.aegisGuardian != null) {
                        HackusatedUnits.aegisGuardian.spawn(team, (site.x + 1) * Vars.tilesize, site.y * Vars.tilesize);
                    }
                    site.choice = "escort";
                    site.state = DiscoveryState.RESOLVED;
                    site.claimed = true;
                    persistCurrentRules();
                    return InteractResult.ok("Crashed ship restored as an allied Aegis Guardian escort!");
                } else {
                    if (core != null) {
                        core.items.add(Items.titanium, 60);
                        core.items.add(Items.silicon, 40);
                        core.items.add(HackusatedItems.aetherCrystal, 20);
                    }
                    site.choice = "salvaged";
                    site.state = DiscoveryState.RESOLVED;
                    site.claimed = true;
                    persistCurrentRules();
                    return InteractResult.ok("Salvaged crashed ship: +60 Titanium, +40 Silicon, +20 Aether Crystal.");
                }
            }
            case SEALED_BUNKER -> {
                if (!free && !hasPowerReroute(site, team)) {
                    return InteractResult.fail("Bunker sealed: reroute an energized power block within 10 tiles of (" + site.x + "," + site.y + ").");
                }
                if (Vars.world != null) {
                    Tile door = Vars.world.tile(site.x, site.y - 2);
                    if (door != null && door.block() == Blocks.door) door.setBlock(Blocks.air);
                }
                if (!site.artifactRewardId.isEmpty() && !artifacts.contains(site.artifactRewardId)) {
                    artifacts.add(site.artifactRewardId);
                }
                site.choice = "unsealed";
                site.state = DiscoveryState.RESOLVED;
                site.claimed = true;
                persistCurrentRules();
                return InteractResult.ok("Bunker unsealed! Discovered artifact: " + site.artifactRewardId + ".");
            }
        }
        return InteractResult.fail("Unknown site type.");
    }

    public static ExpeditionSite findSite(String id) {
        for (ExpeditionSite s : sites) {
            if (s.id.equals(id)) return s;
        }
        return null;
    }

    // ---- Outpost capture consequences (ALL 8 combinations + Direct NW route!) ----

    public static void setOutpostCaptured(String id, boolean captured) {
        if ("NE".equalsIgnoreCase(id)) outposts.neCaptured = captured;
        else if ("SE".equalsIgnoreCase(id)) outposts.seCaptured = captured;
        else if ("SW".equalsIgnoreCase(id)) outposts.swCaptured = captured;
        persistCurrentRules();
    }

    /** Detects destroyed Crux outpost cores live on the Archipelago map and triggers exact consequence messages. */
    public static Seq<String> checkOutpostCaptures() {
        Seq<String> events = new Seq<>();
        if (Vars.world == null) return events;

        if (!outposts.neCaptured) {
            if (hasCruxCoreNear(NE_OUTPOST_X, NE_OUTPOST_Y, 10)) neCoreSeenAlive = true;
            else if (neCoreSeenAlive) {
                outposts.neCaptured = true;
                events.add("NE Crystal Bastion captured: Citadel shield layer disabled! Overlord spawns with 50% shield.");
                applyNeShieldDisruption();
                persistCurrentRules();
            }
        }
        if (!outposts.seCaptured) {
            if (hasCruxCoreNear(SE_OUTPOST_X, SE_OUTPOST_Y, 10)) seCoreSeenAlive = true;
            else if (seCoreSeenAlive) {
                outposts.seCaptured = true;
                events.add("SE Chrono Stronghold captured: Reinforcements delayed +" + SE_DELAY_WAVES + " waves (+50% wave interval).");
                applySeReinforcementDelay();
                persistCurrentRules();
            }
        }
        if (!outposts.swCaptured) {
            if (hasCruxCoreNear(SW_OUTPOST_X, SW_OUTPOST_Y, 10)) swCoreSeenAlive = true;
            else if (swCoreSeenAlive) {
                outposts.swCaptured = true;
                events.add("SW Void Outpost captured: Citadel repair support severed! Overlord regen stopped (0 HP/s).");
                persistCurrentRules();
            }
        }
        return events;
    }

    private static boolean hasCruxCoreNear(int cx, int cy, int rad) {
        for (int dx = -rad; dx <= rad; dx++) {
            for (int dy = -rad; dy <= rad; dy++) {
                Tile t = Vars.world.tile(cx + dx, cy + dy);
                if (t != null && t.team() == Team.crux && t.block() instanceof CoreBlock && t.build != null) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Actually disables 1 of the NW Citadel's 2 sentinelDome shield layers when NE is captured! */
    public static int applyNeShieldDisruption() {
        if (!outposts.neCaptured || outposts.neDomeDisabled || Vars.world == null) return 0;
        int removed = 0;
        for (int dx = -16; dx <= 16; dx++) {
            for (int dy = -16; dy <= 16; dy++) {
                Tile t = Vars.world.tile(NW_CITADEL_X + dx, NW_CITADEL_Y + dy);
                if (t != null && t.isCenter() && t.team() == Team.crux && t.block() == HackusatedBlocks.sentinelDome) {
                    t.setBlock(Blocks.air);
                    removed++;
                    outposts.neDomeDisabled = true;
                    persistCurrentRules();
                    return removed;
                }
            }
        }
        outposts.neDomeDisabled = true;
        persistCurrentRules();
        return removed;
    }

    /** Actually delays Singularity Overlord reinforcement SpawnGroups when SE is captured! */
    public static int applySeReinforcementDelay() {
        if (!outposts.seCaptured || outposts.seWavesDelayed || Vars.state == null || Vars.state.rules == null) return 0;
        int delayed = 0;
        if (Vars.state.rules.spawns != null) {
            for (SpawnGroup g : Vars.state.rules.spawns) {
                if (g != null && g.type == HackusatedUnits.singularityOverlord) {
                    g.begin += SE_DELAY_WAVES;
                    delayed++;
                }
            }
        }
        Vars.state.rules.waveSpacing *= SE_INTERVAL_MULT;
        outposts.seWavesDelayed = true;
        persistCurrentRules();
        return delayed;
    }

    /** Applies all active outpost consequences cleanly to the Overlord / Citadel during live combat ticks. */
    public static void tickFinalBattleEffects(float simDeltaSeconds) {
        if (simDeltaSeconds <= 0f || Vars.state == null || !Vars.state.isGame()) return;
        float repairRate = outposts.bossRepairPerSecond();
        float shieldMult = outposts.bossShieldMultiplier();

        if (outposts.neCaptured && !outposts.neDomeDisabled) applyNeShieldDisruption();
        if (outposts.seCaptured && !outposts.seWavesDelayed) applySeReinforcementDelay();

        Groups.unit.each(u -> {
            if (u == null || u.dead() || u.team() != Team.crux || u.type() != HackusatedUnits.singularityOverlord) return;
            // Apply NE shield layer reduction once per spawned Overlord.
            if (shieldMult < 1.0f && shieldScaledBosses.add(u) && u.shield() > 0f) {
                u.shield(u.shield() * shieldMult);
            }
            // Apply SW repair support (650 HP/s while SW stands, 0 HP/s once SW is captured!).
            if (repairRate > 0f && u.health() < u.maxHealth()) {
                u.health(Math.min(u.maxHealth(), u.health() + repairRate * simDeltaSeconds));
            }
        });
    }

    public static String describeConsequences() {
        return "NE Shield: " + (outposts.neCaptured ? "[lime]DISABLED (50% Overlord shield, 1 dome down)[]" : "[scarlet]ACTIVE (2 domes, 100% shield)[]")
            + "\nSE Reinforcements: " + (outposts.seCaptured ? "[lime]DELAYED (+" + SE_DELAY_WAVES + " waves, 1.5x interval)[]" : "[scarlet]ACTIVE (normal wave timing)[]")
            + "\nSW Repair Support: " + (outposts.swCaptured ? "[lime]SEVERED (0 HP/s regen)[]" : "[scarlet]ACTIVE (" + Math.round(FULL_BOSS_REPAIR_PER_SEC) + " HP/s regen)[]")
            + "\nDirect NW Assault: [accent]OPEN[]";
    }

    // ---- Serialization into rules.tags ----

    public static void persistCurrentRules() {
        if (Vars.state != null && Vars.state.rules != null) persistToRules(Vars.state.rules);
    }

    public static void persistToRules(Rules rules) {
        if (rules == null || rules.tags == null) return;
        rules.tags.put(TAG_SEED, String.valueOf(currentSeed));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sites.size; i++) {
            ExpeditionSite s = sites.get(i);
            if (i > 0) sb.append(";");
            sb.append(s.id).append("|").append(s.type.id).append("|")
                .append(s.x).append("|").append(s.y).append("|")
                .append(s.state.id).append("|").append(s.choice).append("|")
                .append(s.claimed ? "1" : "0").append("|")
                .append(s.artifactRewardId).append("|")
                .append(Math.round(s.pulseBearingDeg)).append("|")
                .append(Math.round(s.pulseDistTiles));
        }
        rules.tags.put(TAG_SITES, sb.toString());

        StringBuilder wb = new StringBuilder();
        for (int i = 0; i < waypoints.size; i++) {
            Waypoint w = waypoints.get(i);
            if (i > 0) wb.append(";");
            wb.append(w.name).append("|").append(w.x).append("|").append(w.y);
        }
        rules.tags.put(TAG_WAYPOINTS, wb.toString());

        rules.tags.put(TAG_OUTPOSTS,
            (outposts.neCaptured ? "NE," : "")
            + (outposts.seCaptured ? "SE," : "")
            + (outposts.swCaptured ? "SW," : "")
            + (outposts.neDomeDisabled ? "NEDOME," : "")
            + (outposts.seWavesDelayed ? "SEDELAY" : ""));
        rules.tags.put(TAG_ARTIFACTS, artifacts.toString(","));
    }

    public static void onWorldLoaded(Rules rules) {
        sites.clear();
        waypoints.clear();
        artifacts.clear();
        shieldScaledBosses.clear();
        resetOutpostFlags();
        if (rules == null || rules.tags == null) return;

        try {
            currentSeed = Long.parseLong(rules.tags.get(TAG_SEED, String.valueOf(DEFAULT_ARCHIPELAGO_SEED)));
        } catch (Throwable ignored) {
            currentSeed = DEFAULT_ARCHIPELAGO_SEED;
        }

        String rawSites = rules.tags.get(TAG_SITES, "");
        if (!rawSites.isEmpty()) {
            for (String entry : rawSites.split(";")) {
                String[] p = entry.split("\\|", -1);
                if (p.length < 7) continue;
                try {
                    sites.add(new ExpeditionSite(
                        p[0], SiteType.fromId(p[1]),
                        Integer.parseInt(p[2]), Integer.parseInt(p[3]),
                        p.length > 7 ? p[7] : "",
                        DiscoveryState.fromId(p[4]), p[5], "1".equals(p[6]),
                        p.length > 8 ? Float.parseFloat(p[8]) : 0f,
                        p.length > 9 ? Float.parseFloat(p[9]) : 0f
                    ));
                } catch (Throwable ignored) {}
            }
        }

        String rawWp = rules.tags.get(TAG_WAYPOINTS, "");
        if (!rawWp.isEmpty()) {
            for (String entry : rawWp.split(";")) {
                String[] p = entry.split("\\|", -1);
                if (p.length < 3) continue;
                try {
                    waypoints.add(new Waypoint(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2])));
                } catch (Throwable ignored) {}
            }
        }

        String rawOut = rules.tags.get(TAG_OUTPOSTS, "");
        if (!rawOut.isEmpty()) {
            ObjectSet<String> set = new ObjectSet<>();
            for (String tok : rawOut.split(",")) if (!tok.trim().isEmpty()) set.add(tok.trim());
            outposts.neCaptured = set.contains("NE");
            outposts.seCaptured = set.contains("SE");
            outposts.swCaptured = set.contains("SW");
            outposts.neDomeDisabled = set.contains("NEDOME");
            outposts.seWavesDelayed = set.contains("SEDELAY");
        }

        String rawArt = rules.tags.get(TAG_ARTIFACTS, "");
        if (!rawArt.isEmpty()) {
            for (String a : rawArt.split(",")) {
                if (!a.trim().isEmpty() && !artifacts.contains(a.trim())) artifacts.add(a.trim());
            }
        }
    }

    public static void onWorldReset() {
        sites.clear();
        waypoints.clear();
        artifacts.clear();
        shieldScaledBosses.clear();
        resetOutpostFlags();
    }

    private static void resetOutpostFlags() {
        outposts.neCaptured = false;
        outposts.seCaptured = false;
        outposts.swCaptured = false;
        outposts.neDomeDisabled = false;
        outposts.seWavesDelayed = false;
        neCoreSeenAlive = false;
        seCoreSeenAlive = false;
        swCoreSeenAlive = false;
    }

    public static float[] bearingAndDist(int x0, int y0, int x1, int y1) {
        float dx = x1 - x0, dy = y1 - y0;
        float dist = Mathf.dst(dx, dy);
        float deg = (Mathf.atan2(dy, dx) * Mathf.radiansToDegrees + 360f) % 360f;
        return new float[]{deg, dist};
    }

    public static String cardinal(float deg) {
        String[] dirs = {"E", "NE", "N", "NW", "W", "SW", "S", "SE"};
        return dirs[Math.round(deg / 45f) % 8];
    }
}
