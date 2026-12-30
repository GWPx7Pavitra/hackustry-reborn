package hackustry;

import arc.*;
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
import mindustry.ui.dialogs.SettingsMenuDialog.*;

/** Entry point for Hackustry Reborn (Mindustry v8 Build 160.9). */
public class HackustryMod extends Mod {
    private static final String PAUSE_BUTTON_NAME = "hackustry-reborn-pause-btn";
    private static final String HUD_BUTTON_NAME = "hackustry-reborn-hud-btn";

    private HackustryDialog mainDialog;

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

        Events.on(WorldLoadEvent.class, e -> HackustryFeatures.onWorldReset());
        Events.on(ResetEvent.class, e -> HackustryFeatures.onWorldReset());

        Events.run(Trigger.update, () -> {
            if (Vars.headless) return;
            HackustryFeatures.update();
            handleHotkey();
        });
    }

    @Override
    public void loadContent() {
        // Strict dependency order: items/liquids/statuses -> environment -> custom ships/bosses -> 63 blocks -> planet/sectors -> TechTree!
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
        // Ensure progression mode applies immediately on boot even if toggled OFF
        HackustryFeatures.applyProgressionMode(FeatureRegistry.isEnabled("progression-mode"));
        mainDialog = new HackustryDialog();

        // Time Control hook (respects 0x pause and up to 16x turbo when playing)
        float defaultTargetDelta = 1f;
        Time.setDeltaProvider(() -> {
            float base = Math.min(Core.graphics.getDeltaTime() * 60f, 3f);
            if (!Vars.state.isGame() || Vars.net.active()) return base * defaultTargetDelta;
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
            table.checkPref("hackustry-reborn.feature.progression-mode", true, HackustryFeatures::applyProgressionMode);
            table.checkPref("hackustry-reborn.feature.cheat-blocks", true, HackusatedBlocks::setMasterVisible);
            table.checkPref("hackustry-reborn.feature.omega-core-refill", true, on -> HackusatedBlocks.omegaCoreAutoRefill = on);
            table.checkPref("hackustry-reborn.feature.omega-core-aura-heal", true, on -> HackusatedBlocks.omegaCoreAuraHeal = on);
            table.checkPref("hackustry-reborn.feature.alt-teleport", true, on -> HackustryFeatures.altTeleportActive = on);
            table.checkPref("hackustry-reborn.feature.extended-zoom", true, on -> FeatureRegistry.setEnabled("extended-zoom", on));

            table.pref(new SettingsTable.Setting("hackustry-reborn.hint") {
                @Override
                public void add(SettingsTable t) {
                    t.add("[gray]v4.0: Hackusis Prime planet (5 sectors + bosses), Hackusis Archipelago 360x360 map, 63 blocks, 13 ships/bosses, 8 ores, 6 pools, full TechTree.[]")
                        .padTop(8f).wrap().width(390f).row();
                }
            });
        });

        // Clean pause menu quick-access button (re-checked safely whenever shown)
        Vars.ui.paused.shown(() -> Core.app.post(this::injectPauseButton));

        // Optional compact floating HUD button (defaults ON on mobile, toggleable in settings)
        injectHudButton();

        Log.info("[Hackustry Reborn] Loaded successfully (" + FeatureRegistry.activeCount() + " active toggle(s)).");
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
        if (Vars.ui.hudGroup == null) return;
        if (Vars.ui.hudGroup.find(HUD_BUTTON_NAME) != null) return;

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
        // Alt + Click teleport to cursor (singleplayer/host)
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
