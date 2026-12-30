package hackustry.game;

import arc.*;
import arc.func.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import hackustry.content.*;
import hackustry.features.*;
import mindustry.*;
import mindustry.game.*;
import mindustry.gen.*;

import java.lang.reflect.*;
import java.util.*;

/**
 * Unified tactical time engine (Part 11):
 * - Single authoritative speed state backing HUD, slider, hotkeys, and presets (0x..8x + advanced 16x).
 * - Preserves any prior {@code Time.deltaimpl} provider cleanly instead of overwriting other speed mods.
 * - Offline single-step mode: advances EXACTLY one simulation tick (delta = 1f) per step while paused;
 *   ordinary rendered frames return 0f and do not advance the simulation tick counter.
 * - Host-authorized targeted freezes & local time bubbles with safe per-instance projectile stasis
 *   (preserves position/velocity/lifetime; never mutates shared BulletType.speed globally).
 * - Tracks ownership so exiting or expiring NEVER strips independently applied statuses.
 */
public final class TimeControlEngine {
    public static final float[] CORE_PRESETS = {0f, 0.25f, 0.5f, 1f, 2f, 4f, 8f};
    public static final float[] ALL_PRESETS = {0f, 0.25f, 0.5f, 1f, 2f, 4f, 8f, 16f};

    public enum TargetMode {
        SELECTED_HOSTILES,
        ALL_HOSTILES,
        LOCAL_BUBBLE
    }

    public static final class TimeBubble {
        public final String id;
        public final float x;
        public final float y;
        public final float radius;
        public float remainingSec;
        public final float totalSec;
        public final boolean freezeProjectiles;
        final Team ownerTeam;
        final ObjectSet<Unit> ownedUnits = new ObjectSet<>();
        final IdentityHashMap<Bullet, BulletSnap> ownedBullets = new IdentityHashMap<>();

        TimeBubble(String id, float x, float y, float radius, float durationSec, boolean freezeProjectiles, Team ownerTeam) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.radius = Math.max(16f, radius);
            this.remainingSec = Math.max(0.5f, durationSec);
            this.totalSec = this.remainingSec;
            this.freezeProjectiles = freezeProjectiles;
            this.ownerTeam = ownerTeam;
        }
    }

    private static final class BulletSnap {
        final float x, y, vx, vy, time;

        BulletSnap(Bullet b) {
            this.x = b.x;
            this.y = b.y;
            this.vx = b.vel != null ? b.vel.x : 0f;
            this.vy = b.vel != null ? b.vel.y : 0f;
            this.time = b.time;
        }
    }

    private static float currentSpeed = 1f;
    private static int pendingSteps = 0;
    private static long simTickCounter = 0L;
    private static Floatp previousDeltaProvider = null;
    private static Floatp installedDeltaProvider = null;
    private static boolean providerInstalled = false;
    private static boolean externalProviderConflict = false;
    private static int nextBubbleId = 1;

    private static final Seq<TimeBubble> bubbles = new Seq<>();
    private static final WeakHashMap<Unit, Float> ownedUnitFreezes = new WeakHashMap<>(); // value = remainingSec
    private static final WeakHashMap<Bullet, BulletSnap> ownedProjectileStasis = new WeakHashMap<>();
    private static final ObjectMap<String, Float> previewParams = new ObjectMap<>();

    private TimeControlEngine() {}

    public static float speed() {
        return currentSpeed;
    }

    public static void setSpeed(float speed) {
        if (Float.isNaN(speed) || Float.isInfinite(speed)) return;
        if (!PlayModePolicy.isAllowed(PlayModePolicy.Action.TIME_CONTROL) && Math.abs(speed - 1f) > 0.001f) {
            return;
        }
        currentSpeed = Mathf.clamp(speed, 0f, 16f);
        HackustryFeatures.timeSpeed = currentSpeed;
        if (currentSpeed > 0f) pendingSteps = 0;
    }

    public static void resetSpeed() {
        currentSpeed = 1f;
        pendingSteps = 0;
        HackustryFeatures.timeSpeed = 1f;
    }

    public static long simulationTicks() {
        return simTickCounter;
    }

    public static int pendingSingleSteps() {
        return pendingSteps;
    }

    public static boolean isOfflineGlobalTimeAllowed() {
        return (Vars.net == null || !Vars.net.active()) && PlayModePolicy.isAllowed(PlayModePolicy.Action.TIME_CONTROL);
    }

    public static boolean hasExternalProviderConflict() {
        if (!providerInstalled || installedDeltaProvider == null) return externalProviderConflict;
        try {
            Field f = Time.class.getDeclaredField("deltaimpl");
            f.setAccessible(true);
            Object cur = f.get(null);
            externalProviderConflict = cur != installedDeltaProvider;
        } catch (Throwable ignored) {
            // Leave last known flag unchanged if field access is restricted.
        }
        return externalProviderConflict;
    }

    /** Queues exactly one simulation tick (1f delta = 1/60s) while paused in offline play. */
    public static boolean requestSingleStep() {
        if (!isOfflineGlobalTimeAllowed()) return false;
        if (currentSpeed > 0f) return false;
        pendingSteps++;
        return true;
    }

    /** Installs Time.setDeltaProvider while preserving any prior provider cleanly. */
    public static void installDeltaProvider() {
        if (providerInstalled) return;
        try {
            Field f = Time.class.getDeclaredField("deltaimpl");
            f.setAccessible(true);
            Object cur = f.get(null);
            if (cur instanceof Floatp fp) {
                previousDeltaProvider = fp;
            }
        } catch (Throwable ignored) {
            previousDeltaProvider = null;
        }
        installedDeltaProvider = () -> {
            float rawBase = previousDeltaProvider != null
                ? previousDeltaProvider.get()
                : Math.min((Core.graphics != null ? Core.graphics.getDeltaTime() : 1f / 60f) * 60f, 3f);
            boolean playing = Vars.state != null && Vars.state.isPlaying();
            boolean netActive = Vars.net != null && Vars.net.active();
            boolean hasDialog = Core.scene != null && Core.scene.hasDialog();
            return computeDelta(rawBase, playing, netActive, hasDialog);
        };
        Time.setDeltaProvider(installedDeltaProvider);
        providerInstalled = true;
        externalProviderConflict = false;
    }

    /** Restores the prior Time.deltaimpl provider cleanly when detaching. */
    public static void restoreDeltaProvider() {
        if (!providerInstalled) return;
        if (previousDeltaProvider != null && !hasExternalProviderConflict()) {
            Time.setDeltaProvider(previousDeltaProvider);
        }
        installedDeltaProvider = null;
        providerInstalled = false;
    }

    /**
     * Authoritative delta computation:
     * - Multiplayer or disallowed mode: preserves rawBase untouched.
     * - Paused (speed == 0): emits EXACTLY 1f when a single step is pending, else 0f (even with dialogs open!).
     * - Non-paused with dialog open: keeps rawBase (menu responsive) without scaling speed up.
     * - Active playing: scales rawBase * speed.
     */
    public static float computeDelta(float rawBase, boolean isPlaying, boolean netActive, boolean hasDialog) {
        if (!isPlaying || netActive) return rawBase;
        if (!PlayModePolicy.isAllowed(PlayModePolicy.Action.TIME_CONTROL)) return rawBase;

        // Sync if another caller directly assigned HackustryFeatures.timeSpeed.
        if (Math.abs(HackustryFeatures.timeSpeed - currentSpeed) > 0.0001f) {
            currentSpeed = Mathf.clamp(HackustryFeatures.timeSpeed, 0f, 16f);
        }

        if (currentSpeed <= 0f) {
            if (pendingSteps > 0) {
                pendingSteps--;
                simTickCounter++;
                return 1f;
            }
            return 0f;
        }
        if (hasDialog) return rawBase;
        simTickCounter++;
        return rawBase * currentSpeed;
    }

    public static void setPreviewBubble(float x, float y, float radius, float durationSec) {
        previewParams.put("x", x);
        previewParams.put("y", y);
        previewParams.put("r", Math.max(16f, radius));
        previewParams.put("d", Math.max(0.5f, durationSec));
    }

    public static void clearPreviewBubble() {
        previewParams.clear();
    }

    public static void drawPreview() {
        if (Vars.headless) return;
        if (!previewParams.isEmpty()) {
            Draw.color(Color.valueOf("3df5e6"), 0.55f);
            Lines.stroke(1.6f);
            Lines.circle(previewParams.get("x", 0f), previewParams.get("y", 0f), previewParams.get("r", 120f));
            Draw.reset();
        }
        for (TimeBubble b : bubbles) {
            Draw.color(Color.valueOf("50ebff"), 0.45f);
            Lines.stroke(2f);
            Lines.circle(b.x, b.y, b.radius);
            Draw.reset();
        }
    }

    /** Host-authorized freeze for selected hostiles, all hostiles, or local time bubble. */
    public static TimeBubble triggerFreeze(TargetMode mode, float x, float y, float radius, float durationSec,
                                           boolean freezeProjectiles, Team ownerTeam, Seq<Unit> selectedUnits) {
        if (!PlayModePolicy.isHostAuthorized() || !PlayModePolicy.isAllowed(PlayModePolicy.Action.CHEAT_CODES)) {
            return null;
        }
        Team pt = ownerTeam != null ? ownerTeam : Team.sharded;
        if (mode == TargetMode.LOCAL_BUBBLE) {
            TimeBubble bubble = new TimeBubble("bubble-" + (nextBubbleId++), x, y, radius, durationSec, freezeProjectiles, pt);
            bubbles.add(bubble);
            applyBubbleContents(bubble);
            return bubble;
        }
        if (mode == TargetMode.SELECTED_HOSTILES && selectedUnits != null) {
            for (Unit u : selectedUnits) {
                if (u != null && u.team() != pt && !u.dead()) {
                    applyOwnedUnitFreeze(u, durationSec);
                }
            }
            return null;
        }
        if (mode == TargetMode.ALL_HOSTILES) {
            Groups.unit.each(u -> {
                if (u != null && u.team() != pt && !u.dead()) {
                    applyOwnedUnitFreeze(u, durationSec);
                }
            });
            return null;
        }
        return null;
    }

    /** Only tracks units that did NOT already have an independently applied Chrono Freeze. */
    private static void applyOwnedUnitFreeze(Unit u, float durationSec) {
        if (u == null || u.dead()) return;
        boolean alreadyOwned = ownedUnitFreezes.containsKey(u);
        if (!alreadyOwned && u.hasEffect(HackusatedStatuses.chronoFreeze)) {
            // Respect independently applied Chrono Freeze — do NOT claim ownership!
            return;
        }
        ownedUnitFreezes.put(u, Math.max(durationSec, ownedUnitFreezes.getOrDefault(u, 0f)));
        u.apply(HackusatedStatuses.chronoFreeze, Math.max(1f, durationSec * 60f));
    }

    private static void applyBubbleContents(TimeBubble b) {
        Groups.unit.each(u -> {
            if (u != null && u.team() != b.ownerTeam && !u.dead() && u.within(b.x, b.y, b.radius)) {
                boolean wasIndependent = !ownedUnitFreezes.containsKey(u) && u.hasEffect(HackusatedStatuses.chronoFreeze);
                if (!wasIndependent) {
                    b.ownedUnits.add(u);
                    ownedUnitFreezes.put(u, b.remainingSec);
                    u.apply(HackusatedStatuses.chronoFreeze, Math.max(1f, b.remainingSec * 60f));
                }
            }
        });
        if (b.freezeProjectiles) {
            Groups.bullet.each(bul -> {
                if (bul != null && bul.team != b.ownerTeam && bul.within(b.x, b.y, b.radius)) {
                    captureBulletStasis(bul, b.ownedBullets);
                }
            });
        }
    }

    /** Safe per-instance projectile stasis: never alters shared BulletType.speed! */
    public static void captureBulletStasis(Bullet bul) {
        captureBulletStasis(bul, null);
    }

    private static void captureBulletStasis(Bullet bul, IdentityHashMap<Bullet, BulletSnap> bubbleMap) {
        if (bul == null) return;
        BulletSnap snap = ownedProjectileStasis.get(bul);
        if (snap == null) {
            snap = new BulletSnap(bul);
            ownedProjectileStasis.put(bul, snap);
        }
        if (bubbleMap != null && !bubbleMap.containsKey(bul)) {
            bubbleMap.put(bul, snap);
        }
        bul.x = snap.x;
        bul.y = snap.y;
        if (bul.vel != null) bul.vel.setZero();
        bul.time = snap.time;
    }

    public static void releaseBulletStasis(Bullet bul) {
        if (bul == null) return;
        BulletSnap snap = ownedProjectileStasis.remove(bul);
        if (snap == null) return;
        if (bul.vel != null) {
            bul.vel.set(snap.vx, snap.vy);
        }
        bul.time = snap.time;
    }

    public static void tickEffects(float simDeltaSeconds) {
        if (simDeltaSeconds <= 0f) return;

        // Tick owned unit freezes.
        Iterator<Map.Entry<Unit, Float>> uit = ownedUnitFreezes.entrySet().iterator();
        while (uit.hasNext()) {
            Map.Entry<Unit, Float> e = uit.next();
            Unit u = e.getKey();
            float rem = e.getValue() - simDeltaSeconds;
            if (u == null || u.dead()) {
                uit.remove();
            } else if (rem <= 0f) {
                u.unapply(HackusatedStatuses.chronoFreeze);
                uit.remove();
            } else {
                e.setValue(rem);
            }
        }

        // Tick active local time bubbles.
        for (int i = bubbles.size - 1; i >= 0; i--) {
            TimeBubble b = bubbles.get(i);
            b.remainingSec -= simDeltaSeconds;
            if (b.remainingSec <= 0f) {
                releaseBubble(b);
                bubbles.remove(i);
            } else {
                applyBubbleContents(b);
                // Keep all active captured bullets pinned in place without expiring lifetime; prune recycled ones.
                Iterator<Map.Entry<Bullet, BulletSnap>> bit = b.ownedBullets.entrySet().iterator();
                while (bit.hasNext()) {
                    Map.Entry<Bullet, BulletSnap> be = bit.next();
                    Bullet bul = be.getKey();
                    BulletSnap snap = be.getValue();
                    if (bul == null || !bul.isAdded()) {
                        if (bul != null) ownedProjectileStasis.remove(bul);
                        bit.remove();
                        continue;
                    }
                    bul.x = snap.x;
                    bul.y = snap.y;
                    if (bul.vel != null) bul.vel.setZero();
                    bul.time = snap.time;
                }
            }
        }

        // Also pin any active standalone stasis bullets; prune removed/pooled ones.
        Iterator<Map.Entry<Bullet, BulletSnap>> sit = ownedProjectileStasis.entrySet().iterator();
        while (sit.hasNext()) {
            Map.Entry<Bullet, BulletSnap> e = sit.next();
            Bullet bul = e.getKey();
            BulletSnap snap = e.getValue();
            if (bul == null || !bul.isAdded()) {
                sit.remove();
                continue;
            }
            bul.x = snap.x;
            bul.y = snap.y;
            if (bul.vel != null) bul.vel.setZero();
            bul.time = snap.time;
        }
    }

    private static void releaseBubble(TimeBubble b) {
        for (Unit u : b.ownedUnits) {
            if (u != null && !u.dead() && ownedUnitFreezes.remove(u) != null) {
                u.unapply(HackusatedStatuses.chronoFreeze);
            }
        }
        for (Bullet bul : b.ownedBullets.keySet()) {
            releaseBulletStasis(bul);
        }
        b.ownedUnits.clear();
        b.ownedBullets.clear();
    }

    public static Seq<TimeBubble> activeBubbles() {
        return bubbles;
    }

    public static int ownedFrozenUnitCount() {
        return ownedUnitFreezes.size();
    }

    public static int ownedStasisBulletCount() {
        return ownedProjectileStasis.size();
    }

    /** Clears ALL owned time effects on world exit without touching independently applied statuses. */
    public static void onWorldReset() {
        for (TimeBubble b : bubbles) {
            releaseBubble(b);
        }
        bubbles.clear();
        for (Unit u : new Seq<>(ownedUnitFreezes.keySet().toArray(new Unit[0]))) {
            if (u != null && !u.dead()) u.unapply(HackusatedStatuses.chronoFreeze);
        }
        ownedUnitFreezes.clear();
        for (Bullet bul : new Seq<>(ownedProjectileStasis.keySet().toArray(new Bullet[0]))) {
            releaseBulletStasis(bul);
        }
        ownedProjectileStasis.clear();
        previewParams.clear();
        resetSpeed();
    }
}
