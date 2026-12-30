package hackustry.ui;

import arc.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import hackustry.content.*;
import hackustry.features.*;
import hackustry.game.*;
import mindustry.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.dialogs.*;

/** Central Hackustry Reborn control hub dialog. */
public class HackustryDialog extends BaseDialog {
    private final BlocksDialog blocksDialog = new BlocksDialog();
    private final CampaignGuideDialog campaignGuide = new CampaignGuideDialog();
    private final ToolboxDialog toolboxDialog = new ToolboxDialog();
    private final WorldOptionsDialog worldOptions = new WorldOptionsDialog();
    private final ContentDialog contentDialog = new ContentDialog();
    private final TransformDialog transformDialog = new TransformDialog();
    private final CommandPaletteDialog paletteDialog = new CommandPaletteDialog();
    private final JournalDialog journalDialog = new JournalDialog();
    private final BattleSimulatorDialog simDialog = new BattleSimulatorDialog();
    private final BeyondSingularityDialog bsDialog = new BeyondSingularityDialog();
    private final PlayModeDialog playModeDialog;
    private final ProfilesDialog profilesDialog;
    private final MoreDialog moreDialog;
    private Label statusLabel;

    public HackustryDialog() {
        super("Hackustry Reborn v6.0.0-rc1");
        this.playModeDialog = new PlayModeDialog(this::rebuild);
        this.profilesDialog = new ProfilesDialog(this::rebuild);
        this.moreDialog = new MoreDialog(this::rebuild);

        addCloseButton();
        buttons.button("Palette (F7)", Icon.zoom, paletteDialog::show).size(160f, 56f);
        buttons.button("More", Icon.add, moreDialog::show).size(140f, 56f);
        buttons.button("Console", Icon.terminal, () -> {
            hide();
            if (Vars.ui.consolefrag != null) Vars.ui.consolefrag.toggle();
        }).size(140f, 56f);

        shown(this::rebuild);
    }

    public void showBlocksExplorer() {
        blocksDialog.show();
    }

    public void showCampaignGuide() {
        campaignGuide.show();
    }

    public void showToolbox() {
        toolboxDialog.show();
    }

    public void showPlayMode() {
        playModeDialog.show();
    }

    public void showCommandPalette() {
        paletteDialog.show();
    }

    public void showProfiles() {
        profilesDialog.show();
    }

    public void showContentInspector() {
        contentDialog.show();
    }

    public void showWorldOptions() {
        worldOptions.show();
    }

    private String statusText() {
        int active = FeatureRegistry.activeCount();
        int totalBlocks = HackusatedBlocks.allEntries().size;
        return Vars.net.client()
            ? "[gold]Multiplayer Client[] — Shared actions host-only | Mode: " + PlayModePolicy.badgeText() + " | Local HUD prefs editable"
            : PlayModePolicy.badgeText() + "  [lightgray]" + PlayModePolicy.summaryString() + "[]  |  " + totalBlocks + " blocks  |  13 ships/bosses  (" + active + " cheat toggles)";
    }

    private void rebuild() {
        cont.clear();
        float width = UiHelper.dialogWidth();

        statusLabel = cont.add(statusText()).padBottom(8f).wrap().width(width).get();
        cont.row();

        Table menuRow = new Table();
        int cols = Vars.mobile ? 1 : 2;
        float btnW = Math.max(180f, (width - 28f) / cols);
        menuRow.defaults().size(btnW, 46f).pad(3f);

        menuRow.button("Hackusis Prime", Icon.planet, () -> {
            hide();
            if (Vars.ui.planet != null) Vars.ui.planet.show();
        });
        if (cols == 1) menuRow.row();

        menuRow.button("Campaign Guide", Icon.warning, campaignGuide::show);
        menuRow.row();

        menuRow.button("Expedition Journal", Icon.map, journalDialog::show);
        if (cols == 1) menuRow.row();

        menuRow.button("Cheat Blocks (" + HackusatedBlocks.allEntries().size + ")", Icon.defense, blocksDialog::show);
        menuRow.row();

        menuRow.button("Toolbox & Codes", Icon.terminal, toolboxDialog::show);
        if (cols == 1) menuRow.row();

        menuRow.button("World Options", Icon.settings, worldOptions::show)
            .disabled(b -> !Vars.state.isGame() || Vars.net.client());
        menuRow.row();

        menuRow.button("Content Inspector", Icon.book, contentDialog::show);
        if (cols == 1) menuRow.row();

        menuRow.button("Command Palette (F7)", Icon.zoom, paletteDialog::show);
        menuRow.row();

        menuRow.button("Profiles & Research", Icon.save, profilesDialog::show);
        if (cols == 1) menuRow.row();

        menuRow.button("Play Mode: " + PlayModePolicy.currentMode().title, Icon.admin, playModeDialog::show);
        menuRow.row();

        menuRow.button("Battle Simulator", Icon.units, simDialog::show)
            .disabled(b -> Vars.net.active());
        if (cols == 1) menuRow.row();

        menuRow.button("Transform Unit", Icon.move, transformDialog::show)
            .disabled(b -> !PlayModePolicy.isAllowed(PlayModePolicy.Action.TRANSFORM_UNIT) || !Vars.state.isGame() || Vars.net.active());
        if (cols == 1) menuRow.row();

        menuRow.button("Beyond Singularity", Icon.star, bsDialog::show)
            .colspan(cols).width(cols == 1 ? btnW : btnW * 2f + 6f);

        cont.add(menuRow).width(width).padBottom(10f).row();
        cont.image().color(Pal.accent).height(2f).width(width).padBottom(8f).row();

        // Separated policy, cheat toggles, and interface/accessibility preferences
        cont.pane(p -> {
            p.defaults().left().growX().padBottom(6f);

            for (FeatureRegistry.Category cat : FeatureRegistry.Category.values()) {
                p.add("[accent]" + cat.title + "[]").left().padTop(4f).padBottom(2f).row();
                p.image().color(Pal.accent).height(1f).width(width - 28f).padBottom(4f).row();
                for (FeatureRegistry.Feature f : FeatureRegistry.byCategory(cat)) {
                    if (f.desktopOnly && !Core.app.isDesktop()) continue;

                    Table row = new Table();
                    row.left();
                    boolean lockedCheat = cat == FeatureRegistry.Category.CHEAT
                        && !PlayModePolicy.isAllowed(PlayModePolicy.Action.TOGGLE_CHEATS);
                    row.check("[white]" + f.title + "[]", FeatureRegistry.isEnabled(f.id), checked -> {
                        if (cat == FeatureRegistry.Category.CHEAT && !PlayModePolicy.requireAllowed(PlayModePolicy.Action.TOGGLE_CHEATS)) {
                            rebuild();
                            return;
                        }
                        FeatureRegistry.setEnabled(f.id, checked);
                        if (statusLabel != null) statusLabel.setText(statusText());
                    }).disabled(lockedCheat).left().row();
                    row.add("[gray]" + f.description + "[]")
                        .left().wrap().width(width - 68f).padLeft(36f).padTop(-2f);
                    p.add(row).width(width - 24f).row();
                }
            }
        }).width(width).growY().padBottom(4f).row();
    }
}
