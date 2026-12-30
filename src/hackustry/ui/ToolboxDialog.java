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
    private WorldEditEngine.CatalogKind terrainKind = WorldEditEngine.CatalogKind.FLOOR;
    private WorldEditEngine.BrushShape brushShape = WorldEditEngine.BrushShape.SQUARE;
    private String terrainSearch = "";
    private String terrainMod = "All";
    private boolean eraseOreMode = false;
    private boolean protectOccupied = true;
    private boolean allowDestructive = false;
    private long terrainSeed = 1337L;
    private int selX0 = 0, selY0 = 0, selX1 = 6, selY1 = 6;
    private int dstX = 10, dstY = 10;
    private Block selectedBrush = null;
    private Block replaceFrom = null;
    private Block replaceTo = null;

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
        header("Checkpoints & Recoverable World Editing (Offline Only)");
        String blockReason = WorldEditEngine.unavailableReason();
        boolean offlineOk = blockReason == null;
        if (!offlineOk) {
            body.add("[gold]" + blockReason + "[]").wrap().width(width).left().padBottom(6f).row();
        }

        // Checkpoints bar
        Label cpLbl = body.add("").left().padBottom(4f).get();
        Runnable refreshCpLbl = () -> {
            WorldEditEngine.CheckpointInfo cp = WorldEditEngine.lastCheckpoint();
            if (cp == null) {
                cpLbl.setText("Checkpoint: [gold]None for this world[] (required before destructive edits)");
            } else if (cp.verified) {
                cpLbl.setText("Checkpoint: [lime]" + cp.name + "[] (verified readable, wave " + cp.wave + ")");
            } else {
                cpLbl.setText("Checkpoint: [scarlet]" + cp.name + " FAILED (" + cp.error + ")[]");
            }
        };
        refreshCpLbl.run();
        body.row();

        Table cpRow = new Table();
        cpRow.defaults().height(36f).pad(2f);
        cpRow.button("Save Checkpoint", Icon.save, () ->
            Vars.ui.showTextInput("Named Checkpoint", "Save slot name:", 48, "EditBackup-" + Vars.state.wave, false, name -> {
                var cp = WorldEditEngine.createCheckpoint(name);
                refreshCpLbl.run();
                if (cp.verified) UiHelper.toastOk("Verified checkpoint '" + cp.name + "' saved.");
                else UiHelper.toastWarn("Checkpoint verification failed: " + cp.error);
            })
        ).disabled(!offlineOk);
        cpRow.button("Restore Copy", Icon.copy, () -> {
            var cp = WorldEditEngine.lastCheckpoint();
            if (cp == null) { UiHelper.toastWarn("Create a checkpoint first."); return; }
            var copy = WorldEditEngine.restoreIntoCopy(cp, cp.name + " (Copy)");
            if (copy.verified) UiHelper.toastOk("Restored copy '" + copy.name + "' into separate save slot.");
            else UiHelper.toastWarn("Copy failed: " + copy.error);
        }).disabled(!offlineOk);
        cpRow.button("Load Checkpoint", Icon.refresh, () -> {
            var cp = WorldEditEngine.lastCheckpoint();
            if (cp == null) { UiHelper.toastWarn("Create a checkpoint first."); return; }
            Vars.ui.showConfirm("Load Checkpoint", "Replace live world with verified checkpoint '" + cp.name + "'?", () -> {
                var res = WorldEditEngine.loadCheckpoint(cp);
                if (res.ok) UiHelper.toastOk(res.message); else UiHelper.toastWarn(res.message);
                refreshCpLbl.run();
            });
        }).disabled(!offlineOk);
        cpRow.button("Undo (" + WorldEditEngine.undoCount() + ")", Icon.undo, () -> {
            var res = WorldEditEngine.undo();
            if (res.ok) UiHelper.toastOk(res.message); else UiHelper.toastWarn(res.message);
            rebuildBody();
        }).disabled(!offlineOk || !WorldEditEngine.canUndo());
        cpRow.button("Redo (" + WorldEditEngine.redoCount() + ")", Icon.redo, () -> {
            var res = WorldEditEngine.redo();
            if (res.ok) UiHelper.toastOk(res.message); else UiHelper.toastWarn(res.message);
            rebuildBody();
        }).disabled(!offlineOk || !WorldEditEngine.canRedo());
        body.add(cpRow).left().padBottom(8f).row();

        // Pending mobile confirmation / cancel banner
        WorldEditEngine.PendingAction pending = WorldEditEngine.pendingPreview();
        if (pending != null) {
            Table conf = new Table(Tex.pane);
            conf.margin(6f);
            conf.add("[accent]Preview staged:[] " + pending.label + " (" + pending.tiles.size + " tiles)").left().padRight(8f);
            conf.button("Confirm", Icon.ok, () -> {
                var res = WorldEditEngine.commitPending();
                if (res.ok) UiHelper.toastOk(res.message); else UiHelper.toastWarn(res.message);
                rebuildBody();
            }).size(110f, 36f).pad(2f);
            conf.button("Cancel", Icon.cancel, () -> {
                WorldEditEngine.cancelPending();
                UiHelper.toastInfo("Preview cancelled; zero tiles changed.");
                rebuildBody();
            }).size(100f, 36f).pad(2f);
            body.add(conf).left().padBottom(8f).row();
        }

        header("Brush, Shapes, Seeded Veins & Lakes");
        Table brushRow = new Table();
        brushRow.defaults().height(34f).pad(2f);
        ButtonGroup<TextButton> shapeGrp = new ButtonGroup<>();
        for (WorldEditEngine.BrushShape sh : WorldEditEngine.BrushShape.values()) {
            TextButton sb = brushRow.button(sh.name(), Styles.togglet, () -> brushShape = sh)
                .group(shapeGrp).minWidth(Vars.mobile ? 76f : 90f).get();
            if (sh == brushShape) sb.setChecked(true);
        }
        body.add(brushRow).left().padBottom(4f).row();

        Label radLbl = body.add("Radius: " + brushRadius + " | Seed: " + terrainSeed).left().get();
        body.row();
        Table radRow = new Table();
        radRow.defaults().height(34f).pad(2f);
        for (int r : new int[]{0, 1, 2, 3, 5, 8}) {
            radRow.button("r=" + r, () -> {
                brushRadius = r;
                radLbl.setText("Radius: " + brushRadius + " | Seed: " + terrainSeed);
            }).minWidth(54f);
        }
        radRow.button("New Seed", Icon.refresh, () -> {
            terrainSeed = Math.abs(Time.millis() % 99999L) + 1L;
            radLbl.setText("Radius: " + brushRadius + " | Seed: " + terrainSeed);
        }).minWidth(100f);
        radRow.check("Protect Cores/Occupied", protectOccupied, on -> protectOccupied = on).padLeft(8f);
        radRow.check("Allow Destructive (CP)", allowDestructive, on -> allowDestructive = on).padLeft(6f);
        body.add(radRow).left().padBottom(6f).row();

        Table paintActs = new Table();
        paintActs.defaults().height(36f).pad(2f).disabled(!offlineOk);
        paintActs.button("Stage Brush Preview", Icon.eye, () -> {
            if (Vars.player == null) return;
            Block b = eraseOreMode ? Blocks.air : selectedBrush;
            WorldEditEngine.CatalogKind k = eraseOreMode ? WorldEditEngine.CatalogKind.ORE : terrainKind;
            int px = Vars.player.tileX(), py = Vars.player.tileY();
            var tiles = WorldEditEngine.previewBrushTiles(brushShape, px, py, px + brushRadius, py + brushRadius, brushRadius,
                Seq.with(new arc.math.geom.Point2(px, py)));
            WorldEditEngine.stagePreview(brushShape.name() + " " + (b == null ? "air" : b.localizedName),
                tiles, b, k, protectOccupied, allowDestructive);
            rebuildBody();
        });
        paintActs.button("Paint Vein", Icon.terrain, () -> {
            if (Vars.player == null || selectedBrush == null) { UiHelper.toastWarn("Pick an ore first."); return; }
            var tiles = WorldEditEngine.previewVeinTiles(Vars.player.tileX(), Vars.player.tileY(), Math.max(2, brushRadius), terrainSeed, 0.72f);
            WorldEditEngine.stagePreview("Seeded Vein (" + terrainSeed + ") " + selectedBrush.localizedName,
                tiles, selectedBrush, WorldEditEngine.CatalogKind.ORE, protectOccupied, allowDestructive);
            rebuildBody();
        });
        paintActs.button("Paint Lake", Icon.waves, () -> {
            if (Vars.player == null || selectedBrush == null) { UiHelper.toastWarn("Pick a liquid pool first."); return; }
            var tiles = WorldEditEngine.previewLakeTiles(Vars.player.tileX(), Vars.player.tileY(), Math.max(2, brushRadius), terrainSeed);
            WorldEditEngine.stagePreview("Seeded Lake (" + terrainSeed + ") " + selectedBrush.localizedName,
                tiles, selectedBrush, WorldEditEngine.CatalogKind.POOL, protectOccupied, allowDestructive);
            rebuildBody();
        });
        body.add(paintActs).left().padBottom(8f).row();

        header("Search All Registered Content (No 40-Floor Limit)");
        Table kindRow = new Table();
        kindRow.defaults().height(34f).pad(2f);
        ButtonGroup<TextButton> kindGrp = new ButtonGroup<>();
        for (WorldEditEngine.CatalogKind k : WorldEditEngine.CatalogKind.values()) {
            TextButton kb = kindRow.button(k.name(), Styles.togglet, () -> {
                terrainKind = k;
                eraseOreMode = false;
                rebuildBody();
            }).group(kindGrp).minWidth(80f).get();
            if (k == terrainKind && !eraseOreMode) kb.setChecked(true);
        }
        kindRow.button("ERASE ORE", Styles.togglet, () -> {
            terrainKind = WorldEditEngine.CatalogKind.ORE;
            eraseOreMode = true;
            selectedBrush = Blocks.air;
            rebuildBody();
        }).group(kindGrp).minWidth(100f).checked(eraseOreMode);
        body.add(kindRow).left().padBottom(4f).row();

        Table filterRow = new Table();
        TextField searchTf = filterRow.field(terrainSearch, val -> {
            terrainSearch = val == null ? "" : val;
            rebuildBody();
        }).width(Math.min(280f, width * 0.55f)).get();
        searchTf.setMessageText("Search floors, ores, pools, blocks...");
        Table modRow = new Table();
        modRow.defaults().height(32f).pad(1f);
        ButtonGroup<TextButton> modGrp = new ButtonGroup<>();
        Seq<String> mods = new Seq<>();
        mods.add("All");
        mods.addAll(WorldEditEngine.registeredMods());
        for (String m : mods) {
            TextButton mb = modRow.button(m, Styles.togglet, () -> {
                terrainMod = m;
                rebuildBody();
            }).group(modGrp).minWidth(72f).get();
            if (m.equals(terrainMod)) mb.setChecked(true);
        }
        filterRow.pane(modRow).growX().height(38f).padLeft(6f);
        body.add(filterRow).width(width).left().padBottom(6f).row();

        Seq<Block> matches = WorldEditEngine.searchCatalog(terrainKind, terrainSearch, terrainMod);
        body.add("[gray]Showing " + matches.size + " registered " + terrainKind.name().toLowerCase() + " entries (mod=" + terrainMod + ")[]")
            .left().padBottom(4f).row();
        Table grid = new Table();
        int cols = Vars.mobile ? 2 : 4;
        float bw = Math.max(130f, (width - 24f) / cols);
        int i = 0;
        for (Block b : matches) {
            boolean sel = selectedBrush == b;
            grid.button(btn -> {
                btn.left();
                btn.image(b.uiIcon).size(24f).padRight(6f);
                btn.add((sel ? "[accent]* " : "") + b.localizedName).ellipsis(true).left().growX();
            }, () -> {
                selectedBrush = b;
                eraseOreMode = false;
                if (Vars.player != null) {
                    var tiles = WorldEditEngine.previewBrushTiles(brushShape, Vars.player.tileX(), Vars.player.tileY(),
                        Vars.player.tileX() + brushRadius, Vars.player.tileY() + brushRadius, brushRadius,
                        Seq.with(new arc.math.geom.Point2(Vars.player.tileX(), Vars.player.tileY())));
                    WorldEditEngine.stagePreview(brushShape.name() + " " + b.localizedName,
                        tiles, b, terrainKind, protectOccupied, allowDestructive);
                }
                rebuildBody();
            }).size(bw, 40f).pad(2f);
            if (++i % cols == 0) grid.row();
        }
        body.add(grid).left().padBottom(12f).row();

        header("Base Selection, Copy, Rotate, Paste, Move & Replace");
        var clip = WorldEditEngine.activeClipboard();
        body.add("Selection: (" + selX0 + "," + selY0 + ") to (" + selX1 + "," + selY1 + ") -> Dst (" + dstX + "," + dstY + ")"
            + " | Clipboard: " + (clip == null ? "[gray]empty[]" : "[accent]" + clip.entries.size + " building(s), rot=" + (WorldEditEngine.clipboardRotation() * 90) + "deg[]"))
            .left().padBottom(4f).row();
        Table baseRow = new Table();
        baseRow.defaults().height(36f).pad(2f).disabled(!offlineOk);
        baseRow.button("Select 12x12 Here", Icon.zoom, () -> {
            if (Vars.player == null) return;
            selX0 = Vars.player.tileX() - 6; selY0 = Vars.player.tileY() - 6;
            selX1 = Vars.player.tileX() + 6; selY1 = Vars.player.tileY() + 6;
            rebuildBody();
        });
        baseRow.button("Copy", Icon.copy, () -> {
            var c = WorldEditEngine.captureBase(selX0, selY0, selX1, selY1, "Base Copy");
            UiHelper.toastOk("Copied " + c.entries.size + " building(s)" + (c.warnings.isEmpty() ? "" : " (" + c.warnings.size + " warning(s))"));
            rebuildBody();
        });
        baseRow.button("Rotate +90", Icon.rotate, () -> {
            WorldEditEngine.setClipboardRotation(WorldEditEngine.clipboardRotation() + 1);
            rebuildBody();
        });
        baseRow.button("Set Dst Here", Icon.move, () -> {
            if (Vars.player == null) return;
            dstX = Vars.player.tileX(); dstY = Vars.player.tileY();
            rebuildBody();
        });
        baseRow.button("Paste", Icon.paste, () -> {
            var res = WorldEditEngine.pasteBase(WorldEditEngine.activeClipboard(), dstX, dstY,
                WorldEditEngine.clipboardRotation(), !protectOccupied);
            if (res.ok) UiHelper.toastOk(res.message); else UiHelper.toastWarn(res.message);
            rebuildBody();
        });
        baseRow.button("Move", Icon.export, () -> {
            var res = WorldEditEngine.moveBase(selX0, selY0, selX1, selY1, dstX, dstY,
                WorldEditEngine.clipboardRotation(), !protectOccupied);
            if (res.ok) UiHelper.toastOk(res.message); else UiHelper.toastWarn(res.message);
            rebuildBody();
        });
        body.add(baseRow).left().padBottom(4f).row();

        Table repRow = new Table();
        repRow.defaults().height(34f).pad(2f).disabled(!offlineOk);
        repRow.button("Replace From: " + (replaceFrom == null ? "pick" : replaceFrom.localizedName), () -> {
            if (selectedBrush != null && !(selectedBrush instanceof Floor)) { replaceFrom = selectedBrush; rebuildBody(); }
            else UiHelper.toastInfo("Pick a Block in the catalog first.");
        });
        repRow.button("To: " + (replaceTo == null ? "pick" : replaceTo.localizedName), () -> {
            if (selectedBrush != null && !(selectedBrush instanceof Floor)) { replaceTo = selectedBrush; rebuildBody(); }
            else UiHelper.toastInfo("Pick a Block in the catalog first.");
        });
        repRow.button("Run Replace", Icon.hammer, () -> {
            var res = WorldEditEngine.replaceBlockInRegion(selX0, selY0, selX1, selY1, replaceFrom, replaceTo);
            if (res.ok) UiHelper.toastOk(res.message); else UiHelper.toastWarn(res.message);
            rebuildBody();
        });
        body.add(repRow).left().row();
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
