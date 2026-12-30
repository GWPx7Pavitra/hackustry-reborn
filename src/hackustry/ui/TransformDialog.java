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
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import mindustry.world.blocks.storage.*;

/** Transform the player into any unit type safely in singleplayer/host games. */
public class TransformDialog extends BaseDialog {
    private String search = "";
    private String modFilter = "All";
    private Table grid;

    public TransformDialog() {
        super("Transform Into Unit");
        addCloseButton();
        buttons.button("Edit My Unit", Icon.edit, this::openInstanceEditor).size(170f, 56f);
        buttons.button("Core Unit", Icon.home, this::resetToCoreUnit).size(160f, 56f);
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
        cont.add(top).width(width).padBottom(6f).row();

        Table mods = new Table();
        mods.defaults().height(34f).pad(2f);
        ButtonGroup<TextButton> group = new ButtonGroup<>();
        for (String mod : ContentInspectorEngine.installedModIds()) {
            TextButton mb = mods.button(mod, Styles.togglet, () -> {
                modFilter = mod;
                rebuildGrid();
            }).group(group).minWidth(84f).get();
            if (mod.equals(modFilter)) mb.setChecked(true);
        }
        cont.pane(mods).width(width).height(40f).padBottom(6f).row();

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
            if (!ContentInspectorEngine.matchesSearchAndMod(type, search, modFilter)) continue;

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

    private void openInstanceEditor() {
        if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CONTENT_EDIT)) return;
        Unit u = Vars.player != null ? Vars.player.unit() : null;
        if (u == null || u.dead()) {
            UiHelper.toastWarn("No active player unit selected.");
            return;
        }
        BaseDialog d = new BaseDialog("Edit Single Unit Instance");
        d.addCloseButton();
        d.buttons.button("Reset Instance", Icon.undo, () -> {
            ContentInspectorEngine.resetInstance(u);
            UiHelper.toastOk("Reset unit instance to original values.");
            d.hide();
        }).size(180f, 52f);
        float w = Math.min(UiHelper.dialogWidth(), 520f);
        d.cont.add("[lime]Scope: " + ContentInspectorEngine.Scope.INSTANCE.label + "[] — does NOT alter " + u.type().name + " or other units.")
            .wrap().width(w).padBottom(8f).row();
        d.cont.pane(t -> {
            for (ContentInspectorEngine.InstanceField f : ContentInspectorEngine.InstanceField.values()) {
                Table row = new Table();
                row.add(f.label + " [gray][" + f.min + ".." + f.max + "][]").left().growX();
                TextField tf = row.field("", v -> {}).width(100f).get();
                row.button("Apply", () -> {
                    try {
                        float val = Float.parseFloat(tf.getText().trim());
                        String err = ContentInspectorEngine.applyInstanceEdit(u, f, val);
                        if (err != null) UiHelper.toastWarn(err);
                        else UiHelper.toastOk("Updated instance " + f.id + " = " + val);
                    } catch (Throwable ignored) {
                        UiHelper.toastWarn("Enter a valid number.");
                    }
                }).size(78f, 34f).padLeft(4f);
                t.add(row).width(w - 24f).padBottom(3f).row();
            }
            Table aiRow = new Table();
            aiRow.add("AI Controller: ").left();
            for (String ai : new String[]{"flying", "ground", "builder", "miner"}) {
                aiRow.button(ai, () -> {
                    String err = ContentInspectorEngine.applyInstanceAi(u, ai);
                    if (err != null) UiHelper.toastWarn(err);
                    else UiHelper.toastOk("Set instance AI to " + ai);
                }).size(76f, 32f).pad(2f);
            }
            t.add(aiRow).left().padTop(6f).row();
        }).width(w).growY();
        d.show();
    }
}
