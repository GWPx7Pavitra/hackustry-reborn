package hackustry.ui;

import arc.files.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import hackustry.content.*;
import hackustry.game.*;
import mindustry.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;

/** Mode selector & opt-in backed-up conversion dialog for Campaign, Assisted, Unrestricted, and Legacy worlds. */
public class PlayModeDialog extends BaseDialog {
    private final Runnable onChanged;

    public PlayModeDialog(Runnable onChanged) {
        super("Play Mode");
        this.onChanged = onChanged;
        addCloseButton();
        shown(this::rebuild);
    }

    private void rebuild() {
        cont.clear();
        float width = UiHelper.dialogWidth();
        PlayModePolicy.Mode current = PlayModePolicy.currentMode();
        boolean host = PlayModePolicy.isHostAuthorized();
        boolean inWorld = Vars.state.isGame();

        cont.add("Current Mode: " + PlayModePolicy.badgeText() + "   [gray]" + PlayModePolicy.summaryString() + "[]")
            .wrap().width(width).padBottom(6f).row();
        if (!host) {
            cont.add("[gold]Multiplayer Client — only the host can change the world mode. Local HUD preferences remain editable.[]")
                .wrap().width(width).padBottom(8f).row();
        }
        cont.add("[gray]Changing mode affects only this world / Hackusis Prime and never touches unrelated planets, mods, or earned research.[]")
            .wrap().width(width).padBottom(8f).row();

        cont.pane(p -> {
            p.defaults().left().growX().padBottom(8f);
            for (PlayModePolicy.Mode mode : new PlayModePolicy.Mode[]{
                PlayModePolicy.Mode.CAMPAIGN,
                PlayModePolicy.Mode.ASSISTED,
                PlayModePolicy.Mode.UNRESTRICTED
            }) {
                Table card = new Table(Tex.pane);
                card.margin(10f);
                card.left();
                Table info = new Table();
                info.left();
                info.add(mode.colorTag + mode.title + "[]" + (current == mode ? "  [lime](Active)[]" : "")).left().row();
                info.add("[lightgray]" + mode.description + "[]").left().wrap().width(Math.max(180f, width - 220f)).padTop(3f);
                card.add(info).growX().left();

                String btnText = (current == PlayModePolicy.Mode.LEGACY && inWorld) ? "Back Up & Convert" : "Select";
                card.button(btnText, current == mode ? Icon.ok : Icon.play, () -> switchMode(mode))
                    .size(160f, 44f)
                    .disabled(b -> !host || current == mode);

                p.add(card).width(width - 24f).row();
            }

            if (current == PlayModePolicy.Mode.ASSISTED) {
                p.add("[gold]Enabled Assisted Benefits (saved in world summary)[]").left().padTop(6f).row();
                for (PlayModePolicy.Assist assist : PlayModePolicy.Assist.values()) {
                    Table row = new Table();
                    row.left();
                    row.check("[white]" + assist.title + "[]", PlayModePolicy.isAssistEnabled(assist), on -> {
                        PlayModePolicy.setAssistEnabled(assist, on, true);
                        if (onChanged != null) onChanged.run();
                    }).disabled(!host).left().row();
                    row.add("[gray]" + assist.description + "[]").left().wrap().width(width - 68f).padLeft(36f);
                    p.add(row).width(width - 24f).row();
                }
            }

            if (inWorld && current == PlayModePolicy.Mode.LEGACY) {
                p.add("[lightgray]Note: Existing pre-v6 buildings and inventory are preserved when converting. A backup copy is written to saves/hackustry-backups/.[]")
                    .wrap().width(width - 24f).padTop(4f).row();
            }
        }).width(width).growY();
    }

    private void switchMode(PlayModePolicy.Mode target) {
        if (!PlayModePolicy.isHostAuthorized()) {
            UiHelper.toastWarn("Only the host may change play mode.");
            return;
        }
        boolean isLegacyConvert = Vars.state.isGame() && PlayModePolicy.currentMode() == PlayModePolicy.Mode.LEGACY;
        if (isLegacyConvert) {
            Fi saveFile = activeSaveFile();
            Fi backupDir = Vars.saveDirectory != null ? Vars.saveDirectory.child("hackustry-backups") : null;
            Fi backup = PlayModePolicy.backupAndConvertActiveWorld(saveFile, backupDir, target);
            if (backup != null) {
                UiHelper.toastOk("Backed up to " + backup.name() + " and converted world to " + target.title + ".");
            } else {
                UiHelper.toastOk("Converted active world to " + target.title + " (buildings & inventory preserved).");
            }
        } else {
            PlayModePolicy.setWorldMode(target, true);
            UiHelper.toastOk("Switched mode to " + target.title + ".");
        }
        if (onChanged != null) onChanged.run();
        rebuild();
    }

    private Fi activeSaveFile() {
        try {
            if (Vars.state.rules != null && Vars.state.rules.sector != null && Vars.state.rules.sector.save != null) {
                return Vars.state.rules.sector.save.file;
            }
        } catch (Throwable ignored) {}
        return null;
    }
}
