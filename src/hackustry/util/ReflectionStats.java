package hackustry.util;

import arc.struct.*;
import arc.util.*;
import mindustry.ctype.*;

import java.lang.reflect.*;
import java.util.*;

/** Safe reflection-based stat editor with snapshot and reset support. */
public final class ReflectionStats {
    private static final ObjectSet<String> BLOCKED_FIELDS = ObjectSet.with(
        "id", "localizedName", "name", "minfo", "alwaysUnlocked", "unlocked", "uiIcon", "fullIcon"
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

    private static final ObjectMap<SnapshotKey, Object> originals = new ObjectMap<>();

    private ReflectionStats() {}

    public static Seq<Field> editableFields(Content content) {
        Seq<Field> result = new Seq<>();
        Class<?> cls = content.getClass();
        ObjectSet<String> seen = new ObjectSet<>();

        while (cls != null && cls != Object.class) {
            for (Field f : cls.getDeclaredFields()) {
                int mod = f.getModifiers();
                if (!Modifier.isPublic(mod) || Modifier.isStatic(mod) || Modifier.isFinal(mod)) continue;
                if (BLOCKED_FIELDS.contains(f.getName()) || seen.contains(f.getName())) continue;
                Class<?> t = f.getType();
                if (t == boolean.class || t == int.class || t == float.class || t == double.class
                    || t == long.class || t == short.class || t == byte.class || t == String.class) {
                    seen.add(f.getName());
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

    /** Returns null on success, or a human-readable error message on failure. */
    public static String writeValue(Content content, Field field, String raw) {
        try {
            Class<?> t = field.getType();
            Object parsed;
            if (t == boolean.class) {
                String s = raw.trim().toLowerCase(Locale.ROOT);
                if (s.equals("true") || s.equals("1") || s.equals("yes")) {
                    parsed = Boolean.TRUE;
                } else if (s.equals("false") || s.equals("0") || s.equals("no")) {
                    parsed = Boolean.FALSE;
                } else {
                    return "Enter true or false.";
                }
            } else if (t == int.class) {
                parsed = Integer.parseInt(raw.trim());
            } else if (t == float.class) {
                float v = Float.parseFloat(raw.trim());
                if (Float.isNaN(v) || Float.isInfinite(v)) return "Value must be a finite number.";
                parsed = v;
            } else if (t == double.class) {
                double v = Double.parseDouble(raw.trim());
                if (Double.isNaN(v) || Double.isInfinite(v)) return "Value must be a finite number.";
                parsed = v;
            } else if (t == long.class) {
                parsed = Long.parseLong(raw.trim());
            } else if (t == short.class) {
                parsed = Short.parseShort(raw.trim());
            } else if (t == byte.class) {
                parsed = Byte.parseByte(raw.trim());
            } else if (t == String.class) {
                parsed = raw;
            } else {
                return "Unsupported field type: " + t.getSimpleName();
            }

            SnapshotKey key = new SnapshotKey(content, field);
            if (!originals.containsKey(key)) {
                originals.put(key, field.get(content));
            }
            field.set(content, parsed);
            return null;
        } catch (NumberFormatException e) {
            return "Invalid " + typeLabel(field) + " value: '" + raw + "'";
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
