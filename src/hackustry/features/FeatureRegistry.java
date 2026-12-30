package hackustry.features;

import arc.*;
import arc.func.*;
import arc.struct.*;

/** Registry and persistence manager for Hackustry Reborn feature toggles. */
public final class FeatureRegistry {
    public static final String PREFIX = "hackustry-reborn.feature.";

    public static final class Feature {
        public final String id;
        public final String title;
        public final String description;
        public final boolean desktopOnly;
        public final boolean defaultValue;
        public final Boolc handler;

        Feature(String id, String title, String description, boolean desktopOnly, boolean defaultValue, Boolc handler) {
            this.id = id;
            this.title = title;
            this.description = description;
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

    public static void register(String id, String title, String description, boolean desktopOnly, boolean defaultValue, Boolc handler) {
        Feature feature = new Feature(id, title, description, desktopOnly, defaultValue, handler);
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

    public static Feature find(String id) {
        return byId.get(id);
    }

    public static boolean isEnabled(String id) {
        Feature f = byId.get(id);
        boolean def = f != null && f.defaultValue;
        return Core.settings.getBool(PREFIX + id, def);
    }

    public static void setEnabled(String id, boolean enabled) {
        Feature f = byId.get(id);
        if (f == null) return;
        Core.settings.put(PREFIX + id, enabled);
        f.handler.get(enabled);
    }

    public static void toggle(String id) {
        setEnabled(id, !isEnabled(id));
    }

    public static void applyAllPersisted() {
        for (Feature f : ordered) {
            if (f.desktopOnly && !Core.app.isDesktop()) continue;
            if (isEnabled(f.id)) {
                f.handler.get(true);
            }
        }
    }

    public static void disableAll() {
        for (Feature f : ordered) {
            if (isEnabled(f.id)) {
                Core.settings.put(PREFIX + f.id, false);
                f.handler.get(false);
            }
        }
    }

    public static int activeCount() {
        int count = 0;
        for (Feature f : ordered) {
            if (f.desktopOnly && !Core.app.isDesktop()) continue;
            if (isEnabled(f.id)) count++;
        }
        return count;
    }
}
