package hackustry.features;

import arc.*;
import arc.func.*;
import arc.struct.*;
import hackustry.game.*;

/**
 * Authoritative registry and persistence owner for Hackustry Reborn toggles.
 * Separates cheat toggles, interface/accessibility preferences, and progression policy
 * so disabling cheats never unlocks research or resets user interface preferences.
 */
public final class FeatureRegistry {
    public static final String PREFIX = "hackustry-reborn.feature.";

    public enum Category {
        POLICY("Progression Policy"),
        CHEAT("Cheat Toggles"),
        INTERFACE("Interface & Accessibility");

        public final String title;

        Category(String title) {
            this.title = title;
        }
    }

    public static final class Feature {
        public final String id;
        public final String title;
        public final String description;
        public final Category category;
        public final boolean desktopOnly;
        public final boolean defaultValue;
        public final Boolc handler;

        Feature(String id, String title, String description, Category category,
                boolean desktopOnly, boolean defaultValue, Boolc handler) {
            this.id = id;
            this.title = title;
            this.description = description;
            this.category = category;
            this.desktopOnly = desktopOnly;
            this.defaultValue = defaultValue;
            this.handler = handler;
        }
    }

    private static final Seq<Feature> ordered = new Seq<>();
    private static final ObjectMap<String, Feature> byId = new ObjectMap<>();

    private FeatureRegistry() {}

    public static void clear() {
        ordered.clear();
        byId.clear();
    }

    public static void register(String id, String title, String description,
                                boolean desktopOnly, boolean defaultValue, Boolc handler) {
        register(id, title, description, Category.CHEAT, desktopOnly, defaultValue, handler);
    }

    public static void register(String id, String title, String description, Category category,
                                boolean desktopOnly, boolean defaultValue, Boolc handler) {
        Feature feature = new Feature(id, title, description, category, desktopOnly, defaultValue, handler);
        if (byId.containsKey(id)) {
            int idx = ordered.indexOf(byId.get(id));
            if (idx >= 0) ordered.set(idx, feature);
        } else {
            ordered.add(feature);
        }
        byId.put(id, feature);
    }

    public static Seq<Feature> all() {
        return ordered;
    }

    public static Seq<Feature> byCategory(Category category) {
        Seq<Feature> result = new Seq<>();
        for (Feature f : ordered) {
            if (f.category == category) result.add(f);
        }
        return result;
    }

    public static Feature find(String id) {
        return byId.get(id);
    }

    public static boolean isEnabled(String id) {
        Feature f = byId.get(id);
        boolean def = f != null && f.defaultValue;
        return Core.settings != null ? Core.settings.getBool(PREFIX + id, def) : def;
    }

    public static void setEnabled(String id, boolean enabled) {
        Feature f = byId.get(id);
        if (f == null) return;
        // Cheat toggles are strictly governed by the shared PlayModePolicy (host + mode).
        // Interface/accessibility prefs and progression policy remain controlled independently.
        if (f.category == Category.CHEAT && !PlayModePolicy.isAllowed(PlayModePolicy.Action.TOGGLE_CHEATS)) {
            return;
        }
        if (Core.settings != null) {
            Core.settings.put(PREFIX + id, enabled);
        }
        f.handler.get(enabled);
    }

    public static void toggle(String id) {
        setEnabled(id, !isEnabled(id));
    }

    /** Applies the actual persisted value (including explicit false) for every registered toggle. */
    public static void applyAllPersisted() {
        for (Feature f : ordered) {
            if (f.desktopOnly && Core.app != null && !Core.app.isDesktop()) continue;
            f.handler.get(isEnabled(f.id));
        }
    }

    /** Disables only cheat toggles; preserves progression policy and interface/accessibility preferences. */
    public static int disableAllCheats() {
        int changed = 0;
        for (Feature f : ordered) {
            if (f.category != Category.CHEAT) continue;
            if (isEnabled(f.id)) {
                if (Core.settings != null) {
                    Core.settings.put(PREFIX + f.id, false);
                }
                f.handler.get(false);
                changed++;
            }
        }
        return changed;
    }

    /**
     * Temporarily deactivates all cheat handlers without overwriting persisted user preferences.
     * Used when entering Campaign/Assisted so Unrestricted preferences are preserved cleanly.
     */
    public static void deactivateCheatsTransiently() {
        for (Feature f : ordered) {
            if (f.category != Category.CHEAT) continue;
            f.handler.get(false);
        }
    }

    /** Safe alias for {@link #disableAllCheats()} so legacy callers never unlock research or wipe UI prefs. */
    public static void disableAll() {
        disableAllCheats();
    }

    public static int activeCount() {
        int count = 0;
        for (Feature f : ordered) {
            if (f.category != Category.CHEAT) continue;
            if (f.desktopOnly && Core.app != null && !Core.app.isDesktop()) continue;
            if (isEnabled(f.id)) count++;
        }
        return count;
    }
}
