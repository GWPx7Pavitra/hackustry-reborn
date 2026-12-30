package hackustry.features;

import arc.*;
import arc.util.*;
import mindustry.*;
import mindustry.core.*;
import mindustry.game.*;
import mindustry.type.*;

/** Desktop-only informative window title bar (throttled to avoid per-frame OS churn). */
public final class TitleBarUpdater {
    private static final float UPDATE_INTERVAL_SEC = 0.25f;

    private static boolean enabled = false;
    private static String lastTitle = null;
    private static float timer = 0f;
    private static String staticPrefix = null;

    private TitleBarUpdater() {}

    public static void setEnabled(boolean on) {
        boolean wasEnabled = enabled;
        enabled = on;
        if (!Core.app.isDesktop()) return;

        if (on) {
            buildPrefix();
            timer = UPDATE_INTERVAL_SEC;
            tick();
        } else if (wasEnabled) {
            lastTitle = null;
            Core.graphics.setTitle("Mindustry");
        }
    }

    private static void buildPrefix() {
        int modCount = 0;
        if (Vars.mods != null) {
            for (var mod : Vars.mods.list()) {
                if (mod.enabled()) modCount++;
            }
        }
        staticPrefix = "Mindustry v" + Version.buildString()
            + " | " + modCount + (modCount == 1 ? " Mod Enabled" : " Mods Enabled");
    }

    public static void tick() {
        if (!enabled || !Core.app.isDesktop()) return;
        float dt = Core.graphics != null ? Core.graphics.getDeltaTime() : (Time.delta / 60f);
        timer += Math.max(0f, dt);
        if (timer < UPDATE_INTERVAL_SEC) return;
        timer = 0f;

        if (staticPrefix == null) buildPrefix();

        String status = getGameStatus();
        String info = getGameInfo(status);
        String next = staticPrefix + " | " + status + " | " + info;
        if (!next.equals(lastTitle)) {
            lastTitle = next;
            Core.graphics.setTitle(next);
        }
    }

    private static String getGameStatus() {
        if (Vars.state.isGame()) {
            return Vars.net.active() ? "Multiplayer" : "Singleplayer";
        }
        if (Vars.ui != null) {
            if (Vars.ui.editor != null && Vars.ui.editor.isShown()) return "In Editor";
            if (Vars.ui.planet != null && Vars.ui.planet.isShown()) return "Launch Selection";
        }
        return "In Menu";
    }

    private static String getGameInfo(String status) {
        try {
            return switch (status) {
                case "Singleplayer", "Multiplayer" -> {
                    Rules r = Vars.state.rules;
                    if (r.attackMode) yield "Attack";
                    if (r.pvp) yield "PvP";
                    if (r.infiniteResources) yield "Sandbox";
                    yield "Survival (Wave " + Vars.state.wave + ")";
                }
                case "Launch Selection" -> {
                    Sector selected = Vars.ui.planet != null ? Vars.ui.planet.selected : null;
                    if (selected == null) yield "No Sector Selected";
                    if (selected.preset != null) yield selected.preset.localizedName;
                    yield selected.planet.localizedName + " Sector " + selected.id;
                }
                case "In Editor" -> {
                    if (Core.scene != null && Core.scene.getDialog() != null) {
                        CharSequence title = Core.scene.getDialog().title.getText();
                        if (title != null && title.length() > 0) yield title.toString();
                    }
                    yield "Editing";
                }
                default -> {
                    if (Core.scene != null && Core.scene.getDialog() != null) {
                        CharSequence title = Core.scene.getDialog().title.getText();
                        if (title != null && title.length() > 0) yield title.toString();
                    }
                    yield "Main Menu";
                }
            };
        } catch (Throwable ignored) {
            return "Unknown";
        }
    }
}
