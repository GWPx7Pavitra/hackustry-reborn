package hackustry.ui;

import arc.*;
import arc.files.*;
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
 * Named Cheat Studio profiles with versioned JSON export, import preview (missing mods & skipped entries),
 * one-click previous-profile restoration, and explicit scoped research unlock with backup.
 */
public class ProfilesDialog extends BaseDialog {
    private final Runnable onChanged;
    private Table body;

    public ProfilesDialog(Runnable onChanged) {
        super("Profiles & Safe Research");
        this.onChanged = onChanged;
        addCloseButton();
        shown(this::rebuild);
    }

    private void rebuild() {
        cont.clear();
        CheatStudioManager.ensureInitialized();
        float width = UiHelper.dialogWidth();

        body = new Table();
        cont.pane(body).width(width).growY();
        refreshBody(width - 28f);
    }

    private void refreshBody(float width) {
        if (body == null) return;
        body.clear();
        body.defaults().left().padBottom(6f);

        body.add("[accent]One-Click Previous Profile Restoration[]").left().row();
        body.button("Restore Previous Profile", Icon.undo, () -> {
            if (CheatStudioManager.restorePreviousProfile()) {
                UiHelper.toastOk("Restored previous profile snapshot.");
                if (onChanged != null) onChanged.run();
                refreshBody(width);
            } else {
                UiHelper.toastWarn("No previous profile snapshot available.");
            }
        }).size(Math.min(width, 280f), 44f).disabled(b -> !CheatStudioManager.hasPreviousProfile()).row();

        body.add("[accent]Save Current as Named Profile[]").left().padTop(6f).row();
        Table saveRow = new Table();
        TextField nameField = saveRow.field("", v -> {}).growX().get();
        nameField.setMessageText("Profile name (e.g. Testing, Speedrun)...");
        saveRow.button("Save", Icon.save, () -> {
            String nm = nameField.getText().trim();
            if (nm.isEmpty()) {
                UiHelper.toastWarn("Enter a profile name first.");
                return;
            }
            CheatStudioManager.saveNamedProfile(nm);
            UiHelper.toastOk("Saved profile '" + nm + "'.");
            nameField.setText("");
            refreshBody(width);
        }).size(110f, 40f).padLeft(6f);
        body.add(saveRow).width(width).row();

        body.add("[accent]Saved Profiles[]").left().padTop(6f).row();
        Seq<String> names = CheatStudioManager.listNamedProfiles();
        if (names.isEmpty()) {
            body.add("[gray]No saved named profiles yet.[]").row();
        } else {
            for (String n : names) {
                Table card = new Table(Tex.pane);
                card.margin(6f);
                card.add("[white]" + n + "[]").growX().left();
                card.button("Apply", Icon.play, () -> {
                    CheatStudioManager.ImportPreview res = CheatStudioManager.applyNamedProfile(n);
                    if (res.valid) {
                        UiHelper.toastOk("Applied '" + n + "' (" + res.appliedKeys.size + " applied, " + res.skippedEntries.size + " skipped).");
                        if (onChanged != null) onChanged.run();
                        refreshBody(width);
                    } else {
                        UiHelper.toastWarn(res.error);
                    }
                }).size(88f, 36f).padRight(3f);
                card.button("Copy", Icon.copy, () -> {
                    Core.app.setClipboardText(CheatStudioManager.getNamedProfileJson(n));
                    UiHelper.toastOk("Copied profile JSON for '" + n + "'.");
                }).size(76f, 36f).padRight(3f);
                card.button(Icon.trash, () -> {
                    CheatStudioManager.deleteNamedProfile(n);
                    refreshBody(width);
                }).size(36f, 36f);
                body.add(card).width(width).row();
            }
        }

        body.add("[accent]Export / Preview-Import Profile JSON (v3)[]").left().padTop(8f).row();
        body.add("[gray]Includes toggles, per-block visibility, keybindings, favorites & HUD settings. Never alters earned research.[]")
            .wrap().width(width).row();
        Table ioRow = new Table();
        ioRow.defaults().size(180f, 40f).pad(3f);
        ioRow.button("Copy Current JSON", Icon.copy, () -> {
            Core.app.setClipboardText(CheatStudioManager.exportProfileJson("Exported Profile"));
            UiHelper.toastOk("Copied v3 profile JSON to clipboard.");
        });
        ioRow.button("Preview Clipboard", Icon.paste, () -> showImportPreview(Core.app.getClipboardText()));
        body.add(ioRow).left().row();

        body.add("[scarlet]Explicit Scoped Research Unlock (Backed Up)[]").left().padTop(12f).row();
        body.add("[gray]Silent global unlocks were replaced with an explicit scope + JSON backup step.[]")
            .wrap().width(width).row();
        Table scopeRow = new Table();
        float usedW = 0f;
        for (CheatStudioManager.UnlockScope scope : CheatStudioManager.UnlockScope.values()) {
            float bw = 188f;
            if (usedW + bw > width && usedW > 0f) {
                scopeRow.row();
                usedW = 0f;
            }
            TextButton sb = scopeRow.button(scope.label, () -> confirmScopedUnlock(scope)).size(bw, 38f).pad(2f).get();
            sb.getLabel().setWrap(true);
            usedW += bw + 4f;
        }
        body.add(scopeRow).left().row();
    }

    private void showImportPreview(String raw) {
        CheatStudioManager.ImportPreview p = CheatStudioManager.previewImport(raw);
        BaseDialog d = new BaseDialog("Profile Import Preview");
        d.addCloseButton();
        float w = Math.min(UiHelper.dialogWidth(), 500f);
        if (!p.valid) {
            d.cont.add("[scarlet]Invalid profile:[] " + p.error).wrap().width(w).pad(12f);
            d.show();
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Profile: [accent]").append(p.profileName).append("[] (v").append(p.version).append(")\n");
        sb.append("Will apply: [lime]").append(p.appliedKeys.size).append("[] setting(s)\n");
        if (!p.missingMods.isEmpty()) {
            sb.append("[scarlet]Missing mods:[] ").append(p.missingMods.toString(", ")).append("\n");
        }
        if (p.researchRejected) {
            sb.append("[gold]Notice:[] Research/content unlocks inside this JSON were ignored (use Scoped Research Unlock separately).\n");
        }
        if (!p.skippedEntries.isEmpty()) {
            sb.append("[gold]Skipped entries (").append(p.skippedEntries.size).append("):[]\n");
            for (int i = 0; i < Math.min(12, p.skippedEntries.size); i++) {
                sb.append("  - ").append(p.skippedEntries.get(i)).append("\n");
            }
            if (p.skippedEntries.size > 12) sb.append("  ... +").append(p.skippedEntries.size - 12).append(" more\n");
        }
        d.cont.pane(t -> t.add(sb.toString()).left().wrap().width(w - 24f)).width(w).growY().row();
        d.buttons.button("Apply Import", Icon.ok, () -> {
            CheatStudioManager.applyImport(raw);
            UiHelper.toastOk("Imported '" + p.profileName + "' (" + p.appliedKeys.size + " applied, " + p.skippedEntries.size + " skipped).");
            d.hide();
            if (onChanged != null) onChanged.run();
            refreshBody(UiHelper.dialogWidth() - 28f);
        }).size(160f, 52f);
        d.show();
    }

    public static void confirmScopedUnlock(CheatStudioManager.UnlockScope scope) {
        Vars.ui.showConfirm(
            "Backup & Unlock: " + scope.label,
            "This permanently updates earned research ONLY for scope '" + scope.label
                + "'. A JSON backup of current unlock flags will be saved to saves/hackustry-backups/ first.",
            () -> {
                Fi dir = Vars.saveDirectory != null ? Vars.saveDirectory.child("hackustry-backups") : null;
                CheatStudioManager.ScopedUnlockResult res = CheatStudioManager.unlockWithBackup(scope, dir);
                if (res.ok) {
                    UiHelper.toastOk(res.message + (res.backupFile != null ? " Backup: " + res.backupFile.name() : ""));
                } else {
                    UiHelper.toastWarn(res.message);
                }
            }
        );
    }
}
