package hackustry.ui;

import arc.scene.ui.layout.*;
import arc.struct.*;
import hackustry.content.*;
import hackustry.game.*;
import mindustry.*;
import mindustry.gen.*;
import mindustry.ui.dialogs.*;

/** Beyond Singularity Endgame Moon Hub & Seeded Expedition UI (Part 21). */
public class BeyondSingularityDialog extends BaseDialog {
    private long draftSeed = 21001L;
    private final Seq<BeyondSingularityEngine.Modifier> pickedMods = new Seq<>();

    public BeyondSingularityDialog() {
        super("Beyond Singularity — Aetheris Shard");
        addCloseButton();
        buttons.button("Return to Hackusis Prime", Icon.planet, () -> {
            hide();
            if (Vars.ui.planet != null) Vars.ui.planet.show();
        }).size(220f, 52f);
        shown(this::rebuild);
    }

    private void rebuild() {
        cont.clear();
        float width = UiHelper.wideDialogWidth();
        Table body = new Table();
        body.defaults().left().padBottom(6f);

        boolean unlocked = BeyondSingularityEngine.isEndgameUnlocked();
        body.add(unlocked
            ? "[lime]AETHERIS SHARD UNLOCKED[] (3 linked sectors orbiting Hackusis Prime)"
            : "[gold]LOCKED — Capture Null Singularity on Hackusis Prime (or switch to Unrestricted).[]")
            .wrap().width(width - 28f).row();

        body.add("[accent]Moon Missions (3)[]").padTop(6f).row();
        for (BeyondSingularityEngine.MoonMissionDef m : BeyondSingularityEngine.missions()) {
            Table card = new Table(Tex.pane);
            card.margin(8f);
            card.left();
            card.add("[accent]" + m.title + "[]").left().row();
            card.add("[white]" + m.objective + "[]\n[scarlet]" + m.failureCondition + "[]\n[lime]" + m.recoveryPath + "[]")
                .wrap().width(width - 48f).fontScale(0.85f).left();
            body.add(card).width(width - 24f).row();
        }

        body.add("[accent]Mastery Reward: Gravity Anchor (2x2)[]").padTop(6f).row();
        body.add("Status: " + (BeyondSingularityEngine.isGravityAnchorMasteryUnlocked() ? "[lime]UNLOCKED[]" : "[gray]Complete expedition[]")
            + " | Cost: 60 Omega Alloy, 40 Voidite, 25 Null Ingot | Power: 180/s"
            + "\nEffect: Redirects moving gravitational hazards & deflects heavy incoming threats (r=280)."
            + "\nCounterplay: Halts when unpowered or destroyed; cannot move cores or full-HP bosses.")
            .wrap().width(width - 28f).fontScale(0.85f).row();

        body.add("[accent]Seeded Expedition (Seed: " + draftSeed + " | Endless: "
            + (BeyondSingularityEngine.isEndlessEnabled() ? "ON" : "OFF") + ")[]").padTop(8f).row();
        Table acts = new Table();
        acts.defaults().height(36f).pad(2f);
        acts.button("Seed +1", () -> { draftSeed++; rebuild(); });
        acts.button("Start Run", Icon.play, () -> {
            BeyondSingularityEngine.startSeededRun(draftSeed, pickedMods);
            UiHelper.toastOk("Started seeded Aetheris expedition (seed=" + draftSeed + ").");
            rebuild();
        }).disabled(!unlocked);
        acts.button("Retry", Icon.refresh, () -> { BeyondSingularityEngine.retryRun(); rebuild(); });
        acts.button("Endless: " + (BeyondSingularityEngine.isEndlessEnabled() ? "ON" : "OFF"), () -> {
            BeyondSingularityEngine.setEndlessEnabled(!BeyondSingularityEngine.isEndlessEnabled());
            rebuild();
        });
        body.add(acts).row();

        body.add("[gold]Comparison:[] " + BeyondSingularityEngine.compareLastTwoRuns())
            .wrap().width(width - 28f).fontScale(0.85f).row();

        body.add("[accent]Encounter Log (" + BeyondSingularityEngine.encounterLog().size + ")[]").padTop(6f).row();
        for (String line : BeyondSingularityEngine.encounterLog()) {
            body.add("[gray]• " + line + "[]").wrap().width(width - 28f).fontScale(0.8f).row();
        }

        cont.pane(body).width(width).growY().row();
    }
}
