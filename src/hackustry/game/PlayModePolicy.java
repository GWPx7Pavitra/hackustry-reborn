package hackustry.game;

import arc.*;
import arc.files.*;
import arc.struct.*;
import arc.util.*;
import arc.util.serialization.*;
import hackustry.content.*;
import hackustry.features.*;
import hackustry.ui.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.io.*;
import mindustry.type.*;
import mindustry.world.*;

/**
 * Single authoritative play-mode policy shared by gameplay behavior, toolbar/HUD actions,
 * hotkeys, block configs, guides, content editing, and cheat codes.
 *
 * Choices are scoped per world via {@code rules.tags} (zero binary save format breakage)
 * and per Hackusis Prime campaign profile in {@code Core.settings}. Unrelated planets and
 * mods are never mutated by switching Hackustry's mode.
 */
public final class PlayModePolicy {
    public static final String TAG_MODE = "hackustry.playMode";
    public static final String TAG_ASSISTS = "hackustry.assists";
    public static final String TAG_SUMMARY = "hackustry.modeSummary";
    public static final String PROFILE_PREFIX = "hackustry-reborn.profile.";

    public enum Mode {
        CAMPAIGN("campaign", "Campaign", "[lime]",
            "Finite supplies, vulnerable cores, attainable costs & earned research. All cheats and bypasses are gated."),
        ASSISTED("assisted", "Assisted", "[gold]",
            "Campaign rules plus individually selected assists shown on the save summary."),
        UNRESTRICTED("unrestricted", "Unrestricted", "[magenta]",
            "Classic Hackustry: free construction, invulnerability, and immediate temporary access to the full arsenal."),
        LEGACY("legacy", "Legacy", "[lightgray]",
            "Pre-v6 world kept playable with legacy behavior. Use Back Up & Convert to opt into Campaign, Assisted, or Unrestricted.");

        public final String id;
        public final String title;
        public final String colorTag;
        public final String description;

        Mode(String id, String title, String colorTag, String description) {
            this.id = id;
            this.title = title;
            this.colorTag = colorTag;
            this.description = description;
        }

        public static Mode fromId(String raw) {
            if (raw == null || raw.isEmpty()) return null;
            for (Mode m : values()) {
                if (m.id.equalsIgnoreCase(raw.trim())) return m;
            }
            return null;
        }
    }

    public enum Assist {
        FAST_BUILD("fast-build", "Faster Construction", "2x build & mining speed for your team."),
        EXTRA_DURABILITY("extra-durability", "Extra Durability", "3x block max health multiplier for your team."),
        DISCOVERED_REFILL("discovered-refill", "Discovered Item Refill", "Slowly replenishes ONLY legitimately unlocked/discovered items up to core capacity."),
        PASSIVE_HEAL("passive-heal", "Core Aura Heal", "Passively repairs damaged friendly blocks near your core.");

        public final String id;
        public final String title;
        public final String description;

        Assist(String id, String title, String description) {
            this.id = id;
            this.title = title;
            this.description = description;
        }

        public static Assist fromId(String raw) {
            if (raw == null || raw.isEmpty()) return null;
            for (Assist a : values()) {
                if (a.id.equalsIgnoreCase(raw.trim())) return a;
            }
            return null;
        }
    }

    public enum Action {
        BUILD_INFINITE_SOURCES,
        FREE_PORTALS,
        INDESTRUCTIBLE_DEFENSES,
        ARBITRARY_PLACEMENT,
        TELEPORT,
        ALL_ITEM_REFILL,
        DISCOVERED_ITEM_REFILL,
        PASSIVE_CORE_HEAL,
        SPAWN_BOSS,
        CHEAT_CODES,
        CONTENT_EDIT,
        TRANSFORM_UNIT,
        WORLD_CHEATS,
        TIME_CONTROL,
        TOGGLE_CHEATS,
        CLIENT_HUD_PREFS
    }

    private static volatile Mode activeMode = Mode.LEGACY;
    private static volatile boolean managedWorld = false;
    private static final ObjectSet<Assist> activeAssists = new ObjectSet<>();

    // Snapshot for Assisted team rule overrides so switching mode/world never leaks multipliers.
    private static Rules assistRulesOwner = null;
    private static Team assistTeamOwner = null;
    private static Float origAssistBuildMult = null;
    private static Float origAssistMineMult = null;
    private static Float origAssistBlockHpMult = null;

    // Snapshot for starter unit stats (chronoSprite) so Unrestricted preserves full signature stats.
    private static boolean chronoSnapCaptured = false;
    private static float origChronoHp, origChronoArmor, origChronoMineSpeed, origChronoBuildSpeed;
    private static int origChronoMineTier;

    private PlayModePolicy() {}

    public static Mode currentMode() {
        return activeMode;
    }

    public static boolean isManagedWorld() {
        return managedWorld;
    }

    public static boolean isHostAuthorized() {
        return Vars.net == null || !Vars.net.client();
    }

    public static boolean isAssistEnabled(Assist assist) {
        return assist != null && activeAssists.contains(assist);
    }

    public static Seq<Assist> enabledAssists() {
        Seq<Assist> out = new Seq<>();
        for (Assist a : Assist.values()) {
            if (activeAssists.contains(a)) out.add(a);
        }
        return out;
    }

    public static String badgeText() {
        if (activeMode == Mode.ASSISTED) {
            int n = activeAssists.size;
            return activeMode.colorTag + "[ASSISTED" + (n > 0 ? " +" + n : "") + "][]";
        }
        return activeMode.colorTag + "[" + activeMode.title.toUpperCase() + "][]";
    }

    public static String summaryString() {
        return summaryString(activeMode, activeAssists);
    }

    public static String summaryString(Mode mode, ObjectSet<Assist> assists) {
        if (mode == Mode.ASSISTED) {
            if (assists == null || assists.isEmpty()) return "Assisted (no assists enabled)";
            StringBuilder sb = new StringBuilder("Assisted [");
            boolean first = true;
            for (Assist a : Assist.values()) {
                if (!assists.contains(a)) continue;
                if (!first) sb.append(", ");
                sb.append(a.title);
                first = false;
            }
            return sb.append("]").toString();
        }
        return mode.title;
    }

    public static Mode profileMode(String planetName) {
        if (planetName == null || Core.settings == null) return Mode.CAMPAIGN;
        Mode m = Mode.fromId(Core.settings.getString(PROFILE_PREFIX + planetName + ".mode", Mode.CAMPAIGN.id));
        return (m == null || m == Mode.LEGACY) ? Mode.CAMPAIGN : m;
    }

    public static void setProfileMode(String planetName, Mode mode) {
        if (planetName == null || mode == null || mode == Mode.LEGACY || Core.settings == null) return;
        Core.settings.put(PROFILE_PREFIX + planetName + ".mode", mode.id);
    }

    public static ObjectSet<Assist> profileAssists(String planetName) {
        ObjectSet<Assist> set = new ObjectSet<>();
        if (planetName == null || Core.settings == null) return set;
        parseAssists(Core.settings.getString(PROFILE_PREFIX + planetName + ".assists", ""), set);
        return set;
    }

    public static void setProfileAssists(String planetName, ObjectSet<Assist> assists) {
        if (planetName == null || Core.settings == null) return;
        Core.settings.put(PROFILE_PREFIX + planetName + ".assists", encodeAssists(assists));
    }

    public static boolean isAllowed(Action action) {
        if (action == null) return false;
        // Clients may always customize their own local HUD/accessibility preferences.
        if (action == Action.CLIENT_HUD_PREFS) return true;
        // Every shared gameplay/world/content mutation is strictly host-authorized.
        if (!isHostAuthorized()) return false;

        return switch (activeMode) {
            case UNRESTRICTED, LEGACY -> true;
            case CAMPAIGN -> false;
            case ASSISTED -> switch (action) {
                case DISCOVERED_ITEM_REFILL -> activeAssists.contains(Assist.DISCOVERED_REFILL);
                case PASSIVE_CORE_HEAL -> activeAssists.contains(Assist.PASSIVE_HEAL);
                default -> false;
            };
        };
    }

    public static boolean requireAllowed(Action action) {
        if (isAllowed(action)) return true;
        if (!Vars.headless) {
            if (!isHostAuthorized()) {
                UiHelper.toastWarn("Blocked: only the host may perform shared actions.");
            } else {
                UiHelper.toastWarn("Blocked in " + activeMode.title + " mode. Switch to Unrestricted to use this action.");
            }
        }
        return false;
    }

    public static boolean isProgressionEnforced() {
        return activeMode == Mode.CAMPAIGN || activeMode == Mode.ASSISTED;
    }

    /** Checks legitimate discovery/unlock without honoring Hackustry's temporary alwaysUnlocked bypasses. */
    public static boolean isLegitimatelyDiscovered(mindustry.ctype.UnlockableContent content) {
        if (content == null) return false;
        if (Core.settings != null && Core.settings.getBool(content.name + "-unlocked", false)) {
            return true;
        }
        boolean isHackustry = content.minfo != null
            && content.minfo.mod != null
            && "hackustry-reborn".equals(content.minfo.mod.name);
        return !isHackustry && content.unlocked();
    }

    public static boolean isCampaignOrAssisted(Rules rules) {
        if (rules == null) return isProgressionEnforced();
        Mode m = Mode.fromId(rules.tags != null ? rules.tags.get(TAG_MODE) : null);
        if (m != null) return m == Mode.CAMPAIGN || m == Mode.ASSISTED;
        return isProgressionEnforced();
    }

    public static boolean isHackusisSector(Rules rules) {
        if (rules == null || rules.sector == null) return false;
        return (HackusatedPlanets.hackusisPrime != null && rules.sector.planet == HackusatedPlanets.hackusisPrime)
            || (HackusatedPlanets.aetherisShard != null && rules.sector.planet == HackusatedPlanets.aetherisShard);
    }

    /** Called after clearWorldState() whenever a world or save finishes loading. */
    public static void onWorldLoaded(Rules rules) {
        clearAssistSnapshot();
        activeAssists.clear();

        if (rules == null) {
            activeMode = Mode.LEGACY;
            managedWorld = false;
            applyModeToHackustryContent(activeMode, null);
            return;
        }

        Mode tagged = rules.tags != null ? Mode.fromId(rules.tags.get(TAG_MODE)) : null;
        if (tagged != null) {
            activeMode = tagged;
            managedWorld = true;
            parseAssists(rules.tags.get(TAG_ASSISTS), activeAssists);
            writeTags(rules, activeMode, activeAssists);
            applyModeToHackustryContent(activeMode, rules);
            syncCheatsForMode(activeMode);
            return;
        }

        // Fresh Hackusis Prime sector without a tag defaults to the planet's profile mode (Campaign).
        if (isHackusisSector(rules)) {
            String planetName = HackusatedPlanets.hackusisPrime.name;
            activeMode = profileMode(planetName);
            managedWorld = true;
            if (activeMode == Mode.ASSISTED) {
                activeAssists.addAll(profileAssists(planetName));
            }
            writeTags(rules, activeMode, activeAssists);
            applyModeToHackustryContent(activeMode, rules);
            syncCheatsForMode(activeMode);
            return;
        }

        // Unrelated planets/mods or pre-v6 custom saves without a tag stay untouched as LEGACY.
        activeMode = Mode.LEGACY;
        managedWorld = false;
        applyModeToHackustryContent(activeMode, null);
    }

    public static void onWorldReset() {
        clearAssistSnapshot();
        activeAssists.clear();
        activeMode = Mode.LEGACY;
        managedWorld = false;
    }

    /** Host-authorized mode switch for the currently loaded world (and optional campaign profile sync). */
    public static boolean setWorldMode(Mode newMode, boolean updateProfile) {
        if (!isHostAuthorized() || newMode == null) return false;
        Rules rules = Vars.state != null ? Vars.state.rules : null;
        if (rules != null) {
            restoreAssistTeamRules(rules);
        }
        activeMode = newMode;
        if (newMode != Mode.ASSISTED) {
            activeAssists.clear();
        }
        if (rules != null) {
            managedWorld = true;
            writeTags(rules, activeMode, activeAssists);
            if (updateProfile && isHackusisSector(rules) && newMode != Mode.LEGACY) {
                setProfileMode(HackusatedPlanets.hackusisPrime.name, newMode);
                setProfileAssists(HackusatedPlanets.hackusisPrime.name, activeAssists);
            }
        }
        applyModeToHackustryContent(activeMode, rules);
        syncCheatsForMode(activeMode);
        return true;
    }

    private static void syncCheatsForMode(Mode mode) {
        if (mode == Mode.CAMPAIGN || mode == Mode.ASSISTED) {
            HackustryFeatures.timeSpeed = 1f;
            FeatureRegistry.deactivateCheatsTransiently();
            HackusatedBlocks.applyVisibility();
        } else if (mode == Mode.UNRESTRICTED) {
            if (Core.settings != null) {
                for (FeatureRegistry.Feature f : FeatureRegistry.byCategory(FeatureRegistry.Category.CHEAT)) {
                    if (f.desktopOnly && Core.app != null && !Core.app.isDesktop()) continue;
                    f.handler.get(FeatureRegistry.isEnabled(f.id));
                }
            }
            // Entering Unrestricted mode MUST surface enabled Hackustry blocks in the build menu
            // even when the safe-default persistent "cheat-blocks" toggle started false.
            HackusatedBlocks.setMasterVisible(true);
            HackusatedBlocks.applyVisibility();
        }
    }

    public static boolean setAssistEnabled(Assist assist, boolean enabled, boolean updateProfile) {
        if (!isHostAuthorized() || assist == null) return false;
        if (enabled) activeAssists.add(assist);
        else activeAssists.remove(assist);

        Rules rules = Vars.state != null ? Vars.state.rules : null;
        if (rules != null) {
            writeTags(rules, activeMode, activeAssists);
            if (!enabled) restoreAssistTeamRules(rules);
            if (updateProfile && isHackusisSector(rules)) {
                setProfileAssists(HackusatedPlanets.hackusisPrime.name, activeAssists);
            }
            applyAssistTeamRules(Vars.player != null ? Vars.player.team() : rules.defaultTeam, rules);
        }
        return true;
    }

    /**
     * Opt-in backed-up conversion for an existing world save: copies {@code sourceSave} into
     * {@code backupDir} first without altering the original file, then switches the active world mode.
     * Preserves all placed buildings and inventory.
     */
    public static Fi backupAndConvertActiveWorld(Fi sourceSave, Fi backupDir, Mode targetMode) {
        if (!isHostAuthorized() || targetMode == null || targetMode == Mode.LEGACY) return null;
        Fi backup = null;
        if (sourceSave != null && sourceSave.exists() && backupDir != null) {
            backupDir.mkdirs();
            String stamp = String.valueOf(Time.millis());
            backup = backupDir.child(sourceSave.nameWithoutExtension() + "-pre-" + targetMode.id + "-" + stamp + ".msav");
            sourceSave.copyTo(backup);
        }
        setWorldMode(targetMode, false);
        clampActiveHackustryBuildingsForMode();
        return backup;
    }

    /** Updates active team's Assisted multipliers cleanly without leaking across teams or worlds. */
    public static void applyAssistTeamRules(Team team, Rules rules) {
        if (rules == null) return;
        if (activeMode != Mode.ASSISTED || activeAssists.isEmpty()) {
            restoreAssistTeamRules(rules);
            return;
        }
        if (assistRulesOwner != null && assistRulesOwner != rules) {
            clearAssistSnapshot();
        }
        if (assistTeamOwner != null && assistTeamOwner != team) {
            restoreAssistTeamRules(rules);
        }
        if (team == null) return;
        Rules.TeamRule tr = rules.teams.get(team);
        if (assistTeamOwner != team) {
            origAssistBuildMult = tr.buildSpeedMultiplier;
            origAssistMineMult = tr.unitMineSpeedMultiplier;
            origAssistBlockHpMult = tr.blockHealthMultiplier;
            assistTeamOwner = team;
            assistRulesOwner = rules;
        }
        if (activeAssists.contains(Assist.FAST_BUILD)) {
            tr.buildSpeedMultiplier = Math.max(origAssistBuildMult, 2f);
            tr.unitMineSpeedMultiplier = Math.max(origAssistMineMult, 2f);
        } else {
            tr.buildSpeedMultiplier = origAssistBuildMult;
            tr.unitMineSpeedMultiplier = origAssistMineMult;
        }
        if (activeAssists.contains(Assist.EXTRA_DURABILITY)) {
            tr.blockHealthMultiplier = Math.max(origAssistBlockHpMult, 3f);
        } else {
            tr.blockHealthMultiplier = origAssistBlockHpMult;
        }
    }

    private static void restoreAssistTeamRules(Rules rules) {
        if (assistTeamOwner != null && assistRulesOwner != null && rules == assistRulesOwner) {
            Rules.TeamRule tr = assistRulesOwner.teams.get(assistTeamOwner);
            if (origAssistBuildMult != null) tr.buildSpeedMultiplier = origAssistBuildMult;
            if (origAssistMineMult != null) tr.unitMineSpeedMultiplier = origAssistMineMult;
            if (origAssistBlockHpMult != null) tr.blockHealthMultiplier = origAssistBlockHpMult;
        }
        clearAssistSnapshot();
    }

    private static void clearAssistSnapshot() {
        assistRulesOwner = null;
        assistTeamOwner = null;
        origAssistBuildMult = null;
        origAssistMineMult = null;
        origAssistBlockHpMult = null;
    }

    /** Applies mode strictly to Hackustry's own content (never touches unrelated planets or mods). */
    public static void applyModeToHackustryContent(Mode mode, Rules rules) {
        boolean progression = (mode == Mode.CAMPAIGN || mode == Mode.ASSISTED);
        boolean unrestricted = !progression;

        // Only update temporary alwaysUnlocked bypass when running inside a managed Hackusis world;
        // never mutate earned unlocked() research or unrelated planets/mods.
        if (managedWorld || rules != null) {
            HackustryFeatures.applyProgressionMode(progression);
        }

        // Update starter Chrono Sprite stats cleanly so Campaign has vulnerability while Unrestricted keeps OP stats.
        captureChronoSnap();
        if (HackusatedUnits.chronoSprite != null) {
            if (unrestricted) {
                HackusatedUnits.chronoSprite.health = origChronoHp;
                HackusatedUnits.chronoSprite.armor = origChronoArmor;
                HackusatedUnits.chronoSprite.mineSpeed = origChronoMineSpeed;
                HackusatedUnits.chronoSprite.buildSpeed = origChronoBuildSpeed;
                HackusatedUnits.chronoSprite.mineTier = origChronoMineTier;
            } else {
                HackusatedUnits.chronoSprite.health = 320f;
                HackusatedUnits.chronoSprite.armor = 4f;
                HackusatedUnits.chronoSprite.mineSpeed = 8f;
                HackusatedUnits.chronoSprite.buildSpeed = 1.5f;
                HackusatedUnits.chronoSprite.mineTier = 10;
            }
        }

        HackusatedBlocks.applyPlayMode(mode);
        if (rules != null && managedWorld) {
            applyAssistTeamRules(Vars.player != null ? Vars.player.team() : rules.defaultTeam, rules);
        }
    }

    private static void captureChronoSnap() {
        if (chronoSnapCaptured || HackusatedUnits.chronoSprite == null) return;
        origChronoHp = HackusatedUnits.chronoSprite.health;
        origChronoArmor = HackusatedUnits.chronoSprite.armor;
        origChronoMineSpeed = HackusatedUnits.chronoSprite.mineSpeed;
        origChronoBuildSpeed = HackusatedUnits.chronoSprite.buildSpeed;
        origChronoMineTier = HackusatedUnits.chronoSprite.mineTier;
        chronoSnapCaptured = true;
    }

    private static void clampActiveHackustryBuildingsForMode() {
        if (Vars.world == null || Vars.world.tiles == null || !isProgressionEnforced()) return;
        ObjectSet<Block> owned = new ObjectSet<>();
        for (HackusatedBlocks.BlockEntry e : HackusatedBlocks.allEntries()) {
            owned.add(e.block);
        }
        Vars.world.tiles.eachTile(t -> {
            if (t.build == null || !owned.contains(t.block()) || t.build.tile != t) return;
            t.build.maxHealth = t.block().health;
            if (t.build.health > t.build.maxHealth) {
                t.build.health = t.build.maxHealth;
            }
        });
    }

    private static void writeTags(Rules rules, Mode mode, ObjectSet<Assist> assists) {
        if (rules.tags == null) rules.tags = new StringMap();
        rules.tags.put(TAG_MODE, mode.id);
        rules.tags.put(TAG_ASSISTS, encodeAssists(assists));
        rules.tags.put(TAG_SUMMARY, summaryString(mode, assists));
    }

    public static String encodeAssists(ObjectSet<Assist> assists) {
        if (assists == null || assists.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Assist a : Assist.values()) {
            if (!assists.contains(a)) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(a.id);
        }
        return sb.toString();
    }

    public static void parseAssists(String csv, ObjectSet<Assist> out) {
        out.clear();
        if (csv == null || csv.trim().isEmpty()) return;
        for (String part : csv.split(",")) {
            Assist a = Assist.fromId(part);
            if (a != null) out.add(a);
        }
    }

    /** Reads mode + enabled assists from a save's metadata header without loading the world. */
    public static String describeSaveSummary(SaveMeta meta) {
        if (meta == null || meta.tags == null) return "Legacy";
        String modeId = meta.tags.get(TAG_MODE);
        String assistsCsv = meta.tags.get(TAG_ASSISTS);
        if (modeId == null && meta.tags.containsKey("rules")) {
            try {
                // Mindustry encodes meta.tags["rules"] with Arc JsonIO (unquoted keys + {class,value} entries).
                JsonValue rulesJson = new JsonReader().parse(meta.tags.get("rules"));
                JsonValue tags = rulesJson != null ? rulesJson.get("tags") : null;
                if (tags != null) {
                    modeId = readJsonStringEntry(tags.get(TAG_MODE));
                    String parsedAssists = readJsonStringEntry(tags.get(TAG_ASSISTS));
                    if (parsedAssists != null) assistsCsv = parsedAssists;
                }
            } catch (Throwable ignored) {}
        }
        Mode m = Mode.fromId(modeId);
        if (m == null) return "Legacy";
        ObjectSet<Assist> assists = new ObjectSet<>();
        parseAssists(assistsCsv, assists);
        return summaryString(m, assists);
    }

    private static String readJsonStringEntry(JsonValue entry) {
        if (entry == null) return null;
        if (entry.isString()) return entry.asString();
        if (entry.isObject() && entry.has("value")) return entry.getString("value", null);
        return null;
    }
}
