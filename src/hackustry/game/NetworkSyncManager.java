package hackustry.game;

import arc.*;
import arc.struct.*;
import arc.util.*;
import arc.util.serialization.*;
import mindustry.*;
import mindustry.ctype.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.mod.*;
import mindustry.net.*;
import mindustry.type.*;
import mindustry.world.*;

import java.util.*;

/**
 * Centralized co-op authorization, idempotent action validation, late-join/reconnect
 * state synchronization, dedicated-server headless tick support, and cross-mod
 * compatibility diagnostics (Part 19).
 *
 * Strictly separates SHARED world state (mission progress, site claims, artifacts,
 * dynamic events, boss phases, army job counts, block configs) from PRIVATE local state
 * (camera, local HUD toggles, radial dock, favorites).
 */
public final class NetworkSyncManager {
    public static final int PROTOCOL_VERSION = 1;
    public static final String PACKET_ID = "hackustry-reborn-sync";

    public enum Role {
        HOST("Host"),
        BUILDER("Builder"),
        OBSERVER("Observer");

        public final String label;
        Role(String label) { this.label = label; }
    }

    public static final class ActionRequest {
        public final String actionId;
        public final String actorId;
        public final Role role;
        public final PlayModePolicy.Action policyAction;
        public final boolean requiresOffline;
        public final boolean mutating;
        public final int tx;
        public final int ty;
        public final boolean checkBounds;
        public final int amount;
        public final int maxAmount;

        public ActionRequest(String actionId, String actorId, Role role, PlayModePolicy.Action policyAction,
                             boolean requiresOffline, boolean mutating,
                             int tx, int ty, boolean checkBounds, int amount, int maxAmount) {
            this.actionId = actionId;
            this.actorId = actorId;
            this.role = role != null ? role : Role.OBSERVER;
            this.policyAction = policyAction;
            this.requiresOffline = requiresOffline;
            this.mutating = mutating;
            this.tx = tx;
            this.ty = ty;
            this.checkBounds = checkBounds;
            this.amount = amount;
            this.maxAmount = maxAmount;
        }
    }

    public static final class ValidationResult {
        public final boolean ok;
        public final String reason;

        ValidationResult(boolean ok, String reason) {
            this.ok = ok;
            this.reason = reason == null ? "" : reason;
        }

        static ValidationResult allow() { return new ValidationResult(true, ""); }
        static ValidationResult deny(String reason) { return new ValidationResult(false, reason); }
    }

    public static final class CompatibilityReport {
        public final boolean compatible;
        public final int localProtocol;
        public final int targetProtocol;
        public final Seq<String> installedMods = new Seq<>();
        public final Seq<String> missingRequirements = new Seq<>();
        public final Seq<String> skippedEntries = new Seq<>();
        public final Seq<String> duplicateDisplayNames = new Seq<>();
        public final Seq<String> recoveryInstructions = new Seq<>();

        CompatibilityReport(boolean compatible, int localProtocol, int targetProtocol) {
            this.compatible = compatible;
            this.localProtocol = localProtocol;
            this.targetProtocol = targetProtocol;
        }
    }

    private static final ObjectMap<String, Role> playerRoles = new ObjectMap<>();
    private static final ObjectSet<String> executedActionIds = new ObjectSet<>();
    private static final Seq<String> lastSkippedEntries = new Seq<>();
    private static long serverTickCount = 0L;
    private static boolean handlersRegistered = false;

    private NetworkSyncManager() {}

    public static Role defaultRoleFor(boolean isHost) {
        return isHost ? Role.HOST : Role.OBSERVER;
    }

    public static Role roleOf(String actorId, boolean isHost) {
        if (isHost) return Role.HOST;
        return playerRoles.get(actorId, Role.OBSERVER);
    }

    public static boolean setPlayerRole(String actorId, Role newRole, boolean callerIsHost) {
        if (!callerIsHost || actorId == null || actorId.isEmpty() || newRole == null) return false;
        playerRoles.put(actorId, newRole);
        return true;
    }

    public static ObjectMap<String, Role> allPlayerRoles() {
        return playerRoles;
    }

    public static long serverTickCount() {
        return serverTickCount;
    }

    /** Centralized host-side validation for every shared action (permissions, mode, bounds, amount, offline lock, idempotency). */
    public static ValidationResult validateSharedAction(ActionRequest req) {
        if (req == null) return ValidationResult.deny("Invalid empty request.");
        if (req.requiresOffline && Vars.net != null && Vars.net.active()) {
            return ValidationResult.deny("Offline-only tool: disabled during multiplayer to prevent desync.");
        }
        if (req.mutating && req.role == Role.OBSERVER) {
            return ValidationResult.deny("Observer permission: read-only (ask host to grant Builder role).");
        }
        if (req.policyAction != null && !PlayModePolicy.isAllowed(req.policyAction)) {
            return ValidationResult.deny("Blocked in " + PlayModePolicy.currentMode().title + " mode.");
        }
        if (req.role == Role.BUILDER && req.policyAction == PlayModePolicy.Action.WORLD_CHEATS) {
            return ValidationResult.deny("Builder role cannot invoke host-only world cheats.");
        }
        if (req.checkBounds && (Vars.world == null || req.tx < 0 || req.ty < 0 || req.tx >= Vars.world.width() || req.ty >= Vars.world.height())) {
            return ValidationResult.deny("Target (" + req.tx + "," + req.ty + ") out of map bounds.");
        }
        if (req.maxAmount > 0 && (req.amount < 1 || req.amount > req.maxAmount)) {
            return ValidationResult.deny("Amount " + req.amount + " outside valid range (1.." + req.maxAmount + ").");
        }
        if (req.actionId != null && !req.actionId.isEmpty() && executedActionIds.contains(req.actionId)) {
            return ValidationResult.deny("Duplicate action ignored (already executed once): " + req.actionId);
        }
        if (req.actionId != null && !req.actionId.isEmpty()) {
            executedActionIds.add(req.actionId);
        }
        return ValidationResult.allow();
    }

    public static boolean hasExecutedAction(String actionId) {
        return actionId != null && executedActionIds.contains(actionId);
    }

    /** Dedicated-server headless gameplay tick (independent of ClientLoadEvent or Trigger.draw). */
    public static void tickServerHeadless(float simDt) {
        if (simDt <= 0f || Vars.state == null || !Vars.state.isGame()) return;
        if (Vars.net != null && Vars.net.client()) return;
        serverTickCount++;
        Team hostTeam = Vars.state.rules != null ? Vars.state.rules.defaultTeam : Team.sharded;
        ExpeditionEngine.tickFinalBattleEffects(simDt);
        ExpeditionEngine.checkOutpostCaptures();
        ArtifactEngine.tick(simDt);
        BossEncounterController.tick(simDt, hostTeam);
        DynamicEventEngine.tick(simDt, hostTeam);
        ArmySpawnerEngine.tick(simDt);
    }

    /** Registers supported Mindustry reliable packet handler for client sync (client-side only). */
    public static void registerClientHandler() {
        if (handlersRegistered || Vars.headless || Vars.netClient == null) return;
        try {
            Vars.netClient.addPacketHandler(PACKET_ID, payload -> {
                if (payload != null && !payload.isEmpty()) {
                    applySharedStateSnapshot(payload);
                }
            });
            handlersRegistered = true;
        } catch (Throwable ignored) {}
    }

    /** Sends reliable shared snapshot from host/server to a joining/reconnected client. */
    public static void pushSnapshotTo(NetConnection con) {
        if (con == null || (Vars.net != null && Vars.net.client())) return;
        try {
            String snap = buildSharedStateSnapshot();
            Call.clientPacketReliable(con, PACKET_ID, snap);
        } catch (Throwable ignored) {}
    }

    /** Serializes ONLY shared world state (strictly excludes camera, local HUD toggles, radial dock, favorites). */
    public static String buildSharedStateSnapshot() {
        if (Vars.state != null && Vars.state.rules != null) {
            ExpeditionEngine.persistToRules(Vars.state.rules);
            ArtifactEngine.persistToRules(Vars.state.rules);
            DynamicEventEngine.persistToRules(Vars.state.rules);
            SectorMissionEngine.persistToRules(Vars.state.rules);
            BossEncounterController.persistToRules(Vars.state.rules);
        }
        Jval root = Jval.newObject();
        root.put("protocol", PROTOCOL_VERSION);
        root.put("wave", Vars.state != null ? Vars.state.wave : 1);
        root.put("armyJobs", ArmySpawnerEngine.allJobs().size);
        Jval tags = Jval.newObject();
        if (Vars.state != null && Vars.state.rules != null && Vars.state.rules.tags != null) {
            for (var e : Vars.state.rules.tags.entries()) {
                if (e.key == null || e.value == null) continue;
                // Strictly include shared hackustry world namespaces; never private local UI/prefs!
                if (e.key.startsWith("hackustry.exp.") || e.key.startsWith("hackustry.art.")
                    || e.key.startsWith("hackustry.evt.") || e.key.startsWith("hackustry.msn.")
                    || e.key.startsWith("hackustry.boss.") || e.key.startsWith("hackustry.playMode")) {
                    tags.put(e.key, e.value);
                }
            }
        }
        root.put("tags", tags);
        return root.toString(Jval.Jformat.plain);
    }

    /** Applies a host snapshot on a joining/reconnected client; rejects incompatible protocol versions cleanly. */
    public static ValidationResult applySharedStateSnapshot(String payload) {
        if (payload == null || payload.trim().isEmpty()) {
            return ValidationResult.deny("Empty sync payload.");
        }
        try {
            JsonValue root = new JsonReader().parse(payload);
            int proto = root.getInt("protocol", -1);
            if (proto != PROTOCOL_VERSION) {
                return ValidationResult.deny("Incompatible sync protocol v" + proto + " (expected v" + PROTOCOL_VERSION + ").");
            }
            if (Vars.state == null) return ValidationResult.deny("World state not ready.");
            if (Vars.state.rules == null) Vars.state.rules = new Rules();
            if (Vars.state.rules.tags == null) Vars.state.rules.tags = new StringMap();

            JsonValue tags = root.get("tags");
            if (tags != null) {
                for (JsonValue child = tags.child; child != null; child = child.next) {
                    if (child.name != null) {
                        Vars.state.rules.tags.put(child.name, child.isNull() ? "" : child.asString());
                    }
                }
            }
            PlayModePolicy.onWorldLoaded(Vars.state.rules);
            ExpeditionEngine.onWorldLoaded(Vars.state.rules);
            ArtifactEngine.onWorldLoaded(Vars.state.rules);
            DynamicEventEngine.onWorldLoaded(Vars.state.rules);
            SectorMissionEngine.onWorldLoaded(Vars.state.rules);
            BossEncounterController.onWorldLoaded(Vars.state.rules);
            return ValidationResult.allow();
        } catch (Throwable t) {
            return ValidationResult.deny("Sync parse failed: " + t.getMessage());
        }
    }

    /** Cross-mod & scenario compatibility checker (duplicate display names, versions, protocol, missing reqs). */
    public static CompatibilityReport buildCompatibilityReport(ObjectMap<String, String> requiredMods,
                                                               int targetProtocol, Seq<String> skipped) {
        CompatibilityReport rep = new CompatibilityReport(targetProtocol == PROTOCOL_VERSION, PROTOCOL_VERSION, targetProtocol);
        if (targetProtocol != PROTOCOL_VERSION) {
            rep.missingRequirements.add("Protocol mismatch: local v" + PROTOCOL_VERSION + " vs target v" + targetProtocol);
            rep.recoveryInstructions.add("Update Hackustry Reborn on host and clients so protocol versions match.");
        }
        if (Vars.mods != null) {
            for (Mods.LoadedMod m : Vars.mods.list()) {
                if (m == null) continue;
                String ver = (m.meta != null && m.meta.version != null) ? m.meta.version : "unknown";
                rep.installedMods.add(m.name + " v" + ver);
            }
        }
        if (requiredMods != null) {
            for (var e : requiredMods.entries()) {
                Mods.LoadedMod inst = Vars.mods != null ? Vars.mods.getMod(e.key) : null;
                if (inst == null) {
                    rep.missingRequirements.add("Missing mod: " + e.key + " (needs " + e.value + ")");
                    rep.recoveryInstructions.add("Install '" + e.key + "' (" + e.value + ") or strip its entries before launching.");
                }
            }
        }
        if (skipped != null) rep.skippedEntries.addAll(skipped);
        if (!lastSkippedEntries.isEmpty()) rep.skippedEntries.addAll(lastSkippedEntries);

        // Detect duplicate display names across units & blocks (canonical mod:id distinguishes them safely!).
        ObjectMap<String, Seq<String>> seenNames = new ObjectMap<>();
        if (Vars.content != null) {
            for (UnitType u : Vars.content.units()) recordDisplayName(u, seenNames);
            for (Block b : Vars.content.blocks()) recordDisplayName(b, seenNames);
        }
        for (var e : seenNames.entries()) {
            if (e.value.size > 1) {
                rep.duplicateDisplayNames.add("'" + e.key + "' shared by: " + e.value.toString(", "));
            }
        }
        if (!rep.duplicateDisplayNames.isEmpty()) {
            rep.recoveryInstructions.add("Use canonical mod:id filters in Content Inspector when mods share display names.");
        }
        if (rep.recoveryInstructions.isEmpty()) {
            rep.recoveryInstructions.add("All checks clean. Host remains authoritative for shared mission and reward actions.");
        }
        return rep;
    }

    private static void recordDisplayName(UnlockableContent c, ObjectMap<String, Seq<String>> map) {
        if (c == null || c.localizedName == null || c.localizedName.isEmpty()) return;
        String key = c.localizedName.trim();
        Seq<String> list = map.get(key);
        if (list == null) {
            list = new Seq<>();
            map.put(key, list);
        }
        String mod = (c.minfo != null && c.minfo.mod != null) ? c.minfo.mod.name : "vanilla";
        list.add(mod + ":" + c.name);
    }

    public static void addSkippedEntry(String entry) {
        if (entry != null && !entry.isEmpty()) lastSkippedEntries.add(entry);
    }

    public static void clearForTests() {
        playerRoles.clear();
        executedActionIds.clear();
        lastSkippedEntries.clear();
        serverTickCount = 0L;
    }
}
