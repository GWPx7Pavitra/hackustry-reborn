package hackustry.ui;

import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import hackustry.game.*;
import mindustry.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;

/** Discovery Journal, Artifact Equipment (2 Slots + Cooldowns), and Dynamic Events + Testing Panel (Parts 13-14). */
public class JournalDialog extends BaseDialog {
    private enum Tab { EXPEDITION, ARTIFACTS, EVENTS }

    private Tab tab = Tab.EXPEDITION;

    public JournalDialog() {
        super("Expedition & Artifacts");
        addCloseButton();
        buttons.button("Survey Pulse", Icon.zoom, () -> {
            if (!Vars.state.isGame() || Vars.player == null) return;
            Team tm = Vars.player.team() != null ? Vars.player.team() : Team.sharded;
            int pinged = ExpeditionEngine.triggerSurveyPulse(tm, Vars.player.tileX(), Vars.player.tileY());
            UiHelper.toastOk("Survey pulse complete: " + pinged + " new bearing(s) revealed.");
            rebuild();
        }).size(160f, 52f);
        shown(this::rebuild);
    }

    private void rebuild() {
        cont.clear();
        float width = UiHelper.wideDialogWidth();
        Team team = Vars.player != null ? Vars.player.team() : Team.sharded;

        Table tabs = new Table();
        tabs.defaults().height(38f).pad(2f);
        ButtonGroup<TextButton> group = new ButtonGroup<>();
        for (Tab t : Tab.values()) {
            String lbl = switch (t) {
                case EXPEDITION -> "Sites & Outposts";
                case ARTIFACTS -> "Artifacts (2 Slots)";
                case EVENTS -> "Dynamic Events";
            };
            TextButton b = tabs.button(lbl, Styles.togglet, () -> {
                tab = t;
                rebuild();
            }).group(group).minWidth(Vars.mobile ? 110f : 150f).get();
            if (t == tab) b.setChecked(true);
        }
        cont.add(tabs).width(width).padBottom(6f).row();

        Table body = new Table();
        body.defaults().left().padBottom(6f);

        switch (tab) {
            case EXPEDITION -> buildExpeditionTab(body, width, team);
            case ARTIFACTS -> buildArtifactsTab(body, width, team);
            case EVENTS -> buildEventsTab(body, width, team);
        }

        cont.pane(body).width(width).growY().row();
    }

    private void buildExpeditionTab(Table body, float width, Team team) {
        SectorMissionEngine.MissionView mv = Vars.state != null ? SectorMissionEngine.evaluate(Vars.state.rules, team, false) : null;
        if (mv != null) {
            Table mCard = new Table(Tex.pane);
            mCard.margin(8f);
            mCard.left();
            mCard.add("[accent]" + mv.def.title + "[] [gold](" + mv.def.victoryKind.label + ")[]").left().row();
            mCard.add("[white]Objective:[] " + mv.currentObjective
                + "\n[lime]Optional:[] " + mv.optionalStatus
                + (mv.missingItems != null ? "\n[gold]Missing:[] " + mv.missingItems : "")
                + "\n[gray]Recovery: " + mv.def.recoveryNote + "[]")
                .wrap().width(width - 48f).fontScale(0.85f).left().padTop(3f).row();
            if (SectorMissionEngine.choice().isEmpty() && !mv.completed && mv.def.sectorId > 0) {
                Table dec = new Table();
                dec.defaults().height(34f).pad(2f);
                dec.button(mv.def.choiceALabel, () -> {
                    var res = SectorMissionEngine.chooseOption(mv.def.sectorId, mv.def.choiceAId, team);
                    if (res.ok) UiHelper.toastOk(res.message); else UiHelper.toastWarn(res.message);
                    rebuild();
                }).disabled(Vars.net.client());
                dec.button(mv.def.choiceBLabel, () -> {
                    var res = SectorMissionEngine.chooseOption(mv.def.sectorId, mv.def.choiceBId, team);
                    if (res.ok) UiHelper.toastOk(res.message); else UiHelper.toastWarn(res.message);
                    rebuild();
                }).disabled(Vars.net.client());
                mCard.add(dec).left().padTop(4f);
            }
            body.add(mCard).width(width - 24f).padBottom(6f).row();
        }

        body.add("[accent]Seed: " + ExpeditionEngine.currentSeed()
            + " | Completion: " + Math.round(ExpeditionEngine.completionPercent()) + "%[]").row();
        body.add("[accent]Outpost Consequences (NW Citadel Final Fight)[]").row();
        body.add(ExpeditionEngine.describeConsequences())
            .wrap().width(width - 24f).padBottom(8f).row();

        body.add("[accent]Optional Expedition Sites (" + ExpeditionEngine.sites().size + ")[]").row();
        if (ExpeditionEngine.sites().isEmpty()) {
            body.add("[gray]No seeded sites registered on this map. Launch Hackusis Archipelago to explore.[]").row();
        } else {
            for (ExpeditionEngine.ExpeditionSite s : ExpeditionEngine.sites()) {
                Table card = new Table(Tex.pane);
                card.margin(8f);
                String loc = s.showsExactCoordinates()
                    ? "(" + s.x + ", " + s.y + ")"
                    : (s.state == ExpeditionEngine.DiscoveryState.BEARING_ONLY
                        ? ExpeditionEngine.cardinal(s.pulseBearingDeg) + " ~" + (Math.round(s.pulseDistTiles / 10f) * 10) + " tiles"
                        : "Unknown (use Survey Pulse)");
                Table info = new Table();
                info.left();
                info.add("[accent]" + s.type.title + "[] [" + stateColor(s.state) + "]" + s.state.id.toUpperCase() + "[] — " + loc).left().row();
                info.add("[lightgray]" + s.type.summary + (s.choice.isEmpty() ? "" : " | Result: " + s.choice) + "[]")
                    .wrap().width(Math.max(220f, width - 290f)).left();
                card.add(info).growX().left();

                Table acts = new Table();
                acts.defaults().height(36f).pad(2f);
                if (s.state != ExpeditionEngine.DiscoveryState.RESOLVED && s.showsExactCoordinates()) {
                    if (s.type == ExpeditionEngine.SiteType.CRASHED_SHIP) {
                        acts.button("Salvage", () -> runInteract(s.id, "salvage", team)).minWidth(90f);
                        acts.button("Escort", () -> runInteract(s.id, "escort", team)).minWidth(90f);
                    } else {
                        String lbl = s.type == ExpeditionEngine.SiteType.ABANDONED_REFINERY ? "Repair" : "Unseal";
                        acts.button(lbl, () -> runInteract(s.id, "", team)).minWidth(100f);
                    }
                }
                card.add(acts).right();
                body.add(card).width(width - 24f).row();
            }
        }

        body.add("[accent]Custom Waypoints (" + ExpeditionEngine.waypoints().size + ")[]").padTop(8f).row();
        body.button("Add Waypoint Here", Icon.add, () -> {
            if (Vars.player == null) return;
            Vars.ui.showTextInput("New Waypoint", "Name:", 32, "WP-" + (ExpeditionEngine.waypoints().size + 1), false, name -> {
                ExpeditionEngine.addWaypoint(name, Vars.player.tileX(), Vars.player.tileY());
                rebuild();
            });
        }).size(200f, 38f).disabled(!Vars.state.isGame()).row();
        for (ExpeditionEngine.Waypoint wp : ExpeditionEngine.waypoints()) {
            Table wr = new Table();
            wr.add(wp.name + " [gray](" + wp.x + ", " + wp.y + ")[]").padRight(10f);
            wr.button(Icon.trash, () -> {
                ExpeditionEngine.removeWaypoint(wp.name);
                rebuild();
            }).size(34f, 34f);
            body.add(wr).row();
        }
    }

    private void buildArtifactsTab(Table body, float width, Team team) {
        boolean unrestricted = PlayModePolicy.currentMode() == PlayModePolicy.Mode.UNRESTRICTED;
        body.add("[accent]Equipped Slots (Max 2 Active)[]"
            + (unrestricted ? "  [magenta](Unrestricted: all 7 unlocked for testing)[]" : ""))
            .wrap().width(width - 24f).row();

        Table slotRow = new Table();
        slotRow.defaults().pad(4f);
        for (int s = 0; s < ArtifactEngine.SLOT_COUNT; s++) {
            final int slotIdx = s;
            String eqId = ArtifactEngine.equippedSlot(s);
            ArtifactEngine.ArtifactDef def = ArtifactEngine.find(eqId);
            Table card = new Table(Tex.pane);
            card.margin(8f);
            card.left();
            if (def == null) {
                card.add("[gray]Slot " + (s + 1) + ": Empty[]").left();
            } else {
                if (def.icon() != null) card.image(def.icon()).size(28f).padRight(8f);
                Table info = new Table();
                info.left();
                info.add("[accent]Slot " + (s + 1) + ": " + def.title + "[]").left().row();
                Label cdLbl = info.add("").fontScale(0.8f).left().get();
                cdLbl.update(() -> {
                    float rem = ArtifactEngine.remainingCooldown(def.id);
                    cdLbl.setText(def.passive ? "[lime]Passive active[]"
                        : (rem > 0f ? "[gold]Cooldown: " + Strings.fixed(rem, 1) + "s[]" : "[lime]Ready[]"));
                });
                card.add(info).growX().left();
                if (!def.passive) {
                    card.button("Activate", Icon.play, () -> {
                        Unit caster = Vars.player != null ? Vars.player.unit() : null;
                        float tx = Vars.player != null ? Vars.player.x() : 0f;
                        float ty = Vars.player != null ? Vars.player.y() : 0f;
                        var res = ArtifactEngine.activate(def.id, team, caster, tx, ty, null);
                        if (res.ok) UiHelper.toastOk(res.message); else UiHelper.toastWarn(res.message);
                        rebuild();
                    }).size(110f, 36f).padRight(4f).disabled(!Vars.state.isGame() || Vars.net.client());
                }
                card.button(Icon.cancel, () -> {
                    ArtifactEngine.unequip(slotIdx);
                    rebuild();
                }).size(36f, 36f);
            }
            slotRow.add(card).width(Math.max(220f, (width - 40f) / (Vars.mobile ? 1 : 2))).row();
        }
        body.add(slotRow).row();

        body.add("[accent]Artifact Catalog (7)[]").padTop(8f).row();
        for (ArtifactEngine.ArtifactDef def : ArtifactEngine.catalog()) {
            boolean avail = ArtifactEngine.isUnlockedForEquip(def.id);
            boolean eq = ArtifactEngine.isEquipped(def.id);
            Table card = new Table(Tex.pane);
            card.margin(8f);
            if (def.icon() != null) card.image(def.icon()).size(32f).padRight(8f);
            Table info = new Table();
            info.left();
            info.add((eq ? "[lime][EQUIPPED][] " : (avail ? "[accent]" : "[gray]")) + def.title + "[]  [gray]Source: " + def.source + "[]").left().row();
            info.add("[white]" + def.effect + "[]\n[lightgray]Limit: " + def.limitation + " | Cost: " + def.costLabel() + " | CD: " + Math.round(def.cooldownSec) + "s[]")
                .wrap().width(Math.max(220f, width - 310f)).fontScale(0.85f).left();
            card.add(info).growX().left();
            Table acts = new Table();
            acts.defaults().height(34f).pad(2f);
            acts.button("Slot 1", () -> equipSlot(0, def.id)).minWidth(68f).disabled(!avail || Vars.net.client());
            acts.button("Slot 2", () -> equipSlot(1, def.id)).minWidth(68f).disabled(!avail || Vars.net.client());
            card.add(acts).right();
            body.add(card).width(width - 24f).row();
        }
    }

    private void buildEventsTab(Table body, float width, Team team) {
        DynamicEventEngine.ActiveEvent ev = DynamicEventEngine.activeEvent();
        Label schedLbl = body.add("").left().get();
        schedLbl.update(() -> schedLbl.setText(
            "Next event in: [accent]" + Math.round(DynamicEventEngine.nextEventInSec()) + "s[]"
            + " | Quiet: " + Math.round(DynamicEventEngine.quietRemainingSec()) + "s"
            + (DynamicEventEngine.isBossIntroWindow() ? " [gold](Suppressed: Boss Intro)[]" : "")
            + (DynamicEventEngine.lastOutcomeSummary().isEmpty() ? "" : " | Last: " + DynamicEventEngine.lastOutcomeSummary())
        ));
        body.row();

        if (ev != null) {
            Table card = new Table(Tex.pane);
            card.margin(10f);
            card.left();
            card.add("[gold]" + ev.def.title + " [" + ev.phase.id.toUpperCase() + "][] near (" + ev.tx + "," + ev.ty + ") — "
                + Math.round(Math.max(0f, ev.timerSec)) + "s left").left().row();
            card.add("[white]Decision:[] " + ev.def.decisionSummary
                + "\n[scarlet]Risk:[] " + ev.def.riskSummary
                + "\n[lime]Reward:[] " + ev.def.rewardSummary
                + "\n[gray]If ignored:[] " + ev.def.ignoredOutcome)
                .wrap().width(width - 56f).fontScale(0.85f).left().padTop(4f).row();

            Table acts = new Table();
            acts.defaults().height(38f).pad(3f);
            acts.button(ev.def.primaryActionLabel, Icon.ok, () -> resolveEv(ev.instanceId, true, team))
                .disabled(Vars.net.client());
            acts.button(ev.def.altActionLabel, Icon.warning, () -> resolveEv(ev.instanceId, false, team))
                .disabled(Vars.net.client());
            card.add(acts).left().padTop(6f);
            body.add(card).width(width - 24f).row();
        } else {
            body.add("[gray]No active dynamic event right now.[]").padBottom(6f).row();
        }

        if (PlayModePolicy.currentMode() == PlayModePolicy.Mode.UNRESTRICTED && !Vars.net.client()) {
            body.add("[magenta]Unrestricted Event Testing Panel[]").padTop(8f).row();
            Table testRow = new Table();
            testRow.defaults().height(36f).pad(2f);
            for (DynamicEventEngine.EventDef def : DynamicEventEngine.registeredTypes()) {
                testRow.button("Trigger " + def.title, Icon.play, () -> {
                    var res = DynamicEventEngine.forceTrigger(def.id, Time.millis(), team);
                    if (res.ok) UiHelper.toastOk(res.message); else UiHelper.toastWarn(res.message);
                    rebuild();
                }).minWidth(170f);
            }
            testRow.button("End Active", Icon.cancel, () -> {
                var res = DynamicEventEngine.forceEndActive("test-ended");
                if (res.ok) UiHelper.toastOk(res.message); else UiHelper.toastWarn(res.message);
                rebuild();
            }).minWidth(120f);
            body.add(testRow).left().row();
        }
    }

    private void equipSlot(int slotIdx, String id) {
        var res = ArtifactEngine.equip(slotIdx, id);
        if (res.ok) UiHelper.toastOk(res.message); else UiHelper.toastWarn(res.message);
        rebuild();
    }

    private void resolveEv(String instanceId, boolean primary, Team team) {
        var res = DynamicEventEngine.resolveDecision(instanceId, primary, "host", team);
        if (res.ok) UiHelper.toastOk(res.message); else UiHelper.toastWarn(res.message);
        rebuild();
    }

    private void runInteract(String siteId, String branch, Team team) {
        var res = ExpeditionEngine.interactSite(siteId, branch, team);
        if (res.ok) UiHelper.toastOk(res.message); else UiHelper.toastWarn(res.message);
        rebuild();
    }

    private static String stateColor(ExpeditionEngine.DiscoveryState st) {
        return switch (st) {
            case UNDISCOVERED -> "gray";
            case BEARING_ONLY -> "gold";
            case DISCOVERED -> "accent";
            case RESOLVED -> "lime";
        };
    }
}
