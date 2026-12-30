package hackustry.ui;

import arc.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import hackustry.game.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.ui.dialogs.*;
import mindustry.world.blocks.storage.*;

/** Transform the player into any unit type safely in singleplayer/host games. */
public class TransformDialog extends BaseDialog {
    private String search = "";
    private Table grid;

    public TransformDialog() {
        super("Transform Into Unit");
        addCloseButton();
        buttons.button("Core Unit", Icon.home, this::resetToCoreUnit).size(180f, 56f);
        shown(this::rebuild);
    }

    private void rebuild() {
        cont.clear();
        if (!Vars.state.isGame() || Vars.net.active()) {
            cont.add("[scarlet]Transform is only available in singleplayer games.[]").pad(20f);
            return;
        }
        if (!PlayModePolicy.isAllowed(PlayModePolicy.Action.TRANSFORM_UNIT)) {
            cont.add("[gold]Unit Transform is disabled in " + PlayModePolicy.currentMode().title + " mode.[]").pad(20f);
            return;
        }

        float width = UiHelper.dialogWidth();

        Table top = new Table();
        top.image(Icon.zoom).padRight(6f).color(Pal.accent);
        TextField field = top.field(search, val -> {
            search = val == null ? "" : val.trim().toLowerCase();
            rebuildGrid();
        }).growX().get();
        field.setMessageText("Search units...");
        cont.add(top).width(width).padBottom(8f).row();

        grid = new Table();
        cont.pane(grid).width(width).growY().row();
        rebuildGrid();
    }

    private void rebuildGrid() {
        if (grid == null) return;
        grid.clear();

        int cols = Vars.mobile ? 2 : 3;
        float btnW = Math.max(150f, (UiHelper.dialogWidth() - 40f) / cols);
        grid.defaults().size(btnW, 60f).pad(4f);

        int count = 0;
        for (UnitType type : Vars.content.units()) {
            if (type == null || type == UnitTypes.block || type.internal) continue;
            if (!search.isEmpty()
                && !type.localizedName.toLowerCase().contains(search)
                && !type.name.toLowerCase().contains(search)) {
                continue;
            }

            grid.button(b -> {
                b.left();
                b.image(type.uiIcon).size(32f).padRight(8f);
                b.add(type.localizedName).ellipsis(true).growX().left();
            }, () -> {
                transformInto(type);
                hide();
            });

            count++;
            if (count % cols == 0) grid.row();
        }

        if (count == 0) {
            grid.add("[lightgray]No matching units found.[]").colspan(cols).pad(16f);
        }
    }

    private void transformInto(UnitType type) {
        if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.TRANSFORM_UNIT)) return;
        if (Vars.player == null || !Vars.state.isGame() || Vars.net.active()) return;
        try {
            Unit prev = Vars.player.unit();
            Team team = Vars.player.team() != null ? Vars.player.team() : Team.sharded;
            float x = Vars.player.x();
            float y = Vars.player.y();

            if (prev != null && !prev.dead()) {
                team = prev.team();
                x = prev.x();
                y = prev.y();
            } else if (team.core() != null) {
                CoreBlock.CoreBuild core = team.core();
                x = core.x;
                y = core.y;
            } else if (Core.camera != null) {
                x = Core.camera.position.x;
                y = Core.camera.position.y;
            }

            Unit spawned = type.spawn(team, x, y);
            Vars.player.unit(spawned);
            if (prev != null && prev != spawned && !prev.dead()) {
                prev.remove();
            }
            UiHelper.toastOk("Transformed into " + type.localizedName);
        } catch (Throwable t) {
            Vars.ui.showException("Failed to transform unit.", t);
        }
    }

    private void resetToCoreUnit() {
        if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.TRANSFORM_UNIT)) return;
        if (Vars.player == null || !Vars.state.isGame() || Vars.net.active()) return;
        CoreBlock.CoreBuild core = Vars.player.team() != null ? Vars.player.team().core() : null;
        if (core != null && core.block instanceof CoreBlock cb && cb.unitType != null) {
            transformInto(cb.unitType);
            hide();
        } else {
            transformInto(UnitTypes.alpha);
            hide();
        }
    }
}
