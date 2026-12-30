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
    private ConfigIO() {}

    public static String exportJson(boolean includeContent) {
        Jval root = Jval.newObject();
        root.put("format", "hackustry-reborn");
        root.put("version", 1);

        Jval features = Jval.newObject();
        for (FeatureRegistry.Feature f : FeatureRegistry.all()) {
            features.put(f.id, FeatureRegistry.isEnabled(f.id));
        }
        root.put("features", features);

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

    public static void importJson(String raw, boolean includeContent) {
        if (raw == null || raw.trim().isEmpty()) {
            UiHelper.toastWarn("Config JSON is empty.");
            return;
        }

        Jval root;
        try {
            root = Jval.read(raw);
        } catch (Throwable t) {
            Vars.ui.showErrorMessage("Failed to parse JSON config:\n" + t.getMessage());
            return;
        }

        if (!root.isObject() || !root.has("features") || !root.get("features").isObject()) {
            Vars.ui.showErrorMessage("Not a valid Hackustry Reborn config file (missing 'features' object).");
            return;
        }

        int applied = 0;
        Jval features = root.get("features");
        for (FeatureRegistry.Feature f : FeatureRegistry.all()) {
            if (!features.has(f.id)) continue;
            boolean target = features.getBool(f.id, false);
            if (FeatureRegistry.isEnabled(f.id) != target) {
                FeatureRegistry.setEnabled(f.id, target);
                applied++;
            }
        }

        int contentApplied = 0;
        if (includeContent && root.has("content") && root.get("content").isObject()) {
            Jval content = root.get("content");
            for (var seq : Vars.content.getContentMap()) {
                for (var c : seq) {
                    if (!(c instanceof UnlockableContent u)) continue;
                    if (!content.has(u.name)) continue;
                    Jval entry = content.get(u.name);
                    if (entry.isObject()) {
                        u.alwaysUnlocked = entry.getBool("alwaysUnlocked", u.alwaysUnlocked);
                        if (entry.getBool("unlocked", false)) {
                            u.quietUnlock();
                        } else {
                            u.clearUnlock();
                        }
                        contentApplied++;
                    } else if (entry.isArray() && entry.asArray().size >= 2) {
                        // Compatibility with classic Hackustry v4 format: [alwaysUnlocked, unlocked]
                        Jval.JsonArray arr = entry.asArray();
                        u.alwaysUnlocked = arr.get(0).asBool();
                        if (arr.get(1).asBool()) {
                            u.quietUnlock();
                        } else {
                            u.clearUnlock();
                        }
                        contentApplied++;
                    }
                }
            }
        }

        String msg = includeContent
            ? "Imported config (" + applied + " toggles, " + contentApplied + " content entries)."
            : "Imported config (" + applied + " toggles updated).";
        UiHelper.toastOk(msg);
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
