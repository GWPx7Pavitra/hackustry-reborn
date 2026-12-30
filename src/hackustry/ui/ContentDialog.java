package hackustry.ui;

import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import hackustry.features.*;
import hackustry.game.*;
import hackustry.util.*;
import mindustry.*;
import mindustry.ctype.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import mindustry.world.*;
import mindustry.world.meta.*;

import java.lang.reflect.*;

/** Main-thread-safe content browser with unlock controls, build visibility, and stat editor. */
public class ContentDialog extends BaseDialog {
    private static final int PAGE_SIZE = 60;

    private enum Filter {
        ALL("All"),
        BLOCKS("Blocks"),
        UNITS("Units"),
        ITEMS("Items"),
        LIQUIDS("Liquids"),
        SECTORS("Sectors"),
        PLANETS("Planets"),
        STATUS("Status");

        final String label;
        Filter(String label) { this.label = label; }
    }

    private Filter filter = Filter.ALL;
    private String modFilter = "All";
    private String search = "";
    private boolean expertView = false;
    private UnlockableContent compareA = null;
    private int page = 0;

    private Table listTable;
    private Label pageLabel;
    private int totalPages = 1;

    public ContentDialog() {
        super("Content Inspector");
        addCloseButton();
        buttons.button("Compare", Icon.eye, this::showCompareHint).size(136f, 56f);
        buttons.button("Compat", Icon.warning, this::showCompatibilityPanel).size(130f, 56f);
        buttons.button("More", Icon.add, this::showBulkMenu).size(120f, 56f);
        shown(this::rebuild);
    }

    private void rebuild() {
        cont.clear();
        float width = UiHelper.wideDialogWidth();

        // Search row
        Table top = new Table();
        top.image(Icon.zoom).padRight(6f).color(Pal.accent);
        TextField field = top.field(search, val -> {
            search = val == null ? "" : val.trim().toLowerCase();
            page = 0;
            refreshList();
        }).growX().get();
        field.setMessageText("Search name or internal ID...");
        cont.add(top).width(width).padBottom(6f).row();

        // Category chips
        Table tabs = new Table();
        tabs.defaults().height(38f).pad(2f);
        ButtonGroup<TextButton> group = new ButtonGroup<>();
        for (Filter f : Filter.values()) {
            TextButton btn = tabs.button(f.label, Styles.togglet, () -> {
                filter = f;
                page = 0;
                refreshList();
            }).group(group).minWidth(Vars.mobile ? 74f : 86f).get();
            if (f == filter) btn.setChecked(true);
        }
        cont.pane(tabs).width(width).height(46f).padBottom(4f).row();

        // Source-mod filter chips (vanilla, hackustry-reborn, and any other installed mod)
        Table modTabs = new Table();
        modTabs.defaults().height(34f).pad(2f);
        ButtonGroup<TextButton> modGroup = new ButtonGroup<>();
        for (String mod : ContentInspectorEngine.installedModIds()) {
            TextButton mb = modTabs.button(mod, Styles.togglet, () -> {
                modFilter = mod;
                page = 0;
                refreshList();
            }).group(modGroup).minWidth(84f).get();
            if (mod.equals(modFilter)) mb.setChecked(true);
        }
        cont.pane(modTabs).width(width).height(40f).padBottom(6f).row();

        // Item grid
        listTable = new Table();
        cont.pane(listTable).width(width).growY().padBottom(6f).row();

        // Pagination footer
        Table pager = new Table();
        pager.button(Icon.left, () -> {
            if (page > 0) {
                page--;
                refreshList();
            }
        }).size(42f);
        pageLabel = pager.add("1 / 1").padLeft(14f).padRight(14f).get();
        pager.button(Icon.right, () -> {
            if (page + 1 < totalPages) {
                page++;
                refreshList();
            }
        }).size(42f);
        cont.add(pager).padBottom(2f).row();

        refreshList();
    }

    private Seq<UnlockableContent> filteredItems() {
        Seq<UnlockableContent> items = new Seq<>();
        for (Seq<Content> bucket : Vars.content.getContentMap()) {
            for (Content c : bucket) {
                if (!(c instanceof UnlockableContent u)) continue;
                if (!matchesFilter(u)) continue;
                if (!ContentInspectorEngine.matchesSearchAndMod(u, search, modFilter)) continue;
                items.add(u);
            }
        }
        items.sort((a, b) -> String.CASE_INSENSITIVE_ORDER.compare(
            a.localizedName != null ? a.localizedName : a.name,
            b.localizedName != null ? b.localizedName : b.name
        ));
        return items;
    }

    private boolean matchesFilter(UnlockableContent u) {
        return switch (filter) {
            case ALL -> true;
            case BLOCKS -> u.getContentType() == ContentType.block;
            case UNITS -> u.getContentType() == ContentType.unit;
            case ITEMS -> u.getContentType() == ContentType.item;
            case LIQUIDS -> u.getContentType() == ContentType.liquid;
            case SECTORS -> u.getContentType() == ContentType.sector;
            case PLANETS -> u.getContentType() == ContentType.planet;
            case STATUS -> u.getContentType() == ContentType.status;
        };
    }

    private void refreshList() {
        if (listTable == null) return;
        listTable.clear();

        Seq<UnlockableContent> items = filteredItems();
        totalPages = Math.max(1, (items.size + PAGE_SIZE - 1) / PAGE_SIZE);
        if (page >= totalPages) page = totalPages - 1;
        if (pageLabel != null) {
            pageLabel.setText("Page " + (page + 1) + " / " + totalPages + " (" + items.size + " items)");
        }

        int cols = Vars.mobile ? 2 : 3;
        float btnW = Math.max(160f, (UiHelper.wideDialogWidth() - 40f) / cols);
        listTable.defaults().size(btnW, 56f).pad(3f);

        int start = page * PAGE_SIZE;
        int end = Math.min(items.size, start + PAGE_SIZE);

        int idx = 0;
        for (int i = start; i < end; i++) {
            UnlockableContent u = items.get(i);
            String label = (u.unlocked() || u.alwaysUnlocked ? "[lime]\u2022[] " : "[gray]\u2022[] ") + u.localizedName;
            listTable.button(b -> {
                b.left();
                b.image(u.uiIcon).size(28f).padRight(8f);
                b.add(label).ellipsis(true).growX().left();
            }, () -> showItemDialog(u));
            idx++;
            if (idx % cols == 0) listTable.row();
        }

        if (items.isEmpty()) {
            listTable.add("[lightgray]No matching content found.[]").colspan(cols).pad(20f);
        }
    }

    private void showItemDialog(UnlockableContent u) {
        BaseDialog d = new BaseDialog(u.name);
        d.addCloseButton();

        Table c = d.cont;
        c.defaults().center().pad(4f);
        c.image(u.fullIcon).size(72f).padBottom(6f).row();

        Class<?> cls = u.getClass();
        String typeName = cls.isAnonymousClass() && cls.getSuperclass() != null
            ? cls.getSuperclass().getSimpleName()
            : cls.getSimpleName();
        c.add(u.localizedName + " [lightgray](" + typeName + ")[]").row();
        c.add("[gray]ID: " + u.name + "  |  mod: " + ContentInspectorEngine.sourceModId(u) + "  |  "
            + (u.unlocked() ? "[lime]Unlocked[]" : u.alwaysUnlocked ? "[accent]Temp Unlocked[]" : "[scarlet]Locked[]") + "[]").padBottom(6f).row();
        c.add("[gold]Scope: Shared Type Definition[] — affects all instances of this type.").fontScale(0.8f).padBottom(6f).row();

        if (u instanceof mindustry.type.UnitType || u instanceof mindustry.world.blocks.defense.turrets.Turret) {
            c.button(compareA == null ? "Set as Compare A" : "Compare vs " + compareA.localizedName, Icon.eye, () -> {
                if (compareA == null || compareA == u) {
                    compareA = u;
                    UiHelper.toastInfo("Selected " + u.localizedName + " as Compare A. Pick a second unit/turret.");
                } else {
                    ContentInspectorEngine.ComparisonReport rep = ContentInspectorEngine.compare(compareA, u);
                    compareA = null;
                    showComparisonDialog(rep);
                }
            }).size(260f, 42f).row();
        }

        boolean canEdit = PlayModePolicy.isAllowed(PlayModePolicy.Action.CONTENT_EDIT);
        c.defaults().size(260f, 48f).pad(3f);
        if (!canEdit) {
            c.add("[gold]Content editing & unlock overrides are disabled in " + PlayModePolicy.currentMode().title + " mode.[]")
                .wrap().width(280f).padBottom(6f).row();
        }
        c.button("Unlock Permanently", Icon.lockOpen, () -> {
            if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CONTENT_EDIT)) return;
            u.quietUnlock();
            UiHelper.toastOk("Unlocked " + u.localizedName);
            d.hide();
            refreshList();
        }).disabled(!canEdit).row();

        c.button("Temporarily Unlock", Icon.lockOpen, () -> {
            if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CONTENT_EDIT)) return;
            u.alwaysUnlocked = true;
            UiHelper.toastInfo("Temporarily unlocked " + u.localizedName);
            d.hide();
            refreshList();
        }).disabled(!canEdit).row();

        c.button("Lock Content", Icon.lock, () -> {
            if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CONTENT_EDIT)) return;
            u.alwaysUnlocked = false;
            u.clearUnlock();
            UiHelper.toastInfo("Locked " + u.localizedName);
            d.hide();
            refreshList();
        }).disabled(!canEdit).row();

        if (u instanceof Block block) {
            c.button("Build Visibility (" + visibilityName(block.buildVisibility) + ")", Icon.eye, () -> {
                if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CONTENT_EDIT)) return;
                showVisibilityPicker("Build Visibility: " + block.localizedName, bv -> {
                    block.buildVisibility = bv;
                    UiHelper.toastOk(block.localizedName + " visibility set.");
                });
            }).disabled(!canEdit).row();
        }

        c.button("Edit Stats (Reflection)", Icon.edit, () -> {
            if (PlayModePolicy.requireAllowed(PlayModePolicy.Action.CONTENT_EDIT)) showStatsEditor(u);
        }).disabled(!canEdit).row();
        d.show();
    }

    private void showStatsEditor(UnlockableContent u) {
        BaseDialog stats = new BaseDialog("Stats: " + u.localizedName);
        stats.addCloseButton();

        float width = UiHelper.wideDialogWidth();
        final String[] statSearch = {""};
        Table table = new Table();

        stats.cont.add("[gold]Scope: " + ContentInspectorEngine.Scope.TYPE.label + "[] (footprint fields disabled in live worlds)")
            .wrap().width(width).padBottom(4f).row();

        Table top = new Table();
        top.image(Icon.zoom).padRight(6f).color(Pal.accent);
        top.field("", val -> {
            statSearch[0] = val == null ? "" : val.trim().toLowerCase();
            rebuildStatRows(u, ReflectionStats.editableFields(u, expertView), statSearch[0], table);
        }).growX().get().setMessageText("Filter fields...");
        top.check("Expert", expertView, on -> {
            expertView = on;
            rebuildStatRows(u, ReflectionStats.editableFields(u, expertView), statSearch[0], table);
        }).padLeft(8f);
        stats.cont.add(top).width(width).padBottom(8f).row();
        stats.cont.pane(table).width(width).growY().row();

        rebuildStatRows(u, ReflectionStats.editableFields(u, expertView), "", table);
        stats.show();
    }

    private void showCompareHint() {
        if (compareA == null) {
            UiHelper.toastInfo("Open any unit or turret and click 'Set as Compare A' first.");
        } else {
            UiHelper.toastInfo("Compare A is " + compareA.localizedName + ". Open a second unit or turret to compare.");
        }
    }

    private void showComparisonDialog(ContentInspectorEngine.ComparisonReport rep) {
        BaseDialog d = new BaseDialog("Unit / Turret Comparison");
        d.addCloseButton();
        float w = Math.min(UiHelper.wideDialogWidth(), 620f);
        d.cont.pane(t -> t.add(rep.formattedSummary()).left().wrap().width(w - 28f)).width(w).growY();
        d.show();
    }

    private void showCompatibilityPanel() {
        BaseDialog d = new BaseDialog("Compatibility & Preset Check");
        d.addCloseButton();
        float w = Math.min(UiHelper.dialogWidth(), 520f);
        d.cont.defaults().pad(4f).left();
        d.cont.add("Modified fields in session: [accent]" + ReflectionStats.modifiedCount() + "[]").row();
        d.cont.add("[gray]Protected fields (never mutated): id, name, localizedName, version, buildType, requirements, tile, stats[]")
            .wrap().width(w - 20f).row();
        d.cont.add("[gray]Live-world blocked footprint fields: size, sizeOffset, clipSize, hitSize, solid[]")
            .wrap().width(w - 20f).row();
        d.cont.button("Rollback Last Preset", Icon.undo, () -> {
            int n = ContentInspectorEngine.rollbackLastPreset();
            UiHelper.toastOk("Rolled back " + n + " field(s).");
            d.hide();
        }).size(220f, 42f).row();
        d.cont.button("Check Clipboard Preset JSON", Icon.paste, () -> {
            try {
                ContentInspectorEngine.EditPreset preset = ContentInspectorEngine.parsePresetJson(arc.Core.app.getClipboardText());
                ContentInspectorEngine.CompatibilityReport r = ContentInspectorEngine.buildCompatibilityReport(preset);
                StringBuilder sb = new StringBuilder("Preset: " + preset.name + "\n");
                sb.append("Valid diffs: ").append(r.previewDiffs.size).append("\n");
                if (!r.missingContent.isEmpty()) sb.append("[scarlet]Missing content:[] ").append(r.missingContent.toString(", ")).append("\n");
                if (!r.conflictingEdits.isEmpty()) sb.append("[gold]Conflicts:[] ").append(r.conflictingEdits.toString(", ")).append("\n");
                if (!r.unsupportedFields.isEmpty()) sb.append("[gold]Unsupported:[] ").append(r.unsupportedFields.toString(", ")).append("\n");
                if (!r.protectedOrBlocked.isEmpty()) sb.append("[scarlet]Blocked:[] ").append(r.protectedOrBlocked.toString("; ")).append("\n");
                Vars.ui.showInfo(sb.toString());
            } catch (Throwable t) {
                Vars.ui.showErrorMessage("Invalid preset JSON: " + t.getMessage());
            }
        }).size(250f, 42f).row();
        d.show();
    }

    private void rebuildStatRows(UnlockableContent u, Seq<Field> allFields, String query, Table table) {
        table.clear();
        table.defaults().pad(2f).left();

        int shown = 0;
        for (Field f : allFields) {
            if (!query.isEmpty() && !f.getName().toLowerCase().contains(query)) continue;
            boolean mod = ReflectionStats.isModified(u, f);
            String value = ReflectionStats.readValue(u, f);

            Table row = new Table();
            row.add((mod ? "[accent]*[] " : "") + f.getName() + " [gray](" + ReflectionStats.typeLabel(f) + ")[]")
                .left().growX().padRight(8f);
            row.add("[lightgray]" + (value.length() > 28 ? value.substring(0, 28) + "..." : value) + "[]")
                .right().padRight(8f);

            row.button("Edit", Icon.edit, () ->
                Vars.ui.showTextInput(
                    "Edit " + f.getName(),
                    "Type: " + ReflectionStats.typeLabel(f),
                    128,
                    ReflectionStats.readValue(u, f),
                    false,
                    input -> {
                        ReflectionStats.FieldDiff diff = ReflectionStats.previewWrite(u, f, input);
                        if (!diff.valid) {
                            Vars.ui.showErrorMessage(diff.error);
                            return;
                        }
                        Vars.ui.showConfirm(
                            "Preview Shared Type Edit",
                            "Scope: Shared Type (" + u.name + ")\n"
                                + diff.fieldName + ": " + diff.originalValue + " -> " + diff.proposedValue,
                            () -> {
                                String err = ReflectionStats.writeValue(u, f, input);
                                if (err != null) {
                                    Vars.ui.showErrorMessage(err);
                                } else {
                                    UiHelper.toastOk(f.getName() + " = " + ReflectionStats.readValue(u, f));
                                    rebuildStatRows(u, allFields, query, table);
                                }
                            }
                        );
                    }
                )
            ).size(92f, 38f);

            if (mod) {
                row.button("Reset", Icon.refresh, () -> {
                    ReflectionStats.resetField(u, f);
                    rebuildStatRows(u, allFields, query, table);
                }).size(92f, 38f).padLeft(4f);
            }

            table.add(row).growX().row();
            shown++;
        }

        if (shown == 0) {
            table.add("[lightgray]No editable fields match.[]").pad(16f);
        }
    }

    private void showBulkMenu() {
        if (!PlayModePolicy.requireAllowed(PlayModePolicy.Action.CONTENT_EDIT)) return;
        BaseDialog more = new BaseDialog("Bulk Content Actions");
        more.addCloseButton();

        Table c = more.cont;
        c.defaults().size(280f, 52f).pad(4f);

        c.button("Backup & Unlock (Scoped)...", Icon.lockOpen, () -> {
            more.hide();
            ProfilesDialog.confirmScopedUnlock(CheatStudioManager.UnlockScope.HACKUSTRY_ALL);
        }).row();

        c.button("Backup & Unlock ALL...", Icon.lockOpen, () -> {
            more.hide();
            ProfilesDialog.confirmScopedUnlock(CheatStudioManager.UnlockScope.ALL_CONTENT);
        }).row();

        c.button("Temporarily Unlock All", Icon.lockOpen, () -> {
            Vars.content.each(e -> {
                if (e instanceof UnlockableContent u) u.alwaysUnlocked = true;
            });
            UiHelper.toastInfo("Temporarily unlocked all content.");
            more.hide();
            refreshList();
        }).row();

        c.button("Lock All Content", Icon.lock, () ->
            Vars.ui.showConfirm("Lock All Content?", "This will clear all unlock progress for every item, block, unit, and sector.", () -> {
                Vars.content.each(e -> {
                    if (e instanceof UnlockableContent u) {
                        u.alwaysUnlocked = false;
                        u.clearUnlock();
                    }
                });
                UiHelper.toastWarn("Locked all content.");
                more.hide();
                refreshList();
            })
        ).row();

        c.button("Build Visibility (All Blocks)", Icon.eye, () ->
            showVisibilityPicker("Set Visibility for ALL Blocks", bv -> {
                Vars.content.blocks().each(b -> b.buildVisibility = bv);
                UiHelper.toastOk("Updated build visibility for all blocks.");
                more.hide();
            })
        ).row();

        c.button("Reset Edited Stats (" + ReflectionStats.modifiedCount() + ")", Icon.refresh, () -> {
            int n = ReflectionStats.resetAll();
            UiHelper.toastOk("Restored " + n + " modified stat field(s).");
            more.hide();
        }).row();

        more.show();
    }

    private interface VisibilityConsumer {
        void accept(BuildVisibility bv);
    }

    private void showVisibilityPicker(String title, VisibilityConsumer onSelect) {
        BaseDialog bv = new BaseDialog(title);
        bv.addCloseButton();

        Object[][] options = {
            {"shown", BuildVisibility.shown},
            {"hidden", BuildVisibility.hidden},
            {"sandboxOnly", BuildVisibility.sandboxOnly},
            {"campaignOnly", BuildVisibility.campaignOnly},
            {"editorOnly", BuildVisibility.editorOnly},
            {"debugOnly", BuildVisibility.debugOnly},
            {"coreZoneOnly", BuildVisibility.coreZoneOnly},
            {"worldProcessorOnly", BuildVisibility.worldProcessorOnly},
            {"legacyLaunchPadOnly", BuildVisibility.legacyLaunchPadOnly},
            {"notLegacyLaunchPadOnly", BuildVisibility.notLegacyLaunchPadOnly},
            {"lightingOnly", BuildVisibility.lightingOnly},
            {"fogOnly", BuildVisibility.fogOnly}
        };

        bv.cont.pane(p -> {
            p.defaults().size(260f, 46f).pad(3f);
            for (Object[] opt : options) {
                String name = (String) opt[0];
                BuildVisibility val = (BuildVisibility) opt[1];
                p.button(name, () -> {
                    onSelect.accept(val);
                    bv.hide();
                }).row();
            }
        }).width(Math.min(UiHelper.dialogWidth(), 360f)).growY();

        bv.show();
    }

    private String visibilityName(BuildVisibility bv) {
        if (bv == BuildVisibility.shown) return "shown";
        if (bv == BuildVisibility.hidden) return "hidden";
        if (bv == BuildVisibility.sandboxOnly) return "sandboxOnly";
        if (bv == BuildVisibility.campaignOnly) return "campaignOnly";
        if (bv == BuildVisibility.editorOnly) return "editorOnly";
        if (bv == BuildVisibility.debugOnly) return "debugOnly";
        if (bv == BuildVisibility.coreZoneOnly) return "coreZoneOnly";
        if (bv == BuildVisibility.worldProcessorOnly) return "worldProcessorOnly";
        if (bv == BuildVisibility.legacyLaunchPadOnly) return "legacyLaunchPadOnly";
        if (bv == BuildVisibility.notLegacyLaunchPadOnly) return "notLegacyLaunchPadOnly";
        if (bv == BuildVisibility.lightingOnly) return "lightingOnly";
        if (bv == BuildVisibility.fogOnly) return "fogOnly";
        return "custom";
    }
}
