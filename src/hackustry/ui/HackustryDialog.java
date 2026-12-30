package hackustry.ui;

import arc.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import hackustry.features.*;
import mindustry.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.dialogs.*;

/** Central Hackustry Reborn control hub dialog. */
public class HackustryDialog extends BaseDialog {
    private final BlocksDialog blocksDialog = new BlocksDialog();
    private final WorldOptionsDialog worldOptions = new WorldOptionsDialog();
    private final ContentDialog contentDialog = new ContentDialog();
    private final TransformDialog transformDialog = new TransformDialog();
    private final MoreDialog moreDialog;
    private Label statusLabel;

    public HackustryDialog() {
        super("Hackustry Reborn v2");
        this.moreDialog = new MoreDialog(this::rebuild);

        addCloseButton();
        buttons.button("More", Icon.add, moreDialog::show).size(160f, 56f);
        buttons.button("Console", Icon.terminal, () -> {
            hide();
            if (Vars.ui.consolefrag != null) Vars.ui.consolefrag.toggle();
        }).size(160f, 56f);

        shown(this::rebuild);
    }

    public void showBlocksExplorer() {
        blocksDialog.show();
    }

    private String statusText() {
        int active = FeatureRegistry.activeCount();
        return Vars.net.client()
            ? "[gold]Multiplayer Client[] — World & Transform disabled for safety"
            : "[accent]" + active + " active[]  |  11 special blocks  |  All toggles reversible";
    }

    private void rebuild() {
        cont.clear();
        float width = UiHelper.dialogWidth();

        // Status banner
        statusLabel = cont.add(statusText()).padBottom(8f).wrap().width(width).get();
        cont.row();

        // Primary menu buttons (2x2 on desktop, stacked cleanly on mobile)
        Table menuRow = new Table();
        int cols = Vars.mobile ? 1 : 2;
        float btnW = Math.max(180f, (width - 28f) / cols);
        menuRow.defaults().size(btnW, 50f).pad(3f);

        menuRow.button("Cheat Blocks (11)", Icon.defense, blocksDialog::show);
        if (cols == 1) menuRow.row();

        menuRow.button("World Options", Icon.settings, worldOptions::show)
            .disabled(b -> !Vars.state.isGame() || Vars.net.client());
        menuRow.row();

        menuRow.button("Content Inspector", Icon.book, contentDialog::show);
        if (cols == 1) menuRow.row();

        menuRow.button("Transform Unit", Icon.units, transformDialog::show)
            .disabled(b -> !Vars.state.isGame() || Vars.net.active());

        cont.add(menuRow).width(width).padBottom(10f).row();
        cont.image().color(Pal.accent).height(2f).width(width).padBottom(8f).row();

        // Reversible feature toggles
        cont.pane(p -> {
            p.defaults().left().growX().padBottom(6f);

            for (FeatureRegistry.Feature f : FeatureRegistry.all()) {
                if (f.desktopOnly && !Core.app.isDesktop()) continue;

                Table row = new Table();
                row.left();
                row.check("[white]" + f.title + "[]", FeatureRegistry.isEnabled(f.id), checked -> {
                    FeatureRegistry.setEnabled(f.id, checked);
                    if (statusLabel != null) statusLabel.setText(statusText());
                }).left().row();
                row.add("[gray]" + f.description + "[]")
                    .left().wrap().width(width - 68f).padLeft(36f).padTop(-2f);
                p.add(row).width(width - 24f).row();
            }
        }).width(width).growY().padBottom(4f).row();
    }
}
