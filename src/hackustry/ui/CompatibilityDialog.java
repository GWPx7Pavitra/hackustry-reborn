package hackustry.ui;

import arc.scene.ui.layout.*;
import hackustry.game.*;
import mindustry.*;
import mindustry.gen.*;
import mindustry.ui.dialogs.*;

/** Co-op Permissions & Cross-Mod Compatibility Diagnostics Screen (Part 19). */
public class CompatibilityDialog extends BaseDialog {
    public CompatibilityDialog() {
        super("Co-op & Compatibility");
        addCloseButton();
        shown(this::rebuild);
    }

    private void rebuild() {
        cont.clear();
        float width = UiHelper.wideDialogWidth();
        Table body = new Table();
        body.defaults().left().padBottom(6f);

        var rep = NetworkSyncManager.buildCompatibilityReport(null, NetworkSyncManager.PROTOCOL_VERSION, null);
        body.add("[accent]Network Protocol: v" + rep.localProtocol + "[] | Role: [gold]"
            + NetworkSyncManager.defaultRoleFor(!Vars.net.client()).label + "[]").row();
        body.add("[gray]Private state (camera, HUD toggles, radial dock, favorites) stays local on every client.[]")
            .wrap().width(width - 28f).row();

        body.add("[accent]Installed Mods (" + rep.installedMods.size + ")[]").padTop(6f).row();
        for (String m : rep.installedMods) body.add("• " + m).row();

        body.add("[accent]Missing Requirements (" + rep.missingRequirements.size + ")[]").padTop(6f).row();
        if (rep.missingRequirements.isEmpty()) body.add("[lime]None[]").row();
        else for (String m : rep.missingRequirements) body.add("[scarlet]• " + m + "[]").wrap().width(width - 28f).row();

        body.add("[accent]Skipped Entries (" + rep.skippedEntries.size + ")[]").padTop(6f).row();
        if (rep.skippedEntries.isEmpty()) body.add("[lime]None[]").row();
        else for (String s : rep.skippedEntries) body.add("[gold]• " + s + "[]").wrap().width(width - 28f).row();

        body.add("[accent]Duplicate Display Names (" + rep.duplicateDisplayNames.size + ")[]").padTop(6f).row();
        if (rep.duplicateDisplayNames.isEmpty()) body.add("[lime]None detected[]").row();
        else {
            int max = Math.min(20, rep.duplicateDisplayNames.size);
            for (int i = 0; i < max; i++) {
                body.add("[gold]• " + rep.duplicateDisplayNames.get(i) + "[]").wrap().width(width - 28f).row();
            }
        }

        body.add("[accent]Recovery Instructions[]").padTop(6f).row();
        for (String r : rep.recoveryInstructions) body.add("• " + r).wrap().width(width - 28f).row();

        body.add("[accent]Host Permissions (Live Players)[]").padTop(8f).row();
        if (Vars.net.client()) {
            body.add("[gray]Only the host can change Builder/Observer permissions.[]").row();
        } else if (Groups.player != null && Groups.player.size() > 0) {
            for (Player p : Groups.player) {
                if (p == null) continue;
                String pid = p.uuid() != null ? p.uuid() : p.name;
                var cur = NetworkSyncManager.roleOf(pid, p == Vars.player);
                Table row = new Table();
                row.add(p.name + " [" + cur.label + "]").padRight(8f);
                if (p != Vars.player) {
                    row.button("Builder", () -> {
                        NetworkSyncManager.setPlayerRole(pid, NetworkSyncManager.Role.BUILDER, true);
                        rebuild();
                    }).size(90f, 34f).pad(2f);
                    row.button("Observer", () -> {
                        NetworkSyncManager.setPlayerRole(pid, NetworkSyncManager.Role.OBSERVER, true);
                        rebuild();
                    }).size(90f, 34f).pad(2f);
                }
                body.add(row).row();
            }
        } else {
            body.add("[gray]No remote players connected.[]").row();
        }

        cont.pane(body).width(width).growY().row();
    }
}
