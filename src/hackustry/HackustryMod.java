package hackustry;

import arc.*;
import arc.graphics.*;
import arc.input.*;
import arc.scene.event.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import hackustry.content.*;
import hackustry.features.*;
import hackustry.game.*;
import hackustry.ui.*;
import mindustry.*;
import mindustry.core.*;
import mindustry.game.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.mod.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.SettingsMenuDialog.*;

/** Entry point for Hackustry Reborn v6.0.0-rc1 (Mindustry v8 Build 160.9). */
public class HackustryMod extends Mod {
    private static final String PAUSE_BUTTON_NAME = "hackustry-reborn-pause-btn";
    private static final String HUD_BUTTON_NAME = "hackustry-reborn-hud-btn";
    private static final String BOSS_HUD_NAME = "hackustry-reborn-boss-hud";
    private static final String TIME_HUD_NAME = "hackustry-reborn-time-hud";
    private static final String MODE_HUD_NAME = "hackustry-reborn-mode-hud";
    private static final String GOAL_HUD_NAME = "hackustry-reborn-goal-hud";

    private static final int MAX_VISIBLE_BOSS_ROWS = 5;

    private static final BossTracker bossTracker = new BossTracker();
    private static final WaveWarningController waveWarnings = new WaveWarningController();

    private HackustryDialog mainDialog;
    private Table bossCard;
    private Table bossListTable;
    private final Seq<BossRow> bossRows = new Seq<>();
    private Label bossOverflowLabel;

    private static final class BossRow {
        final Unit unit;
        final Label nameLabel;
        final Label hpLabel;
        final Label shieldLabel;

        BossRow(Unit unit, Label nameLabel, Label hpLabel, Label shieldLabel) {
            this.unit = unit;
            this.nameLabel = nameLabel;
            this.hpLabel = hpLabel;
            this.shieldLabel = shieldLabel;
        }
    }

    public static BossTracker bossTracker() {
        return bossTracker;
    }

    public static void onWaveJumped() {
        waveWarnings.reset();
    }

    public HackustryMod() {
        waveWarnings.setSink((message, wave, immediate) -> {
            if (Vars.headless) return;
            UiHelper.toastWarn(message);
            if (Sounds.acceleratorCharge != null) Sounds.acceleratorCharge.play(0.9f);
        });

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
            clearWorldState();
            PlayModePolicy.onWorldLoaded(Vars.state != null ? Vars.state.rules : null);
            ExpeditionEngine.onWorldLoaded(Vars.state != null ? Vars.state.rules : null);
            ArtifactEngine.onWorldLoaded(Vars.state != null ? Vars.state.rules : null);
            DynamicEventEngine.onWorldLoaded(Vars.state != null ? Vars.state.rules : null);
            SectorMissionEngine.onWorldLoaded(Vars.state != null ? Vars.state.rules : null);
            BossEncounterController.onWorldLoaded(Vars.state != null ? Vars.state.rules : null);
            BeyondSingularityEngine.onWorldLoaded(Vars.state != null ? Vars.state.rules : null);
            BeyondSingularityEngine.syncEndgameUnlock(HackusatedPlanets.nullSingularity != null
                && HackusatedPlanets.nullSingularity.sector != null && HackusatedPlanets.nullSingularity.sector.isCaptured());
        });
        Events.on(ResetEvent.class, e -> clearWorldState());
        Events.on(SaveLoadEvent.class, e -> {
            clearWorldState();
            PlayModePolicy.onWorldLoaded(Vars.state != null ? Vars.state.rules : null);
            ExpeditionEngine.onWorldLoaded(Vars.state != null ? Vars.state.rules : null);
            ArtifactEngine.onWorldLoaded(Vars.state != null ? Vars.state.rules : null);
            DynamicEventEngine.onWorldLoaded(Vars.state != null ? Vars.state.rules : null);
            SectorMissionEngine.onWorldLoaded(Vars.state != null ? Vars.state.rules : null);
            BossEncounterController.onWorldLoaded(Vars.state != null ? Vars.state.rules : null);
            BeyondSingularityEngine.onWorldLoaded(Vars.state != null ? Vars.state.rules : null);
        });
        Events.on(StateChangeEvent.class, e -> {
            if (e.to == GameState.State.menu) {
                clearWorldState();
            }
        });
        Events.on(UnitDestroyEvent.class, e -> {
            if (Vars.headless || e.unit == null) return;
            BossEncounterController.onBossDestroyedEvent(e.unit, currentPlayerTeam());
            if (bossTracker.isBoss(e.unit)) {
                bossTracker.unregisterEncounterBoss(e.unit);
                bossTracker.invalidateScan();
                updateActiveBosses();
            }
        });
        Events.on(UnitChangeEvent.class, e -> {
            if (Vars.headless) return;
            bossTracker.invalidateScan();
            updateActiveBosses();
        });

        // Synchronous capture: WaveEvent fires after Logic.runWave() increments Vars.state.wave.
        Events.on(WaveEvent.class, e -> {
            if (Vars.headless || !Vars.state.isGame()) return;
            int spawnedWave = Vars.state.wave - 1;
            waveWarnings.onWaveSpawned(spawnedWave);
        });

        Events.on(SectorCaptureEvent.class, e -> {
            if (Vars.headless || e.sector == null) return;
            var mr = SectorMissionEngine.recordSectorCaptured(Vars.state.wave > 15, currentPlayerTeam());
            VisualAudioSettings.emitCue(VisualAudioSettings.CueKind.SECTOR_COMPLETE, e.sector.name());
            UiHelper.toastOk("SECTOR CONQUERED: " + e.sector.name() + "! " + mr.message);
        });

        Events.on(PlayerJoin.class, e -> {
            if (Vars.net != null && !Vars.net.client() && e.player != null && e.player.con != null) {
                NetworkSyncManager.pushSnapshotTo(e.player.con);
            }
        });

        Events.run(Trigger.update, () -> {
            if (Vars.headless) {
                if (Vars.state != null && Vars.state.isPlaying()) {
                    NetworkSyncManager.tickServerHeadless(Time.delta / 60f);
                }
                return;
            }
            HackustryFeatures.update();
            boolean customPaused = !Vars.net.active() && TimeControlEngine.speed() <= 0f;
            if (!customPaused && Vars.state.isPlaying()) {
                float simDt = Time.delta / 60f;
                CheatStudioManager.tick(Core.graphics.getDeltaTime());
                ArmySpawnerEngine.tick(simDt);
                TimeControlEngine.tickEffects(simDt);
                ExpeditionEngine.tickFinalBattleEffects(simDt);
                ArtifactEngine.tick(simDt);
                BossEncounterController.tick(simDt, currentPlayerTeam());
                if (BattleSimulatorEngine.phase() == BattleSimulatorEngine.SimPhase.COUNTDOWN
                    || BattleSimulatorEngine.phase() == BattleSimulatorEngine.SimPhase.RUNNING) {
                    BattleSimulatorEngine.tick(simDt, null);
                }
                String evMsg = DynamicEventEngine.tick(simDt, currentPlayerTeam());
                if (evMsg != null) UiHelper.toastWarn(evMsg);
                if (Vars.player != null) {
                    ExpeditionEngine.refreshVisibility(Vars.player.team(), Vars.player.x(), Vars.player.y());
                }
                for (String ev : ExpeditionEngine.checkOutpostCaptures()) {
                    UiHelper.toastOk(ev);
                }
            } else if (customPaused && Vars.state.isPlaying() && Time.delta > 0f) {
                // Exactly one simulation step was emitted while paused!
                float simDt = Time.delta / 60f;
                ArmySpawnerEngine.tick(simDt);
                TimeControlEngine.tickEffects(simDt);
                ExpeditionEngine.tickFinalBattleEffects(simDt);
                ArtifactEngine.tick(simDt);
                BossEncounterController.tick(simDt, currentPlayerTeam());
                if (BattleSimulatorEngine.phase() == BattleSimulatorEngine.SimPhase.COUNTDOWN
                    || BattleSimulatorEngine.phase() == BattleSimulatorEngine.SimPhase.RUNNING) {
                    BattleSimulatorEngine.tick(simDt, null);
                }
            }
            waveWarnings.update(customPaused);
            VisualAudioSettings.updateLoadPressure(Core.graphics.getDeltaTime() * 1000f);
            updateActiveBosses();
            handleHotkey();
        });
        Events.run(Trigger.draw, () -> {
            if (Vars.headless || !Vars.state.isGame()) return;
            ArmySpawnerEngine.drawActivePreview();
            TimeControlEngine.drawPreview();
            WorldEditEngine.drawPreview();
            BossEncounterController.drawWarnings();
        });
    }

    private void clearWorldState() {
        HackustryFeatures.onWorldReset();
        HackusatedBuildBase.ReflectWallBuild.clearReflectionHistory();
        PlayModePolicy.onWorldReset();
        ContentInspectorEngine.onWorldReset();
        ArmySpawnerEngine.onWorldReset();
        TimeControlEngine.onWorldReset();
        WorldEditEngine.onWorldReset();
        ExpeditionEngine.onWorldReset();
        ArtifactEngine.onWorldReset();
        DynamicEventEngine.onWorldReset();
        SectorMissionEngine.onWorldReset();
        BossEncounterController.onWorldReset();
        CheatStudioManager.clearTimedEffects();
        bossTracker.clear();
        waveWarnings.reset();
        rebuildBossRows();
    }

    @Override
    public void loadContent() {
        // Strict dependency order: items/liquids/statuses -> environment -> custom ships/bosses -> 76 blocks -> planets/sectors -> TechTree!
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
        mainDialog = new HackustryDialog();
        CheatStudioManager.ensureInitialized();
        CheatStudioManager.openHubAction = () -> { if (mainDialog.isShown()) mainDialog.hide(); else mainDialog.show(); };
        CheatStudioManager.openPaletteAction = mainDialog::showCommandPalette;
        CheatStudioManager.openBlocksAction = mainDialog::showBlocksExplorer;
        CheatStudioManager.openContentAction = mainDialog::showContentInspector;
        CheatStudioManager.openGuideAction = mainDialog::showCampaignGuide;
        CheatStudioManager.openPlayModeAction = mainDialog::showPlayMode;
        CheatStudioManager.openProfilesAction = mainDialog::showProfiles;
        CheatStudioManager.openWorldOptionsAction = mainDialog::showWorldOptions;

        // Safe Time Control hook: preserves any prior Time.deltaimpl provider, keeps menus responsive,
        // keeps frozen 0x battles strictly still even with dialogs open, and supports exact single-step ticks.
        TimeControlEngine.installDeltaProvider();
        NetworkSyncManager.registerClientHandler();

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

            table.pref(new SettingsTable.Setting("hackustry-reborn.features") {
                @Override
                public void add(SettingsTable t) {
                    for (FeatureRegistry.Category cat : FeatureRegistry.Category.values()) {
                        t.add("[accent]" + cat.title + "[]").left().padTop(6f).row();
                        for (FeatureRegistry.Feature f : FeatureRegistry.byCategory(cat)) {
                            if (f.desktopOnly && !Core.app.isDesktop()) continue;
                            t.check(f.title, FeatureRegistry.isEnabled(f.id), on -> FeatureRegistry.setEnabled(f.id, on))
                                .left().padLeft(4f).row();
                        }
                    }
                }
            });

            table.pref(new SettingsTable.Setting("hackustry-reborn.hint") {
                @Override
                public void add(SettingsTable t) {
                    t.add("[gray]v6.0.0-rc1: Hackusis Prime + Aetheris Shard (8 sectors), 360x360 Archipelago, " + HackusatedBlocks.allEntries().size + " blocks, " + HackusatedUnits.all.size + " ships/bosses, Play Modes, Boss HP bar & Time HUD.[]")
                        .padTop(8f).wrap().width(390f).row();
                }
            });
        });

        Vars.ui.paused.shown(() -> Core.app.post(this::injectPauseButton));
        RadialMenuHud.inject(() -> { if (mainDialog != null) mainDialog.show(); });
        ActiveStripHud.inject();
        injectBossHud();
        injectModeHud();
        injectGoalHud();
        injectTimeHud();

        Log.info("[Hackustry Reborn v6.0.0-rc1] Loaded (" + HackusatedBlocks.allEntries().size + " blocks, " + HackusatedUnits.all.size + " ships/bosses, 2 planets).");
    }

    private void updateActiveBosses() {
        if (!Vars.state.isGame()) {
            if (!bossTracker.activeBosses().isEmpty() || !bossRows.isEmpty()) {
                bossTracker.clear();
                rebuildBossRows();
            }
            return;
        }
        Team playerTeam = Vars.player != null
            ? Vars.player.team()
            : (Vars.state.rules != null ? Vars.state.rules.defaultTeam : Team.sharded);
        boolean changed = bossTracker.updateThrottled(playerTeam);
        if (changed) {
            rebuildBossRows();
        }
        for (BossRow row : bossRows) {
            Unit u = row.unit;
            if (!BossTracker.isHostileAlive(u, playerTeam)) continue;
            row.nameLabel.setText("[scarlet]" + u.type().localizedName.toUpperCase() + "[]");
            BossEncounterController.EncounterState enc = BossEncounterController.stateFor(u);
            String phaseTxt = enc != null ? "  |  [gold]" + enc.phaseLabel + "[] — [lightgray]" + enc.counterHint + "[]" : "";
            row.hpLabel.setText(BossTracker.formatHp(u.health()) + " / " + BossTracker.formatHp(u.maxHealth()) + " HP" + phaseTxt);
            float shield = u.shield();
            if (shield > 0f) {
                float maxShield = Math.max(shield, bossTracker.maxObservedShield(u));
                row.shieldLabel.setText("[accent]Shield " + BossTracker.formatHp(shield) + " / " + BossTracker.formatHp(maxShield) + "[]");
            } else {
                if (bossTracker.maxObservedShield(u) > 0f) {
                    VisualAudioSettings.emitCue(VisualAudioSettings.CueKind.SHIELD_BREAK, u.type().localizedName);
                }
                row.shieldLabel.setText("");
            }
        }
    }

    private void rebuildBossRows() {
        if (bossListTable == null) return;
        bossListTable.clear();
        bossRows.clear();
        bossOverflowLabel = null;

        Seq<Unit> bosses = bossTracker.activeBosses();
        if (bosses.isEmpty()) return;

        float barWidth = Vars.mobile ? 260f : 380f;
        int shown = Math.min(bosses.size, MAX_VISIBLE_BOSS_ROWS);
        for (int i = 0; i < shown; i++) {
            final Unit boss = bosses.get(i);
            Table entry = new Table();
            entry.defaults().padBottom(1f);
            Label nameLbl = entry.add("[scarlet]" + boss.type().localizedName.toUpperCase() + "[]").get();
            entry.row();
            Bar hpBar = new Bar(
                () -> BossTracker.isHostileAlive(boss, currentPlayerTeam()) ? BossTracker.formatHp(boss.health()) + " HP" : "",
                () -> Color.valueOf("ff2e55"),
                () -> (!BossTracker.isHostileAlive(boss, currentPlayerTeam()) || boss.maxHealth() <= 0f)
                    ? 0f
                    : Math.max(0f, Math.min(1f, boss.health() / boss.maxHealth()))
            );
            entry.add(hpBar).size(barWidth, 18f).row();
            Label hpLbl = entry.add("").fontScale(0.8f).get();
            entry.row();

            Bar shieldBar = new Bar(
                () -> {
                    if (!BossTracker.isHostileAlive(boss, currentPlayerTeam()) || boss.shield() <= 0f) return "";
                    return "Shield " + BossTracker.formatHp(boss.shield());
                },
                () -> Color.valueOf("3df5e6"),
                () -> {
                    if (!BossTracker.isHostileAlive(boss, currentPlayerTeam()) || boss.shield() <= 0f) return 0f;
                    float maxS = Math.max(boss.shield(), bossTracker.maxObservedShield(boss));
                    return maxS <= 0f ? 0f : Math.max(0f, Math.min(1f, boss.shield() / maxS));
                }
            );
            Table shieldWrap = new Table();
            shieldWrap.add(shieldBar).size(barWidth, 12f).row();
            Label shieldLbl = shieldWrap.add("").fontScale(0.75f).get();
            shieldWrap.visible(() -> BossTracker.isHostileAlive(boss, currentPlayerTeam()) && boss.shield() > 0f);
            entry.add(shieldWrap).row();

            bossListTable.add(entry).padBottom(i + 1 < shown ? 6f : 0f).row();
            bossRows.add(new BossRow(boss, nameLbl, hpLbl, shieldLbl));
        }
        if (bosses.size > shown) {
            bossOverflowLabel = bossListTable.add("[lightgray]+" + (bosses.size - shown) + " more active boss(es)[]").fontScale(0.8f).padTop(3f).get();
        }
    }

    private Team currentPlayerTeam() {
        return Vars.player != null
            ? Vars.player.team()
            : (Vars.state.rules != null ? Vars.state.rules.defaultTeam : Team.sharded);
    }

    private void injectBossHud() {
        if (Vars.ui.hudGroup == null || Vars.ui.hudGroup.find(BOSS_HUD_NAME) != null) return;

        Table holder = new Table();
        holder.name = BOSS_HUD_NAME;
        holder.setFillParent(true);
        holder.touchable = Touchable.disabled;
        holder.top().marginTop(Vars.mobile ? 56f : 14f);
        holder.visible(() -> Vars.state.isGame() && !bossTracker.activeBosses().isEmpty());

        bossCard = new Table(Tex.pane);
        bossCard.margin(6f);
        bossListTable = new Table();
        bossCard.add(bossListTable);

        holder.add(bossCard);
        Vars.ui.hudGroup.addChild(holder);
    }

    private void injectModeHud() {
        if (Vars.ui.hudGroup == null || Vars.ui.hudGroup.find(MODE_HUD_NAME) != null) return;

        Table holder = new Table();
        holder.name = MODE_HUD_NAME;
        holder.setFillParent(true);
        holder.touchable = Touchable.childrenOnly;
        holder.bottom().left().marginBottom(10f).marginLeft(10f);
        holder.visible(() -> Vars.state.isGame() && Vars.ui.hudfrag != null && Vars.ui.hudfrag.shown);

        TextButton badge = holder.button("", Styles.cleart, () -> {
            if (mainDialog != null) mainDialog.showPlayMode();
        }).height(30f).pad(2f).get();
        badge.getLabel().setWrap(false);
        badge.getLabelCell().padLeft(8f).padRight(8f);
        badge.update(() -> badge.setText(PlayModePolicy.badgeText()));
        Vars.ui.hudGroup.addChild(holder);
    }

    private void injectGoalHud() {
        if (Vars.ui.hudGroup == null || Vars.ui.hudGroup.find(GOAL_HUD_NAME) != null) return;

        Table holder = new Table();
        holder.name = GOAL_HUD_NAME;
        holder.setFillParent(true);
        holder.touchable = Touchable.disabled;
        holder.top().left().marginTop(Vars.mobile ? 64f : 14f).marginLeft(10f);
        holder.visible(() -> Vars.state.isGame()
            && SectorMissionEngine.definitionForRules(Vars.state.rules) != null
            && Vars.ui.hudfrag != null
            && Vars.ui.hudfrag.shown);

        Table card = new Table(Tex.pane);
        card.margin(6f);
        card.left();
        Label title = card.add("").color(Pal.accent).left().get();
        card.row();
        Label body = card.add("").wrap().width(Vars.mobile ? 210f : 290f).fontScale(0.8f).left().get();
        card.update(() -> {
            SectorMissionEngine.MissionView mv = SectorMissionEngine.evaluate(Vars.state.rules, currentPlayerTeam(), false);
            if (mv == null) return;
            title.setText(mv.def.title + " [" + mv.def.victoryKind.label + "]");
            StringBuilder sb = new StringBuilder(mv.currentObjective);
            sb.append("\nOptional: ").append(mv.optionalStatus);
            if (mv.missingItems != null) sb.append("\nMissing: [accent]").append(mv.missingItems).append("[]");
            body.setText(sb.toString());
        });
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
            && PlayModePolicy.isAllowed(PlayModePolicy.Action.TIME_CONTROL)
            && Vars.ui.hudfrag != null
            && Vars.ui.hudfrag.shown
            && Core.settings.getBool("hackustry-reborn.time-hud", !Vars.mobile));

        Table pill = new Table(Tex.pane);
        pill.margin(3f);
        for (float sp : TimeControlEngine.ALL_PRESETS) {
            String lbl = sp == 0f ? "||" : (sp < 1f ? sp + "x" : ((int) sp) + "x");
            float btnW = lbl.length() >= 5 ? 64f : (lbl.length() >= 4 ? 52f : (lbl.length() >= 3 ? 44f : 38f));
            TextButton btn = pill.button(lbl, Styles.togglet, () -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.TIME_CONTROL)) return;
                TimeControlEngine.setSpeed(sp);
            }).size(btnW, 28f).pad(1f).get();
            btn.getLabel().setWrap(false);
            btn.update(() -> btn.setChecked(Math.abs(TimeControlEngine.speed() - sp) < 0.05f));
        }
        TextButton stepBtn = pill.button(">|", Styles.cleart, () -> {
            if (!TimeControlEngine.requestSingleStep()) {
                UiHelper.toastInfo("Pause (0x) offline to single-step 1 simulation tick.");
            }
        }).size(34f, 28f).pad(1f).tooltip("Step 1 simulation tick (paused offline only)").get();
        stepBtn.getLabel().setWrap(false);
        stepBtn.update(() -> stepBtn.setDisabled(!TimeControlEngine.isOfflineGlobalTimeAllowed() || TimeControlEngine.speed() > 0f));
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
        boolean consoleOpen = Vars.ui.consolefrag != null && Vars.ui.consolefrag.open();
        boolean typing = Core.scene.getKeyboardFocus() instanceof TextField;
        if (CheatStudioManager.shouldIgnoreHotkeys(consoleOpen, typing, false)) return;

        for (var entry : CheatStudioManager.allBindings()) {
            try {
                KeyCode kc = KeyCode.valueOf(entry.value);
                if (Core.input.keyTap(kc)) {
                    CheatStudioManager.handleKeyTap(kc, false);
                    break;
                }
            } catch (Throwable ignored) {}
        }
        if (HackustryFeatures.altTeleportActive
            && PlayModePolicy.isAllowed(PlayModePolicy.Action.TELEPORT)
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
