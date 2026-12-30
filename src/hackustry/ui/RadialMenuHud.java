package hackustry.ui;

import arc.*;
import arc.scene.event.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import hackustry.features.*;
import mindustry.*;
import mindustry.gen.*;
import mindustry.ui.*;

/**
 * Floating quick-access Hub button & mobile hold-to-open radial menu (with tap alternative
 * and adjustable left/right docking) exposing the 6 favorites and Command Palette directly.
 */
public final class RadialMenuHud {
    public static final String HUD_NAME = "hackustry-reborn-radial-hud";

    private static boolean menuOpen = false;
    private static boolean holding = false;
    private static float holdTimer = 0f;

    private RadialMenuHud() {}

    public static void inject(Runnable openHub) {
        if (Vars.headless || Vars.ui == null || Vars.ui.hudGroup == null) return;
        if (Vars.ui.hudGroup.find(HUD_NAME) != null) return;

        Table holder = new Table();
        holder.name = HUD_NAME;
        holder.setFillParent(true);
        holder.touchable = Touchable.childrenOnly;
        holder.visible(() -> Vars.state.isGame()
            && Vars.ui.hudfrag != null
            && Vars.ui.hudfrag.shown
            && Core.settings.getBool(CheatStudioManager.KEY_HUD_BUTTON, Vars.mobile));

        Table dockBox = new Table();
        Table radialPane = new Table(Tex.pane);
        radialPane.margin(6f);
        radialPane.visible(() -> menuOpen);

        Button anchorBtn = new ImageButton(Icon.wrench);
        anchorBtn.addListener(new InputListener() {
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, arc.input.KeyCode button) {
                holding = true;
                holdTimer = 0f;
                return true;
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, arc.input.KeyCode button) {
                boolean wasHold = holdTimer >= 0.35f;
                holding = false;
                if (!wasHold) {
                    if (CheatStudioManager.radialTapMode()) {
                        toggleRadial(radialPane);
                    } else if (openHub != null) {
                        menuOpen = false;
                        openHub.run();
                    }
                }
            }
        });

        final CheatStudioManager.DockSide[] lastDock = {null};
        dockBox.update(() -> {
            if (holding) {
                holdTimer += Core.graphics.getDeltaTime();
                if (holdTimer >= 0.35f && !menuOpen) {
                    toggleRadial(radialPane);
                }
            }
            CheatStudioManager.DockSide curDock = CheatStudioManager.radialDock();
            if (curDock == lastDock[0]) return;
            lastDock[0] = curDock;
            boolean left = curDock == CheatStudioManager.DockSide.LEFT;
            holder.clearChildren();
            if (left) {
                holder.bottom().left();
                dockBox.clearChildren();
                dockBox.add(anchorBtn).size(48f).padLeft(8f).padBottom(Vars.mobile ? 170f : 120f);
                dockBox.add(radialPane).padLeft(6f).padBottom(Vars.mobile ? 170f : 120f);
            } else {
                holder.bottom().right();
                dockBox.clearChildren();
                dockBox.add(radialPane).padRight(6f).padBottom(Vars.mobile ? 170f : 120f);
                dockBox.add(anchorBtn).size(48f).padRight(8f).padBottom(Vars.mobile ? 170f : 120f);
            }
            holder.add(dockBox);
        });

        holder.add(dockBox);
        Vars.ui.hudGroup.addChild(holder);
    }

    private static void toggleRadial(Table radialPane) {
        menuOpen = !menuOpen;
        if (!menuOpen) return;
        radialPane.clear();
        radialPane.add("[accent]Quick Favorites[]").colspan(2).padBottom(3f).row();
        String[] favs = CheatStudioManager.favoriteIds();
        for (int i = 0; i < favs.length; i++) {
            final String id = favs[i];
            CheatStudioManager.StudioAction a = id != null ? CheatStudioManager.findAction(id) : null;
            if (a == null) continue;
            TextButton btn = radialPane.button(a.name, Styles.cleart, () -> {
                if (CheatStudioManager.execute(a.id)) UiHelper.toastOk(a.name);
                else UiHelper.toastWarn(CheatStudioManager.unavailableReason(a));
                menuOpen = false;
            }).minWidth(120f).height(34f).pad(2f).get();
            btn.getLabel().setWrap(true);
            btn.setDisabled(!CheatStudioManager.isAvailable(a));
            if (i % 2 == 1) radialPane.row();
        }
        radialPane.row();
        radialPane.button("Palette", Icon.zoom, () -> {
            menuOpen = false;
            CheatStudioManager.openPaletteAction.run();
        }).minWidth(110f).height(34f).pad(2f);
        radialPane.button("Dock", Icon.move, () -> {
            CheatStudioManager.setRadialDock(
                CheatStudioManager.radialDock() == CheatStudioManager.DockSide.LEFT
                    ? CheatStudioManager.DockSide.RIGHT
                    : CheatStudioManager.DockSide.LEFT
            );
        }).minWidth(86f).height(34f).pad(2f);
    }
}
