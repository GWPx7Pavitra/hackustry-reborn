package hackustry.util;

import arc.*;
import arc.files.*;
import arc.func.*;
import arc.util.*;
import arc.util.serialization.*;
import hackustry.features.*;
import hackustry.ui.*;
import mindustry.*;
import mindustry.ctype.*;
import mindustry.ui.*;

/** Import and export Hackustry Reborn configuration via JSON file or clipboard. */
public final class ConfigIO {
    public static final class ImportResult {
        public int applied;
        public int skipped;
        public int contentApplied;
    }

    private ConfigIO() {}

    public static String exportJson(boolean includeContent) {
        Jval root = Jval.newObject();
        root.put("format", "hackustry-reborn");
        root.put("version", 2);

        Jval policy = Jval.newObject();
        Jval cheats = Jval.newObject();
        Jval iface = Jval.newObject();
        for (FeatureRegistry.Feature f : FeatureRegistry.all()) {
            boolean val = FeatureRegistry.isEnabled(f.id);
            switch (f.category) {
                case POLICY -> policy.put(f.id, val);
                case CHEAT -> cheats.put(f.id, val);
                case INTERFACE -> iface.put(f.id, val);
            }
        }
        if (Core.settings != null) {
            iface.put("hud-button", Core.settings.getBool("hackustry-reborn.hud-button", Vars.mobile));
            iface.put("time-hud", Core.settings.getBool("hackustry-reborn.time-hud", !Vars.mobile));
        }
        root.put("policy", policy);
        root.put("cheats", cheats);
        root.put("interface", iface);

        if (includeContent) {
            Jval content = Jval.newObject();
            Vars.content.each(c -> {
                if (!(c instanceof UnlockableContent u)) return;
                Jval entry = Jval.newObject();
                entry.put("alwaysUnlocked", u.alwaysUnlocked);
                entry.put("unlocked", u.unlocked());
                content.put(u.name, entry);
            });
            root.put("content", content);
        }

        return root.toString(Jval.Jformat.formatted);
    }

    public static ImportResult importJson(String raw, boolean includeContent) {
        ImportResult result = new ImportResult();
        if (raw == null || raw.trim().isEmpty()) {
            UiHelper.toastWarn("Config JSON is empty.");
            return result;
        }

        Jval root;
        try {
            root = Jval.read(raw);
        } catch (Throwable t) {
            if (!Vars.headless && Vars.ui != null) {
                Vars.ui.showErrorMessage("Failed to parse JSON config:\n" + t.getMessage());
            }
            return result;
        }

        if (!root.isObject()) {
            if (!Vars.headless && Vars.ui != null) {
                Vars.ui.showErrorMessage("Not a valid Hackustry Reborn config file.");
            }
            return result;
        }

        boolean hasV2 = root.has("policy") || root.has("cheats") || root.has("interface");
        boolean hasV1 = root.has("features") && root.get("features").isObject();
        if (!hasV2 && !hasV1) {
            if (!Vars.headless && Vars.ui != null) {
                Vars.ui.showErrorMessage("Not a valid Hackustry Reborn config file (missing 'policy/cheats/interface' or legacy 'features').");
            }
            return result;
        }

        if (hasV2) {
            applySection(root, "policy", result);
            applySection(root, "cheats", result);
            if (root.has("interface") && root.get("interface").isObject()) {
                Jval iface = root.get("interface");
                applyFeatureMap(iface, result);
                if (Core.settings != null) {
                    if (iface.has("hud-button")) {
                        Core.settings.put("hackustry-reborn.hud-button", iface.getBool("hud-button", Vars.mobile));
                        result.applied++;
                    }
                    if (iface.has("time-hud")) {
                        Core.settings.put("hackustry-reborn.time-hud", iface.getBool("time-hud", !Vars.mobile));
                        result.applied++;
                    }
                }
            }
        } else {
            applyFeatureMap(root.get("features"), result);
        }

        if (includeContent && root.has("content") && root.get("content").isObject()) {
            Jval content = root.get("content");
            for (var seq : Vars.content.getContentMap()) {
                for (var c : seq) {
                    if (!(c instanceof UnlockableContent u)) continue;
                    if (!content.has(u.name)) continue;
                    Jval entry = content.get(u.name);
                    if (entry.isObject()) {
                        u.alwaysUnlocked = entry.getBool("alwaysUnlocked", u.alwaysUnlocked);
                        if (entry.getBool("unlocked", false)) u.quietUnlock();
                        else u.clearUnlock();
                        result.contentApplied++;
                    } else if (entry.isArray() && entry.asArray().size >= 2) {
                        Jval.JsonArray arr = entry.asArray();
                        u.alwaysUnlocked = arr.get(0).asBool();
                        if (arr.get(1).asBool()) u.quietUnlock();
                        else u.clearUnlock();
                        result.contentApplied++;
                    }
                }
            }
        }

        String msg = includeContent
            ? "Imported config (" + result.applied + " updated, " + result.skipped + " skipped, " + result.contentApplied + " content)."
            : "Imported config (" + result.applied + " updated, " + result.skipped + " skipped).";
        UiHelper.toastOk(msg);
        return result;
    }

    private static void applySection(Jval root, String section, ImportResult result) {
        if (root.has(section) && root.get(section).isObject()) {
            applyFeatureMap(root.get(section), result);
        }
    }

    private static void applyFeatureMap(Jval map, ImportResult result) {
        for (var entry : map.asObject()) {
            String key = entry.key;
            if ("hud-button".equals(key) || "time-hud".equals(key)) continue;
            FeatureRegistry.Feature f = FeatureRegistry.find(key);
            if (f == null) {
                // Skip unknown or retired duplicate per-block keys (never overwrite VIS_PREFIX choices).
                result.skipped++;
                continue;
            }
            boolean target = entry.value.asBool();
            if (FeatureRegistry.isEnabled(f.id) != target) {
                FeatureRegistry.setEnabled(f.id, target);
                result.applied++;
            }
        }
    }

    public static void exportToFile(boolean includeContent) {
        try {
            String json = exportJson(includeContent);
            FileChooser.export("hackustry-reborn-config", "json", file -> file.writeString(json, false, "UTF-8"));
        } catch (Throwable t) {
            Log.err("Failed to export Hackustry config", t);
            Vars.ui.showException("Failed to export config.", t);
        }
    }

    public static void importFromFile(boolean includeContent) {
        try {
            FileChooser.FileChooserParams params = FileChooser.open("json")
                .title("Import Hackustry Config");
            params.submit((Cons<Fi>) file -> {
                try {
                    String content = file.readString("UTF-8");
                    Core.app.post(() -> importJson(content, includeContent));
                } catch (Throwable t) {
                    Core.app.post(() -> Vars.ui.showException("Failed to read config file.", t));
                }
            });
            Vars.platform.showFileChooser(params);
        } catch (Throwable t) {
            Log.err("Failed to open file chooser", t);
            Vars.ui.showException("Failed to open file chooser.", t);
        }
    }

    public static void exportToClipboard(boolean includeContent) {
        Core.app.setClipboardText(exportJson(includeContent));
        UiHelper.toastOk("Config JSON copied to clipboard.");
    }

    public static void importFromClipboard(boolean includeContent) {
        String text = Core.app.getClipboardText();
        importJson(text, includeContent);
    }
}
