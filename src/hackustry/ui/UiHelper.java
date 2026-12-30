package hackustry.ui;

import arc.*;
import arc.scene.style.*;
import hackustry.game.*;
import mindustry.*;
import mindustry.gen.*;

/** Shared responsive sizing and safe notification helpers honoring HUD scale and narrow displays. */
public final class UiHelper {
    private UiHelper() {}

    public static float dialogWidth() {
        float sw = Core.scene != null ? Core.scene.getWidth() : 800f;
        return dialogWidthFor(sw, Vars.mobile || VisualAudioSettings.compactLayout(), VisualAudioSettings.hudScale());
    }

    public static float wideDialogWidth() {
        float sw = Core.scene != null ? Core.scene.getWidth() : 960f;
        return wideDialogWidthFor(sw, Vars.mobile || VisualAudioSettings.compactLayout(), VisualAudioSettings.hudScale());
    }

    /** Pure clamping helper supporting narrowest supported display width (320px) without overflow. */
    public static float dialogWidthFor(float screenWidth, boolean compact, float scale) {
        float sw = Math.max(280f, screenWidth);
        if (compact || sw < 540f) {
            return Math.min(sw - 12f, Math.max(268f, sw * 0.94f));
        }
        return Math.min(sw - 24f, Math.max(420f, Math.min(sw * 0.72f, 700f * scale)));
    }

    public static float wideDialogWidthFor(float screenWidth, boolean compact, float scale) {
        float sw = Math.max(280f, screenWidth);
        if (compact || sw < 540f) {
            return Math.min(sw - 8f, Math.max(272f, sw * 0.96f));
        }
        return Math.min(sw - 20f, Math.max(480f, Math.min(sw * 0.84f, 900f * scale)));
    }

    public static void toast(Drawable icon, String text) {
        if (Vars.headless || Vars.ui == null) return;
        Core.app.post(() -> {
            if (Vars.ui.hudfrag != null && Vars.state.isGame()) {
                Vars.ui.hudfrag.showToast(icon != null ? icon : Icon.info, text);
            } else {
                Vars.ui.showInfoFade(text, 2.6f);
            }
        });
    }

    public static void toastInfo(String text) {
        toast(Icon.info, text);
    }

    public static void toastOk(String text) {
        toast(Icon.ok, text);
    }

    public static void toastWarn(String text) {
        toast(Icon.warning, text);
    }
}
