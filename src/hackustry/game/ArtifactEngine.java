package hackustry.game;

import arc.*;
import arc.math.*;
import arc.scene.style.*;
import arc.struct.*;
import arc.util.*;
import hackustry.content.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.power.*;
import mindustry.world.blocks.storage.*;

import java.util.*;

/**
 * 7 tactical exploration artifacts with 2 equip slots, cooldowns, costs, repeat-equip protection,
 * clean expiry/unequip/reload persistence in {@code rules.tags}, and Unrestricted experimenting (Part 14).
 */
public final class ArtifactEngine {
    public static final int SLOT_COUNT = 2;
    public static final int CROWN_BONUS_CAP = 8;
    public static final float BLINK_MAX_DIST = 160f;
    public static final float OVERRIDE_DURATION_SEC = 12f;
    public static final float REACTOR_BURST_SEC = 15f;
    public static final float REACTOR_RADIUS = 120f;
    public static final float GRAVITY_RADIUS = 140f;
    public static final float GRAVITY_DURATION_SEC = 4f;

    public static final String TAG_SLOTS = "hackustry.art.slots";
    public static final String TAG_COOLDOWNS = "hackustry.art.cooldowns";
    public static final String TAG_CROWN_BONUS = "hackustry.art.crownBonus";
    public static final String TAG_BLUEPRINT_UNLOCKED = "hackustry.art.blueprint";
    public static final String TAG_OVERRIDE = "hackustry.art.override";
    public static final String TAG_BURST = "hackustry.art.burst";

    public static final class ArtifactDef {
        public final String id;
        public final String title;
        public final String source;
        public final String effect;
        public final String limitation;
        public final float cooldownSec;
        public final Item costItem;
        public final int costAmount;
        public final boolean passive;

        ArtifactDef(String id, String title, String source, String effect, String limitation,
                    float cooldownSec, Item costItem, int costAmount, boolean passive) {
            this.id = id;
            this.title = title;
            this.source = source;
            this.effect = effect;
            this.limitation = limitation;
            this.cooldownSec = cooldownSec;
            this.costItem = costItem;
            this.costAmount = costAmount;
            this.passive = passive;
        }

        public Drawable icon() {
            if (Vars.headless) return null;
            return switch (id) {
                case "chronos-heart" -> Icon.pause;
                case "void-engine" -> Icon.move;
                case "quantum-crown" -> Icon.units;
                case "sentinel-override" -> Icon.lockOpen;
                case "omega-reactor" -> Icon.power;
                case "singularity-fragment" -> Icon.star;
                case "ancient-blueprint" -> Icon.bookOpen;
                default -> Icon.star;
            };
        }

        public String costLabel() {
            if (costItem == null || costAmount <= 0) return "No activation cost";
            return costAmount + " " + costItem.localizedName + " (free in Unrestricted)";
        }
    }

    public static final class ActiveOverride {
        public final int tx;
        public final int ty;
        public final int originalTeamId;
        public float remainingSec;

        ActiveOverride(int tx, int ty, int originalTeamId, float remainingSec) {
            this.tx = tx;
            this.ty = ty;
            this.originalTeamId = originalTeamId;
            this.remainingSec = remainingSec;
        }
    }

    public static final class OpResult {
        public final boolean ok;
        public final String message;

        OpResult(boolean ok, String msg) {
            this.ok = ok;
            this.message = msg;
        }

        static OpResult ok(String msg) { return new OpResult(true, msg); }
        static OpResult fail(String msg) { return new OpResult(false, msg); }
    }

    private static final Seq<ArtifactDef> CATALOG = new Seq<>();
    private static final ObjectMap<String, ArtifactDef> BY_ID = new ObjectMap<>();

    private static final String[] slots = {"", ""};
    private static final ObjectFloatMap<String> cooldowns = new ObjectFloatMap<>();
    private static int appliedCrownBonus = 0;
    private static boolean blueprintUnlocked = false;
    private static ActiveOverride activeOverride = null;
    private static float reactorBurstRemaining = 0f;
    private static float reactorBurstX = 0f, reactorBurstY = 0f;
    private static float gravityRemaining = 0f;
    private static float gravityX = 0f, gravityY = 0f;
    private static Team gravityTeam = Team.sharded;

    private ArtifactEngine() {}

    public static void ensureCatalog() {
        if (!CATALOG.isEmpty()) return;
        reg(new ArtifactDef("chronos-heart", "Chronos Heart",
            "Sealed Bunker (Archipelago / Campaign)",
            "Creates an 8s local stasis bubble (r=120) freezing hostile units & projectiles.",
            "Host/offline only; does not strip independent statuses.",
            25f, HackusatedItems.chronosShard, 10, false));
        reg(new ArtifactDef("void-engine", "Void Engine",
            "Sealed Bunker (Archipelago / Void Trench)",
            "Blinks your unit safely up to 20 tiles (160u) toward target coordinates.",
            "Blocked by walls, liquids, occupied buildings, and map borders.",
            12f, HackusatedItems.voidite, 5, false));
        reg(new ArtifactDef("quantum-crown", "Quantum Crown",
            "Sealed Bunker (Archipelago / Aether Bastion)",
            "Passively adds +8 unit capacity while equipped.",
            "Non-stacking (max +8 even if placed in both slots or reloaded).",
            0f, null, 0, true));
        reg(new ArtifactDef("sentinel-override", "Sentinel Override",
            "NW Citadel / Outpost Salvage",
            "Temporarily converts 1 hostile turret to your team for 12s.",
            "Cores immune; reverts on expiry, unequip, or target loss.",
            30f, HackusatedItems.glitchDust, 10, false));
        reg(new ArtifactDef("omega-reactor", "Omega Reactor",
            "Sealed Bunker (Archipelago / Crystal Basin)",
            "15s power & production burst (2.5x boost, r=120) recharging linked batteries.",
            "Local area only; does not permanently alter block power stats.",
            25f, HackusatedItems.omegaAlloy, 10, false));
        reg(new ArtifactDef("singularity-fragment", "Singularity Fragment",
            "Dynamic Convoy Event / NW Citadel Breach",
            "4s gravity pulse (r=140) pulling hostiles inward & slowing them.",
            "Boss pull reduced to 0.25x in Campaign; cores unaffected.",
            20f, HackusatedItems.nullIngot, 10, false));
        reg(new ArtifactDef("ancient-blueprint", "Ancient Blueprint",
            "Dynamic Distress Event / Deep Sector Bunker",
            "Unlocks the unique Stasis Trap blueprint once for your world/tech tree.",
            "One-time unlock per world; repeat equips do not duplicate rewards.",
            0f, null, 0, true));
    }

    private static void reg(ArtifactDef d) {
        CATALOG.add(d);
        BY_ID.put(d.id, d);
    }

    public static Seq<ArtifactDef> catalog() {
        ensureCatalog();
        return CATALOG;
    }

    public static ArtifactDef find(String id) {
        ensureCatalog();
        return id == null ? null : BY_ID.get(id.trim().toLowerCase(Locale.ROOT));
    }

    public static boolean isUnlockedForEquip(String id) {
        if (PlayModePolicy.currentMode() == PlayModePolicy.Mode.UNRESTRICTED) return true;
        return ExpeditionEngine.discoveredArtifacts().contains(id);
    }

    public static String equippedSlot(int slotIndex) {
        if (slotIndex < 0 || slotIndex >= SLOT_COUNT) return "";
        return slots[slotIndex];
    }

    public static boolean isEquipped(String id) {
        if (id == null || id.isEmpty()) return false;
        return id.equals(slots[0]) || id.equals(slots[1]);
    }

    public static float remainingCooldown(String id) {
        return Math.max(0f, cooldowns.get(id, 0f));
    }

    public static boolean isBlueprintUnlocked() {
        return blueprintUnlocked;
    }

    public static int appliedCrownBonus() {
        return appliedCrownBonus;
    }

    public static ActiveOverride activeOverride() {
        return activeOverride;
    }

    public static boolean isReactorBurstActive() {
        return reactorBurstRemaining > 0f;
    }

    public static boolean isGravityPulseActive() {
        return gravityRemaining > 0f;
    }

    /** Equips an artifact into slot 0 or 1 without ever stacking duplicate passive bonuses. */
    public static OpResult equip(int slotIndex, String artifactId) {
        ensureCatalog();
        if (slotIndex < 0 || slotIndex >= SLOT_COUNT) return OpResult.fail("Invalid equipment slot: " + slotIndex);
        if (!PlayModePolicy.isHostAuthorized()) return OpResult.fail("Host-only action.");

        String id = artifactId == null ? "" : artifactId.trim().toLowerCase(Locale.ROOT);
        if (id.isEmpty()) return unequip(slotIndex);

        ArtifactDef def = find(id);
        if (def == null) return OpResult.fail("Unknown artifact: " + id);
        if (!isUnlockedForEquip(id)) {
            return OpResult.fail(def.title + " not discovered yet (find in bunker/event or switch to Unrestricted).");
        }

        // Prevent equipping the same artifact twice in both slots.
        int other = slotIndex == 0 ? 1 : 0;
        if (id.equals(slots[other])) {
            slots[other] = "";
        }

        String prev = slots[slotIndex];
        slots[slotIndex] = id;
        if (!prev.isEmpty() && !prev.equals(id)) {
            cleanupOnUnequip(prev);
        }
        applyPassiveEffects();
        persistCurrentRules();
        return OpResult.ok("Equipped " + def.title + " in slot " + (slotIndex + 1) + ".");
    }

    public static OpResult unequip(int slotIndex) {
        if (slotIndex < 0 || slotIndex >= SLOT_COUNT) return OpResult.fail("Invalid slot.");
        String prev = slots[slotIndex];
        slots[slotIndex] = "";
        if (!prev.isEmpty()) cleanupOnUnequip(prev);
        applyPassiveEffects();
        persistCurrentRules();
        return OpResult.ok(prev.isEmpty() ? "Slot already empty." : "Unequipped " + prev + ".");
    }

    private static void cleanupOnUnequip(String id) {
        if ("sentinel-override".equals(id) && activeOverride != null) {
            revertOverride();
        }
        if ("omega-reactor".equals(id)) {
            reactorBurstRemaining = 0f;
        }
        if ("singularity-fragment".equals(id)) {
            gravityRemaining = 0f;
        }
    }

    /** Idempotent passive effect application (Quantum Crown +8 cap, Ancient Blueprint unlock). */
    public static void applyPassiveEffects() {
        Rules rules = Vars.state != null ? Vars.state.rules : null;
        boolean wantCrown = isEquipped("quantum-crown");
        if (wantCrown && appliedCrownBonus == 0) {
            if (rules != null) rules.unitCap += CROWN_BONUS_CAP;
            appliedCrownBonus = CROWN_BONUS_CAP;
        } else if (!wantCrown && appliedCrownBonus > 0) {
            if (rules != null) rules.unitCap = Math.max(0, rules.unitCap - appliedCrownBonus);
            appliedCrownBonus = 0;
        }

        if (isEquipped("ancient-blueprint") && !blueprintUnlocked) {
            unlockAncientBlueprint();
        }
    }

    private static void unlockAncientBlueprint() {
        blueprintUnlocked = true;
        if (HackusatedBlocks.stasisTrap != null) {
            HackusatedBlocks.stasisTrap.unlock();
        }
    }

    /** Activates an equipped artifact cleanly with cost, cooldown, target, and obstruction checks. */
    public static OpResult activate(String artifactId, Team team, Unit caster, float targetX, float targetY, Building targetBuild) {
        ensureCatalog();
        if (!PlayModePolicy.isHostAuthorized()) return OpResult.fail("Host-only action.");
        ArtifactDef def = find(artifactId);
        if (def == null) return OpResult.fail("Unknown artifact: " + artifactId);
        if (!isEquipped(def.id)) return OpResult.fail(def.title + " must be equipped in slot 1 or 2 first.");

        if (def.passive) {
            applyPassiveEffects();
            return OpResult.ok(def.title + " passive effect active.");
        }

        float rem = remainingCooldown(def.id);
        if (rem > 0.01f) {
            return OpResult.fail(def.title + " on cooldown (" + Strings.fixed(rem, 1) + "s left).");
        }

        boolean free = PlayModePolicy.currentMode() == PlayModePolicy.Mode.UNRESTRICTED;
        CoreBlock.CoreBuild core = team != null ? team.core() : null;
        if (!free && def.costItem != null && def.costAmount > 0) {
            if (core == null || core.items.get(def.costItem) < def.costAmount) {
                return OpResult.fail("Needs " + def.costAmount + " " + def.costItem.localizedName + " in core.");
            }
        }

        OpResult res = switch (def.id) {
            case "chronos-heart" -> activateChronosHeart(team, targetX, targetY);
            case "void-engine" -> activateVoidEngine(caster, targetX, targetY);
            case "sentinel-override" -> activateSentinelOverride(team, targetBuild);
            case "omega-reactor" -> activateOmegaReactor(team, targetX, targetY);
            case "singularity-fragment" -> activateSingularityFragment(team, targetX, targetY);
            default -> OpResult.fail("Unsupported artifact: " + def.id);
        };

        if (res.ok) {
            if (!free && core != null && def.costItem != null && def.costAmount > 0) {
                core.items.remove(def.costItem, def.costAmount);
            }
            if (def.cooldownSec > 0f) {
                cooldowns.put(def.id, def.cooldownSec);
            }
            persistCurrentRules();
        }
        return res;
    }

    private static OpResult activateChronosHeart(Team team, float tx, float ty) {
        if (Vars.net != null && Vars.net.active() && !PlayModePolicy.isHostAuthorized()) {
            return OpResult.fail("Host-only local stasis.");
        }
        var bubble = TimeControlEngine.triggerFreeze(
            TimeControlEngine.TargetMode.LOCAL_BUBBLE, tx, ty, 120f, 8f, true, team, null);
        if (bubble == null && PlayModePolicy.currentMode() != PlayModePolicy.Mode.UNRESTRICTED) {
            // Fallback in Campaign/Assisted where CHEAT_CODES is gated: freeze hostile units directly in radius without touching global speed!
            int count = 0;
            if (Vars.state != null && Vars.state.isGame()) {
                for (Unit u : Groups.unit) {
                    if (u != null && !u.dead() && u.team() != team && u.within(tx, ty, 120f)) {
                        u.apply(HackusatedStatuses.chronoFreeze, 8f * 60f);
                        count++;
                    }
                }
            }
            return OpResult.ok("Chronos Heart pulsed stasis (" + count + " hostile(s) slowed/frozen for 8s).");
        }
        return OpResult.ok("Chronos Heart deployed 8s local stasis bubble (r=120).");
    }

    private static OpResult activateVoidEngine(Unit caster, float destX, float destY) {
        if (caster == null || caster.dead()) return OpResult.fail("No active unit to blink.");
        if (Vars.world == null) return OpResult.fail("No world loaded.");
        float dist = Mathf.dst(caster.x(), caster.y(), destX, destY);
        if (dist > BLINK_MAX_DIST) {
            return OpResult.fail("Destination beyond Void Engine blink range (" + Math.round(dist) + " > " + Math.round(BLINK_MAX_DIST) + ").");
        }
        int tx = Math.round(destX / Vars.tilesize);
        int ty = Math.round(destY / Vars.tilesize);
        Tile dest = Vars.world.tile(tx, ty);
        if (dest == null) return OpResult.fail("Blink blocked: destination outside map borders.");
        boolean isAir = caster.type() != null && caster.type().flying;
        if (!isAir && (dest.solid() || dest.floor().isLiquid || (dest.build != null && dest.block().solid))) {
            return OpResult.fail("Blink blocked: destination tile (" + tx + "," + ty + ") is obstructed.");
        }
        if (isAir && dest.build != null && dest.build.team != caster.team() && dest.block() instanceof CoreBlock) {
            return OpResult.fail("Blink blocked: cannot blink inside an enemy Core.");
        }
        caster.set(destX, destY);
        if (Vars.player != null && Vars.player.unit() == caster) Vars.player.set(destX, destY);
        return OpResult.ok("Void Engine blinked safely to (" + tx + "," + ty + ").");
    }

    private static OpResult activateSentinelOverride(Team team, Building target) {
        if (target == null || !target.isValid() || target.dead) {
            return OpResult.fail("Select a valid live hostile turret.");
        }
        if (target.team == team) return OpResult.fail("Target already belongs to your team.");
        if (target.block instanceof CoreBlock) return OpResult.fail("Cores are immune to Sentinel Override.");
        if (activeOverride != null) revertOverride();

        int origTeamId = target.team.id;
        int tx = target.tileX(), ty = target.tileY();
        target.changeTeam(team);
        activeOverride = new ActiveOverride(tx, ty, origTeamId, OVERRIDE_DURATION_SEC);
        return OpResult.ok("Sentinel Override captured " + target.block.localizedName + " for 12s.");
    }

    private static OpResult activateOmegaReactor(Team team, float tx, float ty) {
        reactorBurstX = tx;
        reactorBurstY = ty;
        reactorBurstRemaining = REACTOR_BURST_SEC;
        int boosted = 0;
        if (Vars.world != null) {
            int cx = Math.round(tx / Vars.tilesize), cy = Math.round(ty / Vars.tilesize);
            int rad = Math.round(REACTOR_RADIUS / Vars.tilesize);
            ObjectSet<Building> seen = new ObjectSet<>();
            for (int dx = -rad; dx <= rad; dx++) {
                for (int dy = -rad; dy <= rad; dy++) {
                    Tile t = Vars.world.tile(cx + dx, cy + dy);
                    if (t == null || t.build == null || t.team() != team) continue;
                    Building b = t.build;
                    if (!seen.add(b)) continue;
                    b.applyBoost(2.5f, REACTOR_BURST_SEC * 60f);
                    if (b.power != null) b.power.status = 1f;
                    boosted++;
                }
            }
        }
        return OpResult.ok("Omega Reactor burst active (15s, boosted " + boosted + " allied building(s)).");
    }

    private static OpResult activateSingularityFragment(Team team, float tx, float ty) {
        gravityX = tx;
        gravityY = ty;
        gravityTeam = team != null ? team : Team.sharded;
        gravityRemaining = GRAVITY_DURATION_SEC;
        return OpResult.ok("Singularity Fragment gravity pulse active (4s, r=140).");
    }

    public static void tick(float simDeltaSeconds) {
        if (simDeltaSeconds <= 0f) return;

        // Tick cooldowns.
        Seq<String> keys = new Seq<>();
        for (var e : cooldowns.entries()) keys.add(e.key);
        boolean dirty = false;
        for (String k : keys) {
            float next = cooldowns.get(k, 0f) - simDeltaSeconds;
            if (next <= 0f) {
                cooldowns.remove(k, 0f);
                dirty = true;
            } else {
                cooldowns.put(k, next);
            }
        }

        // Tick Sentinel Override expiry or destroyed-target cleanup!
        if (activeOverride != null) {
            Tile t = Vars.world != null ? Vars.world.tile(activeOverride.tx, activeOverride.ty) : null;
            if (t == null || t.build == null || !t.build.isValid() || t.build.dead) {
                activeOverride = null;
                dirty = true;
            } else {
                activeOverride.remainingSec -= simDeltaSeconds;
                if (activeOverride.remainingSec <= 0f) {
                    revertOverride();
                    dirty = true;
                }
            }
        }

        // Tick Omega Reactor burst.
        if (reactorBurstRemaining > 0f) {
            reactorBurstRemaining = Math.max(0f, reactorBurstRemaining - simDeltaSeconds);
            if (reactorBurstRemaining <= 0f) dirty = true;
        }

        // Tick Singularity Fragment gravity pulse.
        if (gravityRemaining > 0f) {
            gravityRemaining = Math.max(0f, gravityRemaining - simDeltaSeconds);
            boolean campaign = PlayModePolicy.currentMode() == PlayModePolicy.Mode.CAMPAIGN;
            Groups.unit.each(u -> {
                if (u == null || u.dead() || u.team() == gravityTeam) return;
                float d = Mathf.dst(u.x(), u.y(), gravityX, gravityY);
                if (d > GRAVITY_RADIUS || d < 4f) return;
                float pull = (BossTracker.isBossType(u.type()) && campaign) ? 18f : 72f;
                float nx = (gravityX - u.x()) / d;
                float ny = (gravityY - u.y()) / d;
                u.set(u.x() + nx * pull * simDeltaSeconds, u.y() + ny * pull * simDeltaSeconds);
                if (StatusEffects.slow != null) u.apply(StatusEffects.slow, 60f);
            });
            if (gravityRemaining <= 0f) dirty = true;
        }

        if (dirty) persistCurrentRules();
    }

    public static void revertOverride() {
        if (activeOverride == null) return;
        Tile t = Vars.world != null ? Vars.world.tile(activeOverride.tx, activeOverride.ty) : null;
        if (t != null && t.build != null && t.build.isValid() && !t.build.dead) {
            Team orig = Team.get(activeOverride.originalTeamId);
            if (orig != null) t.build.changeTeam(orig);
        }
        activeOverride = null;
    }

    public static void persistCurrentRules() {
        if (Vars.state != null && Vars.state.rules != null) persistToRules(Vars.state.rules);
    }

    public static void persistToRules(Rules rules) {
        if (rules == null || rules.tags == null) return;
        rules.tags.put(TAG_SLOTS, slots[0] + "," + slots[1]);
        StringBuilder cb = new StringBuilder();
        boolean first = true;
        for (var e : cooldowns.entries()) {
            if (!first) cb.append(";");
            cb.append(e.key).append("=").append(Strings.fixed(e.value, 2));
            first = false;
        }
        rules.tags.put(TAG_COOLDOWNS, cb.toString());
        rules.tags.put(TAG_CROWN_BONUS, String.valueOf(appliedCrownBonus));
        rules.tags.put(TAG_BLUEPRINT_UNLOCKED, blueprintUnlocked ? "1" : "0");
        if (activeOverride != null) {
            rules.tags.put(TAG_OVERRIDE, activeOverride.tx + "," + activeOverride.ty + ","
                + activeOverride.originalTeamId + "," + Strings.fixed(activeOverride.remainingSec, 2));
        } else {
            rules.tags.remove(TAG_OVERRIDE);
        }
        if (reactorBurstRemaining > 0f) {
            rules.tags.put(TAG_BURST, Strings.fixed(reactorBurstX, 1) + "," + Strings.fixed(reactorBurstY, 1)
                + "," + Strings.fixed(reactorBurstRemaining, 2));
        } else {
            rules.tags.remove(TAG_BURST);
        }
    }

    public static void onWorldLoaded(Rules rules) {
        ensureCatalog();
        clearTransientOnly();
        if (rules == null || rules.tags == null) return;

        String rawSlots = rules.tags.get(TAG_SLOTS, ",");
        String[] sp = rawSlots.split(",", -1);
        slots[0] = sp.length > 0 ? sp[0].trim() : "";
        slots[1] = sp.length > 1 ? sp[1].trim() : "";

        String rawCd = rules.tags.get(TAG_COOLDOWNS, "");
        if (!rawCd.isEmpty()) {
            for (String entry : rawCd.split(";")) {
                String[] kv = entry.split("=");
                if (kv.length == 2) {
                    try { cooldowns.put(kv[0].trim(), Float.parseFloat(kv[1].trim())); } catch (Throwable ignored) {}
                }
            }
        }
        try {
            appliedCrownBonus = Integer.parseInt(rules.tags.get(TAG_CROWN_BONUS, "0"));
        } catch (Throwable ignored) {
            appliedCrownBonus = 0;
        }
        blueprintUnlocked = "1".equals(rules.tags.get(TAG_BLUEPRINT_UNLOCKED, "0"));
        if (blueprintUnlocked) unlockAncientBlueprint();

        String rawOv = rules.tags.get(TAG_OVERRIDE, "");
        if (!rawOv.isEmpty()) {
            String[] p = rawOv.split(",");
            if (p.length == 4) {
                try {
                    activeOverride = new ActiveOverride(
                        Integer.parseInt(p[0]), Integer.parseInt(p[1]),
                        Integer.parseInt(p[2]), Float.parseFloat(p[3]));
                } catch (Throwable ignored) {}
            }
        }
        String rawBurst = rules.tags.get(TAG_BURST, "");
        if (!rawBurst.isEmpty()) {
            String[] p = rawBurst.split(",");
            if (p.length == 3) {
                try {
                    reactorBurstX = Float.parseFloat(p[0]);
                    reactorBurstY = Float.parseFloat(p[1]);
                    reactorBurstRemaining = Float.parseFloat(p[2]);
                } catch (Throwable ignored) {}
            }
        }
        applyPassiveEffects();
    }

    public static void onWorldReset() {
        revertOverride();
        clearTransientOnly();
    }

    private static void clearTransientOnly() {
        slots[0] = "";
        slots[1] = "";
        cooldowns.clear();
        appliedCrownBonus = 0;
        blueprintUnlocked = false;
        activeOverride = null;
        reactorBurstRemaining = 0f;
        gravityRemaining = 0f;
    }
}
