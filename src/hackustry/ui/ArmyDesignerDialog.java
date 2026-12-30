package hackustry.ui;

import arc.*;
import arc.math.geom.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import hackustry.game.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;

/** Army Spawner & Wave Timeline designer dialog (keeps quick-spawn buttons untouched in UnitPortalBuild). */
public class ArmyDesignerDialog extends BaseDialog {
    private ArmySpawnerEngine.ArmyTemplate template = new ArmySpawnerEngine.ArmyTemplate();
    private String lastTag = "army-designer";
    private String modFilter = "All";
    private Table squadTable;
    private Label summaryLabel;

    public ArmyDesignerDialog(float originX, float originY, Team defaultFaction) {
        super("Army Spawner & Wave Designer");
        template.originX = originX;
        template.originY = originY;
        template.factionId = defaultFaction != null ? defaultFaction.id : Team.crux.id;
        template.squad.add(new ArmySpawnerEngine.SquadEntry(UnitTypes.dagger.name, 5));
        addCloseButton();
        buttons.button("Stop All Jobs", Icon.cancel, () -> {
            ArmySpawnerEngine.stopAllJobs();
            UiHelper.toastInfo("Stopped all timeline jobs.");
        }).size(160f, 52f);
        buttons.button("Cleanup Tag", Icon.trash, () -> {
            int n = ArmySpawnerEngine.cleanupTag(lastTag);
            UiHelper.toastOk("Removed " + n + " unit(s) tagged '" + lastTag + "'.");
        }).size(160f, 52f);
        shown(this::rebuild);
    }

    private void rebuild() {
        cont.clear();
        if (!PlayModePolicy.isAllowed(PlayModePolicy.Action.FREE_PORTALS)) {
            cont.add("[gold]Army Spawner is disabled in " + PlayModePolicy.currentMode().title + " mode (host/Unrestricted only).[]").pad(16f);
            return;
        }
        float w = UiHelper.wideDialogWidth();
        cont.pane(p -> {
            p.defaults().left().padBottom(6f);

            Table row1 = new Table();
            row1.add("Formation: ").padRight(4f);
            for (ArmySpawnerEngine.Formation f : ArmySpawnerEngine.Formation.values()) {
                TextButton b = row1.button(f.name(), Styles.togglet, () -> {
                    template.formation = f;
                    refreshPreview();
                }).height(34f).pad(2f).get();
                b.update(() -> b.setChecked(template.formation == f));
            }
            p.add(row1).width(w - 28f).row();

            Table row2 = new Table();
            row2.add("Qty Mode: ").padRight(4f);
            for (ArmySpawnerEngine.QuantityMode qm : ArmySpawnerEngine.QuantityMode.values()) {
                TextButton b = row2.button(qm.name(), Styles.togglet, () -> {
                    template.quantityMode = qm;
                    refreshPreview();
                }).height(34f).pad(2f).get();
                b.update(() -> b.setChecked(template.quantityMode == qm));
            }
            row2.add("   Order: ").padLeft(8f);
            for (ArmySpawnerEngine.Order ord : ArmySpawnerEngine.Order.values()) {
                TextButton b = row2.button(ord.name(), Styles.togglet, () -> template.order = ord).height(34f).pad(2f).get();
                b.update(() -> b.setChecked(template.order == ord));
            }
            p.add(row2).width(w - 28f).row();

            squadTable = new Table();
            p.add(squadTable).width(w - 28f).row();
            refreshSquad();

            summaryLabel = p.add("").wrap().width(w - 28f).left().get();
            p.row();

            Table actions = new Table();
            actions.defaults().height(42f).pad(3f);
            actions.button("Preview On Map", Icon.eye, this::refreshPreview).size(150f, 42f);
            actions.button("Spawn Now", Icon.play, () -> {
                ArmySpawnerEngine.SpawnResult res = ArmySpawnerEngine.spawnImmediate(
                    template, Seq.with(new Vec2(template.originX, template.originY)), lastTag);
                UiHelper.toastOk("Spawned " + res.actualSpawned + " (invalid=" + res.skippedInvalid + ", capped=" + res.capped + ")");
            }).size(140f, 42f);
            actions.button("Start Timeline (3x)", Icon.refresh, () -> {
                ArmySpawnerEngine.TimelineJob j = ArmySpawnerEngine.scheduleTimeline(
                    template, Seq.with(new Vec2(template.originX, template.originY)),
                    2f, 8f, 3, ArmySpawnerEngine.DEFAULT_LIVE_BUDGET, 1f, 1f,
                    ArmySpawnerEngine.DEFAULT_BATCH_PER_TICK, lastTag);
                if (j != null) UiHelper.toastOk("Started timeline job " + j.id);
            }).size(180f, 42f);
            actions.button("Save Template", Icon.save, () -> {
                ArmySpawnerEngine.saveNamedTemplate(template);
                UiHelper.toastOk("Saved template '" + template.name + "'.");
            }).size(150f, 42f);
            p.add(actions).left().row();
        }).width(w).growY();
        refreshPreview();
    }

    private void refreshSquad() {
        if (squadTable == null) return;
        squadTable.clear();
        squadTable.add("[accent]Squad Entries[]").left().row();
        for (int i = 0; i < template.squad.size; i++) {
            final int idx = i;
            ArmySpawnerEngine.SquadEntry e = template.squad.get(i);
            Table r = new Table();
            r.add(e.unitId + " x" + e.count).left().growX();
            r.button("+", () -> { e.count++; refreshSquad(); refreshPreview(); }).size(34f, 30f).pad(1f);
            r.button("-", () -> { if (e.count > 1) e.count--; refreshSquad(); refreshPreview(); }).size(34f, 30f).pad(1f);
            r.button("x", () -> { template.squad.remove(idx); refreshSquad(); refreshPreview(); }).size(34f, 30f).pad(1f);
            squadTable.add(r).growX().row();
        }
        Table modBar = new Table();
        for (String mod : ContentInspectorEngine.installedModIds()) {
            TextButton mb = modBar.button(mod, Styles.togglet, () -> modFilter = mod).height(30f).pad(1f).get();
            mb.update(() -> mb.setChecked(mod.equals(modFilter)));
        }
        squadTable.add(modBar).left().padTop(4f).row();
        squadTable.button("Add Unit...", Icon.add, this::pickUnitToAdd).size(150f, 34f).left().padTop(4f).row();
    }

    private void pickUnitToAdd() {
        BaseDialog d = new BaseDialog("Add Unit to Squad");
        d.addCloseButton();
        d.cont.pane(t -> {
            for (UnitType ut : Vars.content.units()) {
                if (ut == null || ut == UnitTypes.block || ut.internal) continue;
                if (!ContentInspectorEngine.matchesSearchAndMod(ut, "", modFilter)) continue;
                t.button(ut.localizedName + " (" + ContentInspectorEngine.sourceModId(ut) + ")", () -> {
                    template.squad.add(new ArmySpawnerEngine.SquadEntry(ut.name, 3));
                    d.hide();
                    refreshSquad();
                    refreshPreview();
                }).size(320f, 38f).pad(2f).row();
            }
        }).width(Math.min(UiHelper.dialogWidth(), 400f)).growY();
        d.show();
    }

    private void refreshPreview() {
        ArmySpawnerEngine.FormationPreview prev = ArmySpawnerEngine.buildPreview(
            template, Seq.with(new Vec2(template.originX, template.originY)));
        ArmySpawnerEngine.setActivePreview(prev);
        if (summaryLabel != null) {
            summaryLabel.setText("Preview: valid=[lime]" + prev.validCount + "[] | invalid=[scarlet]"
                + prev.invalidCount + "[] | requested=" + prev.requestedTotal
                + (prev.missingUnits.isEmpty() ? "" : " | [gold]missing: " + prev.missingUnits.toString(", ") + "[]"));
        }
    }
}
