package hackustry;

import arc.*;
import arc.graphics.*;
import arc.input.*;
import arc.scene.event.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import hackustry.content.*;
import hackustry.features.*;
import hackustry.ui.*;
import mindustry.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.mod.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.SettingsMenuDialog.*;

/** Entry point for Hackustry Reborn v5.0.0 (Mindustry v8 Build 160.9). */
public class HackustryMod extends Mod {
    private static final String PAUSE_BUTTON_NAME = "hackustry-reborn-pause-btn";
    private static final String HUD_BUTTON_NAME = "hackustry-reborn-hud-btn";
    private static final String BOSS_HUD_NAME = "hackustry-reborn-boss-hud";
    private static final String TIME_HUD_NAME = "hackustry-reborn-time-hud";

    private HackustryDialog mainDialog;
    private Unit activeBoss;
    private Label bossNameLabel;
    private Label bossHpLabel;

    public HackustryMod() {
        Events.on(ClientLoadEvent.class, e -> {
            if (Vars.headless) return;
            try {
                onClientLoad();
            } catch (Throwable t) {
                Log.err("[Hackustry Reborn] Failed during ClientLoadEvent", t);
                if (Vars.ui != null) {
                    Vars.ui.showException("Hackustry Reborn failed to initialize.", t);
                }
            }
        });

        Events.on(WorldLoadEvent.class, e -> {
            HackustryFeatures.onWorldReset();
            activeBoss = null;
        });
        Events.on(ResetEvent.class, e -> {
            HackustryFeatures.onWorldReset();
            activeBoss = null;
        });

        // Epic Boss Wave & Sector Capture Alerts!
        Events.on(WaveEvent.class, e -> {
            if (Vars.headless || !Vars.state.isGame()) return;
            Core.app.post(() -> {
                if (Vars.state.rules != null && Vars.state.rules.spawns != null) {
                    int w = Vars.state.wave;
                    for (var group : Vars.state.rules.spawns) {
                        if (!group.canSpawn(w)) continue;
                        if (group.type == HackusatedUnits.singularityOverlord
                            || group.type == HackusatedUnits.abyssalArchon
                            || group.type == HackusatedUnits.wardenPrime) {
                            UiHelper.toastWarn("BOSS INCOMING: " + group.type.localizedName + " (Wave " + w + ")!");
                            if (Sounds.acceleratorCharge != null) Sounds.acceleratorCharge.play(0.9f);
                            break;
                        }
                    }
                }
            });
        });

        Events.on(SectorCaptureEvent.class, e -> {
            if (Vars.headless || e.sector == null) return;
            UiHelper.toastOk("SECTOR CONQUERED: " + e.sector.name() + "! Check the Tech Tree for new unlocks.");
        });

        Events.run(Trigger.update, () -> {
            if (Vars.headless) return;
            HackustryFeatures.update();
            updateActiveBoss();
            handleHotkey();
        });
    }

    @Override
    public void loadContent() {
        // Strict dependency order: items/liquids/statuses -> environment -> custom ships/bosses -> 67 blocks -> planet/sectors -> TechTree!
        HackusatedItems.load();
        HackusatedLiquids.load();
        HackusatedStatuses.load();
        HackusatedEnvironment.load();
        HackusatedUnits.load();
        HackusatedBlocks.load();
        HackusatedPlanets.load();
        HackusatedTechTree.load();
    }

    @Override
    public void init() {
        HackustryFeatures.registerAll();
        if (Vars.headless) {
            Log.info("[Hackustry Reborn] Headless server detected; client UI disabled.");
        }
    }

    private void onClientLoad() {
        FeatureRegistry.applyAllPersisted();
        HackustryFeatures.applyProgressionMode(FeatureRegistry.isEnabled("progression-mode"));
        mainDialog = new HackustryDialog();

        // Safe Time Control hook: keep menus, dialogs, and toast fades responsive even at 0x Pause!
        Time.setDeltaProvider(() -> {
            float base = Math.min(Core.graphics.getDeltaTime() * 60f, 3f);
            if (!Vars.state.isPlaying() || Vars.net.active() || Core.scene == null || Core.scene.hasDialog()) {
                return base;
            }
            return base * Math.max(0f, HackustryFeatures.timeSpeed);
        });

        // Native Mindustry Settings category using SettingsTable.Setting so rebuild() preserves every item
        Vars.ui.settings.addCategory("Hackustry Reborn", Icon.wrench, table -> {
            table.pref(new SettingsTable.Setting("hackustry-reborn.open") {
                @Override
                public void add(SettingsTable t) {
                    t.button("Open Hackustry Reborn Hub", Icon.wrench, () -> {
                        Vars.ui.settings.hide();
                        mainDialog.show();
                    }).size(300f, 52f).pad(5f).row();

                    t.button("Explore Cheat Blocks (" + HackusatedBlocks.allEntries().size + ")", Icon.defense, () -> {
                        Vars.ui.settings.hide();
                        mainDialog.showBlocksExplorer();
                    }).size(300f, 50f).pad(5f).row();

                    t.button("Campaign & Boss Guide", Icon.warning, () -> {
                        Vars.ui.settings.hide();
                        mainDialog.showCampaignGuide();
                    }).size(300f, 50f).pad(5f).row();

                    t.button("Explore Hackusis Prime Planet", Icon.planet, () -> {
                        Vars.ui.settings.hide();
                        if (Vars.ui.planet != null) Vars.ui.planet.show();
                    }).size(300f, 50f).pad(5f).row();

                    t.button("Open Toolbox & Cheat Codes", Icon.terminal, () -> {
                        Vars.ui.settings.hide();
                        mainDialog.showToolbox();
                    }).size(300f, 50f).pad(5f).row();
                }
            });

            table.checkPref("hackustry-reborn.hud-button", Vars.mobile);
            table.checkPref("hackustry-reborn.time-hud", !Vars.mobile);
            table.checkPref("hackustry-reborn.feature.progression-mode", true, HackustryFeatures::applyProgressionMode);
            table.checkPref("hackustry-reborn.feature.cheat-blocks", true, HackusatedBlocks::setMasterVisible);
            table.checkPref("hackustry-reborn.feature.omega-core-refill", true, on -> HackusatedBlocks.omegaCoreAutoRefill = on);
            table.checkPref("hackustry-reborn.feature.omega-core-aura-heal", true, on -> HackusatedBlocks.omegaCoreAuraHeal = on);
            table.checkPref("hackustry-reborn.feature.alt-teleport", true, on -> HackustryFeatures.altTeleportActive = on);
            table.checkPref("hackustry-reborn.feature.extended-zoom", true, on -> FeatureRegistry.setEnabled("extended-zoom", on));

            table.pref(new SettingsTable.Setting("hackustry-reborn.hint") {
                @Override
                public void add(SettingsTable t) {
                    t.add("[gray]v5.0: Hackusis Prime (5 sectors), 360x360 Archipelago, 67 blocks (incl. refineries & ship factory), 13 ships/bosses, Boss HP bar & Time HUD.[]")
                        .padTop(8f).wrap().width(390f).row();
                }
            });
        });

        Vars.ui.paused.shown(() -> Core.app.post(this::injectPauseButton));
        injectHudButton();
        injectBossHud();
        injectTimeHud();

        Log.info("[Hackustry Reborn v5.0.0] Loaded (" + HackusatedBlocks.allEntries().size + " blocks, " + HackusatedUnits.all.size + " ships/bosses).");
    }

    private void updateActiveBoss() {
        if (!Vars.state.isGame() || Vars.player == null) {
            activeBoss = null;
            return;
        }
        Unit best = null;
        float bestMax = 0f;
        for (Unit u : Groups.unit) {
            if (u == null || u.dead() || u.team() == Vars.player.team()) continue;
            if (u.maxHealth() >= 10_000_000f && u.maxHealth() > bestMax) {
                bestMax = u.maxHealth();
                best = u;
            }
        }
        activeBoss = best;
        if (best != null && bossNameLabel != null && bossHpLabel != null) {
            bossNameLabel.setText("[scarlet]" + best.type().localizedName.toUpperCase() + "[]");
            bossHpLabel.setText(formatHp(best.health()) + " / " + formatHp(best.maxHealth())
                + (best.shield() > 0f ? "   [accent]+" + formatHp(best.shield()) + " shield[]" : ""));
        }
    }

    private static String formatHp(float v) {
        if (v >= 1_000_000f) return Strings.fixed(v / 1_000_000f, 1) + "M";
        if (v >= 1_000f) return Strings.fixed(v / 1_000f, 1) + "K";
        return Strings.fixed(v, 0);
    }

    private void injectBossHud() {
        if (Vars.ui.hudGroup == null || Vars.ui.hudGroup.find(BOSS_HUD_NAME) != null) return;

        Table holder = new Table();
        holder.name = BOSS_HUD_NAME;
        holder.setFillParent(true);
        holder.touchable = Touchable.disabled;
        holder.top().marginTop(Vars.mobile ? 56f : 14f);
        holder.visible(() -> Vars.state.isGame() && activeBoss != null && !activeBoss.dead());

        Table card = new Table(Tex.pane);
        card.margin(6f);
        bossNameLabel = card.add("").padBottom(2f).get();
        card.row();
        Bar hpBar = new Bar(
            () -> activeBoss == null ? "" : formatHp(activeBoss.health()) + " HP",
            () -> Color.valueOf("ff2e55"),
            () -> activeBoss == null || activeBoss.maxHealth() <= 0f ? 0f : activeBoss.health() / activeBoss.maxHealth()
        );
        card.add(hpBar).size(Vars.mobile ? 260f : 380f, 20f).row();
        bossHpLabel = card.add("").fontScale(0.85f).padTop(2f).get();

        holder.add(card);
        Vars.ui.hudGroup.addChild(holder);
    }

    private void injectTimeHud() {
        if (Vars.ui.hudGroup == null || Vars.ui.hudGroup.find(TIME_HUD_NAME) != null) return;

        Table holder = new Table();
        holder.name = TIME_HUD_NAME;
        holder.setFillParent(true);
        holder.touchable = Touchable.childrenOnly;
        holder.bottom().marginBottom(10f);
        holder.visible(() -> Vars.state.isGame()
            && !Vars.net.active()
            && Vars.ui.hudfrag != null
            && Vars.ui.hudfrag.shown
            && Core.settings.getBool("hackustry-reborn.time-hud", !Vars.mobile));

        Table pill = new Table(Tex.pane);
        pill.margin(3f);
        float[] speeds = {0f, 0.5f, 1f, 2f, 4f, 8f};
        for (float sp : speeds) {
            String lbl = sp == 0f ? "||" : (sp < 1f ? sp + "x" : ((int) sp) + "x");
            TextButton btn = pill.button(lbl, Styles.togglet, () -> HackustryFeatures.timeSpeed = sp)
                .size(40f, 28f).pad(1f).get();
            btn.update(() -> btn.setChecked(Math.abs(HackustryFeatures.timeSpeed - sp) < 0.05f));
        }
        holder.add(pill);
        Vars.ui.hudGroup.addChild(holder);
    }

    private void injectPauseButton() {
        if (Vars.ui.paused == null || Vars.ui.paused.cont == null) return;
        if (Vars.ui.paused.cont.find(PAUSE_BUTTON_NAME) != null) return;

        Table cont = Vars.ui.paused.cont;
        cont.row();
        cont.button("Hackustry", Icon.wrench, () -> {
            Vars.ui.paused.hide();
            mainDialog.show();
        }).name(PAUSE_BUTTON_NAME).size(220f, 52f).padTop(4f);
    }

    private void injectHudButton() {
        if (Vars.ui.hudGroup == null || Vars.ui.hudGroup.find(HUD_BUTTON_NAME) != null) return;

        Table holder = new Table();
        holder.name = HUD_BUTTON_NAME;
        holder.setFillParent(true);
        holder.touchable = Touchable.childrenOnly;
        holder.bottom().right();
        holder.visible(() -> Vars.state.isGame()
            && Vars.ui.hudfrag != null
            && Vars.ui.hudfrag.shown
            && Core.settings.getBool("hackustry-reborn.hud-button", Vars.mobile));

        holder.button(Icon.wrench, () -> mainDialog.show())
            .size(46f)
            .padRight(8f)
            .padBottom(Vars.mobile ? 170f : 120f)
            .tooltip("Hackustry Reborn (F8)");

        Vars.ui.hudGroup.addChild(holder);
    }

    private void handleHotkey() {
        if (!Core.app.isDesktop() || mainDialog == null || Core.scene == null) return;
        if (Vars.ui.consolefrag != null && Vars.ui.consolefrag.open()) return;
        if (Core.scene.getKeyboardFocus() instanceof TextField) return;
        if (Core.input.keyTap(KeyCode.f8)) {
            if (mainDialog.isShown()) {
                mainDialog.hide();
            } else {
                mainDialog.show();
            }
        }
        if (HackustryFeatures.altTeleportActive
            && Vars.state.isGame()
            && !Vars.net.client()
            && !Core.scene.hasDialog()
            && Vars.player != null
            && Vars.player.unit() != null
            && (Core.input.keyDown(KeyCode.altLeft) || Core.input.keyDown(KeyCode.altRight))
            && Core.input.keyTap(KeyCode.mouseLeft)) {
            var pos = Core.input.mouseWorld();
            Vars.player.unit().set(pos.x, pos.y);
            Vars.player.set(pos.x, pos.y);
        }
    }
}
