package hackustry.ui;

import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import hackustry.game.*;
import mindustry.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;

/** Battle Simulator UI accessible from the Hackustry Hub (Part 17). */
public class BattleSimulatorDialog extends BaseDialog {
    private BattleSimulatorEngine.SimScenario draft;

    public BattleSimulatorDialog() {
        super("Battle Simulator (Isolated Arena)");
        addCloseButton();
        draft = BattleSimulatorEngine.presets().first().copy();
        shown(this::rebuild);
    }

    private void rebuild() {
        cont.clear();
        float width = UiHelper.wideDialogWidth();
        Table body = new Table();
        body.defaults().left().padBottom(6f);

        body.add("[accent]Presets (3)[]").row();
        Table preRow = new Table();
        preRow.defaults().height(38f).pad(2f);
        for (BattleSimulatorEngine.SimScenario p : BattleSimulatorEngine.presets()) {
            preRow.button(p.title, () -> {
                draft = p.copy();
                BattleSimulatorEngine.enterPreview(draft);
                rebuild();
            }).minWidth(Vars.mobile ? 180f : 240f).row();
        }
        body.add(preRow).row();

        body.add("[accent]Scenario Setup (Change 1 Variable & Rerun)[]").padTop(6f).row();
        body.add("Phase: [gold]" + BattleSimulatorEngine.phase() + "[] | Camera: [accent]"
            + BattleSimulatorEngine.cameraMode().label + "[] | Seed: " + draft.seed
            + " | Limit: " + Math.round(draft.timeLimitSec) + "s").row();

        Table editRow = new Table();
        editRow.defaults().height(34f).pad(2f);
        editRow.button("Team A +1", () -> { if (!draft.unitsA.isEmpty()) draft.unitsA.first().count++; rebuild(); });
        editRow.button("Team A -1", () -> { if (!draft.unitsA.isEmpty()) draft.unitsA.first().count = Math.max(1, draft.unitsA.first().count - 1); rebuild(); });
        editRow.button("Team B +1", () -> { if (!draft.unitsB.isEmpty()) draft.unitsB.first().count++; rebuild(); });
        editRow.button("Seed +1", () -> { draft.seed++; rebuild(); });
        editRow.button("Cycle Camera", Icon.eye, () -> {
            var vals = BattleSimulatorEngine.CameraMode.values();
            BattleSimulatorEngine.setCameraMode(vals[(BattleSimulatorEngine.cameraMode().ordinal() + 1) % vals.length]);
            rebuild();
        });
        body.add(editRow).row();

        Table acts = new Table();
        acts.defaults().height(40f).pad(3f);
        acts.button("Preview", Icon.zoom, () -> {
            if (!BattleSimulatorEngine.enterPreview(draft)) UiHelper.toastWarn(BattleSimulatorEngine.lastError());
            rebuild();
        });
        acts.button("Countdown (3s)", Icon.play, () -> {
            if (!BattleSimulatorEngine.startCountdown(draft, 3f)) UiHelper.toastWarn(BattleSimulatorEngine.lastError());
            rebuild();
        }).disabled(!Vars.state.isGame() || Vars.net.active());
        acts.button("Abort", Icon.cancel, () -> {
            BattleSimulatorEngine.abortCountdown();
            rebuild();
        });
        acts.button("Pause/Resume", Icon.pause, () -> {
            BattleSimulatorEngine.setPaused(BattleSimulatorEngine.phase() == BattleSimulatorEngine.SimPhase.RUNNING);
            rebuild();
        });
        acts.button("Slow 0.25x", () -> TimeControlEngine.setSpeed(0.25f)).disabled(Vars.net.active());
        acts.button("Retry", Icon.refresh, () -> {
            BattleSimulatorEngine.retry();
            rebuild();
        });
        acts.button("Export JSON", Icon.export, () -> {
            String json = BattleSimulatorEngine.exportScenarioJson(draft);
            BaseDialog out = new BaseDialog("Scenario Export (with Mod Versions)");
            out.addCloseButton();
            out.cont.pane(p -> p.add(json).wrap().width(UiHelper.dialogWidth() - 40f).left()).width(UiHelper.dialogWidth()).growY();
            out.show();
        });
        acts.button("Exit to World", Icon.exit, () -> {
            boolean restored = BattleSimulatorEngine.exitToSourceWorld();
            UiHelper.toastInfo(restored ? "Returned to exact source world snapshot." : "Simulator closed.");
            rebuild();
        });
        body.add(acts).left().row();

        // Latest & Previous results comparison!
        BattleSimulatorEngine.SimResult cur = BattleSimulatorEngine.latestResult();
        BattleSimulatorEngine.SimResult prev = BattleSimulatorEngine.previousResult();
        if (cur != null) {
            body.add("[accent]Latest Result (True Events vs Approx Stats)[]").padTop(8f).row();
            body.add("Winner: [lime]" + cur.winner + "[] | Time: " + Strings.fixed(cur.durationSec, 1) + "s"
                + " | True Casualties A/B: " + cur.casualtiesA + "/" + cur.casualtiesB
                + " | First Breach: " + (cur.timeToFirstBreachSec < 0f ? "None" : Strings.fixed(cur.timeToFirstBreachSec, 1) + "s")
                + "\n[lightgray]Approx Hull Dmg A/B: " + Math.round(cur.hullDamageDealtA) + "/" + Math.round(cur.hullDamageDealtB)
                + " | Shield Absorbed A/B: " + Math.round(cur.absorbedByShieldA) + "/" + Math.round(cur.absorbedByShieldB)
                + " | Healing A/B: " + Math.round(cur.healingDoneA) + "/" + Math.round(cur.healingDoneB)
                + " | Shield Uptime A/B: " + Strings.fixed(cur.shieldUptimeSecA, 1) + "s/" + Strings.fixed(cur.shieldUptimeSecB, 1) + "s[]")
                .wrap().width(width - 28f).row();
        }
        if (prev != null && cur != null) {
            body.add("[gold]Comparison vs Previous Run[]").padTop(6f).row();
            body.add(BattleSimulatorEngine.compareResults(prev, cur)).wrap().width(width - 28f).row();
        } else {
            body.add("[gray]" + BattleSimulatorEngine.RERUN_ACCURACY_NOTE + "[]").wrap().width(width - 28f).padTop(4f).row();
        }

        cont.pane(body).width(width).growY().row();
    }
}
