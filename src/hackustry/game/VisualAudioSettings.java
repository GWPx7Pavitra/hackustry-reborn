package hackustry.game;

import arc.*;
import arc.audio.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.world.blocks.production.*;
import mindustry.world.blocks.units.*;

/**
 * Cohesive visual, audio, accessibility, and mobile polish settings & helpers (Part 18).
 *
 * - Quality presets (LOW, MEDIUM, HIGH, ULTRA) controlling decorative particle budgets ONLY;
 *   critical danger warning geometry stays visible at EVERY setting.
 * - Distinct non-musical, rate-limited audio cues paired with visual equivalents.
 * - Zero graphics or audio calls during headless startup/runtime.
 */
public final class VisualAudioSettings {
    public static final String KEY_QUALITY = "hackustry-reborn.fx.quality";
    public static final String KEY_REDUCED_MOTION = "hackustry-reborn.fx.reducedMotion";
    public static final String KEY_SHAKE = "hackustry-reborn.fx.screenShake";
    public static final String KEY_FLASHES = "hackustry-reborn.fx.flashes";
    public static final String KEY_SFX_VOL = "hackustry-reborn.fx.volume";
    public static final String KEY_HUD_SCALE = "hackustry-reborn.ui.hudScale";
    public static final String KEY_COMPACT = "hackustry-reborn.ui.compact";

    public enum QualityPreset {
        LOW("low", "Low", 0f),
        MEDIUM("medium", "Medium", 0.35f),
        HIGH("high", "High", 0.70f),
        ULTRA("ultra", "Ultra", 1.0f);

        public final String id;
        public final String label;
        public final float particleScale;

        QualityPreset(String id, String label, float particleScale) {
            this.id = id;
            this.label = label;
            this.particleScale = particleScale;
        }

        public static QualityPreset fromId(String s) {
            for (QualityPreset q : values()) if (q.id.equalsIgnoreCase(s)) return q;
            return HIGH;
        }
    }

    public enum MachineState {
        IDLE("Idle", Color.valueOf("3df5e6")),
        PROCESSING("Processing", Color.valueOf("ffd65c")),
        MISSING_INPUT("Missing Input", Color.valueOf("ff9a3c")),
        OUTPUT_BLOCKED("Output Blocked", Color.valueOf("ff4fd8"));

        public final String label;
        public final Color color;

        MachineState(String label, Color color) {
            this.label = label;
            this.color = color;
        }
    }

    public enum CueKind {
        DISCOVERY(700L, Color.valueOf("3df5e6"), "DISCOVERY"),
        BLOCKED_ACTION(500L, Color.valueOf("ff9a3c"), "BLOCKED"),
        BOSS_CHARGE(900L, Color.valueOf("ff2e55"), "BOSS CHARGE"),
        SHIELD_BREAK(800L, Color.valueOf("ff4fd8"), "SHIELD BROKEN"),
        SECTOR_COMPLETE(1500L, Color.valueOf("ffd65c"), "SECTOR COMPLETE");

        public final long cooldownMs;
        public final Color color;
        public final String visualTag;

        CueKind(long cooldownMs, Color color, String visualTag) {
            this.cooldownMs = cooldownMs;
            this.color = color;
            this.visualTag = visualTag;
        }
    }

    private static final ObjectMap<CueKind, Long> lastCueTimes = new ObjectMap<>();
    private static String lastVisualCueText = "";
    private static Color lastVisualCueColor = Color.valueOf("3df5e6");
    private static long lastVisualCueUntilMs = 0L;
    // Adaptive cosmetic load-shedding (Part 20): gradually lowers particles under sustained frame pressure.
    private static float adaptiveLoadFactor = 1.0f;

    public static float updateLoadPressure(float frameMs) {
        if (frameMs > 20f) {
            adaptiveLoadFactor = Math.max(0f, adaptiveLoadFactor - 0.1f);
        } else if (frameMs < 14f) {
            adaptiveLoadFactor = Math.min(1f, adaptiveLoadFactor + 0.05f);
        }
        return adaptiveLoadFactor;
    }

    public static float adaptiveLoadFactor() {
        return adaptiveLoadFactor;
    }

    public static void resetLoadPressure() {
        adaptiveLoadFactor = 1.0f;
    }

    private VisualAudioSettings() {}

    public static QualityPreset quality() {
        String raw = Core.settings != null ? Core.settings.getString(KEY_QUALITY, Vars.mobile ? "low" : "high") : "high";
        return QualityPreset.fromId(raw);
    }

    public static void setQuality(QualityPreset preset) {
        if (Core.settings != null && preset != null) Core.settings.put(KEY_QUALITY, preset.id);
    }

    public static boolean reducedMotion() {
        return Core.settings != null && Core.settings.getBool(KEY_REDUCED_MOTION, false);
    }

    public static void setReducedMotion(boolean on) {
        if (Core.settings != null) Core.settings.put(KEY_REDUCED_MOTION, on);
    }

    public static boolean screenShake() {
        return Core.settings == null || Core.settings.getBool(KEY_SHAKE, true);
    }

    public static void setScreenShake(boolean on) {
        if (Core.settings != null) Core.settings.put(KEY_SHAKE, on);
    }

    public static boolean flashes() {
        return Core.settings == null || Core.settings.getBool(KEY_FLASHES, true);
    }

    public static void setFlashes(boolean on) {
        if (Core.settings != null) Core.settings.put(KEY_FLASHES, on);
    }

    public static float effectsVolume() {
        return Core.settings != null ? Mathf.clamp(Core.settings.getFloat(KEY_SFX_VOL, 0.75f), 0f, 1f) : 0.75f;
    }

    public static void setEffectsVolume(float vol) {
        if (Core.settings != null) Core.settings.put(KEY_SFX_VOL, Mathf.clamp(vol, 0f, 1f));
    }

    public static float hudScale() {
        return Core.settings != null ? Mathf.clamp(Core.settings.getFloat(KEY_HUD_SCALE, 1.0f), 0.75f, 1.4f) : 1.0f;
    }

    public static void setHudScale(float scale) {
        if (Core.settings != null) Core.settings.put(KEY_HUD_SCALE, Mathf.clamp(scale, 0.75f, 1.4f));
    }

    public static boolean compactLayout() {
        if (Core.settings != null && Core.settings.has(KEY_COMPACT)) {
            return Core.settings.getBool(KEY_COMPACT, Vars.mobile);
        }
        float sw = Core.scene != null ? Core.scene.getWidth() : 800f;
        return Vars.mobile || sw < 540f;
    }

    public static void setCompactLayout(boolean on) {
        if (Core.settings != null) Core.settings.put(KEY_COMPACT, on);
    }

    /** Decorative particles scale down cleanly on Low/Reduced Motion or under sustained load. */
    public static float decorativeParticleScale() {
        if (reducedMotion()) return 0f;
        return quality().particleScale * adaptiveLoadFactor;
    }

    /** Critical warning geometry (beams, tethers, orbital rings) is ALWAYS visible regardless of settings! */
    public static boolean warningsAlwaysVisible() {
        return true;
    }

    /** Safe bundle lookup with English fallback so missing keys never crash UI or tests. */
    public static String tr(String key, String fallback) {
        if (Core.bundle != null && Core.bundle.has(key)) return Core.bundle.get(key);
        return fallback;
    }

    /** Rate-limited non-musical audio + visual equivalent cue. Strictly NO-OP in headless! */
    public static boolean emitCue(CueKind kind, String detail) {
        return emitCueAt(kind, detail, Time.millis());
    }

    public static boolean emitCueAt(CueKind kind, String detail, long nowMs) {
        if (Vars.headless || kind == null) return false;
        long prev = lastCueTimes.get(kind, -kind.cooldownMs - 1L);
        if (nowMs - prev < kind.cooldownMs) return false;
        lastCueTimes.put(kind, nowMs);

        lastVisualCueText = kind.visualTag + (detail == null || detail.isEmpty() ? "" : ": " + detail);
        lastVisualCueColor = kind.color;
        lastVisualCueUntilMs = nowMs + 2400L;

        float vol = effectsVolume();
        if (vol > 0.001f) {
            Sound s = soundFor(kind);
            if (s != null) {
                try { s.play(vol); } catch (Throwable ignored) {}
            }
        }
        return true;
    }

    /** Testable rate-limit decision helper (no audio/graphics side effects). */
    public static boolean allowCueRateLimit(CueKind kind, long nowMs) {
        if (kind == null) return false;
        long prev = lastCueTimes.get(kind, -kind.cooldownMs - 1L);
        if (nowMs - prev < kind.cooldownMs) return false;
        lastCueTimes.put(kind, nowMs);
        return true;
    }

    public static void resetCueRateLimits() {
        lastCueTimes.clear();
    }

    public static String lastVisualCueText() { return lastVisualCueText; }
    public static Color lastVisualCueColor() { return lastVisualCueColor; }
    public static boolean hasActiveVisualCue() { return !lastVisualCueText.isEmpty() && Time.millis() < lastVisualCueUntilMs; }

    private static Sound soundFor(CueKind kind) {
        return switch (kind) {
            case DISCOVERY -> Sounds.uiUnlock;
            case BLOCKED_ACTION -> Sounds.click;
            case BOSS_CHARGE -> Sounds.acceleratorCharge;
            case SHIELD_BREAK -> Sounds.blockExplodeElectric;
            case SECTOR_COMPLETE -> Sounds.acceleratorLaunch;
        };
    }

    // ---- Refinery & Shipyard 4-state classifier + headless-safe drawing ----

    public static MachineState classifyCrafter(GenericCrafter.GenericCrafterBuild b) {
        if (b == null || !(b.block instanceof GenericCrafter gc)) return MachineState.IDLE;
        if (gc.outputItem != null && b.items != null && b.items.get(gc.outputItem.item) >= gc.itemCapacity) {
            return MachineState.OUTPUT_BLOCKED;
        }
        if (b.efficiency > 0.01f && b.progress > 0f) return MachineState.PROCESSING;
        if (b.efficiency <= 0.01f) {
            // Distinguish idle (empty build) vs missing required inputs when items don't satisfy recipe.
            if (gc.consumers.length > 0 && b.items != null) {
                return MachineState.MISSING_INPUT;
            }
        }
        if (b.warmup > 0.1f) return MachineState.PROCESSING;
        return MachineState.IDLE;
    }

    public static MachineState classifyFactory(UnitFactory.UnitFactoryBuild b) {
        if (b == null || !(b.block instanceof UnitFactory uf)) return MachineState.IDLE;
        if (b.currentPlan < 0 || b.currentPlan >= uf.plans.size) return MachineState.IDLE;
        if (b.payload != null) return MachineState.OUTPUT_BLOCKED;
        if (b.progress > 0f && b.efficiency > 0.01f) return MachineState.PROCESSING;
        if (b.efficiency <= 0.01f) return MachineState.MISSING_INPUT;
        return MachineState.IDLE;
    }

    /** Draws distinct state overlay & charge/progress bar on refineries and shipyards (no-op in headless). */
    public static void drawMachineOverlay(float x, float y, float sizeWorld, MachineState state, float progress01) {
        if (Vars.headless || state == null) return;
        float half = sizeWorld * 0.5f;
        float pulse = reducedMotion() ? 1f : (0.7f + 0.3f * Mathf.absin(Time.time, 8f, 1f));

        // 1. State border / corner indicator clearly legible at normal zoom.
        Draw.color(state.color, (state == MachineState.IDLE ? 0.35f : 0.85f) * pulse);
        Lines.stroke(state == MachineState.OUTPUT_BLOCKED ? 2.2f : 1.4f);
        switch (state) {
            case IDLE -> Lines.rect(x - half + 1f, y - half + 1f, sizeWorld - 2f, sizeWorld - 2f);
            case PROCESSING -> {
                Lines.circle(x, y, half * 0.62f * (reducedMotion() ? 1f : (0.94f + 0.06f * pulse)));
                if (decorativeParticleScale() > 0f) {
                    Lines.circle(x, y, half * 0.35f);
                }
            }
            case MISSING_INPUT -> {
                // Amber warning diamond at top edge
                Fill.poly(x, y + half - 2f, 4, 3.2f, 45f);
            }
            case OUTPUT_BLOCKED -> {
                // Magenta/crimson square lock badge at top-right
                Lines.rect(x + half - 6f, y + half - 6f, 5f, 5f);
                Fill.rect(x + half - 3.5f, y + half - 3.5f, 2.5f, 2.5f);
            }
        }

        // 2. Progress / charge bar along bottom edge when processing or blocked.
        float p = Mathf.clamp(progress01, 0f, 1f);
        if (state == MachineState.PROCESSING || state == MachineState.OUTPUT_BLOCKED) {
            float barW = sizeWorld - 4f;
            float bx = x - barW * 0.5f;
            float by = y - half + 1.5f;
            Draw.color(Color.valueOf("12151f"), 0.85f);
            Fill.rect(x, by + 1f, barW, 2.2f);
            Draw.color(state.color, 0.95f);
            Fill.rect(bx + barW * p * 0.5f, by + 1f, barW * p, 2.2f);
        }
        Draw.reset();
    }

    /** Draws a crisp directional chevron arrow along conveyors (no-op in headless). */
    public static void drawConveyorChevron(float x, float y, int rotation) {
        if (Vars.headless || decorativeParticleScale() <= 0f) return;
        float ang = rotation * 90f;
        Draw.color(Color.valueOf("3df5e6"), 0.55f);
        Lines.stroke(1.1f);
        float c = Mathf.cosDeg(ang), s = Mathf.sinDeg(ang);
        float px = -s, py = c;
        Lines.line(x - c * 2f - px * 2.2f, y - s * 2f - py * 2.2f, x + c * 2f, y + s * 2f);
        Lines.line(x - c * 2f + px * 2.2f, y - s * 2f + py * 2.2f, x + c * 2f, y + s * 2f);
        Draw.reset();
    }
}
