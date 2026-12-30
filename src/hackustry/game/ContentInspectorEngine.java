package hackustry.game;

import arc.struct.*;
import arc.util.*;
import arc.util.serialization.*;
import hackustry.util.*;
import mindustry.*;
import mindustry.ai.types.*;
import mindustry.ctype.*;
import mindustry.entities.bullet.*;
import mindustry.entities.units.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.defense.turrets.*;

import java.lang.reflect.*;
import java.util.*;

/**
 * Headless-testable backend for Part 09 — Unit editor, source-mod filtering,
 * unit/turret comparison with consistent units, instance-vs-type scoping,
 * shared-projectile copy-on-write cloning, preset preview/rollback,
 * and compatibility reporting.
 */
public final class ContentInspectorEngine {
    public enum Scope {
        INSTANCE("Single Unit Instance (isolated)"),
        TYPE("Shared Type Definition (affects all units/blocks of this type)");

        public final String label;

        Scope(String label) {
            this.label = label;
        }
    }

    public enum InstanceField {
        HEALTH("health", "Current HP", 1f, 1_000_000_000f),
        MAX_HEALTH("maxHealth", "Max HP", 1f, 1_000_000_000f),
        SHIELD("shield", "Shield HP", 0f, 1_000_000_000f),
        ARMOR_OVERRIDE("armorOverride", "Armor Override", 0f, 1_000_000f),
        ROTATION("rotation", "Rotation (deg)", -360f, 720f),
        ELEVATION("elevation", "Elevation", 0f, 1f),
        SPEED_MULT("speedMultiplier", "Speed Multiplier", 0.05f, 50f),
        RELOAD_MULT("reloadMultiplier", "Reload Multiplier", 0.05f, 50f),
        DAMAGE_MULT("damageMultiplier", "Damage Multiplier", 0f, 100f),
        BUILD_SPEED_MULT("buildSpeedMultiplier", "Build Speed Multiplier", 0f, 100f),
        DRAG_MULT("dragMultiplier", "Drag Multiplier", 0.05f, 20f),
        HEALTH_MULT("healthMultiplier", "Health Multiplier", 0.05f, 100f);

        public final String id;
        public final String label;
        public final float min;
        public final float max;

        InstanceField(String id, String label, float min, float max) {
            this.id = id;
            this.label = label;
            this.min = min;
            this.max = max;
        }

        public static InstanceField fromId(String id) {
            for (InstanceField f : values()) {
                if (f.id.equalsIgnoreCase(id)) return f;
            }
            return null;
        }
    }

    public enum BulletField {
        DAMAGE("damage", 0f, 1_000_000_000f),
        SPLASH_DAMAGE("splashDamage", 0f, 1_000_000_000f),
        SPEED("speed", 0f, 200f),
        LIFETIME("lifetime", 1f, 3600f),
        HOMING_POWER("homingPower", 0f, 10f),
        HOMING_RANGE("homingRange", 0f, 2000f);

        public final String id;
        public final float min;
        public final float max;

        BulletField(String id, float min, float max) {
            this.id = id;
            this.min = min;
            this.max = max;
        }
    }

    public static final class CombatProfile {
        public final String name;
        public final String id;
        public final String sourceMod;
        public final String kind;
        public final float rangeTiles;
        public final float damagePerShot;
        public final float reloadSeconds;
        public final float speedTilesPerSec;
        public final float estimatedDps;
        public final float health;
        public final float armor;
        public final Seq<String> notes = new Seq<>();
        public final Seq<String> unsupported = new Seq<>();

        CombatProfile(String name, String id, String sourceMod, String kind,
                      float rangeTiles, float damagePerShot, float reloadSeconds,
                      float speedTilesPerSec, float estimatedDps, float health, float armor) {
            this.name = name;
            this.id = id;
            this.sourceMod = sourceMod;
            this.kind = kind;
            this.rangeTiles = rangeTiles;
            this.damagePerShot = damagePerShot;
            this.reloadSeconds = reloadSeconds;
            this.speedTilesPerSec = speedTilesPerSec;
            this.estimatedDps = estimatedDps;
            this.health = health;
            this.armor = armor;
        }
    }

    public static final class ComparisonReport {
        public final CombatProfile a;
        public final CombatProfile b;

        ComparisonReport(CombatProfile a, CombatProfile b) {
            this.a = a;
            this.b = b;
        }

        public String formattedSummary() {
            StringBuilder sb = new StringBuilder();
            sb.append(a.name).append(" [").append(a.sourceMod).append("] vs ")
                .append(b.name).append(" [").append(b.sourceMod).append("]\n");
            appendRow(sb, "Range (tiles)", a.rangeTiles, b.rangeTiles);
            appendRow(sb, "Damage/shot (est.)", a.damagePerShot, b.damagePerShot);
            appendRow(sb, "Reload (sec)", a.reloadSeconds, b.reloadSeconds);
            appendRow(sb, "Move speed (tiles/s)", a.speedTilesPerSec, b.speedTilesPerSec);
            appendRow(sb, "Sustained DPS (est.)", a.estimatedDps, b.estimatedDps);
            appendRow(sb, "Health", a.health, b.health);
            appendRow(sb, "Armor", a.armor, b.armor);
            if (!a.unsupported.isEmpty()) sb.append("A unsupported: ").append(a.unsupported.toString(", ")).append("\n");
            if (!b.unsupported.isEmpty()) sb.append("B unsupported: ").append(b.unsupported.toString(", ")).append("\n");
            if (!a.notes.isEmpty()) sb.append("A notes: ").append(a.notes.toString("; ")).append("\n");
            if (!b.notes.isEmpty()) sb.append("B notes: ").append(b.notes.toString("; "));
            return sb.toString().trim();
        }

        private void appendRow(StringBuilder sb, String label, float av, float bv) {
            sb.append(label).append(": ").append(Strings.fixed(av, 2)).append(" vs ").append(Strings.fixed(bv, 2)).append("\n");
        }
    }

    public static final class PresetEntry {
        public final String contentId;
        public final String fieldName;
        public final String value;

        public PresetEntry(String contentId, String fieldName, String value) {
            this.contentId = contentId;
            this.fieldName = fieldName;
            this.value = value;
        }
    }

    public static final class EditPreset {
        public final String name;
        public final Seq<PresetEntry> entries = new Seq<>();

        public EditPreset(String name) {
            this.name = name == null ? "Unnamed Preset" : name;
        }
    }

    public static final class CompatibilityReport {
        public final Seq<String> missingContent = new Seq<>();
        public final Seq<String> conflictingEdits = new Seq<>();
        public final Seq<String> unsupportedFields = new Seq<>();
        public final Seq<String> protectedOrBlocked = new Seq<>();
        public final Seq<String> previewDiffs = new Seq<>();

        public boolean hasIssues() {
            return !missingContent.isEmpty() || !conflictingEdits.isEmpty()
                || !unsupportedFields.isEmpty() || !protectedOrBlocked.isEmpty();
        }
    }

    private static final class InstanceSnap {
        final float health, maxHealth, shield, armorOverride, rotation, elevation;
        final float speedMult, reloadMult, damageMult, buildSpeedMult, dragMult, healthMult;
        final UnitController controller;

        InstanceSnap(Unit u) {
            this.health = u.health();
            this.maxHealth = u.maxHealth();
            this.shield = u.shield();
            this.armorOverride = u.armorOverride();
            this.rotation = u.rotation();
            this.elevation = u.elevation();
            this.speedMult = u.speedMultiplier();
            this.reloadMult = u.reloadMultiplier();
            this.damageMult = u.damageMultiplier();
            this.buildSpeedMult = u.buildSpeedMultiplier();
            this.dragMult = u.dragMultiplier();
            this.healthMult = u.healthMultiplier();
            this.controller = u.controller();
        }

        void restore(Unit u) {
            u.maxHealth(maxHealth);
            u.health(health);
            u.shield(shield);
            u.armorOverride(armorOverride);
            u.rotation(rotation);
            u.elevation(elevation);
            u.speedMultiplier(speedMult);
            u.reloadMultiplier(reloadMult);
            u.damageMultiplier(damageMult);
            u.buildSpeedMultiplier(buildSpeedMult);
            u.dragMultiplier(dragMult);
            u.healthMultiplier(healthMult);
            if (controller != null) u.controller(controller);
        }
    }

    private static final class WeaponBulletSnap {
        final BulletType original;
        final BulletType clone;

        WeaponBulletSnap(BulletType original, BulletType clone) {
            this.original = original;
            this.clone = clone;
        }
    }

    private static final WeakHashMap<Unit, InstanceSnap> instanceSnaps = new WeakHashMap<>();
    private static final IdentityHashMap<Weapon, WeaponBulletSnap> weaponBulletSnaps = new IdentityHashMap<>();
    private static final IdentityHashMap<PowerTurret, WeaponBulletSnap> powerTurretBulletSnaps = new IdentityHashMap<>();
    private static final ObjectMap<String, Object> presetRollbackSnaps = new ObjectMap<>();

    private ContentInspectorEngine() {}

    public static void onWorldReset() {
        instanceSnaps.clear();
    }

    // ================= SOURCE MOD IDENTIFICATION & FILTERING =================
    public static String sourceModId(UnlockableContent c) {
        if (c == null || c.minfo == null || c.minfo.mod == null || c.minfo.mod.name == null) {
            return "vanilla";
        }
        return c.minfo.mod.name;
    }

    public static Seq<String> installedModIds() {
        Seq<String> out = new Seq<>();
        ObjectSet<String> seen = new ObjectSet<>();
        out.add("All");
        out.add("vanilla");
        seen.add("All");
        seen.add("vanilla");
        if (Vars.content != null) {
            for (Seq<Content> bucket : Vars.content.getContentMap()) {
                for (Content c : bucket) {
                    if (c instanceof UnlockableContent u) {
                        String mod = sourceModId(u);
                        if (seen.add(mod)) out.add(mod);
                    }
                }
            }
        }
        return out;
    }

    public static boolean matchesSearchAndMod(UnlockableContent u, String query, String modFilter) {
        if (u == null) return false;
        String src = sourceModId(u);
        if (modFilter != null && !modFilter.isEmpty() && !"All".equalsIgnoreCase(modFilter)) {
            if ("Hackustry".equalsIgnoreCase(modFilter)) {
                if (!"hackustry-reborn".equals(src)) return false;
            } else if (!src.equalsIgnoreCase(modFilter)) {
                return false;
            }
        }
        if (query == null || query.trim().isEmpty()) return true;
        String q = query.trim().toLowerCase(Locale.ROOT);
        String loc = u.localizedName != null ? u.localizedName.toLowerCase(Locale.ROOT) : "";
        String id = u.name != null ? u.name.toLowerCase(Locale.ROOT) : "";
        return loc.contains(q) || id.contains(q) || src.toLowerCase(Locale.ROOT).contains(q);
    }

    // ================= UNIT & TURRET COMPARISON =================
    public static CombatProfile profileOf(UnlockableContent content) {
        if (content instanceof UnitType ut) {
            float rangeTiles = ut.range / Vars.tilesize;
            float totalDps = 0f;
            float maxShot = 0f;
            float bestReloadSec = 0f;
            Seq<String> notes = new Seq<>();
            Seq<String> unsupported = new Seq<>();
            notes.add("Sustained DPS is an estimate ignoring armor, splash, and travel time.");

            for (Weapon w : ut.weapons) {
                if (w == null || w.bullet == null) continue;
                float reloadSec = Math.max(0.01f, w.reload / 60f);
                int barrels = (w.mirror ? 2 : 1) * (w.shoot != null ? Math.max(1, w.shoot.shots) : 1);
                float dmg = w.bullet.damage;
                if (w.bullet instanceof LightningBulletType) {
                    unsupported.add("Lightning chain hits");
                }
                if (w.bullet instanceof ContinuousBulletType) {
                    unsupported.add("Continuous beam tick scaling");
                }
                if (w.bullet.splashDamage > 0f) {
                    notes.add("Excludes splash (" + Strings.fixed(w.bullet.splashDamage, 0) + ")");
                }
                maxShot = Math.max(maxShot, dmg);
                if (bestReloadSec == 0f || reloadSec < bestReloadSec) bestReloadSec = reloadSec;
                totalDps += (dmg * barrels) / reloadSec;
                if (rangeTiles <= 0f) {
                    rangeTiles = (w.bullet.speed * w.bullet.lifetime) / Vars.tilesize;
                }
            }
            float moveTilesPerSec = ut.speed * 60f / Vars.tilesize;
            CombatProfile p = new CombatProfile(ut.localizedName, ut.name, sourceModId(ut), "Unit",
                rangeTiles, maxShot, bestReloadSec, moveTilesPerSec, totalDps, ut.health, ut.armor);
            p.notes.addAll(notes);
            p.unsupported.addAll(unsupported);
            return p;
        }

        if (content instanceof Turret t) {
            float rangeTiles = t.range / Vars.tilesize;
            float reloadSec = Math.max(0.01f, t.reload / 60f);
            float dmg = 0f;
            float dps = 0f;
            Seq<String> notes = new Seq<>();
            Seq<String> unsupported = new Seq<>();
            notes.add("Sustained DPS is an estimate ignoring ammo logistics, armor & coolant.");

            if (t instanceof PowerTurret pt && pt.shootType != null) {
                dmg = pt.shootType.damage;
                int shots = pt.shoot != null ? Math.max(1, pt.shoot.shots) : 1;
                dps = dmg * shots / reloadSec;
                if (pt.shootType instanceof ContinuousBulletType) unsupported.add("Continuous beam tick scaling");
            } else if (t instanceof ItemTurret it && it.ammoTypes != null && !it.ammoTypes.isEmpty()) {
                for (var e : it.ammoTypes) {
                    if (e.value != null && e.value.damage > dmg) dmg = e.value.damage;
                }
                int shots = it.shoot != null ? Math.max(1, it.shoot.shots) : 1;
                dps = dmg * shots / reloadSec;
                notes.add("Uses highest-damage ammo type.");
            } else if (t instanceof LiquidTurret lt && lt.ammoTypes != null && !lt.ammoTypes.isEmpty()) {
                for (var e : lt.ammoTypes) {
                    if (e.value != null && e.value.damage > dmg) dmg = e.value.damage;
                }
                dps = dmg / reloadSec;
                notes.add("Uses highest-damage liquid ammo.");
            }
            CombatProfile p = new CombatProfile(t.localizedName, t.name, sourceModId(t), "Turret",
                rangeTiles, dmg, reloadSec, 0f, dps, t.health, t.armor);
            p.notes.addAll(notes);
            p.unsupported.addAll(unsupported);
            return p;
        }

        if (content instanceof PointDefenseTurret pd) {
            float rangeTiles = pd.range / Vars.tilesize;
            float reloadSec = Math.max(0.01f, pd.reload / 60f);
            CombatProfile p = new CombatProfile(pd.localizedName, pd.name, sourceModId(pd), "PointDefense",
                rangeTiles, pd.bulletDamage, reloadSec, 0f, pd.bulletDamage / reloadSec, pd.health, pd.armor);
            p.unsupported.add("Projectile interception targeting");
            return p;
        }

        return new CombatProfile(content.localizedName, content.name, sourceModId(content),
            content.getContentType().name(), 0f, 0f, 0f, 0f, 0f,
            content instanceof Block b ? b.health : 0f,
            content instanceof Block b ? b.armor : 0f);
    }

    public static ComparisonReport compare(UnlockableContent a, UnlockableContent b) {
        return new ComparisonReport(profileOf(a), profileOf(b));
    }

    // ================= SCOPED SINGLE-UNIT INSTANCE EDITOR =================
    public static String applyInstanceEdit(Unit unit, InstanceField field, float proposed) {
        if (unit == null || field == null) return "Missing unit or field.";
        if (Float.isNaN(proposed) || Float.isInfinite(proposed)) return "Value must be finite.";
        if (proposed < field.min || proposed > field.max) {
            return field.id + " out of safe bounds [" + field.min + ", " + field.max + "].";
        }
        instanceSnaps.computeIfAbsent(unit, InstanceSnap::new);
        switch (field) {
            case HEALTH -> unit.health(proposed);
            case MAX_HEALTH -> unit.maxHealth(proposed);
            case SHIELD -> unit.shield(proposed);
            case ARMOR_OVERRIDE -> unit.armorOverride(proposed);
            case ROTATION -> unit.rotation(proposed);
            case ELEVATION -> unit.elevation(proposed);
            case SPEED_MULT -> unit.speedMultiplier(proposed);
            case RELOAD_MULT -> unit.reloadMultiplier(proposed);
            case DAMAGE_MULT -> unit.damageMultiplier(proposed);
            case BUILD_SPEED_MULT -> unit.buildSpeedMultiplier(proposed);
            case DRAG_MULT -> unit.dragMultiplier(proposed);
            case HEALTH_MULT -> unit.healthMultiplier(proposed);
        }
        return null;
    }

    public static String applyInstanceAi(Unit unit, String aiName) {
        if (unit == null || aiName == null) return "Missing unit or AI name.";
        instanceSnaps.computeIfAbsent(unit, InstanceSnap::new);
        UnitController ai = switch (aiName.toLowerCase(Locale.ROOT)) {
            case "flying" -> new FlyingAI();
            case "ground" -> new GroundAI();
            case "builder" -> new BuilderAI();
            case "miner" -> new MinerAI();
            default -> null;
        };
        if (ai == null) return "Unsupported AI preset: " + aiName;
        unit.controller(ai);
        return null;
    }

    public static boolean resetInstance(Unit unit) {
        InstanceSnap snap = instanceSnaps.remove(unit);
        if (snap == null) return false;
        snap.restore(unit);
        return true;
    }

    public static int trackedInstanceCount() {
        return instanceSnaps.size();
    }

    // ================= SHARED BULLET DETECTION & COPY-ON-WRITE =================
    public static Seq<String> bulletUsers(BulletType target) {
        Seq<String> users = new Seq<>();
        if (target == null || Vars.content == null) return users;
        for (UnitType ut : Vars.content.units()) {
            if (ut == null || ut.weapons == null) continue;
            for (int i = 0; i < ut.weapons.size; i++) {
                Weapon w = ut.weapons.get(i);
                if (w != null && w.bullet == target) {
                    users.add(ut.name + " weapon[" + i + "]");
                }
            }
        }
        for (Block b : Vars.content.blocks()) {
            if (b instanceof PowerTurret pt && pt.shootType == target) {
                users.add(pt.name + " shootType");
            } else if (b instanceof ItemTurret it && it.ammoTypes != null) {
                for (var e : it.ammoTypes) {
                    if (e.value == target) users.add(it.name + " ammo[" + e.key.name + "]");
                }
            } else if (b instanceof LiquidTurret lt && lt.ammoTypes != null) {
                for (var e : lt.ammoTypes) {
                    if (e.value == target) users.add(lt.name + " ammo[" + e.key.name + "]");
                }
            }
        }
        return users;
    }

    public static boolean isBulletShared(BulletType bt) {
        return bulletUsers(bt).size > 1;
    }

    /** Edits a weapon's bullet safely: clones copy-on-write if shared with any other weapon/turret. */
    public static String applyWeaponBulletEdit(Weapon weapon, BulletField field, float proposed, Seq<Weapon> extraCheckPool) {
        if (weapon == null || weapon.bullet == null || field == null) return "Missing weapon or bullet.";
        if (Float.isNaN(proposed) || Float.isInfinite(proposed) || proposed < field.min || proposed > field.max) {
            return field.id + " out of safe bounds [" + field.min + ", " + field.max + "].";
        }
        boolean shared = isBulletShared(weapon.bullet);
        if (!shared && extraCheckPool != null) {
            int refs = 0;
            for (Weapon w : extraCheckPool) {
                if (w != null && w.bullet == weapon.bullet) refs++;
            }
            shared = refs > 1;
        }
        if (shared && !weaponBulletSnaps.containsKey(weapon)) {
            BulletType original = weapon.bullet;
            BulletType cloned = original.copy();
            weapon.bullet = cloned;
            weaponBulletSnaps.put(weapon, new WeaponBulletSnap(original, cloned));
        }
        setBulletField(weapon.bullet, field, proposed);
        return null;
    }

    public static boolean rollbackWeaponBullet(Weapon weapon) {
        WeaponBulletSnap snap = weaponBulletSnaps.remove(weapon);
        if (snap == null) return false;
        weapon.bullet = snap.original;
        return true;
    }

    public static String applyPowerTurretBulletEdit(PowerTurret turret, BulletField field, float proposed) {
        if (turret == null || turret.shootType == null || field == null) return "Missing turret or bullet.";
        if (Float.isNaN(proposed) || Float.isInfinite(proposed) || proposed < field.min || proposed > field.max) {
            return field.id + " out of safe bounds [" + field.min + ", " + field.max + "].";
        }
        if (isBulletShared(turret.shootType) && !powerTurretBulletSnaps.containsKey(turret)) {
            BulletType original = turret.shootType;
            BulletType cloned = original.copy();
            turret.shootType = cloned;
            powerTurretBulletSnaps.put(turret, new WeaponBulletSnap(original, cloned));
        }
        setBulletField(turret.shootType, field, proposed);
        return null;
    }

    public static boolean rollbackPowerTurretBullet(PowerTurret turret) {
        WeaponBulletSnap snap = powerTurretBulletSnaps.remove(turret);
        if (snap == null) return false;
        turret.shootType = snap.original;
        return true;
    }

    private static void setBulletField(BulletType bt, BulletField field, float val) {
        switch (field) {
            case DAMAGE -> bt.damage = val;
            case SPLASH_DAMAGE -> bt.splashDamage = val;
            case SPEED -> bt.speed = val;
            case LIFETIME -> bt.lifetime = val;
            case HOMING_POWER -> bt.homingPower = val;
            case HOMING_RANGE -> bt.homingRange = val;
        }
    }

    // ================= PRESETS, COMPATIBILITY & ROLLBACK =================
    public static CompatibilityReport buildCompatibilityReport(EditPreset preset) {
        CompatibilityReport r = new CompatibilityReport();
        if (preset == null) return r;
        ObjectMap<String, String> seen = new ObjectMap<>();
        for (PresetEntry e : preset.entries) {
            UnlockableContent c = findContentById(e.contentId);
            if (c == null) {
                r.missingContent.add(e.contentId);
                continue;
            }
            String key = e.contentId + "#" + e.fieldName;
            if (seen.containsKey(key) && !seen.get(key).equals(e.value)) {
                r.conflictingEdits.add(key + " (" + seen.get(key) + " vs " + e.value + ")");
            }
            seen.put(key, e.value);

            Field field = findPublicField(c, e.fieldName);
            if (field == null) {
                r.unsupportedFields.add(key);
                continue;
            }
            ReflectionStats.FieldDiff diff = ReflectionStats.previewWrite(c, field, e.value);
            if (!diff.valid) {
                r.protectedOrBlocked.add(key + ": " + diff.error);
            } else {
                r.previewDiffs.add(key + ": " + diff.originalValue + " -> " + diff.proposedValue);
            }
        }
        return r;
    }

    public static CompatibilityReport applyPreset(EditPreset preset) {
        CompatibilityReport r = buildCompatibilityReport(preset);
        if (preset == null) return r;
        presetRollbackSnaps.clear();
        for (PresetEntry e : preset.entries) {
            UnlockableContent c = findContentById(e.contentId);
            if (c == null) continue;
            Field f = findPublicField(c, e.fieldName);
            if (f == null) continue;
            String key = e.contentId + "#" + e.fieldName;
            if (!presetRollbackSnaps.containsKey(key)) {
                try {
                    presetRollbackSnaps.put(key, f.get(c));
                } catch (Throwable ignored) {}
            }
            ReflectionStats.writeValue(c, f, e.value);
        }
        return r;
    }

    public static int rollbackLastPreset() {
        int restored = 0;
        for (ObjectMap.Entry<String, Object> entry : presetRollbackSnaps) {
            int sep = entry.key.indexOf('#');
            if (sep <= 0) continue;
            String cid = entry.key.substring(0, sep);
            String fn = entry.key.substring(sep + 1);
            UnlockableContent c = findContentById(cid);
            Field f = c != null ? findPublicField(c, fn) : null;
            if (c != null && f != null) {
                try {
                    f.set(c, entry.value);
                    restored++;
                } catch (Throwable ignored) {}
            }
        }
        presetRollbackSnaps.clear();
        return restored;
    }

    public static EditPreset parsePresetJson(String raw) {
        Jval root = Jval.read(raw);
        EditPreset p = new EditPreset(root.getString("name", "Imported Preset"));
        if (root.has("entries") && root.get("entries").isArray()) {
            for (Jval item : root.get("entries").asArray()) {
                p.entries.add(new PresetEntry(
                    item.getString("contentId", ""),
                    item.getString("field", ""),
                    item.getString("value", "")
                ));
            }
        }
        return p;
    }

    public static UnlockableContent findContentById(String stableId) {
        if (stableId == null || stableId.isEmpty() || Vars.content == null) return null;
        for (Seq<Content> bucket : Vars.content.getContentMap()) {
            for (Content c : bucket) {
                if (c instanceof UnlockableContent u && stableId.equals(u.name)) return u;
            }
        }
        return null;
    }

    private static Field findPublicField(Content c, String fieldName) {
        Class<?> cls = c.getClass();
        while (cls != null && cls != Object.class) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                int mod = f.getModifiers();
                if (Modifier.isPublic(mod) && !Modifier.isStatic(mod) && !Modifier.isFinal(mod)) {
                    return f;
                }
                return null;
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            }
        }
        return null;
    }

    public static String[] supportedInstanceFieldNames() {
        String[] names = new String[InstanceField.values().length + 1];
        for (int i = 0; i < InstanceField.values().length; i++) {
            names[i] = InstanceField.values()[i].id;
        }
        names[names.length - 1] = "controller (flying/ground/builder/miner)";
        return names;
    }
}
