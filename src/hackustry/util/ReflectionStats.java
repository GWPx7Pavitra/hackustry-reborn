package hackustry.util;

import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.ctype.*;

import java.lang.reflect.*;
import java.util.*;

/** Safe reflection-based stat editor with protected fields, bounds validation, diff preview, and reset support. */
public final class ReflectionStats {
    /** Core identifier and serializer fields that must never be mutated at runtime. */
    public static final ObjectSet<String> PROTECTED_FIELDS = ObjectSet.with(
        "id", "localizedName", "name", "minfo", "alwaysUnlocked", "unlocked",
        "uiIcon", "fullIcon", "version", "buildType", "classId", "requirements",
        "save", "sync", "databaseTabs", "tile", "stats"
    );

    /** Footprint fields blocked during live worlds to prevent desynced tile grids/hitboxes. */
    public static final ObjectSet<String> FOOTPRINT_FIELDS = ObjectSet.with(
        "size", "sizeOffset", "clipSize", "hitSize", "solid"
    );

    /** Fields that must stay strictly finite and non-negative. */
    private static final ObjectSet<String> NON_NEGATIVE_FIELDS = ObjectSet.with(
        "health", "maxHealth", "armor", "speed", "rotateSpeed", "reload",
        "range", "buildSpeed", "mineSpeed", "mineTier", "shield", "damage",
        "splashDamage", "splashDamageRadius", "lifetime", "itemCapacity", "liquidCapacity"
    );

    private static final class SnapshotKey {
        final Content content;
        final Field field;

        SnapshotKey(Content content, Field field) {
            this.content = content;
            this.field = field;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SnapshotKey other)) return false;
            return content == other.content && field.equals(other.field);
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(content) * 31 + field.hashCode();
        }
    }

    public static final class FieldDiff {
        public final boolean valid;
        public final String error;
        public final String fieldName;
        public final String originalValue;
        public final String proposedValue;

        FieldDiff(boolean valid, String error, String fieldName, String originalValue, String proposedValue) {
            this.valid = valid;
            this.error = error;
            this.fieldName = fieldName;
            this.originalValue = originalValue;
            this.proposedValue = proposedValue;
        }
    }

    private static final ObjectMap<SnapshotKey, Object> originals = new ObjectMap<>();

    private ReflectionStats() {}

    public static boolean isProtectedField(String fieldName) {
        return fieldName == null || PROTECTED_FIELDS.contains(fieldName);
    }

    public static boolean isFootprintField(String fieldName) {
        return fieldName != null && FOOTPRINT_FIELDS.contains(fieldName);
    }

    public static boolean isBlockedInLiveWorld(String fieldName) {
        return isFootprintField(fieldName) && Vars.state != null && Vars.state.isGame();
    }

    public static Seq<Field> editableFields(Content content) {
        return editableFields(content, true);
    }

    public static Seq<Field> editableFields(Content content, boolean includeExpert) {
        Seq<Field> result = new Seq<>();
        if (content == null) return result;
        Class<?> cls = content.getClass();
        ObjectSet<String> seen = new ObjectSet<>();
        ObjectSet<String> basicSet = ObjectSet.with(
            "health", "armor", "speed", "rotateSpeed", "range", "reload",
            "mineSpeed", "mineTier", "buildSpeed", "itemCapacity", "liquidCapacity",
            "shieldHealth", "radius", "damage", "description", "trailLength", "engineSize"
        );

        while (cls != null && cls != Object.class) {
            for (Field f : cls.getDeclaredFields()) {
                int mod = f.getModifiers();
                if (!Modifier.isPublic(mod) || Modifier.isStatic(mod) || Modifier.isFinal(mod)) continue;
                String fn = f.getName();
                if (PROTECTED_FIELDS.contains(fn) || seen.contains(fn)) continue;
                if (!includeExpert && !basicSet.contains(fn)) continue;
                Class<?> t = f.getType();
                if (t == boolean.class || t == int.class || t == float.class || t == double.class
                    || t == long.class || t == short.class || t == byte.class || t == String.class) {
                    seen.add(fn);
                    result.add(f);
                }
            }
            cls = cls.getSuperclass();
        }

        result.sort(Comparator.comparing(Field::getName));
        return result;
    }

    public static String readValue(Content content, Field field) {
        try {
            Object val = field.get(content);
            return val == null ? "null" : String.valueOf(val);
        } catch (Throwable t) {
            return "<error>";
        }
    }

    public static String typeLabel(Field field) {
        Class<?> t = field.getType();
        if (t == String.class) return "string";
        return t.getSimpleName();
    }

    public static boolean isModified(Content content, Field field) {
        return originals.containsKey(new SnapshotKey(content, field));
    }

    public static int modifiedCount() {
        return originals.size;
    }

    /** Validates bounds, protection rules, and live-world footprint guards before mutating. */
    public static FieldDiff previewWrite(Content content, Field field, String raw) {
        if (content == null || field == null) {
            return new FieldDiff(false, "Missing content or field.", "", "", "");
        }
        String fn = field.getName();
        String orig = readValue(content, field);
        if (isProtectedField(fn)) {
            return new FieldDiff(false, "Protected ID/serializer field '" + fn + "' cannot be modified.", fn, orig, raw);
        }
        if (isBlockedInLiveWorld(fn)) {
            return new FieldDiff(false, "Footprint field '" + fn + "' cannot be edited inside a live world.", fn, orig, raw);
        }
        try {
            Object parsed = parseFieldValue(field, raw);
            if (NON_NEGATIVE_FIELDS.contains(fn) && parsed instanceof Number num) {
                double d = num.doubleValue();
                if (d < 0d) {
                    return new FieldDiff(false, "Field '" + fn + "' must be >= 0.", fn, orig, raw);
                }
                if (("reload".equals(fn) || "health".equals(fn) || "maxHealth".equals(fn)) && d == 0d) {
                    return new FieldDiff(false, "Field '" + fn + "' must be > 0.", fn, orig, raw);
                }
            }
            return new FieldDiff(true, null, fn, orig, String.valueOf(parsed));
        } catch (IllegalArgumentException e) {
            return new FieldDiff(false, e.getMessage(), fn, orig, raw);
        }
    }

    private static Object parseFieldValue(Field field, String raw) {
        if (raw == null) throw new IllegalArgumentException("Value cannot be null.");
        Class<?> t = field.getType();
        try {
            if (t == boolean.class) {
                String s = raw.trim().toLowerCase(Locale.ROOT);
                if (s.equals("true") || s.equals("1") || s.equals("yes")) return Boolean.TRUE;
                if (s.equals("false") || s.equals("0") || s.equals("no")) return Boolean.FALSE;
                throw new IllegalArgumentException("Enter true or false.");
            } else if (t == int.class) {
                return Integer.parseInt(raw.trim());
            } else if (t == float.class) {
                float v = Float.parseFloat(raw.trim());
                if (Float.isNaN(v) || Float.isInfinite(v)) throw new IllegalArgumentException("Value must be a finite number.");
                return v;
            } else if (t == double.class) {
                double v = Double.parseDouble(raw.trim());
                if (Double.isNaN(v) || Double.isInfinite(v)) throw new IllegalArgumentException("Value must be a finite number.");
                return v;
            } else if (t == long.class) {
                return Long.parseLong(raw.trim());
            } else if (t == short.class) {
                return Short.parseShort(raw.trim());
            } else if (t == byte.class) {
                return Byte.parseByte(raw.trim());
            } else if (t == String.class) {
                return raw;
            }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid " + typeLabel(field) + " value: '" + raw + "'");
        }
        throw new IllegalArgumentException("Unsupported field type: " + t.getSimpleName());
    }

    /** Returns null on success, or a human-readable error message on failure. */
    public static String writeValue(Content content, Field field, String raw) {
        FieldDiff diff = previewWrite(content, field, raw);
        if (!diff.valid) return diff.error;
        try {
            Object parsed = parseFieldValue(field, raw);
            SnapshotKey key = new SnapshotKey(content, field);
            if (!originals.containsKey(key)) {
                originals.put(key, field.get(content));
            }
            field.set(content, parsed);
            return null;
        } catch (Throwable t) {
            Log.err("Failed to edit field " + field.getName(), t);
            return "Failed: " + t.getMessage();
        }
    }

    public static void resetField(Content content, Field field) {
        SnapshotKey key = new SnapshotKey(content, field);
        if (!originals.containsKey(key)) return;
        try {
            field.set(content, originals.remove(key));
        } catch (Throwable t) {
            Log.err("Failed to restore field " + field.getName(), t);
        }
    }

    public static int resetAll() {
        int count = originals.size;
        for (ObjectMap.Entry<SnapshotKey, Object> entry : originals) {
            try {
                entry.key.field.set(entry.key.content, entry.value);
            } catch (Throwable t) {
                Log.err("Failed to restore field " + entry.key.field.getName(), t);
            }
        }
        originals.clear();
        return count;
    }
}
