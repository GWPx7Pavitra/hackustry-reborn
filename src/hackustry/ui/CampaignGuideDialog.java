package hackustry.ui;

import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import hackustry.content.*;
import hackustry.game.*;
import hackustry.world.*;
import mindustry.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;

/** Interactive guide to Hackusis Prime sectors, Mega-Bosses, custom ores, and liquid pools. */
public class CampaignGuideDialog extends BaseDialog {
    private enum Tab { SECTORS, BOSSES, RESOURCES }
    private Tab tab = Tab.SECTORS;
    private Table body;

    public CampaignGuideDialog() {
        super("Campaign & Boss Guide");
        addCloseButton();
        buttons.button("Open Planet Map", Icon.planet, () -> {
            hide();
            if (Vars.ui.planet != null) Vars.ui.planet.show();
        }).size(200f, 54f);
        shown(this::rebuild);
    }

    private void rebuild() {
        cont.clear();
        float width = UiHelper.wideDialogWidth();

        Table tabs = new Table();
        tabs.defaults().height(38f).pad(3f);
        ButtonGroup<TextButton> group = new ButtonGroup<>();
        for (Tab t : Tab.values()) {
            String lbl = switch (t) {
                case SECTORS -> "Sectors (5)";
                case BOSSES -> "Mega Bosses (3)";
                case RESOURCES -> "Ores & Pools (14)";
            };
            TextButton btn = tabs.button(lbl, Styles.togglet, () -> {
                tab = t;
                rebuildBody();
            }).group(group).minWidth(130f).get();
            if (t == tab) btn.setChecked(true);
        }
        cont.add(tabs).width(width).padBottom(6f).row();

        body = new Table();
        cont.pane(body).width(width).growY().row();
        rebuildBody();
    }

    private void rebuildBody() {
        if (body == null) return;
        body.clear();
        float width = UiHelper.wideDialogWidth() - 32f;

        switch (tab) {
            case SECTORS -> buildSectors(width);
            case BOSSES -> buildBosses(width);
            case RESOURCES -> buildResources(width);
        }
    }

    private void buildSectors(float width) {
        for (SectorMissionEngine.MissionDef def : SectorMissionEngine.definitions()) {
            SectorPreset sp = def.preset();
            int tier = HackusisPlanetGenerator.presetTier(sp);
            int guideMaxWave = sp.captureWave > 0 ? sp.captureWave : 25;
            String bossWaves = HackusisPlanetGenerator.describeBossWaves(HackusisPlanetGenerator.buildWaves(tier), guideMaxWave);
            boolean unlocked = sp.sector != null && sp.sector.unlocked();
            boolean captured = sp.sector != null && sp.sector.isCaptured();
            String badge = captured ? "[lime]CAPTURED[]" : (unlocked || sp.alwaysUnlocked ? "[accent]UNLOCKED[]" : "[gray]LOCKED[]");

            Table card = new Table(Tex.pane);
            card.margin(10f);
            card.left();
            Table info = new Table();
            info.left();
            info.add("[accent]" + def.title + "[]   " + badge + "   [gold]" + def.difficultyLabel + " | " + def.victoryKind.label + "[]").left().row();
            info.add("[white]Objective:[] " + def.primaryGoal).left().wrap().width(width - 40f).padTop(3f).row();
            info.add("[lime]Optional:[] " + def.optionalGoal).left().wrap().width(width - 40f).padTop(2f).row();
            info.add("[gray]Unlock: " + def.unlockCondition + " | Resources: " + def.resources + "[]").left().wrap().width(width - 40f).padTop(2f).row();
            info.add("[scarlet]Boss Waves (1-" + guideMaxWave + "):[] [lightgray]" + bossWaves + "[]").left().wrap().width(width - 40f).padTop(2f);
            card.add(info).growX().left();
            body.add(card).width(width).padBottom(6f).row();
        }
        body.add("[gray]Also explore the standalone 360x360 'Hackusis Archipelago' map in Play -> Custom Game -> Maps! (Win Wave 25; 1 Singularity Overlord from the NW approach at wave 19.)[]")
            .padTop(8f).wrap().width(width).center().row();
    }

    private void buildBosses(float width) {
        UnitType[] bosses = {HackusatedUnits.wardenPrime, HackusatedUnits.abyssalArchon, HackusatedUnits.singularityOverlord};
        String[] stats = {
            "25M HP | 600 Armor | 10M Shield | Dual 180K crimson-gold beams + EMP homing rockets",
            "150M HP | 1200 Armor | 60M Shield | Dual 650K Null Drain rails + 120K lightning storms",
            "500M HP | 2500 Armor | 200M Shield | Twin 2.5M annihilation rails + homing volleys + 400K lightning!"
        };
        String[] tips = {
            "Phases: Directional shield -> EMP drones (<70%) -> narrowing charged beam (interruptible!).",
            "Phases: Teleport ring + plasma pools + 2 healing pylons (standalone mode if 0 pylons!).",
            "Phases: Orbital strikes (>75%) -> Reinforcements (75%) -> Gravity wells (50%) -> Weak points (25%)."
        };
        body.add("[gold]Campaign note: Instant-delete and permanent mind-control blocks convert to a 4s stagger/interrupt on bosses (full cheats preserved in Unrestricted).[]")
            .left().wrap().width(width).padBottom(6f).row();

        for (int i = 0; i < bosses.length; i++) {
            final UnitType boss = bosses[i];
            Table card = new Table(Tex.pane);
            card.margin(10f);
            card.image(boss.uiIcon).size(72f).padRight(12f);

            Table info = new Table();
            info.left();
            info.add("[scarlet]" + boss.localizedName + "[]").left().row();
            info.add("[lightgray]" + stats[i] + "[]").left().wrap().width(Math.max(200f, width - 250f)).padTop(2f).row();
            info.add("[accent]" + tips[i] + "[]").left().wrap().width(Math.max(200f, width - 250f)).padTop(2f);
            card.add(info).growX().left();

            card.button("Spawn", Icon.play, () -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.SPAWN_BOSS)) return;
                if (!Vars.state.isGame() || Vars.net.client() || Vars.player == null) {
                    UiHelper.toastWarn("Only available in SP/Host game.");
                    return;
                }
                Unit spawned = boss.spawn(Team.crux, Vars.player.x() + 180f, Vars.player.y() + 180f);
                BossEncounterController.markPracticeSpawn(spawned);
                UiHelper.toastWarn("PRACTICE SPAWN: " + boss.localizedName + " (no campaign victory reward).");
            }).size(110f, 44f).disabled(b -> !PlayModePolicy.isAllowed(PlayModePolicy.Action.SPAWN_BOSS) || !Vars.state.isGame() || Vars.net.client());

            body.add(card).width(width).padBottom(8f).row();
        }
    }

    private void buildResources(float width) {
        body.add("[accent]Mineable Custom Ores (8)[]").left().padBottom(4f).row();
        Item[] items = {
            HackusatedItems.hackium,
            HackusatedItems.aetherCrystal,
            HackusatedItems.chronosShard,
            HackusatedItems.glitchDust,
            HackusatedItems.omegaAlloy,
            HackusatedItems.voidite,
            HackusatedItems.quantumCoreItem,
            HackusatedItems.nullIngot
        };
        String[] locations = {
            "Tier 1 — Obsidian Flats, Quantum Landing",
            "Tier 1 — Crystal Basin, Quantum Landing",
            "Tier 2 — Chrono Canyons (SE Archipelago)",
            "Tier 2 — Glitch Wastes, Chrono Canyons",
            "Tier 3 — Aether Bastion (also crafted in Hackium Crucible!)",
            "Tier 4 — Void Trench (SW Archipelago)",
            "Tier 4 — Ruins & Citadel (also crafted in Chronos Synthesizer!)",
            "Tier 5 — Null Singularity (also crafted in Singularity Forge!)"
        };
        for (int i = 0; i < items.length; i++) {
            Item item = items[i];
            body.add("[white]\u2022 " + item.localizedName + "[]  [gray]- " + locations[i]
                + " | Hardness " + item.hardness + " | Charge " + item.charge + " | Cost " + item.cost + "[]")
                .left().wrap().width(width).padBottom(3f).row();
        }
        int starterMineTier = HackusatedUnits.chronoSprite != null ? HackusatedUnits.chronoSprite.mineTier : 0;
        body.add("[lime]Starter Chrono Sprite mine tier: " + starterMineTier + " (mines all custom ores up to hardness " + HackusatedItems.nullIngot.hardness + ").[]")
            .left().wrap().width(width).padTop(4f).row();

        body.add("[accent]Custom Liquid Pools & Optional Benefits (4.8-6.0/s, non-stacking caps)[]").left().padTop(10f).padBottom(4f).row();
        String[][] pools = {
            {"Hyper Coolant", "5.0x heat capacity | Augmenter (4.8/s): sustains 1.25x throughput cap"},
            {"Molten Hackium", "Alloy coolant | Augmenter (4.8/s): +1 bonus Omega Alloy every 2s at active Crucible"},
            {"Chrono Fluid", "Applies Hyper Haste | Augmenter (4.8/s): +0.02 build progress/0.25s nearby"},
            {"Omega Serum", "Regen elixir | Augmenter (4.8/s): +40 HP repair/0.5s on damaged allies"},
            {"Void Plasma", "HAZARD | Void Plasma Cannon (6.0/s): 4x shield-breaking rounds"},
            {"Null Sludge", "HAZARD | Null Stasis Trap (4.8/s): applies 1.5s Chrono Freeze nearby"}
        };
        for (String[] p : pools) {
            body.add("[white]\u2022 " + p[0] + "[]  [gray]- " + p[1] + "[]").left().wrap().width(width).padBottom(3f).row();
        }
        body.add("[accent]Fleet Roles (Omega Ship Fabricator — before unlimited spawning)[]").left().padTop(10f).padBottom(4f).row();
        body.add("[gray]\u2022 Nano Fabricator: fast builder & universal miner (35 Chronos, 30 Hackium)\n\u2022 Aegis Guardian: shield tank protecting nearby allies (80 Aether, 50 Omega Alloy)\n\u2022 Void Reaper: anti-armor beam interceptor (45 Voidite, 35 Glitch Dust)[]")
            .left().wrap().width(width).padBottom(4f).row();
        body.add("[gray]Estimated time to first meaningful Survey Beacon choice on Quantum Landing: ~2-4 minutes (estimate from starter loadout & craft timers).[]")
            .left().wrap().width(width).padTop(4f).row();
    }
}
