package hackustry.ui;

import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import hackustry.game.*;
import mindustry.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.dialogs.*;

/** Discovery Journal, Survey Pulse, Waypoints, and Outpost Consequence Tracker (Part 13). */
public class JournalDialog extends BaseDialog {
    public JournalDialog() {
        super("Expedition Journal");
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

        cont.add("[accent]Seed: " + ExpeditionEngine.currentSeed()
            + " | Completion: " + Math.round(ExpeditionEngine.completionPercent()) + "%[]")
            .left().width(width).padBottom(6f).row();

        cont.add("[accent]Outpost Consequences (NW Citadel Final Fight)[]").left().width(width).row();
        cont.add(ExpeditionEngine.describeConsequences())
            .left().wrap().width(width).padBottom(10f).row();

        Table body = new Table();
        body.defaults().left().padBottom(6f);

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

        body.add("[accent]Artifacts Discovered (" + ExpeditionEngine.discoveredArtifacts().size + ")[]").padTop(8f).row();
        body.add(ExpeditionEngine.discoveredArtifacts().isEmpty()
            ? "[gray]None yet — power and unseal a Sealed Bunker![]"
            : "[gold]" + ExpeditionEngine.discoveredArtifacts().toString(", ") + "[]").row();

        body.add("[accent]Custom Waypoints (" + ExpeditionEngine.waypoints().size + ")[]").padTop(8f).row();
        Table addWp = new Table();
        addWp.button("Add Waypoint Here", Icon.add, () -> {
            if (Vars.player == null) return;
            Vars.ui.showTextInput("New Waypoint", "Name:", 32, "WP-" + (ExpeditionEngine.waypoints().size + 1), false, name -> {
                ExpeditionEngine.addWaypoint(name, Vars.player.tileX(), Vars.player.tileY());
                rebuild();
            });
        }).size(200f, 38f).disabled(!Vars.state.isGame());
        body.add(addWp).row();
        for (ExpeditionEngine.Waypoint wp : ExpeditionEngine.waypoints()) {
            Table wr = new Table();
            wr.add(wp.name + " [gray](" + wp.x + ", " + wp.y + ")[]").padRight(10f);
            wr.button(Icon.trash, () -> {
                ExpeditionEngine.removeWaypoint(wp.name);
                rebuild();
            }).size(34f, 34f);
            body.add(wr).row();
        }

        cont.pane(body).width(width).growY().row();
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
