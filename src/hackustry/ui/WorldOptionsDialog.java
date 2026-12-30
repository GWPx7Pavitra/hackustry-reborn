package hackustry.ui;

import arc.func.*;
import arc.graphics.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import hackustry.game.*;
import mindustry.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import mindustry.world.blocks.storage.*;

/** World rules editor, team cheats, and instant sandbox actions for singleplayer/host. */
public class WorldOptionsDialog extends BaseDialog {
    private String search = "";
    private Table listTable;

    public WorldOptionsDialog() {
        super("World Options");
        addCloseButton();
        shown(this::rebuild);
    }

    private void rebuild() {
        cont.clear();
        if (!Vars.state.isGame() || Vars.net.client()) {
            cont.add("[scarlet]World Options are only available in singleplayer or as a multiplayer host.[]").pad(20f);
            return;
        }
        if (!PlayModePolicy.isAllowed(PlayModePolicy.Action.WORLD_CHEATS)) {
            cont.add("[gold]World rule cheats are disabled in " + PlayModePolicy.currentMode().title + " mode. Switch to Unrestricted in Play Mode to edit world rules.[]")
                .wrap().width(UiHelper.dialogWidth()).pad(20f);
            return;
        }

        float width = UiHelper.dialogWidth();
        Rules rules = Vars.state.rules;

        Table top = new Table();
        top.image(Icon.zoom).padRight(6f).color(Pal.accent);
        TextField field = top.field(search, val -> {
            search = val == null ? "" : val.trim().toLowerCase();
            rebuildList(rules);
        }).growX().get();
        field.setMessageText("Filter world rules...");
        cont.add(top).width(width).padBottom(8f).row();

        listTable = new Table();
        cont.pane(listTable).width(width).growY().padBottom(6f).row();
        rebuildList(rules);
    }

    private void rebuildList(Rules rules) {
        if (listTable == null) return;
        listTable.clear();
        listTable.defaults().left().padBottom(4f);

        if (search.isEmpty()) {
            addHeader("Rule Presets");
            Table presets = new Table();
            presets.defaults().size(138f, 38f).pad(2f);
            presets.button("Factory Defaults", () -> {
                WorldRulePresetManager.applyPreset(rules, WorldRulePresetManager.Preset.FACTORY_DEFAULTS);
                UiHelper.toastOk("Applied Mindustry factory defaults.");
                rebuildList(rules);
            });
            presets.button("Sandbox God", () -> {
                WorldRulePresetManager.applyPreset(rules, WorldRulePresetManager.Preset.SANDBOX_GOD);
                UiHelper.toastOk("Applied Sandbox God preset!");
                rebuildList(rules);
            });
            presets.button("Boss Rush", () -> {
                WorldRulePresetManager.applyPreset(rules, WorldRulePresetManager.Preset.BOSS_RUSH);
                UiHelper.toastWarn("Boss Rush enabled! Prepare for Singularity Overlord!");
                rebuildList(rules);
            });
            presets.row();
            presets.button("Ultra Fast", () -> {
                WorldRulePresetManager.applyPreset(rules, WorldRulePresetManager.Preset.ULTRA_FAST);
                UiHelper.toastOk("Applied Ultra Fast factory preset!");
                rebuildList(rules);
            });
            presets.button("Restore Original", () -> {
                if (WorldRulePresetManager.restoreOriginal(rules)) {
                    UiHelper.toastOk("Restored original world rules before first preset.");
                } else {
                    UiHelper.toastInfo("No preset applied yet — original rules unchanged.");
                }
                rebuildList(rules);
            }).disabled(b -> !WorldRulePresetManager.hasSnapshot(rules));
            listTable.add(presets).growX().center().padBottom(8f).row();

            addHeader("Quick Actions");
            Table actions = new Table();
            actions.defaults().size(160f, 44f).pad(3f);

            actions.button("Spawn Wave", Icon.play, () -> {
                int sentWave = Vars.state.wave;
                Vars.logic.runWave();
                UiHelper.toastOk("Spawned wave " + sentWave);
            });
            actions.button("Fill Cores", Icon.box, () -> {
                fillCores();
                UiHelper.toastOk("Filled all player cores.");
            });
            actions.button("Kill Enemies", Icon.cancel, () -> {
                int killed = killEnemies();
                UiHelper.toastOk("Removed " + killed + " enemy units.");
            });
            actions.row();
            actions.button("Heal Cores", Icon.defense, () -> {
                healCores();
                UiHelper.toastOk("Player cores healed.");
            });
            actions.button(rules.fog ? "Disable Fog" : "Enable Fog", Icon.eye, () -> {
                rules.fog = !rules.fog;
                if (!rules.fog) rules.staticFog = false;
                rebuildList(rules);
            });
            actions.button(rules.infiniteResources ? "Sandbox: ON" : "Sandbox: OFF", Icon.admin, () -> {
                rules.infiniteResources = !rules.infiniteResources;
                rebuildList(rules);
            });
            actions.row();
            actions.button("Warden Boss", Icon.warning, () -> spawnBoss(hackustry.content.HackusatedUnits.wardenPrime));
            actions.button("Archon Boss", Icon.warning, () -> spawnBoss(hackustry.content.HackusatedUnits.abyssalArchon));
            actions.button("Overlord Boss", Icon.warning, () -> spawnBoss(hackustry.content.HackusatedUnits.singularityOverlord));
            listTable.add(actions).growX().center().padBottom(8f).row();

            Table waveJump = new Table();
            waveJump.add("Jump to Wave:").padRight(6f);
            TextField wField = waveJump.field(String.valueOf(Vars.state.wave), TextField.TextFieldFilter.digitsOnly, v -> {}).width(90f).get();
            waveJump.button("Set", () -> {
                try {
                    int w = Math.max(1, Integer.parseInt(wField.getText()));
                    Vars.state.wave = w;
                    hackustry.HackustryMod.onWaveJumped();
                    UiHelper.toastOk("Wave set to " + w);
                } catch (NumberFormatException ignored) {}
            }).size(72f, 36f).padLeft(6f);
            listTable.add(waveJump).left().padLeft(4f).padBottom(10f).row();

            Team team = Vars.player != null ? Vars.player.team() : Team.sharded;
            Rules.TeamRule tr = rules.teams.get(team);
            addHeader("Your Team Cheats (" + team.name + ")");
            addToggle("Team Cheat Mode", () -> tr.cheat, v -> tr.cheat = v);
            addToggle("Team Infinite Resources", () -> tr.infiniteResources, v -> tr.infiniteResources = v);
            addToggle("Team Auto Fill Items", () -> tr.fillItems, v -> tr.fillItems = v);
            addToggle("Protect Team Cores", () -> tr.protectCores, v -> tr.protectCores = v);
            addToggle("Ignore Placement Checks", () -> !tr.checkPlacement, v -> tr.checkPlacement = !v);
            listTable.add().height(8f).row();
        }

        addHeader("World Rule Toggles");
        addBoolRule("Sandbox / Infinite Resources", () -> rules.infiniteResources, v -> rules.infiniteResources = v);
        addBoolRule("Instant Build", () -> rules.instantBuild, v -> rules.instantBuild = v);
        addBoolRule("Wave Timer", () -> rules.waveTimer, v -> rules.waveTimer = v);
        addBoolRule("Waves Enabled", () -> rules.waves, v -> rules.waves = v);
        addBoolRule("Wave Sending", () -> rules.waveSending, v -> rules.waveSending = v);
        addBoolRule("Waves Wait For Enemies", () -> rules.waitEnemies, v -> rules.waitEnemies = v);
        addBoolRule("Editor Mode", () -> rules.editor, v -> rules.editor = v);
        addBoolRule("Can Game Over", () -> rules.canGameOver, v -> rules.canGameOver = v);
        addBoolRule("Core Capture", () -> rules.coreCapture, v -> rules.coreCapture = v);
        addBoolRule("Core Incinerates", () -> rules.coreIncinerates, v -> rules.coreIncinerates = v);
        addBoolRule("Reactor Explosions", () -> rules.reactorExplosions, v -> rules.reactorExplosions = v);
        addBoolRule("Damage Explosions", () -> rules.damageExplosions, v -> rules.damageExplosions = v);
        addBoolRule("Schematics Allowed", () -> rules.schematicsAllowed, v -> rules.schematicsAllowed = v);
        addBoolRule("Fire", () -> rules.fire, v -> rules.fire = v);
        addBoolRule("Disable Unit Cap", () -> rules.disableUnitCap, v -> rules.disableUnitCap = v);
        addBoolRule("Variable Unit Cap (By Cores)", () -> rules.unitCapVariable, v -> rules.unitCapVariable = v);
        addBoolRule("Logic Unit Control", () -> rules.logicUnitControl, v -> rules.logicUnitControl = v);
        addBoolRule("Logic Unit Build", () -> rules.logicUnitBuild, v -> rules.logicUnitBuild = v);
        addBoolRule("Logic Unit Deconstruct", () -> rules.logicUnitDeconstruct, v -> rules.logicUnitDeconstruct = v);
        addBoolRule("Possession Allowed", () -> rules.possessionAllowed, v -> rules.possessionAllowed = v);
        addBoolRule("Allow Core Unloaders", () -> rules.allowCoreUnloaders, v -> rules.allowCoreUnloaders = v);
        addBoolRule("Place Range Check", () -> rules.placeRangeCheck, v -> rules.placeRangeCheck = v);
        addBoolRule("Polygon Core Protection", () -> rules.polygonCoreProtection, v -> rules.polygonCoreProtection = v);
        addBoolRule("Fog of War", () -> rules.fog, v -> rules.fog = v);
        addBoolRule("Static Fog", () -> rules.staticFog, v -> rules.staticFog = v);
        addBoolRule("Lighting", () -> rules.lighting, v -> rules.lighting = v);
        addBoolRule("Unit Lights", () -> rules.unitLight, v -> rules.unitLight = v);
        addBoolRule("Pause Disabled", () -> rules.pauseDisabled, v -> rules.pauseDisabled = v);
        addBoolRule("Attack Mode", () -> rules.attackMode, v -> rules.attackMode = v);
        addBoolRule("PvP", () -> rules.pvp, v -> rules.pvp = v);

        listTable.add().height(8f).row();
        addHeader("Numeric Rules");
        addIntRule("Unit Cap", () -> rules.unitCap, v -> {
            rules.unitCap = Math.max(0, v);
            rules.unitCapVariable = (rules.unitCap == 0);
        });
        addIntRule("Win Wave (0 = endless)", () -> rules.winWave, v -> rules.winWave = Math.max(0, v));
        addFloatRule("Build Speed Multiplier", () -> rules.buildSpeedMultiplier, v -> rules.buildSpeedMultiplier = Math.max(0f, v));
        addFloatRule("Build Cost Multiplier", () -> rules.buildCostMultiplier, v -> rules.buildCostMultiplier = Math.max(0f, v));
        addFloatRule("Unit Build Speed Mult", () -> rules.unitBuildSpeedMultiplier, v -> rules.unitBuildSpeedMultiplier = Math.max(0f, v));
        addFloatRule("Unit Cost Multiplier", () -> rules.unitCostMultiplier, v -> rules.unitCostMultiplier = Math.max(0f, v));
        addFloatRule("Unit Damage Multiplier", () -> rules.unitDamageMultiplier, v -> rules.unitDamageMultiplier = Math.max(0f, v));
        addFloatRule("Unit Health Multiplier", () -> rules.unitHealthMultiplier, v -> rules.unitHealthMultiplier = Math.max(0f, v));
        addFloatRule("Unit Mine Speed Mult", () -> rules.unitMineSpeedMultiplier, v -> rules.unitMineSpeedMultiplier = Math.max(0f, v));
        addFloatRule("Block Health Multiplier", () -> rules.blockHealthMultiplier, v -> rules.blockHealthMultiplier = Math.max(0f, v));
        addFloatRule("Block Damage Multiplier", () -> rules.blockDamageMultiplier, v -> rules.blockDamageMultiplier = Math.max(0f, v));
        addFloatRule("Solar Multiplier", () -> rules.solarMultiplier, v -> rules.solarMultiplier = Math.max(0f, v));
        addFloatRule("Wave Spacing (ticks)", () -> rules.waveSpacing, v -> rules.waveSpacing = Math.max(60f, v));
    }

    private void addHeader(String title) {
        listTable.add(title).color(Pal.accent).padTop(6f).padBottom(2f).left().row();
        listTable.image().color(Pal.accent).height(2f).growX().padBottom(6f).row();
    }

    private void addBoolRule(String label, Boolp getter, Boolc setter) {
        if (!search.isEmpty() && !label.toLowerCase().contains(search)) return;
        addToggle(label, getter, setter);
    }

    private void addToggle(String label, Boolp getter, Boolc setter) {
        listTable.check(label, getter.get(), setter::get).left().padLeft(4f).row();
    }

    private void addIntRule(String label, Intp getter, Intc setter) {
        if (!search.isEmpty() && !label.toLowerCase().contains(search)) return;
        Table row = new Table();
        row.add(label + ":").left().width(230f).padRight(8f);
        TextField tf = row.field(String.valueOf(getter.get()), TextField.TextFieldFilter.digitsOnly, val -> {
            if (val == null || val.isEmpty()) return;
            try {
                setter.get(Integer.parseInt(val));
            } catch (NumberFormatException ignored) {}
        }).width(140f).get();
        tf.setColor(Color.white);
        listTable.add(row).left().padLeft(4f).row();
    }

    private void addFloatRule(String label, Floatp getter, Floatc setter) {
        if (!search.isEmpty() && !label.toLowerCase().contains(search)) return;
        Table row = new Table();
        row.add(label + ":").left().width(230f).padRight(8f);
        row.field(String.valueOf(getter.get()), val -> {
            if (val == null || val.isEmpty()) return;
            try {
                float parsed = Float.parseFloat(val);
                if (!Float.isNaN(parsed) && !Float.isInfinite(parsed)) {
                    setter.get(parsed);
                }
            } catch (NumberFormatException ignored) {}
        }).width(140f);
        listTable.add(row).left().padLeft(4f).row();
    }

    private void fillCores() {
        if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.ALL_ITEM_REFILL)) return;
        if (Vars.player == null || Vars.player.team() == null) return;
        for (CoreBlock.CoreBuild core : Vars.player.team().cores()) {
            int cap = core.storageCapacity;
            for (Item item : Vars.content.items()) {
                core.items.set(item, cap);
            }
        }
    }

    private void healCores() {
        if (Vars.player == null || Vars.player.team() == null) return;
        for (CoreBlock.CoreBuild core : Vars.player.team().cores()) {
            core.health(core.maxHealth());
        }
    }

    private int killEnemies() {
        Team playerTeam = Vars.player != null ? Vars.player.team() : Team.sharded;
        Seq<Unit> enemies = new Seq<>();
        Groups.unit.each(u -> {
            if (u != null && u.team() != playerTeam && !u.dead()) {
                enemies.add(u);
            }
        });
        for (Unit u : enemies) {
            u.kill();
        }
        return enemies.size;
    }

    private void spawnBoss(UnitType boss) {
        if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.SPAWN_BOSS)) return;
        if (Vars.player == null || Vars.net.client()) return;
        boss.spawn(Team.crux, Vars.player.x() + 180f, Vars.player.y() + 180f);
        UiHelper.toastWarn("WARNING: Spawned " + boss.localizedName + "!");
    }
}
