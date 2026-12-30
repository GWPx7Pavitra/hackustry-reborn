package hackustry.features;

import arc.*;
import arc.files.*;
import arc.func.*;
import arc.input.*;
import arc.struct.*;
import arc.util.*;
import arc.util.serialization.*;
import hackustry.content.*;
import hackustry.game.*;
import mindustry.*;
import mindustry.ctype.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.world.blocks.storage.*;

import java.util.*;

/**
 * Authoritative headless-testable backend for Cheat Studio (Part 08):
 * command palette, 6 favorites, recent actions, rebindable shortcuts with conflict detection,
 * active effect strip with durations & one-click cancellation, bulk previews,
 * named versioned JSON profiles with import preview/skipped/missing-mod reporting,
 * one-click previous-profile restoration, mobile radial docking settings,
 * and explicit scoped research unlock backups.
 */
public final class CheatStudioManager {
    public static final int FAVORITE_SLOTS = 6;
    public static final int MAX_RECENT = 10;
    public static final int PROFILE_SCHEMA_VERSION = 3;

    public static final String KEY_FAVORITES = "hackustry-reborn.studio.favorites";
    public static final String KEY_BINDINGS = "hackustry-reborn.studio.bindings";
    public static final String KEY_PROFILES = "hackustry-reborn.studio.profiles";
    public static final String KEY_PREV_PROFILE = "hackustry-reborn.studio.previousProfile";
    public static final String KEY_RADIAL_DOCK = "hackustry-reborn.studio.radialDock";
    public static final String KEY_RADIAL_TAP = "hackustry-reborn.studio.radialTapMode";
    public static final String KEY_STRIP_COLLAPSED = "hackustry-reborn.studio.stripCollapsed";
    public static final String KEY_HUD_BUTTON = "hackustry-reborn.hud-button";
    public static final String KEY_TIME_HUD = "hackustry-reborn.time-hud";

    public enum DockSide {
        LEFT("left", "Left"),
        RIGHT("right", "Right");

        public final String id;
        public final String label;

        DockSide(String id, String label) {
            this.id = id;
            this.label = label;
        }

        public static DockSide fromId(String s) {
            return "left".equalsIgnoreCase(s) ? LEFT : RIGHT;
        }
    }

    public enum UnlockScope {
        HACKUSTRY_ITEMS("Hackustry Items"),
        HACKUSTRY_BLOCKS("Hackustry Blocks"),
        HACKUSTRY_UNITS("Hackustry Units"),
        HACKUSTRY_ALL("All Hackustry Content"),
        ALL_CONTENT("All Content (Vanilla + Mods)");

        public final String label;

        UnlockScope(String label) {
            this.label = label;
        }
    }

    public static final class BulkPreview {
        public final String actionName;
        public final int targetCount;
        public final String area;
        public final String duration;
        public final String teamName;

        public BulkPreview(String actionName, int targetCount, String area, String duration, String teamName) {
            this.actionName = actionName;
            this.targetCount = targetCount;
            this.area = area;
            this.duration = duration;
            this.teamName = teamName;
        }

        public String summary() {
            return actionName + " | targets=" + targetCount + " | area=" + area
                + " | duration=" + duration + " | team=" + teamName;
        }
    }

    public static final class StudioAction {
        public final String id;
        public final String name;
        public final String[] aliases;
        public final String permittedTargets;
        public final String sourceMod;
        public final PlayModePolicy.Action policyAction;
        public final boolean desktopOnly;
        public final boolean requiresGame;
        public final boolean isBulk;
        public final Prov<String> currentValue;
        public final Prov<BulkPreview> bulkPreview;
        public final Runnable execute;
        public final Runnable cancel;

        StudioAction(String id, String name, String[] aliases, String permittedTargets, String sourceMod,
                     PlayModePolicy.Action policyAction, boolean desktopOnly, boolean requiresGame, boolean isBulk,
                     Prov<String> currentValue, Prov<BulkPreview> bulkPreview, Runnable execute, Runnable cancel) {
            this.id = id;
            this.name = name;
            this.aliases = aliases != null ? aliases : new String[0];
            this.permittedTargets = permittedTargets;
            this.sourceMod = sourceMod;
            this.policyAction = policyAction;
            this.desktopOnly = desktopOnly;
            this.requiresGame = requiresGame;
            this.isBulk = isBulk;
            this.currentValue = currentValue;
            this.bulkPreview = bulkPreview;
            this.execute = execute;
            this.cancel = cancel;
        }
    }

    public static final class ActiveEffect {
        public final String id;
        public final String label;
        public float remainingSeconds;
        public final float totalSeconds;
        public final boolean isToggle;
        final Runnable canceller;

        ActiveEffect(String id, String label, float totalSeconds, boolean isToggle, Runnable canceller) {
            this.id = id;
            this.label = label;
            this.remainingSeconds = totalSeconds;
            this.totalSeconds = totalSeconds;
            this.isToggle = isToggle;
            this.canceller = canceller;
        }
    }

    public static final class BindResult {
        public final boolean ok;
        public final String conflictActionId;
        public final String message;

        BindResult(boolean ok, String conflictActionId, String message) {
            this.ok = ok;
            this.conflictActionId = conflictActionId;
            this.message = message;
        }
    }

    public static final class ImportPreview {
        public boolean valid;
        public String error;
        public String profileName = "unnamed";
        public int version;
        public final Seq<String> requiredMods = new Seq<>();
        public final Seq<String> missingMods = new Seq<>();
        public final Seq<String> appliedKeys = new Seq<>();
        public final Seq<String> skippedEntries = new Seq<>();
        public boolean researchRejected;
    }

    public static final class ScopedUnlockResult {
        public final boolean ok;
        public final int unlockedCount;
        public final Fi backupFile;
        public final String message;

        ScopedUnlockResult(boolean ok, int unlockedCount, Fi backupFile, String message) {
            this.ok = ok;
            this.unlockedCount = unlockedCount;
            this.backupFile = backupFile;
            this.message = message;
        }
    }

    private static final Seq<StudioAction> actions = new Seq<>();
    private static final ObjectMap<String, StudioAction> actionsById = new ObjectMap<>();
    private static final Seq<String> recentIds = new Seq<>();
    private static final Seq<ActiveEffect> timedEffects = new Seq<>();
    private static final ObjectMap<String, String> bindings = new ObjectMap<>(); // actionId -> KeyCode name
    private static final String[] favorites = new String[FAVORITE_SLOTS];
    private static boolean initialized = false;

    // UI dialog callbacks registered by HackustryMod when client loads.
    public static Runnable openHubAction = () -> {};
    public static Runnable openPaletteAction = () -> {};
    public static Runnable openBlocksAction = () -> {};
    public static Runnable openContentAction = () -> {};
    public static Runnable openWorldOptionsAction = () -> {};
    public static Runnable openGuideAction = () -> {};
    public static Runnable openPlayModeAction = () -> {};
    public static Runnable openProfilesAction = () -> {};

    private CheatStudioManager() {}

    public static void ensureInitialized() {
        if (!initialized) {
            initialized = true;
            registerDefaultActions();
            loadPersisted();
        }
    }

    public static void resetAndReload() {
        initialized = false;
        actions.clear();
        actionsById.clear();
        recentIds.clear();
        timedEffects.clear();
        bindings.clear();
        Arrays.fill(favorites, null);
        ensureInitialized();
    }

    public static void registerDefaultActions() {
        actions.clear();
        actionsById.clear();

        // 1) All FeatureRegistry toggles (authoritative owner preserved).
        for (FeatureRegistry.Feature f : FeatureRegistry.all()) {
            PlayModePolicy.Action policyAct = f.category == FeatureRegistry.Category.CHEAT
                ? PlayModePolicy.Action.TOGGLE_CHEATS
                : PlayModePolicy.Action.CLIENT_HUD_PREFS;
            String[] aliases = buildFeatureAliases(f.id);
            register(new StudioAction(
                "feature:" + f.id,
                f.title,
                aliases,
                f.category == FeatureRegistry.Category.POLICY ? "Hackustry progression" :
                    f.category == FeatureRegistry.Category.INTERFACE ? "Local client UI" : "Singleplayer / host",
                "hackustry-reborn",
                policyAct,
                f.desktopOnly,
                false,
                false,
                () -> FeatureRegistry.isEnabled(f.id) ? "ON" : "OFF",
                null,
                () -> FeatureRegistry.toggle(f.id),
                () -> FeatureRegistry.setEnabled(f.id, false)
            ));
        }

        // 2) Navigation & studio shortcuts (client HUD safe).
        registerNav("open-hub", "Open Hackustry Hub", new String[]{"hub", "menu", "f8"}, () -> openHubAction.run());
        registerNav("open-palette", "Open Command Palette", new String[]{"palette", "search", "cmd", "f7"}, () -> openPaletteAction.run());
        registerNav("open-blocks", "Open Cheat Blocks Explorer", new String[]{"blocks", "explorer"}, () -> openBlocksAction.run());
        registerNav("open-content", "Open Content Inspector", new String[]{"content", "inspector", "stats"}, () -> openContentAction.run());
        registerNav("open-guide", "Open Campaign & Boss Guide", new String[]{"guide", "bosses", "campaign"}, () -> openGuideAction.run());
        registerNav("open-play-mode", "Open Play Mode Selector", new String[]{"mode", "assisted", "unrestricted"}, () -> openPlayModeAction.run());
        registerNav("open-profiles", "Open Profiles & Import/Export", new String[]{"profiles", "preset", "export", "import"}, () -> openProfilesAction.run());
        registerNav("open-world-options", "Open World Options", new String[]{"world", "rules"}, () -> openWorldOptionsAction.run());

        // 3) Quick Time Speed actions.
        register(new StudioAction("speed:reset", "Reset Time Speed (1x)", new String[]{"resettime", "1x", "normal"},
            "Singleplayer / host", "hackustry-reborn", PlayModePolicy.Action.CLIENT_HUD_PREFS, false, false, false,
            () -> Strings.fixed(HackustryFeatures.timeSpeed, 2) + "x", null,
            () -> HackustryFeatures.timeSpeed = 1f, null));
        for (float sp : new float[]{0f, 0.5f, 2f, 4f}) {
            String lbl = sp == 0f ? "Pause Time (0x)" : "Set Time " + (sp < 1f ? sp : (int) sp) + "x";
            String id = "speed:" + sp;
            register(new StudioAction(id, lbl, new String[]{sp == 0f ? "pause" : sp + "x", "speed"},
                "Singleplayer / host", "hackustry-reborn", PlayModePolicy.Action.TIME_CONTROL, false, true, false,
                () -> Math.abs(HackustryFeatures.timeSpeed - sp) < 0.05f ? "ACTIVE" : "1x=" + Strings.fixed(HackustryFeatures.timeSpeed, 1) + "x",
                null,
                () -> HackustryFeatures.timeSpeed = sp,
                () -> HackustryFeatures.timeSpeed = 1f));
        }

        // 4) Familiar cheat codes & timed/bulk actions.
        register(new StudioAction("code:fillcore", "Fill Player Cores", new String[]{"fillcore", "fill", "items"},
            "Player team cores", "hackustry-reborn", PlayModePolicy.Action.ALL_ITEM_REFILL, false, true, true,
            () -> Vars.player != null && Vars.player.team() != null ? Vars.player.team().cores().size + " core(s)" : "No core",
            () -> computeBulkPreview("fillcore", currentTeam()),
            () -> {
                if (Vars.player == null) return;
                for (CoreBlock.CoreBuild c : Vars.player.team().cores()) {
                    for (Item item : Vars.content.items()) c.items.set(item, c.storageCapacity);
                }
            }, null));

        register(new StudioAction("code:nuke", "Kill All Enemies (Nuke)", new String[]{"nuke", "killall", "clear-enemies"},
            "Enemy units", "hackustry-reborn", PlayModePolicy.Action.CHEAT_CODES, false, true, true,
            () -> countEnemies(currentTeam()) + " enemies",
            () -> computeBulkPreview("nuke", currentTeam()),
            () -> {
                Team pt = currentTeam();
                Seq<Unit> enemies = new Seq<>();
                Groups.unit.each(u -> { if (u != null && u.team() != pt && !u.dead()) enemies.add(u); });
                for (Unit u : enemies) u.kill();
            }, null));

        register(new StudioAction("code:thanossnap", "Thanos Snap (50%)", new String[]{"thanossnap", "snap", "half"},
            "All non-player units", "hackustry-reborn", PlayModePolicy.Action.CHEAT_CODES, false, true, true,
            () -> Math.max(0, Groups.unit.size() - 1) + " eligible",
            () -> computeBulkPreview("thanossnap", currentTeam()),
            () -> {
                Seq<Unit> all = new Seq<>();
                Unit playerUnit = Vars.player != null ? Vars.player.unit() : null;
                Groups.unit.each(u -> { if (u != null && u != playerUnit && !u.dead()) all.add(u); });
                all.shuffle();
                int half = all.size / 2;
                for (int i = 0; i < half; i++) all.get(i).remove();
            }, null));

        register(new StudioAction("code:freezethem", "Chrono Freeze Enemies", new String[]{"freezethem", "freeze", "stasis"},
            "Enemy units (30s)", "hackustry-reborn", PlayModePolicy.Action.CHEAT_CODES, false, true, true,
            () -> hasTimedEffect("code:freezethem") ? "ACTIVE" : countEnemies(currentTeam()) + " enemies",
            () -> computeBulkPreview("freezethem", currentTeam()),
            () -> {
                Team pt = currentTeam();
                Groups.unit.each(u -> {
                    if (u != null && u.team() != pt && !u.dead()) u.apply(HackusatedStatuses.chronoFreeze, 1800f);
                });
                trackTimedEffect("code:freezethem", "Freeze Enemies", 30f, () -> clearStatusFromEnemies(HackusatedStatuses.chronoFreeze, pt));
            },
            () -> clearStatusFromEnemies(HackusatedStatuses.chronoFreeze, currentTeam())));

        register(new StudioAction("code:pacify", "Pacify Enemies", new String[]{"pacify", "disarm"},
            "Enemy units (30s)", "hackustry-reborn", PlayModePolicy.Action.CHEAT_CODES, false, true, true,
            () -> hasTimedEffect("code:pacify") ? "ACTIVE" : countEnemies(currentTeam()) + " enemies",
            () -> computeBulkPreview("pacify", currentTeam()),
            () -> {
                Team pt = currentTeam();
                Groups.unit.each(u -> {
                    if (u != null && u.team() != pt && !u.dead()) u.apply(HackusatedStatuses.pacified, 1800f);
                });
                trackTimedEffect("code:pacify", "Pacify Enemies", 30f, () -> clearStatusFromEnemies(HackusatedStatuses.pacified, pt));
            },
            () -> clearStatusFromEnemies(HackusatedStatuses.pacified, currentTeam())));

        register(new StudioAction("code:healall", "Bless & Heal All Allies", new String[]{"healall", "bless"},
            "Allied units (60s)", "hackustry-reborn", PlayModePolicy.Action.CHEAT_CODES, false, true, true,
            () -> hasTimedEffect("code:healall") ? "ACTIVE" : countAllies(currentTeam()) + " allies",
            () -> computeBulkPreview("healall", currentTeam()),
            () -> {
                Team pt = currentTeam();
                Groups.unit.each(u -> {
                    if (u != null && u.team() == pt && !u.dead()) {
                        u.health(u.maxHealth());
                        u.shield(u.maxHealth());
                        u.apply(HackusatedStatuses.godBlessing, 3600f);
                    }
                });
                trackTimedEffect("code:healall", "Ally Blessing", 60f, () -> clearStatusFromAllies(HackusatedStatuses.godBlessing, pt));
            },
            () -> clearStatusFromAllies(HackusatedStatuses.godBlessing, currentTeam())));

        register(new StudioAction("code:maxspeed", "Overdrive Player Unit", new String[]{"maxspeed", "haste", "boost"},
            "Player controlled unit (60s)", "hackustry-reborn", PlayModePolicy.Action.CHEAT_CODES, false, true, false,
            () -> hasTimedEffect("code:maxspeed") ? "ACTIVE" : "Ready",
            null,
            () -> {
                if (Vars.player != null && Vars.player.unit() != null) {
                    Vars.player.unit().apply(HackusatedStatuses.omegaOverdrive, 3600f);
                    Vars.player.unit().apply(HackusatedStatuses.hyperHaste, 3600f);
                    trackTimedEffect("code:maxspeed", "Max Speed", 60f, () -> {
                        if (Vars.player != null && Vars.player.unit() != null) {
                            Vars.player.unit().unapply(HackusatedStatuses.omegaOverdrive);
                            Vars.player.unit().unapply(HackusatedStatuses.hyperHaste);
                        }
                    });
                }
            },
            () -> {
                if (Vars.player != null && Vars.player.unit() != null) {
                    Vars.player.unit().unapply(HackusatedStatuses.omegaOverdrive);
                    Vars.player.unit().unapply(HackusatedStatuses.hyperHaste);
                }
            }));

        register(new StudioAction("code:clearstatuses", "Clear Player Statuses", new String[]{"clearstatuses", "cleanse"},
            "Player controlled unit", "hackustry-reborn", PlayModePolicy.Action.CHEAT_CODES, false, true, false,
            () -> "Ready", null,
            () -> {
                if (Vars.player != null && Vars.player.unit() != null) {
                    Vars.player.unit().clearStatuses();
                }
            }, null));

        register(new StudioAction("studio:restore-prev", "Restore Previous Profile", new String[]{"undo", "restore", "prev"},
            "Local toggles, bindings & HUD", "hackustry-reborn", PlayModePolicy.Action.CLIENT_HUD_PREFS, false, false, false,
            () -> hasPreviousProfile() ? "Available" : "None saved", null,
            CheatStudioManager::restorePreviousProfile, null));
    }

    private static void registerNav(String id, String name, String[] aliases, Runnable run) {
        register(new StudioAction(id, name, aliases, "Local client UI", "hackustry-reborn",
            PlayModePolicy.Action.CLIENT_HUD_PREFS, false, false, false, () -> "UI", null, run, null));
    }

    private static String[] buildFeatureAliases(String id) {
        return switch (id) {
            case "god-mode" -> new String[]{"god", "godmode", "loremipsumdolorsitamet", "invincible"};
            case "op-turrets" -> new String[]{"opturrets", "turrets"};
            case "fast-build" -> new String[]{"fastbuild", "fastmine", "build"};
            case "cursed-mode" -> new String[]{"cursed", "shrink"};
            case "alt-teleport" -> new String[]{"teleport", "tp"};
            default -> new String[]{id};
        };
    }

    public static void register(StudioAction action) {
        if (action == null) return;
        if (actionsById.containsKey(action.id)) {
            int idx = actions.indexOf(actionsById.get(action.id));
            if (idx >= 0) actions.set(idx, action);
        } else {
            actions.add(action);
        }
        actionsById.put(action.id, action);
    }

    public static Seq<StudioAction> allActions() {
        ensureInitialized();
        return actions;
    }

    public static StudioAction findAction(String id) {
        ensureInitialized();
        return actionsById.get(id);
    }

    public static Seq<StudioAction> search(String query) {
        ensureInitialized();
        if (query == null || query.trim().isEmpty()) return new Seq<>(actions);
        String q = query.trim().toLowerCase(Locale.ROOT);
        Seq<StudioAction> out = new Seq<>();
        for (StudioAction a : actions) {
            if (a.name.toLowerCase(Locale.ROOT).contains(q)
                || a.id.toLowerCase(Locale.ROOT).contains(q)
                || a.sourceMod.toLowerCase(Locale.ROOT).contains(q)
                || a.permittedTargets.toLowerCase(Locale.ROOT).contains(q)) {
                out.add(a);
                continue;
            }
            for (String alias : a.aliases) {
                if (alias != null && alias.toLowerCase(Locale.ROOT).contains(q)) {
                    out.add(a);
                    break;
                }
            }
        }
        return out;
    }

    public static boolean isAvailable(StudioAction a) {
        return unavailableReason(a) == null;
    }

    public static String unavailableReason(StudioAction a) {
        if (a == null) return "Unknown action";
        if (a.desktopOnly && Core.app != null && !Core.app.isDesktop()) {
            return "Desktop only";
        }
        if (a.requiresGame && (Vars.state == null || !Vars.state.isGame())) {
            return "Requires an active game world";
        }
        if (a.policyAction != PlayModePolicy.Action.CLIENT_HUD_PREFS) {
            if (!PlayModePolicy.isHostAuthorized()) {
                return "Host-only in multiplayer";
            }
            if (!PlayModePolicy.isAllowed(a.policyAction)) {
                return "Blocked in " + PlayModePolicy.currentMode().title + " mode";
            }
        }
        if ("studio:restore-prev".equals(a.id) && !hasPreviousProfile()) {
            return "No previous profile snapshot yet";
        }
        return null;
    }

    public static boolean execute(String actionId) {
        ensureInitialized();
        StudioAction a = actionsById.get(actionId);
        if (a == null || !isAvailable(a)) return false;
        a.execute.run();
        recordRecent(a.id);
        return true;
    }

    private static void recordRecent(String id) {
        recentIds.remove(id);
        recentIds.insert(0, id);
        while (recentIds.size > MAX_RECENT) recentIds.pop();
    }

    public static Seq<StudioAction> recentActions() {
        ensureInitialized();
        Seq<StudioAction> out = new Seq<>();
        for (String id : recentIds) {
            StudioAction a = actionsById.get(id);
            if (a != null) out.add(a);
        }
        return out;
    }

    // ================= 6 CONFIGURABLE FAVORITES =================
    public static String[] favoriteIds() {
        ensureInitialized();
        return Arrays.copyOf(favorites, FAVORITE_SLOTS);
    }

    public static void setFavorite(int slot, String actionId) {
        ensureInitialized();
        if (slot < 0 || slot >= FAVORITE_SLOTS) return;
        favorites[slot] = actionId;
        persistFavorites();
    }

    public static boolean pinToNextFavorite(String actionId) {
        ensureInitialized();
        if (actionId == null || !actionsById.containsKey(actionId)) return false;
        for (String f : favorites) {
            if (actionId.equals(f)) return true;
        }
        for (int i = 0; i < FAVORITE_SLOTS; i++) {
            if (favorites[i] == null || favorites[i].isEmpty()) {
                setFavorite(i, actionId);
                return true;
            }
        }
        setFavorite(FAVORITE_SLOTS - 1, actionId);
        return true;
    }

    // ================= REBINDABLE SHORTCUTS & TYPING GUARD =================
    public static boolean shouldIgnoreHotkeys(boolean consoleOpen, boolean textFieldFocused, boolean typingInPalette) {
        return consoleOpen || textFieldFocused || typingInPalette;
    }

    public static String boundKeyName(String actionId) {
        ensureInitialized();
        return bindings.get(actionId);
    }

    public static ObjectMap<String, String> allBindings() {
        ensureInitialized();
        return bindings;
    }

    public static BindResult rebind(String actionId, KeyCode key) {
        ensureInitialized();
        if (actionId == null || !actionsById.containsKey(actionId)) {
            return new BindResult(false, null, "Unknown action: " + actionId);
        }
        if (key == null) {
            bindings.remove(actionId);
            persistBindings();
            return new BindResult(true, null, "Cleared shortcut.");
        }
        String keyName = key.name();
        for (ObjectMap.Entry<String, String> e : bindings) {
            if (!e.key.equals(actionId) && keyName.equalsIgnoreCase(e.value)) {
                return new BindResult(false, e.key, "Shortcut '" + keyName + "' is already bound to '" + e.key + "'.");
            }
        }
        bindings.put(actionId, keyName);
        persistBindings();
        return new BindResult(true, null, "Bound '" + actionId + "' to " + keyName + ".");
    }

    public static boolean handleKeyTap(KeyCode key, boolean ignoreHotkeys) {
        ensureInitialized();
        if (ignoreHotkeys || key == null) return false;
        String keyName = key.name();
        for (ObjectMap.Entry<String, String> e : bindings) {
            if (keyName.equalsIgnoreCase(e.value)) {
                return execute(e.key);
            }
        }
        return false;
    }

    // ================= ACTIVE CHEATS & TIMED EFFECTS STRIP =================
    public static void trackTimedEffect(String id, String label, float seconds, Runnable canceller) {
        for (int i = timedEffects.size - 1; i >= 0; i--) {
            if (timedEffects.get(i).id.equals(id)) timedEffects.remove(i);
        }
        timedEffects.add(new ActiveEffect(id, label, seconds, false, canceller));
    }

    public static boolean hasTimedEffect(String id) {
        for (ActiveEffect eff : timedEffects) {
            if (eff.id.equals(id)) return true;
        }
        return false;
    }

    public static void tick(float deltaSeconds) {
        if (deltaSeconds <= 0f) return;
        for (int i = timedEffects.size - 1; i >= 0; i--) {
            ActiveEffect eff = timedEffects.get(i);
            eff.remainingSeconds -= deltaSeconds;
            if (eff.remainingSeconds <= 0f) {
                timedEffects.remove(i);
            }
        }
    }

    public static void clearTimedEffects() {
        timedEffects.clear();
    }

    public static Seq<ActiveEffect> activeEffects() {
        ensureInitialized();
        Seq<ActiveEffect> out = new Seq<>();
        for (FeatureRegistry.Feature f : FeatureRegistry.byCategory(FeatureRegistry.Category.CHEAT)) {
            if (f.desktopOnly && Core.app != null && !Core.app.isDesktop()) continue;
            if (FeatureRegistry.isEnabled(f.id)) {
                String id = "feature:" + f.id;
                out.add(new ActiveEffect(id, f.title, -1f, true, () -> FeatureRegistry.setEnabled(f.id, false)));
            }
        }
        for (ActiveEffect eff : timedEffects) {
            out.add(eff);
        }
        return out;
    }

    public static boolean cancelEffect(String id) {
        if (id == null) return false;
        if (id.startsWith("feature:")) {
            String fid = id.substring("feature:".length());
            FeatureRegistry.Feature f = FeatureRegistry.find(fid);
            if (f == null || !FeatureRegistry.isEnabled(fid)) return false;
            FeatureRegistry.setEnabled(fid, false);
            return true;
        }
        for (int i = 0; i < timedEffects.size; i++) {
            ActiveEffect eff = timedEffects.get(i);
            if (eff.id.equals(id)) {
                timedEffects.remove(i);
                if (eff.canceller != null) eff.canceller.run();
                return true;
            }
        }
        return false;
    }

    // ================= BULK ACTION PREVIEWS =================
    public static BulkPreview computeBulkPreview(String code, Team playerTeam) {
        Team team = playerTeam != null ? playerTeam : Team.sharded;
        int mapW = Vars.world != null ? Vars.world.width() : 0;
        int mapH = Vars.world != null ? Vars.world.height() : 0;
        String area = mapW > 0 ? mapW + "x" + mapH + " map" : "Current map";
        return switch (code) {
            case "nuke" -> new BulkPreview("Kill All Enemies", countEnemies(team), area, "Instant", "Enemy teams (!= " + team.name + ")");
            case "thanossnap" -> new BulkPreview("Thanos Snap (50%)", Math.max(0, Groups.unit.size() - 1) / 2, area, "Instant", "All non-player teams");
            case "freezethem" -> new BulkPreview("Chrono Freeze Enemies", countEnemies(team), area, "30s", "Enemy teams (!= " + team.name + ")");
            case "pacify" -> new BulkPreview("Pacify Enemies", countEnemies(team), area, "30s", "Enemy teams (!= " + team.name + ")");
            case "healall" -> new BulkPreview("Bless & Heal Allies", countAllies(team), area, "60s", team.name);
            case "fillcore" -> new BulkPreview("Fill Player Cores", team.cores().size, "All team cores", "Instant", team.name);
            default -> new BulkPreview(code, 0, area, "Instant", team.name);
        };
    }

    // ================= MOBILE RADIAL & HUD SETTINGS =================
    public static DockSide radialDock() {
        return Core.settings != null ? DockSide.fromId(Core.settings.getString(KEY_RADIAL_DOCK, "right")) : DockSide.RIGHT;
    }

    public static void setRadialDock(DockSide side) {
        if (Core.settings != null && side != null) Core.settings.put(KEY_RADIAL_DOCK, side.id);
    }

    public static boolean radialTapMode() {
        return Core.settings != null && Core.settings.getBool(KEY_RADIAL_TAP, false);
    }

    public static void setRadialTapMode(boolean tap) {
        if (Core.settings != null) Core.settings.put(KEY_RADIAL_TAP, tap);
    }

    public static boolean stripCollapsed() {
        return Core.settings != null && Core.settings.getBool(KEY_STRIP_COLLAPSED, false);
    }

    public static void setStripCollapsed(boolean collapsed) {
        if (Core.settings != null) Core.settings.put(KEY_STRIP_COLLAPSED, collapsed);
    }

    // ================= NAMED PROFILES & VERSIONED JSON =================
    public static String exportProfileJson(String profileName) {
        ensureInitialized();
        Jval root = Jval.newObject();
        root.put("format", "hackustry-reborn-profile");
        root.put("version", PROFILE_SCHEMA_VERSION);
        root.put("name", profileName == null || profileName.trim().isEmpty() ? "Custom Profile" : profileName.trim());

        Jval reqMods = Jval.newArray();
        reqMods.add("hackustry-reborn");
        root.put("requiredMods", reqMods);

        Jval featuresObj = Jval.newObject();
        for (FeatureRegistry.Feature f : FeatureRegistry.all()) {
            featuresObj.put(f.id, FeatureRegistry.isEnabled(f.id));
        }
        root.put("features", featuresObj);

        Jval visObj = Jval.newObject();
        for (HackusatedBlocks.BlockEntry e : HackusatedBlocks.allEntries()) {
            visObj.put(e.id, HackusatedBlocks.isBlockEnabled(e.id));
        }
        root.put("blockVisibility", visObj);

        Jval bindObj = Jval.newObject();
        for (ObjectMap.Entry<String, String> e : bindings) {
            bindObj.put(e.key, e.value);
        }
        root.put("bindings", bindObj);

        Jval favArr = Jval.newArray();
        for (String id : favorites) favArr.add(id == null ? "" : id);
        root.put("favorites", favArr);

        Jval hudObj = Jval.newObject();
        hudObj.put("hud-button", Core.settings != null && Core.settings.getBool(KEY_HUD_BUTTON, Vars.mobile));
        hudObj.put("time-hud", Core.settings == null || Core.settings.getBool(KEY_TIME_HUD, !Vars.mobile));
        hudObj.put("radial-dock", radialDock().id);
        hudObj.put("radial-tap-mode", radialTapMode());
        hudObj.put("strip-collapsed", stripCollapsed());
        root.put("hud", hudObj);

        return root.toString(Jval.Jformat.formatted);
    }

    public static ImportPreview previewImport(String rawJson) {
        ensureInitialized();
        ImportPreview p = new ImportPreview();
        if (rawJson == null || rawJson.trim().isEmpty()) {
            p.error = "Profile JSON is empty.";
            return p;
        }
        Jval root;
        try {
            root = Jval.read(rawJson);
        } catch (Throwable t) {
            p.error = "Invalid JSON: " + t.getMessage();
            return p;
        }
        if (!root.isObject()) {
            p.error = "Root JSON value must be an object.";
            return p;
        }
        p.version = root.getInt("version", 0);
        p.profileName = root.getString("name", "Imported Profile");
        if (p.version > PROFILE_SCHEMA_VERSION) {
            p.error = "Unsupported future profile version: " + p.version;
            return p;
        }
        if (!root.has("features") && !root.has("blockVisibility") && !root.has("bindings") && !root.has("hud") && !root.has("favorites")) {
            p.error = "Missing profile sections (features, blockVisibility, bindings, favorites, or hud).";
            return p;
        }

        // Check requiredMods for missing mods.
        if (root.has("requiredMods") && root.get("requiredMods").isArray()) {
            for (Jval item : root.get("requiredMods").asArray()) {
                String modId = item.asString();
                if (modId == null || modId.isEmpty()) continue;
                p.requiredMods.add(modId);
                if (Vars.mods == null || Vars.mods.getMod(modId) == null) {
                    p.missingMods.add(modId);
                }
            }
        }

        // Ordinary profile imports NEVER mutate permanent research unlocks!
        if (root.has("content") || root.has("research") || root.has("unlocks")) {
            p.researchRejected = true;
            p.skippedEntries.add("research/content unlocks (separate explicit unlock required)");
        }

        if (root.has("features") && root.get("features").isObject()) {
            for (var e : root.get("features").asObject()) {
                FeatureRegistry.Feature f = FeatureRegistry.find(e.key);
                if (f == null) {
                    p.skippedEntries.add("feature:" + e.key);
                } else {
                    p.appliedKeys.add("feature:" + e.key);
                }
            }
        }
        if (root.has("blockVisibility") && root.get("blockVisibility").isObject()) {
            ObjectSet<String> validIds = new ObjectSet<>();
            for (HackusatedBlocks.BlockEntry be : HackusatedBlocks.allEntries()) validIds.add(be.id);
            for (var e : root.get("blockVisibility").asObject()) {
                if (validIds.contains(e.key)) p.appliedKeys.add("block:" + e.key);
                else p.skippedEntries.add("block:" + e.key);
            }
        }
        if (root.has("bindings") && root.get("bindings").isObject()) {
            for (var e : root.get("bindings").asObject()) {
                if (!actionsById.containsKey(e.key)) {
                    p.skippedEntries.add("binding:" + e.key);
                    continue;
                }
                try {
                    KeyCode.valueOf(e.value.asString());
                    p.appliedKeys.add("binding:" + e.key);
                } catch (Throwable ignored) {
                    p.skippedEntries.add("binding:" + e.key + "=" + e.value.asString());
                }
            }
        }
        if (root.has("favorites") && root.get("favorites").isArray()) {
            int idx = 0;
            for (Jval v : root.get("favorites").asArray()) {
                if (idx++ >= FAVORITE_SLOTS) break;
                String id = v.asString();
                if (id == null || id.isEmpty()) continue;
                if (actionsById.containsKey(id)) p.appliedKeys.add("favorite:" + id);
                else p.skippedEntries.add("favorite:" + id);
            }
        }
        if (root.has("hud") && root.get("hud").isObject()) {
            for (var e : root.get("hud").asObject()) {
                if ("hud-button".equals(e.key) || "time-hud".equals(e.key)
                    || "radial-dock".equals(e.key) || "radial-tap-mode".equals(e.key)
                    || "strip-collapsed".equals(e.key)) {
                    p.appliedKeys.add("hud:" + e.key);
                } else {
                    p.skippedEntries.add("hud:" + e.key);
                }
            }
        }
        p.valid = true;
        return p;
    }

    public static ImportPreview applyImport(String rawJson) {
        ImportPreview preview = previewImport(rawJson);
        if (!preview.valid) return preview;

        pushPreviousProfile();
        Jval root = Jval.read(rawJson);

        if (root.has("features") && root.get("features").isObject()) {
            for (var e : root.get("features").asObject()) {
                FeatureRegistry.Feature f = FeatureRegistry.find(e.key);
                if (f != null) {
                    if (f.category == FeatureRegistry.Category.CHEAT && !PlayModePolicy.isAllowed(PlayModePolicy.Action.TOGGLE_CHEATS)) {
                        preview.skippedEntries.add("feature:" + e.key + " (mode-gated)");
                        continue;
                    }
                    FeatureRegistry.setEnabled(f.id, e.value.asBool());
                }
            }
        }
        if (root.has("blockVisibility") && root.get("blockVisibility").isObject() && Core.settings != null) {
            ObjectSet<String> validIds = new ObjectSet<>();
            for (HackusatedBlocks.BlockEntry be : HackusatedBlocks.allEntries()) validIds.add(be.id);
            for (var e : root.get("blockVisibility").asObject()) {
                if (validIds.contains(e.key)) {
                    Core.settings.put(HackusatedBlocks.VIS_PREFIX + e.key, e.value.asBool());
                }
            }
            HackusatedBlocks.applyVisibility();
        }
        if (root.has("bindings") && root.get("bindings").isObject()) {
            for (var e : root.get("bindings").asObject()) {
                if (!actionsById.containsKey(e.key)) continue;
                try {
                    KeyCode kc = KeyCode.valueOf(e.value.asString());
                    rebind(e.key, kc);
                } catch (Throwable ignored) {}
            }
        }
        if (root.has("favorites") && root.get("favorites").isArray()) {
            int i = 0;
            for (Jval v : root.get("favorites").asArray()) {
                if (i >= FAVORITE_SLOTS) break;
                String id = v.asString();
                if (id != null && !id.isEmpty() && actionsById.containsKey(id)) {
                    favorites[i] = id;
                } else {
                    favorites[i] = null;
                }
                i++;
            }
            persistFavorites();
        }
        if (root.has("hud") && root.get("hud").isObject() && Core.settings != null) {
            Jval hud = root.get("hud");
            if (hud.has("hud-button")) Core.settings.put(KEY_HUD_BUTTON, hud.getBool("hud-button", Vars.mobile));
            if (hud.has("time-hud")) Core.settings.put(KEY_TIME_HUD, hud.getBool("time-hud", !Vars.mobile));
            if (hud.has("radial-dock")) setRadialDock(DockSide.fromId(hud.getString("radial-dock", "right")));
            if (hud.has("radial-tap-mode")) setRadialTapMode(hud.getBool("radial-tap-mode", false));
            if (hud.has("strip-collapsed")) setStripCollapsed(hud.getBool("strip-collapsed", false));
        }
        return preview;
    }

    public static void pushPreviousProfile() {
        if (Core.settings == null) return;
        Core.settings.put(KEY_PREV_PROFILE, exportProfileJson("Previous State"));
    }

    public static boolean hasPreviousProfile() {
        return Core.settings != null && !Core.settings.getString(KEY_PREV_PROFILE, "").isEmpty();
    }

    public static boolean restorePreviousProfile() {
        if (!hasPreviousProfile()) return false;
        String prev = Core.settings.getString(KEY_PREV_PROFILE, "");
        ImportPreview res = previewImport(prev);
        if (!res.valid) return false;
        // Apply directly without overwriting prev snapshot recursively.
        Jval root = Jval.read(prev);
        applyWithoutSnapshot(root);
        return true;
    }

    private static void applyWithoutSnapshot(Jval root) {
        if (root.has("features") && root.get("features").isObject()) {
            for (var e : root.get("features").asObject()) {
                FeatureRegistry.Feature f = FeatureRegistry.find(e.key);
                if (f != null && (f.category != FeatureRegistry.Category.CHEAT || PlayModePolicy.isAllowed(PlayModePolicy.Action.TOGGLE_CHEATS))) {
                    FeatureRegistry.setEnabled(f.id, e.value.asBool());
                }
            }
        }
        if (root.has("blockVisibility") && root.get("blockVisibility").isObject() && Core.settings != null) {
            for (var e : root.get("blockVisibility").asObject()) {
                Core.settings.put(HackusatedBlocks.VIS_PREFIX + e.key, e.value.asBool());
            }
            HackusatedBlocks.applyVisibility();
        }
        if (root.has("bindings") && root.get("bindings").isObject()) {
            bindings.clear();
            for (var e : root.get("bindings").asObject()) {
                bindings.put(e.key, e.value.asString());
            }
            persistBindings();
        }
        if (root.has("favorites") && root.get("favorites").isArray()) {
            int i = 0;
            for (Jval v : root.get("favorites").asArray()) {
                if (i >= FAVORITE_SLOTS) break;
                String id = v.asString();
                favorites[i++] = (id != null && !id.isEmpty()) ? id : null;
            }
            persistFavorites();
        }
        if (root.has("hud") && root.get("hud").isObject() && Core.settings != null) {
            Jval hud = root.get("hud");
            if (hud.has("hud-button")) Core.settings.put(KEY_HUD_BUTTON, hud.getBool("hud-button", Vars.mobile));
            if (hud.has("time-hud")) Core.settings.put(KEY_TIME_HUD, hud.getBool("time-hud", !Vars.mobile));
            if (hud.has("radial-dock")) setRadialDock(DockSide.fromId(hud.getString("radial-dock", "right")));
            if (hud.has("radial-tap-mode")) setRadialTapMode(hud.getBool("radial-tap-mode", false));
            if (hud.has("strip-collapsed")) setStripCollapsed(hud.getBool("strip-collapsed", false));
        }
    }

    public static void saveNamedProfile(String name) {
        if (Core.settings == null || name == null || name.trim().isEmpty()) return;
        String clean = name.trim();
        Jval map = readProfilesMap();
        map.put(clean, Jval.read(exportProfileJson(clean)));
        Core.settings.put(KEY_PROFILES, map.toString(Jval.Jformat.plain));
    }

    public static Seq<String> listNamedProfiles() {
        Seq<String> out = new Seq<>();
        Jval map = readProfilesMap();
        for (var e : map.asObject()) out.add(e.key);
        out.sort();
        return out;
    }

    public static String getNamedProfileJson(String name) {
        Jval map = readProfilesMap();
        return map.has(name) ? map.get(name).toString(Jval.Jformat.formatted) : null;
    }

    public static ImportPreview applyNamedProfile(String name) {
        String json = getNamedProfileJson(name);
        if (json == null) {
            ImportPreview err = new ImportPreview();
            err.error = "Profile not found: " + name;
            return err;
        }
        return applyImport(json);
    }

    public static void deleteNamedProfile(String name) {
        if (Core.settings == null || name == null) return;
        Jval map = readProfilesMap();
        map.remove(name);
        Core.settings.put(KEY_PROFILES, map.toString(Jval.Jformat.plain));
    }

    private static Jval readProfilesMap() {
        if (Core.settings == null) return Jval.newObject();
        String raw = Core.settings.getString(KEY_PROFILES, "{}");
        try {
            Jval v = Jval.read(raw);
            return v.isObject() ? v : Jval.newObject();
        } catch (Throwable ignored) {
            return Jval.newObject();
        }
    }

    // ================= EXPLICIT SCOPED RESEARCH UNLOCK WITH BACKUP =================
    public static ScopedUnlockResult unlockWithBackup(UnlockScope scope, Fi backupDir) {
        if (!PlayModePolicy.isAllowed(PlayModePolicy.Action.CONTENT_EDIT)) {
            return new ScopedUnlockResult(false, 0, null, "Blocked in " + PlayModePolicy.currentMode().title + " mode or non-host client.");
        }
        if (scope == null) return new ScopedUnlockResult(false, 0, null, "No unlock scope selected.");

        // Always write a JSON backup of current unlock flags before mutating earned research.
        Fi backup = null;
        if (backupDir != null) {
            backupDir.mkdirs();
            Jval snap = Jval.newObject();
            snap.put("timestamp", Time.millis());
            snap.put("scope", scope.name());
            Jval states = Jval.newObject();
            Vars.content.each(c -> {
                if (c instanceof UnlockableContent u && Core.settings != null) {
                    states.put(u.name, Core.settings.getBool(u.name + "-unlocked", false));
                }
            });
            snap.put("unlockedFlags", states);
            backup = backupDir.child("research-backup-" + Time.millis() + ".json");
            backup.writeString(snap.toString(Jval.Jformat.formatted), false, "UTF-8");
        }

        int count = 0;
        for (var seq : Vars.content.getContentMap()) {
            for (var c : seq) {
                if (!(c instanceof UnlockableContent u)) continue;
                boolean isHack = u.minfo != null && u.minfo.mod != null && "hackustry-reborn".equals(u.minfo.mod.name);
                boolean match = switch (scope) {
                    case HACKUSTRY_ITEMS -> isHack && u.getContentType() == ContentType.item;
                    case HACKUSTRY_BLOCKS -> isHack && u.getContentType() == ContentType.block;
                    case HACKUSTRY_UNITS -> isHack && u.getContentType() == ContentType.unit;
                    case HACKUSTRY_ALL -> isHack;
                    case ALL_CONTENT -> true;
                };
                if (match && !u.unlocked()) {
                    u.quietUnlock();
                    count++;
                }
            }
        }
        return new ScopedUnlockResult(true, count, backup, "Unlocked " + count + " item(s) in scope '" + scope.label + "'.");
    }

    // ================= PERSISTENCE HELPERS =================
    private static void loadPersisted() {
        // Default favorites.
        String[] defs = {"feature:god-mode", "feature:fast-build", "code:fillcore", "code:freezethem", "code:healall", "speed:reset"};
        String favRaw = Core.settings != null ? Core.settings.getString(KEY_FAVORITES, "") : "";
        if (!favRaw.isEmpty()) {
            String[] parts = favRaw.split(",", -1);
            for (int i = 0; i < FAVORITE_SLOTS; i++) {
                favorites[i] = i < parts.length && !parts[i].isEmpty() ? parts[i] : null;
            }
        } else {
            System.arraycopy(defs, 0, favorites, 0, FAVORITE_SLOTS);
        }

        // Default bindings.
        bindings.put("open-hub", KeyCode.f8.name());
        bindings.put("open-palette", KeyCode.f7.name());
        bindings.put("speed:reset", KeyCode.f6.name());
        String bindRaw = Core.settings != null ? Core.settings.getString(KEY_BINDINGS, "") : "";
        if (!bindRaw.isEmpty()) {
            try {
                Jval b = Jval.read(bindRaw);
                if (b.isObject()) {
                    bindings.clear();
                    for (var e : b.asObject()) {
                        bindings.put(e.key, e.value.asString());
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    private static void persistFavorites() {
        if (Core.settings == null) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < FAVORITE_SLOTS; i++) {
            if (i > 0) sb.append(',');
            if (favorites[i] != null) sb.append(favorites[i]);
        }
        Core.settings.put(KEY_FAVORITES, sb.toString());
    }

    private static void persistBindings() {
        if (Core.settings == null) return;
        Jval b = Jval.newObject();
        for (ObjectMap.Entry<String, String> e : bindings) b.put(e.key, e.value);
        Core.settings.put(KEY_BINDINGS, b.toString(Jval.Jformat.plain));
    }

    private static Team currentTeam() {
        return Vars.player != null && Vars.player.team() != null
            ? Vars.player.team()
            : (Vars.state != null && Vars.state.rules != null ? Vars.state.rules.defaultTeam : Team.sharded);
    }

    private static int countEnemies(Team team) {
        final int[] n = {0};
        Groups.unit.each(u -> { if (u != null && u.team() != team && !u.dead()) n[0]++; });
        return n[0];
    }

    private static int countAllies(Team team) {
        final int[] n = {0};
        Groups.unit.each(u -> { if (u != null && u.team() == team && !u.dead()) n[0]++; });
        return n[0];
    }

    private static void clearStatusFromEnemies(StatusEffect eff, Team team) {
        Groups.unit.each(u -> { if (u != null && u.team() != team && !u.dead()) u.unapply(eff); });
    }

    private static void clearStatusFromAllies(StatusEffect eff, Team team) {
        Groups.unit.each(u -> { if (u != null && u.team() == team && !u.dead()) u.unapply(eff); });
    }
}
