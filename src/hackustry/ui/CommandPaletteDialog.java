package hackustry.ui;

import arc.*;
import arc.input.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import hackustry.features.*;
import mindustry.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;

/**
 * Searchable keyboard- and touch-friendly Command Palette surfacing action names, aliases,
 * current values, permitted targets, source mod, unavailable reasons, 6 favorites,
 * recent actions, rebindable shortcuts (with duplicate detection), and bulk previews.
 */
public class CommandPaletteDialog extends BaseDialog {
    private String query = "";
    private Table listTable;
    private Table quickTable;
    private TextField searchField;

    public CommandPaletteDialog() {
        super("Command Palette");
        addCloseButton();
        buttons.button("Profiles", Icon.save, () -> CheatStudioManager.openProfilesAction.run()).size(140f, 52f);
        shown(this::rebuild);
    }

    private void rebuild() {
        cont.clear();
        CheatStudioManager.ensureInitialized();
        float width = UiHelper.wideDialogWidth();

        Table top = new Table();
        top.image(Icon.zoom).padRight(6f).color(Pal.accent);
        searchField = top.field(query, val -> {
            query = val == null ? "" : val;
            refreshList();
        }).growX().get();
        searchField.setMessageText("Search actions, aliases, mods, or press Enter for top match...");
        top.button("Run Top", Icon.play, this::runTopMatch).size(116f, 40f).padLeft(6f);
        cont.add(top).width(width).padBottom(6f).row();

        if (Core.scene != null) {
            Core.scene.setKeyboardFocus(searchField);
        }

        quickTable = new Table();
        cont.add(quickTable).width(width).padBottom(6f).row();

        listTable = new Table();
        cont.pane(listTable).width(width).growY().row();

        refreshQuick();
        refreshList();
    }

    private void runTopMatch() {
        Seq<CheatStudioManager.StudioAction> matches = CheatStudioManager.search(query);
        for (CheatStudioManager.StudioAction a : matches) {
            if (CheatStudioManager.isAvailable(a)) {
                triggerAction(a);
                return;
            }
        }
        UiHelper.toastWarn("No available matching action.");
    }

    private void refreshQuick() {
        if (quickTable == null) return;
        quickTable.clear();
        float width = UiHelper.wideDialogWidth();

        quickTable.add("[accent]Favorites (6)[]").left().padBottom(2f).row();
        Table favRow = new Table();
        float maxRowW = width - 16f;
        float usedW = 0f;
        float btnW = Vars.mobile ? 150f : 180f;
        String[] favs = CheatStudioManager.favoriteIds();
        for (int i = 0; i < favs.length; i++) {
            final int slot = i;
            CheatStudioManager.StudioAction a = favs[i] != null ? CheatStudioManager.findAction(favs[i]) : null;
            if (usedW + btnW > maxRowW && usedW > 0f) {
                favRow.row();
                usedW = 0f;
            }
            String lbl = a != null ? (i + 1) + ". " + a.name : (i + 1) + ". (empty)";
            TextButton btn = favRow.button(lbl, () -> {
                if (a != null) triggerAction(a);
                else UiHelper.toastInfo("Pin an action below to fill slot " + (slot + 1) + ".");
            }).size(btnW, 38f).pad(2f).get();
            btn.getLabel().setWrap(true);
            btn.setDisabled(a == null || !CheatStudioManager.isAvailable(a));
            usedW += btnW + 4f;
        }
        quickTable.add(favRow).left().padBottom(4f).row();

        Seq<CheatStudioManager.StudioAction> recents = CheatStudioManager.recentActions();
        if (!recents.isEmpty()) {
            quickTable.add("[gray]Recent:[]").left().padBottom(2f).row();
            Table recRow = new Table();
            float recUsed = 0f;
            int shown = Math.min(4, recents.size);
            for (int i = 0; i < shown; i++) {
                final CheatStudioManager.StudioAction a = recents.get(i);
                float rw = 160f;
                if (recUsed + rw > maxRowW && recUsed > 0f) {
                    recRow.row();
                    recUsed = 0f;
                }
                TextButton rb = recRow.button(a.name, Styles.cleart, () -> triggerAction(a)).size(rw, 32f).pad(2f).get();
                rb.getLabel().setWrap(true);
                recUsed += rw + 4f;
            }
            quickTable.add(recRow).left().row();
        }
    }

    private void refreshList() {
        if (listTable == null) return;
        listTable.clear();
        float width = UiHelper.wideDialogWidth() - 28f;

        Seq<CheatStudioManager.StudioAction> matches = CheatStudioManager.search(query);
        for (CheatStudioManager.StudioAction a : matches) {
            String reason = CheatStudioManager.unavailableReason(a);
            boolean avail = reason == null;
            String val = a.currentValue != null ? a.currentValue.get() : "";
            String bind = CheatStudioManager.boundKeyName(a.id);

            Table card = new Table(Tex.pane);
            card.margin(7f);
            card.left();

            Table info = new Table();
            info.left();
            String header = (avail ? "[white]" : "[gray]") + a.name + "[]  [accent]" + val + "[]"
                + (bind != null ? "  [gold][" + bind + "][]" : "");
            info.add(header).left().wrap().width(Math.max(160f, width - 250f)).row();
            String meta = "mod: " + a.sourceMod + " | targets: " + a.permittedTargets
                + (a.aliases.length > 0 ? " | aliases: " + String.join(", ", a.aliases) : "");
            info.add("[gray]" + meta + "[]").left().wrap().width(Math.max(160f, width - 250f)).fontScale(0.8f).row();
            if (!avail) {
                info.add("[scarlet]Unavailable: " + reason + "[]").left().wrap().width(Math.max(160f, width - 250f)).fontScale(0.8f).row();
            }
            card.add(info).growX().left();

            Table btns = new Table();
            btns.right();
            btns.defaults().height(36f).pad(2f);
            btns.button(Icon.star, () -> {
                CheatStudioManager.pinToNextFavorite(a.id);
                UiHelper.toastOk("Pinned " + a.name + " to favorites.");
                refreshQuick();
            }).size(36f).tooltip("Pin to Favorites");
            btns.button("Key", () -> openRebindDialog(a)).size(52f, 36f).tooltip("Bind Shortcut");
            btns.button("Run", () -> triggerAction(a)).size(68f, 36f).disabled(!avail);
            card.add(btns).right();

            listTable.add(card).width(width).padBottom(4f).row();
        }
        if (matches.isEmpty()) {
            listTable.add("[lightgray]No matching actions.[]").pad(16f);
        }
    }

    private void triggerAction(CheatStudioManager.StudioAction a) {
        if (!CheatStudioManager.isAvailable(a)) {
            UiHelper.toastWarn(CheatStudioManager.unavailableReason(a));
            return;
        }
        if (a.isBulk && a.bulkPreview != null) {
            CheatStudioManager.BulkPreview bp = a.bulkPreview.get();
            Vars.ui.showConfirm(
                "Confirm Bulk Action",
                bp.summary(),
                () -> {
                    if (CheatStudioManager.execute(a.id)) {
                        UiHelper.toastOk("Executed " + a.name);
                        refreshQuick();
                        refreshList();
                    }
                }
            );
            return;
        }
        if (CheatStudioManager.execute(a.id)) {
            UiHelper.toastOk("Executed " + a.name);
            refreshQuick();
            refreshList();
        }
    }

    private void openRebindDialog(CheatStudioManager.StudioAction a) {
        BaseDialog d = new BaseDialog("Bind Key: " + a.name);
        d.addCloseButton();
        float w = Math.min(UiHelper.dialogWidth(), 460f);
        d.cont.add("Current: [accent]" + (CheatStudioManager.boundKeyName(a.id) != null ? CheatStudioManager.boundKeyName(a.id) : "None") + "[]").padBottom(8f).row();
        TextField tf = d.cont.field("", v -> {}).width(220f).get();
        tf.setMessageText("e.g. f6, f9, g, k (empty=clear)");
        d.cont.row();
        d.cont.button("Save Binding", Icon.ok, () -> {
            String raw = tf.getText().trim();
            if (raw.isEmpty()) {
                CheatStudioManager.rebind(a.id, null);
                UiHelper.toastInfo("Cleared shortcut for " + a.name);
                d.hide();
                refreshList();
                return;
            }
            try {
                KeyCode kc = KeyCode.valueOf(raw);
                CheatStudioManager.BindResult res = CheatStudioManager.rebind(a.id, kc);
                if (res.ok) {
                    UiHelper.toastOk(res.message);
                    d.hide();
                    refreshList();
                } else {
                    UiHelper.toastWarn(res.message);
                }
            } catch (Throwable ignored) {
                UiHelper.toastWarn("Unknown KeyCode: '" + raw + "' (try f6, f9, g, h, j)");
            }
        }).size(180f, 42f).padTop(8f).row();
        d.cont.add("[gray]Duplicate shortcuts are rejected automatically to prevent silent conflicts.[]")
            .wrap().width(w - 20f).padTop(6f);
        d.show();
    }
}
