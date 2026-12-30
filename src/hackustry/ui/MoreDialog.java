package hackustry.ui;

import arc.*;
import arc.scene.ui.layout.*;
import hackustry.features.*;
import hackustry.util.*;
import mindustry.*;
import mindustry.core.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.dialogs.*;

/** Secondary tools dialog: import/export, reset all toggles, and mod metadata. */
public class MoreDialog extends BaseDialog {
    private final Runnable onStateChanged;
    private final SaveMigrationDialog saveMigrationDialog = new SaveMigrationDialog();

    public MoreDialog(Runnable onStateChanged) {
        super("More Options");
        this.onStateChanged = onStateChanged;
        addCloseButton();
        shown(this::rebuild);
    }

    private void rebuild() {
        cont.clear();
        float width = UiHelper.dialogWidth();

        cont.pane(p -> {
            p.defaults().size(Math.min(width - 40f, 340f), 52f).pad(4f);

            p.button("Import / Export Config", Icon.save, this::showImportExport).row();

            p.button("Profiles & Safe Research", Icon.star, CheatStudioManager.openProfilesAction).row();

            p.button("Save Migration & Backups", Icon.book, saveMigrationDialog::show).row();

            p.button("Disable All Cheats", Icon.cancel, () -> {
                int disabled = FeatureRegistry.disableAllCheats();
                UiHelper.toastOk("Disabled " + disabled + " cheat toggle(s). Progression policy & interface preferences preserved.");
                if (onStateChanged != null) onStateChanged.run();
                rebuild();
            }).row();

            p.button("Reset Edited Content Stats (" + ReflectionStats.modifiedCount() + ")", Icon.refresh, () -> {
                int count = ReflectionStats.resetAll();
                UiHelper.toastOk("Restored " + count + " edited content stat field(s).");
                rebuild();
            }).row();

            p.add().height(10f).row();
            p.add("[accent]Quick Access[]").center().row();
            p.check("Show floating HUD button", Core.settings.getBool(CheatStudioManager.KEY_HUD_BUTTON, Vars.mobile), on -> {
                Core.settings.put(CheatStudioManager.KEY_HUD_BUTTON, on);
                UiHelper.toastInfo("HUD button " + (on ? "enabled." : "hidden."));
            }).width(Math.min(width - 40f, 340f)).height(40f).row();
            p.check("Tap-to-open radial menu (vs hold)", CheatStudioManager.radialTapMode(), on -> {
                CheatStudioManager.setRadialTapMode(on);
                UiHelper.toastInfo("Radial menu: " + (on ? "Tap to toggle" : "Hold 0.35s to open"));
            }).width(Math.min(width - 40f, 340f)).height(40f).row();
            p.button("Radial Dock: " + CheatStudioManager.radialDock().label, Icon.move, () -> {
                CheatStudioManager.setRadialDock(
                    CheatStudioManager.radialDock() == CheatStudioManager.DockSide.LEFT
                        ? CheatStudioManager.DockSide.RIGHT
                        : CheatStudioManager.DockSide.LEFT
                );
                rebuild();
            }).width(Math.min(width - 40f, 340f)).height(40f).row();

            p.add().height(10f).row();
            Table info = new Table();
            info.defaults().pad(2f).center();
            info.add("[lightgray]Hackustry Reborn v1.0.0[]").row();
            info.add("[gray]Target: Mindustry v" + Version.buildString() + " (Java mod)[]").row();
            info.add("[gray]Shortcut: F8 opens menu (desktop) | Settings > Hackustry Reborn[]").row();
            info.add("[gray]Also accessible from the Pause Menu while in-game.[]").row();
            p.add(info).width(Math.min(width - 30f, 440f)).height(96f).row();
        }).width(width).growY();
    }

    private void showImportExport() {
        BaseDialog d = new BaseDialog("Import / Export Config");
        d.addCloseButton();

        final boolean[] includeContent = {false};
        float bw = 280f;

        d.cont.defaults().pad(4f);
        d.cont.check("Include content unlock states", false, val -> includeContent[0] = val).padBottom(8f).row();

        d.cont.defaults().size(bw, 48f).pad(3f);
        d.cont.button("Export to JSON File", Icon.upload, () -> ConfigIO.exportToFile(includeContent[0])).row();
        d.cont.button("Import from JSON File", Icon.download, () -> {
            ConfigIO.importFromFile(includeContent[0]);
            if (onStateChanged != null) onStateChanged.run();
        }).row();
        d.cont.button("Copy Config JSON", Icon.copy, () -> ConfigIO.exportToClipboard(includeContent[0])).row();
        d.cont.button("Paste & Import JSON", Icon.paste, () -> {
            ConfigIO.importFromClipboard(includeContent[0]);
            if (onStateChanged != null) onStateChanged.run();
        }).row();

        d.cont.add("[gray]Also imports classic Hackustry v4 JSON configs.[]").padTop(10f).row();
        d.show();
    }
}
