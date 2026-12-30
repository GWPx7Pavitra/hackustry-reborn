package hackustry.ui;

import arc.scene.event.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import hackustry.features.*;
import mindustry.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.*;

/**
 * Collapsible HUD strip showing active cheats and remaining timed effect durations.
 * Allows cancelling any single effect or restoring the previous profile without reopening the Hub.
 */
public final class ActiveStripHud {
    public static final String HUD_NAME = "hackustry-reborn-active-strip";

    private ActiveStripHud() {}

    public static void inject() {
        if (Vars.headless || Vars.ui == null || Vars.ui.hudGroup == null) return;
        if (Vars.ui.hudGroup.find(HUD_NAME) != null) return;

        Table holder = new Table();
        holder.name = HUD_NAME;
        holder.setFillParent(true);
        holder.touchable = Touchable.childrenOnly;
        holder.top().right().marginTop(Vars.mobile ? 56f : 14f).marginRight(10f);
        holder.visible(() -> Vars.state.isGame()
            && Vars.ui.hudfrag != null
            && Vars.ui.hudfrag.shown
            && (!CheatStudioManager.activeEffects().isEmpty() || CheatStudioManager.hasPreviousProfile()));

        Table card = new Table(Tex.pane);
        card.margin(5f);
        Table list = new Table();

        final int[] lastSignature = {0};
        TextButton toggleBtn = card.button("", Styles.cleart, () -> {
            CheatStudioManager.setStripCollapsed(!CheatStudioManager.stripCollapsed());
            lastSignature[0] = -1;
        }).height(28f).left().get();
        card.row();
        card.add(list).row();

        card.update(() -> {
            Seq<CheatStudioManager.ActiveEffect> effs = CheatStudioManager.activeEffects();
            boolean collapsed = CheatStudioManager.stripCollapsed();
            toggleBtn.setText((collapsed ? "[+]" : "[-]") + " Active (" + effs.size + ")");

            if (collapsed) {
                if (list.hasChildren()) list.clear();
                lastSignature[0] = -2;
                return;
            }

            int sig = effs.size * 31 + (CheatStudioManager.hasPreviousProfile() ? 1 : 0);
            for (CheatStudioManager.ActiveEffect e : effs) {
                sig = sig * 31 + e.id.hashCode() + (int) Math.ceil(e.remainingSeconds);
            }
            if (sig == lastSignature[0]) return;
            lastSignature[0] = sig;

            list.clear();
            for (CheatStudioManager.ActiveEffect eff : effs) {
                String lbl = eff.isToggle
                    ? eff.label
                    : eff.label + " (" + Strings.fixed(Math.max(0f, eff.remainingSeconds), 0) + "s)";
                Table row = new Table();
                row.add("[white]" + lbl + "[]").fontScale(0.78f).left().padRight(6f);
                row.button("x", Styles.cleart, () -> {
                    CheatStudioManager.cancelEffect(eff.id);
                    lastSignature[0] = -1;
                }).size(22f, 22f).tooltip("Cancel " + eff.label);
                list.add(row).right().row();
            }
            if (CheatStudioManager.hasPreviousProfile()) {
                list.button("Restore Prev", Styles.cleart, () -> {
                    CheatStudioManager.restorePreviousProfile();
                    UiHelper.toastOk("Restored previous profile.");
                    lastSignature[0] = -1;
                }).height(24f).padTop(3f).right().row();
            }
        });

        holder.add(card);
        Vars.ui.hudGroup.addChild(holder);
    }
}
