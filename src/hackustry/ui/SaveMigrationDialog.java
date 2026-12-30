package hackustry.ui;

import arc.files.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import hackustry.game.*;
import hackustry.io.*;
import mindustry.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.io.*;
import mindustry.ui.dialogs.*;

/**
 * Non-destructive inspector and migration dialog for legacy Hackustry v4.0.0 / v5.0.0 saves.
 * Always writes a separate backup copy and a separate migrated copy; never overwrites source files.
 */
public class SaveMigrationDialog extends BaseDialog {
    private Table listTable;
    private Label detailLabel;

    public SaveMigrationDialog() {
        super("Save Migration & Backups");
        addCloseButton();
        buttons.button("Refresh", Icon.refresh, this::rebuildList).size(150f, 52f);
        shown(this::rebuild);
    }

    private void rebuild() {
        cont.clear();
        float width = UiHelper.dialogWidth();

        cont.add("[accent]Non-destructive Migration[] — Original saves are NEVER replaced. "
            + "Backups go into [white]saves/hackustry-backups/[] and migrated copies are saved as [white]<name>-migrated.msav[].")
            .wrap().width(width).padBottom(6f).row();
        if (Vars.state.isGame()) {
            cont.add("[gold]Return to the main menu before running migration so your active session is not unloaded.[]")
                .wrap().width(width).padBottom(6f).row();
        }

        listTable = new Table();
        cont.pane(listTable).width(width).growY().padBottom(8f).row();
        detailLabel = cont.add("[gray]Select a save to inspect its Hackustry record format.[]")
            .wrap().width(width).left().get();
        cont.row();

        rebuildList();
    }

    private void rebuildList() {
        if (listTable == null) return;
        listTable.clear();
        if (Vars.saveDirectory == null || !Vars.saveDirectory.exists()) {
            listTable.add("[gray]No save directory found.[]").pad(12f);
            return;
        }

        Fi[] files = Vars.saveDirectory.list(f -> f.isFile() && f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".msav"));
        if (files == null || files.length == 0) {
            listTable.add("[gray]No .msav saves found.[]").pad(12f);
            return;
        }

        float width = UiHelper.dialogWidth() - 28f;
        for (Fi file : files) {
            HackustrySaveMigrator.Report report = HackustrySaveMigrator.inspect(file);
            String modeSummary = "Legacy";
            try {
                SaveMeta meta = SaveIO.getMeta(file);
                modeSummary = PlayModePolicy.describeSaveSummary(meta);
            } catch (Throwable ignored) {}
            Table card = new Table(Tex.pane);
            card.margin(8f);
            card.left();

            Table info = new Table();
            info.left();
            String badge = switch (report.status) {
                case V4_LEGACY, V5_LEGACY -> "[gold]" + report.status + "[]";
                case CURRENT_V1, NO_LEGACY_RECORDS -> "[lime]" + report.status + "[]";
                default -> "[scarlet]" + report.status + "[]";
            };
            info.add("[white]" + file.name() + "[]   " + badge + "   [accent]" + modeSummary + "[]").left().row();
            info.add("[gray]records=" + report.targetRecords
                + " (v4=" + report.v4Matches + ", v5=" + report.v5Matches + ", v1=" + report.v1Matches + ")"
                + (report.missingHeaderContent.isEmpty() && report.missingPayloadContent.isEmpty()
                    ? "" : " | missing content=" + (report.missingHeaderContent.size + report.missingPayloadContent.size))
                + "[]").left().wrap().width(Math.max(160f, width - 220f)).padTop(2f);
            card.add(info).growX().left();

            card.button("Inspect", Icon.zoom, () -> {
                if (detailLabel != null) detailLabel.setText(report.summary());
            }).size(96f, 40f).padRight(4f);

            card.button("Migrate Copy", Icon.save, () -> migrateCopy(file))
                .size(120f, 40f)
                .disabled(b -> Vars.state.isGame() || !report.canMigrate());

            listTable.add(card).width(width).padBottom(5f).row();
        }
    }

    private void migrateCopy(Fi source) {
        if (Vars.state.isGame()) {
            UiHelper.toastWarn("Exit to main menu before migrating a save.");
            return;
        }
        Fi backupDir = Vars.saveDirectory.child("hackustry-backups");
        Fi output = source.sibling(source.nameWithoutExtension() + "-migrated.msav");
        int dup = 1;
        while (output.exists()) {
            output = source.sibling(source.nameWithoutExtension() + "-migrated-" + (dup++) + ".msav");
        }
        try {
            HackustrySaveMigrator.MigrationResult result = HackustrySaveMigrator.migrate(source, output, backupDir);
            if (detailLabel != null) {
                detailLabel.setText("Migrated safely!\nSource (untouched): " + result.source.path()
                    + "\nBackup: " + result.backup.path()
                    + "\nMigrated copy: " + result.output.path() + "\n\n" + result.outputReport.summary());
            }
            UiHelper.toastOk("Created migrated copy: " + result.output.name());
            rebuildList();
        } catch (Throwable t) {
            if (detailLabel != null) {
                detailLabel.setText("[scarlet]Migration blocked:[] " + t.getMessage());
            }
            UiHelper.toastWarn("Migration failed; original save untouched.");
        }
    }
}
