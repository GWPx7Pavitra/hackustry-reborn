package hackustry.ui;

import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import hackustry.content.*;
import hackustry.content.HackusatedBlocks.BlockEntry;
import hackustry.features.*;
import hackustry.game.*;
import hackustry.util.*;
import mindustry.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import mindustry.world.*;

import java.lang.reflect.*;

/** Explorable Cheat Blocks hub: inspect, toggle visibility, edit stats, or place blocks directly. */
public class BlocksDialog extends BaseDialog {
    private static final String[] FILTERS = {"All", "Core", "Defense", "Support", "Control", "Turret", "Logistics", "Production", "Factory", "Spawner"};

    private String filter = "All";
    private String search = "";
    private Table listTable;

    public BlocksDialog() {
        super("Cheat Blocks Explorer");
        addCloseButton();
        buttons.button("Show All", Icon.eye, () -> {
            if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.TOGGLE_CHEATS)) return;
            HackusatedBlocks.setAllBlocksEnabled(true);
            HackusatedBlocks.setMasterVisible(true);
            if (!FeatureRegistry.isEnabled("cheat-blocks")) {
                FeatureRegistry.setEnabled("cheat-blocks", true);
            }
            UiHelper.toastOk("All " + HackusatedBlocks.allEntries().size + " blocks shown in build menu.");
            rebuildList();
        }).size(150f, 54f).disabled(b -> !PlayModePolicy.isAllowed(PlayModePolicy.Action.TOGGLE_CHEATS));
        buttons.button("Hide All", Icon.lock, () -> {
            if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.TOGGLE_CHEATS)) return;
            HackusatedBlocks.setAllBlocksEnabled(false);
            UiHelper.toastInfo("All cheat blocks hidden from build menu.");
            rebuildList();
        }).size(150f, 54f).disabled(b -> !PlayModePolicy.isAllowed(PlayModePolicy.Action.TOGGLE_CHEATS));
        shown(this::rebuild);
    }

    private void rebuild() {
        cont.clear();
        float width = UiHelper.wideDialogWidth();

        Table top = new Table();
        top.image(Icon.zoom).padRight(6f).color(Pal.accent);
        TextField tf = top.field(search, val -> {
            search = val == null ? "" : val.trim().toLowerCase();
            rebuildList();
        }).growX().get();
        tf.setMessageText("Search cheat blocks...");
        cont.add(top).width(width).padBottom(6f).row();

        Table masterBar = new Table(Tex.pane);
        masterBar.margin(6f);
        masterBar.left();
        CheckBox masterCheck = new CheckBox("Build Menu Master Switch (Show Hackustry Blocks)");
        masterCheck.setChecked(HackusatedBlocks.isMasterVisible());
        masterCheck.setDisabled(!PlayModePolicy.isAllowed(PlayModePolicy.Action.TOGGLE_CHEATS));
        masterCheck.changed(() -> {
            if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.TOGGLE_CHEATS)) {
                rebuild();
                return;
            }
            boolean on = masterCheck.isChecked();
            FeatureRegistry.setEnabled("cheat-blocks", on);
            HackusatedBlocks.setMasterVisible(on);
            UiHelper.toastInfo("Build menu visibility: " + (on ? "ON" : "OFF"));
            rebuildList();
        });
        masterBar.add(masterCheck).left();
        cont.add(masterBar).width(width).padBottom(6f).row();

        Table tabs = new Table();
        tabs.defaults().height(36f).pad(2f);
        ButtonGroup<TextButton> group = new ButtonGroup<>();
        for (String f : FILTERS) {
            TextButton btn = tabs.button(f, Styles.togglet, () -> {
                filter = f;
                rebuildList();
            }).group(group).minWidth(Vars.mobile ? 76f : 86f).get();
            if (f.equals(filter)) btn.setChecked(true);
        }
        cont.pane(tabs).width(width).height(44f).padBottom(6f).row();

        listTable = new Table();
        cont.pane(listTable).width(width).growY().row();
        rebuildList();
    }

    private void rebuildList() {
        if (listTable == null) return;
        listTable.clear();
        float width = UiHelper.wideDialogWidth() - 32f;

        int shown = 0;
        for (BlockEntry entry : HackusatedBlocks.allEntries()) {
            if (!filter.equals("All") && !entry.categoryLabel.equals(filter)) continue;
            if (!search.isEmpty()
                && !entry.title.toLowerCase().contains(search)
                && !entry.tagline.toLowerCase().contains(search)
                && !entry.id.toLowerCase().contains(search)) {
                continue;
            }

            Table card = new Table(Tex.pane);
            card.margin(8f);

            card.image(entry.block.uiIcon).size(56f).padRight(10f);

            Table info = new Table();
            info.left();
            info.add("[accent]" + entry.title + "[]  [gray]" + entry.block.size + "x" + entry.block.size + "  |  " + entry.categoryLabel + "[]")
                .left().row();
            info.add("[lightgray]" + entry.tagline + "[]")
                .left().wrap().width(Math.max(180f, width - 380f)).padTop(2f);
            card.add(info).growX().left();

            Table actions = new Table();
            actions.right();
            actions.defaults().height(38f).pad(2f);

            CheckBox shownCheck = new CheckBox("Shown");
            shownCheck.setChecked(HackusatedBlocks.isBlockEnabled(entry.id));
            shownCheck.setDisabled(!PlayModePolicy.isAllowed(PlayModePolicy.Action.TOGGLE_CHEATS));
            shownCheck.changed(() -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.TOGGLE_CHEATS)) {
                    rebuildList();
                    return;
                }
                boolean on = shownCheck.isChecked();
                HackusatedBlocks.setBlockEnabled(entry.id, on);
                if (on && !HackusatedBlocks.isMasterVisible()) {
                    HackusatedBlocks.setMasterVisible(true);
                    FeatureRegistry.setEnabled("cheat-blocks", true);
                    UiHelper.toastOk(entry.title + " shown in build menu (master switch enabled).");
                } else {
                    UiHelper.toastInfo(entry.title + (on ? " shown in build menu." : " hidden."));
                }
            });
            actions.add(shownCheck).padRight(6f);

            actions.button(Icon.info, () -> Vars.ui.content.show(entry.block))
                .size(40f, 38f).tooltip("Block Info & Stats");

            actions.button(Icon.edit, () -> {
                if (PlayModePolicy.requireAllowed(PlayModePolicy.Action.CONTENT_EDIT)) openQuickStatEditor(entry);
            }).size(40f, 38f)
                .disabled(b -> !PlayModePolicy.isAllowed(PlayModePolicy.Action.CONTENT_EDIT))
                .tooltip("Edit Live Stats");

            TextButton placeBtn = actions.button("Place", Icon.hammer, () -> placeNearPlayer(entry))
                .size(118f, 38f)
                .disabled(b -> !PlayModePolicy.isAllowed(PlayModePolicy.Action.ARBITRARY_PLACEMENT) || !Vars.state.isGame() || Vars.net.active())
                .tooltip("Place near player (Unrestricted Offline, undoable)").get();
            placeBtn.getLabel().setWrap(false);

            card.add(actions).right();
            listTable.add(card).width(width).padBottom(6f).row();
            shown++;
        }

        if (shown == 0) {
            listTable.add("[lightgray]No matching cheat blocks.[]").pad(20f);
        }
    }

    private void placeNearPlayer(BlockEntry entry) {
        if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.ARBITRARY_PLACEMENT)) return;
        if (!Vars.state.isGame() || Vars.net.active() || Vars.player == null) {
            UiHelper.toastWarn("Instant placement is offline-only.");
            return;
        }
        Block block = entry.block;
        Team team = Vars.player.team() != null ? Vars.player.team() : Team.sharded;
        int tx = Vars.player.tileX();
        int ty = Vars.player.tileY() + Math.max(2, block.size);

        WorldEditEngine.OpResult res = WorldEditEngine.placeBlockUndoable(block, team, tx, ty, 0, true);
        if (res.ok) UiHelper.toastOk(res.message);
        else UiHelper.toastWarn(res.message);
    }

    private void openQuickStatEditor(BlockEntry entry) {
        if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CONTENT_EDIT)) return;
        BaseDialog d = new BaseDialog("Stats: " + entry.title);
        d.addCloseButton();
        float width = UiHelper.dialogWidth();
        d.cont.add("[gold]Scope: Shared Block Type (" + entry.block.name + ")[] — footprint fields locked in live worlds.")
            .wrap().width(width).padBottom(6f).row();
        Table t = new Table();
        var fields = ReflectionStats.editableFields(entry.block, true);
        rebuildStatFields(entry.block, fields, t);
        d.cont.pane(t).width(width).growY().row();
        d.show();
    }

    private void rebuildStatFields(Block block, arc.struct.Seq<Field> fields, Table table) {
        table.clear();
        table.defaults().pad(2f).left();
        for (Field f : fields) {
            boolean mod = ReflectionStats.isModified(block, f);
            String val = ReflectionStats.readValue(block, f);
            Table row = new Table();
            row.add((mod ? "[accent]*[] " : "") + f.getName() + " [gray](" + ReflectionStats.typeLabel(f) + ")[]")
                .left().growX().padRight(8f);
            row.add("[lightgray]" + (val.length() > 24 ? val.substring(0, 24) + "..." : val) + "[]").right().padRight(8f);
            row.button("Edit", Icon.edit, () ->
                Vars.ui.showTextInput(
                    "Edit " + f.getName(),
                    "Type: " + ReflectionStats.typeLabel(f),
                    128,
                    ReflectionStats.readValue(block, f),
                    false,
                    input -> {
                        String err = ReflectionStats.writeValue(block, f, input);
                        if (err != null) {
                            Vars.ui.showErrorMessage(err);
                        } else {
                            rebuildStatFields(block, fields, table);
                        }
                    }
                )
            ).size(88f, 36f);
            if (mod) {
                row.button("Reset", Icon.refresh, () -> {
                    ReflectionStats.resetField(block, f);
                    rebuildStatFields(block, fields, table);
                }).size(88f, 36f).padLeft(4f);
            }
            table.add(row).growX().row();
        }
    }
}
