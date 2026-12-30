package hackustry.ui;

import arc.*;
import arc.scene.style.*;
import mindustry.*;
import mindustry.gen.*;

/** Shared responsive sizing and safe notification helpers. */
public final class UiHelper {
    private UiHelper() {}

    public static float dialogWidth() {
        float sw = Core.scene != null ? Core.scene.getWidth() : 800f;
        if (Vars.mobile) {
            return Math.max(320f, sw * 0.94f);
        }
        return Math.max(460f, Math.min(sw * 0.72f, 700f));
    }

    public static float wideDialogWidth() {
        float sw = Core.scene != null ? Core.scene.getWidth() : 960f;
        if (Vars.mobile) {
            return Math.max(320f, sw * 0.96f);
        }
        return Math.max(540f, Math.min(sw * 0.84f, 900f));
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
