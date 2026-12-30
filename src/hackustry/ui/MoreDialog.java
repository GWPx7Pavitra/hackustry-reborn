package hackustry.ui;

import arc.*;
import arc.scene.ui.layout.*;
import hackustry.features.*;
import hackustry.game.*;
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
    private final CompatibilityDialog compatDialog = new CompatibilityDialog();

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

            p.button("Co-op & Compatibility", Icon.planet, compatDialog::show).row();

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
            p.add("[accent]" + VisualAudioSettings.tr("hackustry.fx.header", "Visuals, Audio & Accessibility") + "[]").center().row();
            p.add(VisualAudioSettings.tr("hackustry.fx.quality", "Quality Preset") + ": " + VisualAudioSettings.quality().label).height(26f).row();
            Table qRow = new Table();
            qRow.defaults().height(34f).pad(2f);
            for (VisualAudioSettings.QualityPreset q : VisualAudioSettings.QualityPreset.values()) {
                qRow.button(q.label, () -> {
                    VisualAudioSettings.setQuality(q);
                    rebuild();
                }).minWidth(68f);
            }
            p.add(qRow).height(40f).row();
            p.check(VisualAudioSettings.tr("hackustry.fx.reducedMotion", "Reduced motion"), VisualAudioSettings.reducedMotion(),
                VisualAudioSettings::setReducedMotion).width(Math.min(width - 40f, 340f)).height(36f).row();
            p.check(VisualAudioSettings.tr("hackustry.fx.screenShake", "Screen shake"), VisualAudioSettings.screenShake(),
                VisualAudioSettings::setScreenShake).width(Math.min(width - 40f, 340f)).height(36f).row();
            p.check(VisualAudioSettings.tr("hackustry.fx.flashes", "Impact flashes"), VisualAudioSettings.flashes(),
                VisualAudioSettings::setFlashes).width(Math.min(width - 40f, 340f)).height(36f).row();
            p.check(VisualAudioSettings.tr("hackustry.ui.compact", "Compact touch layout"), VisualAudioSettings.compactLayout(),
                VisualAudioSettings::setCompactLayout).width(Math.min(width - 40f, 340f)).height(36f).row();
            p.add(VisualAudioSettings.tr("hackustry.fx.volume", "Effects Volume") + ": " + Math.round(VisualAudioSettings.effectsVolume() * 100f) + "%").height(24f).row();
            Table volRow = new Table();
            volRow.defaults().height(32f).pad(2f);
            for (float v : new float[]{0f, 0.25f, 0.5f, 0.75f, 1f}) {
                volRow.button(Math.round(v * 100f) + "%", () -> { VisualAudioSettings.setEffectsVolume(v); rebuild(); }).minWidth(56f);
            }
            p.add(volRow).height(36f).row();
            p.add(VisualAudioSettings.tr("hackustry.ui.hudScale", "HUD Scale") + ": " + Math.round(VisualAudioSettings.hudScale() * 100f) + "%").height(24f).row();
            Table scRow = new Table();
            scRow.defaults().height(32f).pad(2f);
            for (float s : new float[]{0.8f, 1.0f, 1.15f, 1.3f}) {
                scRow.button(Math.round(s * 100f) + "%", () -> { VisualAudioSettings.setHudScale(s); rebuild(); }).minWidth(64f);
            }
            p.add(scRow).height(36f).row();
            Table cueRow = new Table();
            cueRow.defaults().height(34f).pad(2f);
            cueRow.button(VisualAudioSettings.tr("hackustry.cue.discovery", "Discovery"), () ->
                VisualAudioSettings.emitCue(VisualAudioSettings.CueKind.DISCOVERY, "Preview")).minWidth(96f);
            cueRow.button(VisualAudioSettings.tr("hackustry.cue.blocked", "Blocked"), () ->
                VisualAudioSettings.emitCue(VisualAudioSettings.CueKind.BLOCKED_ACTION, "Preview")).minWidth(86f);
            cueRow.button(VisualAudioSettings.tr("hackustry.cue.shield", "Shield Break"), () ->
                VisualAudioSettings.emitCue(VisualAudioSettings.CueKind.SHIELD_BREAK, "Preview")).minWidth(104f);
            p.add(cueRow).height(40f).row();

            p.add().height(10f).row();
            Table info = new Table();
            info.defaults().pad(2f).center();
            info.add("[lightgray]Hackustry Reborn v6.0.0-rc1 (Beyond Singularity)[]").row();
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
