package hackustry.ui;

import arc.*;
import arc.audio.*;
import arc.graphics.*;
import arc.math.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import hackustry.content.*;
import hackustry.features.*;
import hackustry.game.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;
import mindustry.world.blocks.storage.*;

import java.util.*;

/** All-in-One Sandbox & Cheat Studio: Time Control, Cheat Codes, Statuses, Teams, Terrain, Weather, Sound Room. */
public class ToolboxDialog extends BaseDialog {
    private enum Tab { QUICK, CODES, STATUS, TERRAIN, WEATHER, SOUNDS }

    private Tab tab = Tab.QUICK;
    private Table body;
    private int brushRadius = 2;
    private float bubbleRadius = 120f;
    private float bubbleDuration = 10f;
    private TimeControlEngine.TargetMode freezeMode = TimeControlEngine.TargetMode.LOCAL_BUBBLE;

    public ToolboxDialog() {
        super("Toolbox & Cheat Studio");
        addCloseButton();
        shown(this::rebuild);
    }

    private void rebuild() {
        cont.clear();
        float width = UiHelper.wideDialogWidth();

        Table tabs = new Table();
        tabs.defaults().height(38f).pad(2f);
        ButtonGroup<TextButton> group = new ButtonGroup<>();
        for (Tab t : Tab.values()) {
            String label = switch (t) {
                case QUICK -> "Quick & Time";
                case CODES -> "Cheat Codes";
                case STATUS -> "Statuses";
                case TERRAIN -> "Terrain";
                case WEATHER -> "Weather";
                case SOUNDS -> "Sounds";
            };
            TextButton btn = tabs.button(label, Styles.togglet, () -> {
                tab = t;
                rebuildBody();
            }).group(group).minWidth(Vars.mobile ? 82f : 112f).get();
            if (t == tab) btn.setChecked(true);
        }
        cont.pane(tabs).width(width).height(46f).padBottom(6f).row();

        body = new Table();
        cont.pane(body).width(width).growY().row();
        rebuildBody();
    }

    private void rebuildBody() {
        if (body == null) return;
        body.clear();
        float width = UiHelper.wideDialogWidth() - 32f;

        switch (tab) {
            case QUICK -> buildQuickTab(width);
            case CODES -> buildCodesTab(width);
            case STATUS -> buildStatusTab(width);
            case TERRAIN -> buildTerrainTab(width);
            case WEATHER -> buildWeatherTab(width);
            case SOUNDS -> buildSoundsTab(width);
        }
    }

    private void header(String title) {
        body.add(title).color(Pal.accent).left().padTop(8f).padBottom(2f).row();
        body.image().color(Pal.accent).height(2f).growX().padBottom(6f).row();
    }

    private void buildQuickTab(float width) {
        header("Time Control (Offline Global Speed)");
        boolean timeAllowed = TimeControlEngine.isOfflineGlobalTimeAllowed();
        Label spdLbl = body.add("").left().padBottom(4f).get();
        spdLbl.update(() -> spdLbl.setText("Active speed: [accent]" + Strings.fixed(TimeControlEngine.speed(), 2) + "x[]"
            + " | sim ticks: " + TimeControlEngine.simulationTicks()
            + (Vars.net.active() ? " [gold](Global speed offline-only)[]"
                : (!PlayModePolicy.isAllowed(PlayModePolicy.Action.TIME_CONTROL) ? " [gold](Locked to 1x in " + PlayModePolicy.currentMode().title + " mode)[]" : ""))));
        body.row();

        Table spdRow = new Table();
        float spdBtnW = Vars.mobile ? 68f : 74f;
        float spdUsed = 0f;
        for (float p : TimeControlEngine.ALL_PRESETS) {
            if (spdUsed + spdBtnW > width && spdUsed > 0f) {
                spdRow.row();
                spdUsed = 0f;
            }
            String txt = p == 0f ? "Pause" : (p < 1f ? p + "x" : (int) p + "x");
            TextButton b = spdRow.button(txt, Styles.togglet, () -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.TIME_CONTROL)) return;
                TimeControlEngine.setSpeed(p);
            }).minWidth(spdBtnW).height(40f).pad(2f).disabled(!timeAllowed).get();
            b.update(() -> b.setChecked(Math.abs(TimeControlEngine.speed() - p) < 0.05f));
            b.getLabel().setWrap(true);
            spdUsed += spdBtnW + 4f;
        }
        spdRow.button("Step +1", Icon.play, () -> {
            if (!TimeControlEngine.requestSingleStep()) {
                UiHelper.toastInfo("Pause (0x) offline to step exactly 1 tick.");
            }
        }).minWidth(100f).height(40f).pad(2f).disabled(!timeAllowed);
        body.add(spdRow).left().padBottom(8f).row();

        Slider slider = new Slider(0.1f, 16f, 0.1f, false);
        slider.setValue(Math.max(0.1f, Math.min(16f, TimeControlEngine.speed())));
        slider.setDisabled(!timeAllowed);
        slider.moved(v -> {
            if (!TimeControlEngine.isOfflineGlobalTimeAllowed()) {
                TimeControlEngine.resetSpeed();
                return;
            }
            TimeControlEngine.setSpeed(v);
        });
        body.add(slider).width(Math.min(width, 500f)).left().padBottom(10f).row();

        header("Tactical Freeze & Local Time Bubble (Host-Authorized)");
        if (TimeControlEngine.hasExternalProviderConflict()) {
            body.add("[scarlet]Notice: Another mod replaced Time.deltaimpl after Hackustry loaded; global speed controls may be overridden.[]")
                .wrap().width(width).left().padBottom(4f).row();
        }
        Label effectInfo = body.add("").left().padBottom(4f).get();
        Runnable refreshEffectInfo = () -> effectInfo.setText(
            "Mode: [accent]" + switch (freezeMode) {
                case LOCAL_BUBBLE -> "Local Bubble";
                case SELECTED_HOSTILES -> "Hostiles in Radius";
                case ALL_HOSTILES -> "All Hostiles";
            } + "[] | Radius: [accent]" + Math.round(bubbleRadius) + "[] | Duration: [accent]" + Math.round(bubbleDuration) + "s[]"
        );
        refreshEffectInfo.run();
        body.row();

        Table modeRow = new Table();
        modeRow.defaults().height(34f).pad(2f);
        ButtonGroup<TextButton> modeGroup = new ButtonGroup<>();
        for (TimeControlEngine.TargetMode m : new TimeControlEngine.TargetMode[]{
            TimeControlEngine.TargetMode.LOCAL_BUBBLE,
            TimeControlEngine.TargetMode.SELECTED_HOSTILES,
            TimeControlEngine.TargetMode.ALL_HOSTILES
        }) {
            String lbl = switch (m) {
                case LOCAL_BUBBLE -> "Local Bubble";
                case SELECTED_HOSTILES -> "Selected Hostiles";
                case ALL_HOSTILES -> "All Hostiles";
            };
            TextButton mb = modeRow.button(lbl, Styles.togglet, () -> {
                freezeMode = m;
                refreshEffectInfo.run();
            }).group(modeGroup).minWidth(Vars.mobile ? 110f : 130f).get();
            if (m == freezeMode) mb.setChecked(true);
        }
        body.add(modeRow).left().padBottom(4f).row();

        Table bRow = new Table();
        bRow.defaults().height(36f).pad(2f);
        bRow.button("Rad -40", () -> {
            bubbleRadius = Math.max(40f, bubbleRadius - 40f);
            refreshEffectInfo.run();
            if (Vars.player != null) TimeControlEngine.setPreviewBubble(Vars.player.x(), Vars.player.y(), bubbleRadius, bubbleDuration);
        }).disabled(!Vars.state.isGame());
        bRow.button("Rad +40", () -> {
            bubbleRadius = Math.min(400f, bubbleRadius + 40f);
            refreshEffectInfo.run();
            if (Vars.player != null) TimeControlEngine.setPreviewBubble(Vars.player.x(), Vars.player.y(), bubbleRadius, bubbleDuration);
        }).disabled(!Vars.state.isGame());
        bRow.button("Dur -5s", () -> {
            bubbleDuration = Math.max(5f, bubbleDuration - 5f);
            refreshEffectInfo.run();
        }).disabled(!Vars.state.isGame());
        bRow.button("Dur +5s", () -> {
            bubbleDuration = Math.min(60f, bubbleDuration + 5f);
            refreshEffectInfo.run();
        }).disabled(!Vars.state.isGame());
        if (Vars.mobile) bRow.row();
        bRow.button("Preview", Icon.eye, () -> {
            if (Vars.player != null) TimeControlEngine.setPreviewBubble(Vars.player.x(), Vars.player.y(), bubbleRadius, bubbleDuration);
        }).disabled(!Vars.state.isGame());
        bRow.button("Apply", Icon.pause, () -> {
            if (Vars.player == null) return;
            Seq<Unit> selected = new Seq<>();
            if (freezeMode == TimeControlEngine.TargetMode.SELECTED_HOSTILES) {
                Groups.unit.each(u -> {
                    if (u != null && u.team() != Vars.player.team() && !u.dead()
                        && u.within(Vars.player.x(), Vars.player.y(), bubbleRadius)) {
                        selected.add(u);
                    }
                });
            }
            TimeControlEngine.triggerFreeze(freezeMode,
                Vars.player.x(), Vars.player.y(), bubbleRadius, bubbleDuration, true, Vars.player.team(), selected);
            TimeControlEngine.clearPreviewBubble();
            UiHelper.toastOk("Applied " + freezeMode.name() + " (" + Math.round(bubbleDuration) + "s, r=" + Math.round(bubbleRadius) + ").");
        }).disabled(!Vars.state.isGame() || Vars.net.client() || !PlayModePolicy.isAllowed(PlayModePolicy.Action.CHEAT_CODES));
        body.add(bRow).left().padBottom(12f).row();

        boolean disabled = !Vars.state.isGame() || Vars.net.client() || !PlayModePolicy.isAllowed(PlayModePolicy.Action.WORLD_CHEATS);

        header("Team Switcher");
        Table teams = new Table();
        float teamBtnW = Vars.mobile ? 100f : 96f;
        float teamUsed = 0f;
        for (Team tm : new Team[]{Team.sharded, Team.crux, Team.malis, Team.green, Team.blue, Team.derelict, Team.neoplastic}) {
            if (teamUsed + teamBtnW > width && teamUsed > 0f) {
                teams.row();
                teamUsed = 0f;
            }
            TextButton tb = teams.button(tm.name, () -> {
                if (Vars.player != null) {
                    Vars.player.team(tm);
                    UiHelper.toastOk("Switched team to " + tm.name);
                }
            }).minWidth(teamBtnW).height(38f).pad(2f).disabled(disabled).get();
            tb.getLabel().setWrap(true);
            teamUsed += teamBtnW + 4f;
        }
        body.add(teams).left().padBottom(12f).row();

        header("Player & Battlefield Actions");
        Table acts = new Table();
        acts.defaults().size(170f, 44f).pad(3f).disabled(disabled);
        acts.button("Clone My Unit", Icon.copy, () -> {
            if (Vars.player != null && Vars.player.unit() != null) {
                Unit u = Vars.player.unit();
                u.type().spawn(u.team(), u.x() + 16f, u.y() + 16f);
                UiHelper.toastOk("Cloned " + u.type().localizedName);
            }
        });
        acts.button("Heal & Shield Me", Icon.defense, () -> {
            if (Vars.player != null && Vars.player.unit() != null) {
                Unit u = Vars.player.unit();
                u.health(u.maxHealth());
                u.shield(u.maxHealth());
                u.clearStatuses();
                UiHelper.toastOk("Unit fully healed & shielded!");
            }
        });
        acts.button("Self-Destruct", Icon.cancel, () -> {
            if (Vars.player != null && Vars.player.unit() != null) Vars.player.unit().kill();
        });
        acts.row();
        acts.button("Kill All Enemies", Icon.trash, () -> confirmAndRunBulk("nuke"));
        acts.button("Thanos Snap (50%)", Icon.warning, () -> confirmAndRunBulk("thanossnap"));
        acts.button("Freeze Enemies", Icon.pause, () -> confirmAndRunBulk("freezethem"));
        acts.row();
        acts.button("Pacify Enemies", Icon.lock, () -> confirmAndRunBulk("pacify"));
        acts.button("Bless All Allies", Icon.star, () -> confirmAndRunBulk("healall"));
        acts.button("Clear All Units", Icon.refresh, () -> {
            Seq<Unit> copy = new Seq<>();
            Groups.unit.each(copy::add);
            for (Unit u : copy) if (u != Vars.player.unit()) u.remove();
            UiHelper.toastOk("Cleared " + copy.size + " units.");
        });
        body.add(acts).left().row();
    }

    private void buildCodesTab(float width) {
        header("Cheat Codes Console");
        body.add("[gray]Type any cheat code below or click a preset chip:[]").left().padBottom(6f).row();

        Table inputRow = new Table();
        TextField field = inputRow.field("", val -> {}).growX().get();
        field.setMessageText("Enter cheat code (e.g. rumbling, godmode, omega)...");
        inputRow.button("Execute", Icon.play, () -> {
            runCode(field.getText());
            field.setText("");
        }).size(130f, 44f).padLeft(6f);
        body.add(inputRow).width(Math.min(width, 620f)).left().padBottom(12f).row();

        String[][] codes = {
            {"godmode", "Toggle player God Mode"},
            {"fillcore", "Fill player cores with max items"},
            {"unlockall", "Unlock all content permanently"},
            {"nuke", "Kill every enemy unit on map"},
            {"thanossnap", "Erase 50% of all non-player units"},
            {"rumbling", "Spawn 8 allied Toxopids around you"},
            {"corvusarmy", "Spawn 5 allied Corvus around you"},
            {"omegaprime", "Transform into Omega Prime ship"},
            {"hyperion", "Transform into Hyperion Sovereign"},
            {"omega", "Place an Omega Core next to you"},
            {"maxspeed", "Apply Hyper Haste & Omega Overdrive"},
            {"healall", "Heal & bless all allied units"},
            {"freezethem", "Chrono Freeze every enemy unit"},
            {"pacify", "Disarm every enemy unit"},
            {"resettime", "Reset time speed to 1.0x"},
            {"clearstatuses", "Clear statuses on player unit"}
        };

        Table grid = new Table();
        int cols = Vars.mobile ? 1 : 2;
        float bw = Math.max(220f, (width - 20f) / cols);
        for (int i = 0; i < codes.length; i++) {
            final String code = codes[i][0];
            String desc = codes[i][1];
            grid.button(b -> {
                b.left();
                b.add("[accent]" + code + "[]  [gray]- " + desc + "[]").ellipsis(true).left().growX();
            }, () -> runCode(code)).size(bw, 40f).pad(2f);
            if ((i + 1) % cols == 0) grid.row();
        }
        body.add(grid).left().row();
    }

    private void runCode(String raw) {
        if (raw == null) return;
        String code = raw.trim().toLowerCase(Locale.ROOT);
        if (code.isEmpty()) return;

        switch (code) {
            case "resettime" -> {
                TimeControlEngine.resetSpeed();
                UiHelper.toastOk("Time speed reset to 1.0x");
            }
            case "godmode", "loremipsumdolorsitamet" -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CHEAT_CODES)) return;
                FeatureRegistry.toggle("god-mode");
                UiHelper.toastOk("God Mode: " + (FeatureRegistry.isEnabled("god-mode") ? "ON" : "OFF"));
            }
            case "unlockall", "knowledge" -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CONTENT_EDIT)) return;
                ProfilesDialog.confirmScopedUnlock(CheatStudioManager.UnlockScope.ALL_CONTENT);
            }
            case "fillcore" -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.ALL_ITEM_REFILL)) return;
                if (checkGame()) {
                    for (CoreBlock.CoreBuild c : Vars.player.team().cores()) {
                        for (Item item : Vars.content.items()) c.items.set(item, c.storageCapacity);
                    }
                    UiHelper.toastOk("Filled all player cores!");
                }
            }
            case "nuke" -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CHEAT_CODES)) return;
                if (checkGame()) {
                    Seq<Unit> enemies = new Seq<>();
                    Groups.unit.each(u -> { if (u != null && u.team() != Vars.player.team() && !u.dead()) enemies.add(u); });
                    for (Unit u : enemies) u.kill();
                    UiHelper.toastOk("Obliterated " + enemies.size + " enemies!");
                }
            }
            case "thanossnap" -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CHEAT_CODES)) return;
                if (checkGame()) {
                    Seq<Unit> all = new Seq<>();
                    Groups.unit.each(u -> { if (u != null && u != Vars.player.unit() && !u.dead()) all.add(u); });
                    all.shuffle();
                    int half = all.size / 2;
                    for (int i = 0; i < half; i++) all.get(i).remove();
                    UiHelper.toastOk("Snapped " + half + " units into dust.");
                }
            }
            case "rumbling", "therumblingishere" -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CHEAT_CODES)) return;
                spawnRing(UnitTypes.toxopid, 8);
            }
            case "corvusarmy", "thesecondrumbling" -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CHEAT_CODES)) return;
                spawnRing(UnitTypes.corvus, 5);
            }
            case "omegaprime" -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.TRANSFORM_UNIT)) return;
                swapShip(HackusatedUnits.omegaPrime);
            }
            case "hyperion" -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.TRANSFORM_UNIT)) return;
                swapShip(HackusatedUnits.hyperionSovereign);
            }
            case "omega" -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.ARBITRARY_PLACEMENT)) return;
                if (checkGame()) {
                    Tile t = Vars.world.tile(Vars.player.tileX(), Vars.player.tileY() + 4);
                    if (t != null) t.setBlock(HackusatedBlocks.hackusatedCore, Vars.player.team(), 0);
                    UiHelper.toastOk("Omega Core deployed!");
                }
            }
            case "maxspeed" -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CHEAT_CODES)) return;
                if (checkGame() && Vars.player.unit() != null) {
                    Vars.player.unit().apply(HackusatedStatuses.omegaOverdrive, 3600f);
                    Vars.player.unit().apply(HackusatedStatuses.hyperHaste, 3600f);
                    UiHelper.toastOk("Applied Omega Overdrive + Hyper Haste!");
                }
            }
            case "healall" -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CHEAT_CODES)) return;
                if (checkGame()) {
                    Groups.unit.each(u -> {
                        if (u != null && u.team() == Vars.player.team() && !u.dead()) {
                            u.health(u.maxHealth());
                            u.shield(u.maxHealth());
                            u.apply(HackusatedStatuses.godBlessing, 3600f);
                        }
                    });
                    UiHelper.toastOk("Blessed all allied units!");
                }
            }
            case "freezethem" -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CHEAT_CODES)) return;
                CheatStudioManager.execute("code:freezethem");
                UiHelper.toastOk("Chrono Froze enemies (30s) — cancel from Active Strip!");
            }
            case "pacify" -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CHEAT_CODES)) return;
                CheatStudioManager.execute("code:pacify");
                UiHelper.toastOk("Pacified enemies (30s) — cancel from Active Strip!");
            }
            case "clearstatuses" -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CHEAT_CODES)) return;
                if (checkGame() && Vars.player.unit() != null) {
                    Vars.player.unit().clearStatuses();
                    UiHelper.toastOk("Cleared player statuses.");
                }
            }
            default -> UiHelper.toastWarn("Unknown code: " + code);
        }
    }

    private void confirmAndRunBulk(String code) {
        if (!checkGame()) return;
        Team team = Vars.player != null ? Vars.player.team() : Team.sharded;
        CheatStudioManager.BulkPreview bp = CheatStudioManager.computeBulkPreview(code, team);
        Vars.ui.showConfirm("Confirm Bulk Action", bp.summary(), () -> runCode(code));
    }

    private boolean checkGame() {
        if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.WORLD_CHEATS)) {
            return false;
        }
        if (!Vars.state.isGame() || Vars.net.client() || Vars.player == null) {
            UiHelper.toastWarn("Only available in singleplayer / host.");
            return false;
        }
        return true;
    }

    private void spawnRing(UnitType type, int count) {
        if (!checkGame()) return;
        float px = Vars.player.x(), py = Vars.player.y();
        for (int i = 0; i < count; i++) {
            float ang = i * (360f / count);
            type.spawn(Vars.player.team(), px + Mathf.cosDeg(ang) * 64f, py + Mathf.sinDeg(ang) * 64f);
        }
        UiHelper.toastOk("Spawned " + count + "x " + type.localizedName + "!");
    }

    private void swapShip(UnitType type) {
        if (!checkGame() || Vars.net.active()) return;
        Unit prev = Vars.player.unit();
        Unit spawned = type.spawn(Vars.player.team(), Vars.player.x(), Vars.player.y());
        Vars.player.unit(spawned);
        if (prev != null && !prev.dead()) prev.remove();
        UiHelper.toastOk("Transformed into " + type.localizedName + "!");
    }

    private void applyEnemies(StatusEffect eff, float dur, String verb) {
        if (!checkGame()) return;
        int n = 0;
        for (Unit u : Groups.unit) {
            if (u != null && u.team() != Vars.player.team() && !u.dead()) {
                u.apply(eff, dur);
                n++;
            }
        }
        UiHelper.toastOk(verb + " " + n + " enemies!");
    }

    private void buildStatusTab(float width) {
        header("Status Effects Studio (Incl. 8 Custom Effects)");
        final int[] targetMode = {0}; // 0=player, 1=allies, 2=enemies
        Table modes = new Table();
        String[] labels = {"My Unit", "All Allies", "All Enemies"};
        for (int i = 0; i < 3; i++) {
            final int m = i;
            TextButton b = modes.button(labels[i], Styles.togglet, () -> targetMode[0] = m).size(120f, 36f).pad(2f).get();
            b.update(() -> b.setChecked(targetMode[0] == m));
        }
        modes.button("Clear Mine", Icon.refresh, () -> {
            if (checkGame() && Vars.player.unit() != null) {
                Vars.player.unit().clearStatuses();
                UiHelper.toastOk("Cleared statuses.");
            }
        }).size(130f, 36f).padLeft(10f);
        body.add(modes).left().padBottom(8f).row();

        Table grid = new Table();
        int cols = Vars.mobile ? 2 : 3;
        float bw = Math.max(150f, (width - 24f) / cols);
        int i = 0;
        for (StatusEffect s : Vars.content.statusEffects()) {
            if (s == StatusEffects.none) continue;
            grid.button(b -> {
                b.left();
                b.image(s.uiIcon).size(26f).padRight(8f);
                b.add(s.localizedName).ellipsis(true).left().growX();
            }, () -> {
                if (!checkGame()) return;
                if (targetMode[0] == 0 && Vars.player.unit() != null) {
                    Vars.player.unit().apply(s, 3600f);
                    UiHelper.toastOk("Applied " + s.localizedName);
                } else if (targetMode[0] == 1) {
                    Groups.unit.each(u -> { if (u != null && u.team() == Vars.player.team()) u.apply(s, 3600f); });
                    UiHelper.toastOk("Applied " + s.localizedName + " to allies.");
                } else {
                    applyEnemies(s, 3600f, "Applied " + s.localizedName + " to");
                }
            }).size(bw, 44f).pad(2f);
            if (++i % cols == 0) grid.row();
        }
        body.add(grid).left().row();
    }

    private void buildTerrainTab(float width) {
        header("Terrain Painter (Around Player, SP/Host)");
        Label radLbl = body.add("Brush radius: " + brushRadius + " (" + (brushRadius * 2 + 1) + "x" + (brushRadius * 2 + 1) + ")").left().get();
        body.row();
        Table radRow = new Table();
        for (int r : new int[]{0, 1, 2, 3, 5, 8}) {
            radRow.button((r * 2 + 1) + "x" + (r * 2 + 1), () -> {
                brushRadius = r;
                radLbl.setText("Brush radius: " + brushRadius + " (" + (brushRadius * 2 + 1) + "x" + (brushRadius * 2 + 1) + ")");
            }).size(66f, 34f).pad(2f);
        }
        body.add(radRow).left().padBottom(8f).row();

        body.add("[accent]Ores / Overlays[]").left().padBottom(4f).row();
        Table ores = new Table();
        int cols = Vars.mobile ? 2 : 4;
        float bw = Math.max(130f, (width - 24f) / cols);
        int i = 0;
        for (Block b : Vars.content.blocks()) {
            if (!(b instanceof OverlayFloor)) continue;
            ores.button(btn -> {
                btn.left();
                btn.image(b.uiIcon).size(24f).padRight(6f);
                btn.add(b.localizedName).ellipsis(true).left().growX();
            }, () -> paintAroundPlayer(b, true)).size(bw, 40f).pad(2f);
            if (++i % cols == 0) ores.row();
        }
        body.add(ores).left().padBottom(10f).row();

        body.add("[accent]Floors (First 40)[]").left().padBottom(4f).row();
        Table floors = new Table();
        int fcount = 0;
        for (Block b : Vars.content.blocks()) {
            if (!(b instanceof Floor) || b instanceof OverlayFloor) continue;
            if (fcount >= 40) break;
            floors.button(btn -> {
                btn.left();
                btn.image(b.uiIcon).size(24f).padRight(6f);
                btn.add(b.localizedName).ellipsis(true).left().growX();
            }, () -> paintAroundPlayer(b, false)).size(bw, 40f).pad(2f);
            if (++fcount % cols == 0) floors.row();
        }
        body.add(floors).left().row();
    }

    private void paintAroundPlayer(Block b, boolean overlay) {
        if (!checkGame()) return;
        int px = Vars.player.tileX(), py = Vars.player.tileY();
        int painted = 0;
        for (int dx = -brushRadius; dx <= brushRadius; dx++) {
            for (int dy = -brushRadius; dy <= brushRadius; dy++) {
                Tile t = Vars.world.tile(px + dx, py + dy);
                if (t == null) continue;
                if (overlay) t.setOverlay(b);
                else if (b instanceof Floor f) t.setFloor(f);
                painted++;
            }
        }
        UiHelper.toastOk("Painted " + painted + " tiles with " + b.localizedName);
    }

    private void buildWeatherTab(float width) {
        header("Environment & Weather");
        boolean disabled = !Vars.state.isGame() || Vars.net.client() || !PlayModePolicy.isAllowed(PlayModePolicy.Action.WORLD_CHEATS);

        Table toggles = new Table();
        toggles.defaults().size(180f, 42f).pad(3f).disabled(disabled);
        toggles.button("Clear All Weather", Icon.cancel, () -> {
            Groups.weather.clear();
            UiHelper.toastOk("Cleared all active weather.");
        });
        toggles.button("Toggle Lighting", Icon.eye, () -> {
            Vars.state.rules.lighting = !Vars.state.rules.lighting;
            UiHelper.toastInfo("Lighting: " + (Vars.state.rules.lighting ? "ON" : "OFF"));
        });
        toggles.button("Disable Fog", Icon.zoom, () -> {
            Vars.state.rules.fog = false;
            Vars.state.rules.staticFog = false;
            UiHelper.toastOk("Fog disabled.");
        });
        body.add(toggles).left().padBottom(10f).row();

        body.add("[accent]Trigger Weather[]").left().padBottom(4f).row();
        Table list = new Table();
        int i = 0;
        for (Weather w : Vars.content.weathers()) {
            list.button(w.localizedName, Icon.play, () -> {
                if (checkGame()) {
                    w.create(1f, 60f * 60f);
                    UiHelper.toastOk("Started " + w.localizedName);
                }
            }).size(200f, 42f).pad(3f).disabled(disabled);
            if (++i % 3 == 0) list.row();
        }
        body.add(list).left().row();
    }

    private void buildSoundsTab(float width) {
        header("Sound Room");
        Sound[] samples = {
            Sounds.shootBeamPlasma, Sounds.beamMeltdown, Sounds.beamHeal,
            Sounds.acceleratorLaunch, Sounds.blockExplode1, Sounds.blockExplodeElectric,
            Sounds.acceleratorCharge, Sounds.loopPulse
        };
        String[] labels = {
            "Plasma Beam", "Meltdown Beam", "Heal Beam",
            "Accelerator Launch", "Block Explode", "Electric Explode",
            "Accelerator Charge", "Pulse"
        };
        Table grid = new Table();
        for (int i = 0; i < samples.length; i++) {
            final Sound s = samples[i];
            grid.button(labels[i], Icon.play, () -> {
                if (s != null) s.play(1f);
            }).size(190f, 42f).pad(3f);
            if ((i + 1) % 3 == 0) grid.row();
        }
        body.add(grid).left().row();
    }
}
