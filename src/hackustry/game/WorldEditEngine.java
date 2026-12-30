package hackustry.game;

import arc.files.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.*;
import mindustry.game.Schematic.*;
import mindustry.gen.*;
import mindustry.io.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;
import mindustry.world.blocks.storage.*;

import java.util.*;

/**
 * Headless-testable world editing, checkpoint, schematic copy/paste/move, and undo/redo engine (Part 12).
 *
 * Safety invariants:
 * - Offline singleplayer only: refuses edits while multiplayer networking is active.
 * - Cores, spawn markers, and occupied cells are protected by default.
 * - Destructive/irreversible edits require a verified readable checkpoint for the current world.
 * - Every brush stroke, vein, lake, paste, move, or replace is grouped into one bounded UndoCommand.
 * - Failed validations mutate zero tiles.
 */
public final class WorldEditEngine {
    public static final int MAX_UNDO = 32;

    public enum CatalogKind {
        FLOOR,
        ORE,
        POOL,
        BLOCK
    }

    public enum BrushShape {
        SQUARE,
        CIRCLE,
        LINE,
        RECTANGLE,
        FREEHAND
    }

    public static final class CheckpointInfo {
        public final String id;
        public final String name;
        public final Fi file;
        public final long timestamp;
        public final int wave;
        public final int width;
        public final int height;
        public final boolean verified;
        public final boolean slotBacked;
        public final String error;

        CheckpointInfo(String id, String name, Fi file, long timestamp, int wave, int width, int height,
                       boolean verified, boolean slotBacked, String error) {
            this.id = id;
            this.name = name;
            this.file = file;
            this.timestamp = timestamp;
            this.wave = wave;
            this.width = width;
            this.height = height;
            this.verified = verified;
            this.slotBacked = slotBacked;
            this.error = error;
        }
    }

    public static final class OpResult {
        public final boolean ok;
        public final String message;
        public final int changedTiles;
        public final Seq<String> warnings;

        OpResult(boolean ok, String message, int changedTiles, Seq<String> warnings) {
            this.ok = ok;
            this.message = message;
            this.changedTiles = changedTiles;
            this.warnings = warnings != null ? warnings : new Seq<>();
        }

        static OpResult ok(String message, int changed) {
            return new OpResult(true, message, changed, null);
        }

        static OpResult ok(String message, int changed, Seq<String> warnings) {
            return new OpResult(true, message, changed, warnings);
        }

        static OpResult fail(String message) {
            return new OpResult(false, message, 0, null);
        }
    }

    public static final class PasteValidation {
        public final boolean ok;
        public final Seq<String> errors = new Seq<>();
        public final Seq<String> warnings = new Seq<>();
        public final Seq<Point2> affectedTiles = new Seq<>();
        public final boolean touchesOccupied;
        public final boolean touchesProtected;

        PasteValidation(boolean ok, Seq<String> errors, Seq<String> warnings, Seq<Point2> affected,
                        boolean touchesOccupied, boolean touchesProtected) {
            this.ok = ok;
            this.errors.addAll(errors);
            this.warnings.addAll(warnings);
            this.affectedTiles.addAll(affected);
            this.touchesOccupied = touchesOccupied;
            this.touchesProtected = touchesProtected;
        }
    }

    public static final class CapturedBuilding {
        public final Block block;
        public final int rx;
        public final int ry;
        public final int rotation;
        public final Team team;
        public final Object config;
        public final ObjectMap<Item, Integer> items = new ObjectMap<>();
        public final ObjectMap<Liquid, Float> liquids = new ObjectMap<>();
        public final Seq<Point2> powerLinksRel = new Seq<>();
        public final boolean configSupported;
        public final String configWarning;

        CapturedBuilding(Block block, int rx, int ry, int rotation, Team team, Object config,
                         boolean configSupported, String configWarning) {
            this.block = block;
            this.rx = rx;
            this.ry = ry;
            this.rotation = rotation & 3;
            this.team = team != null ? team : Team.sharded;
            this.config = config;
            this.configSupported = configSupported;
            this.configWarning = configWarning;
        }

        CapturedBuilding copyWith(int newRx, int newRy, int newRot, Object newConfig, Seq<Point2> newLinks) {
            CapturedBuilding c = new CapturedBuilding(block, newRx, newRy, newRot, team, newConfig, configSupported, configWarning);
            for (var e : items.entries()) c.items.put(e.key, e.value);
            for (var e : liquids.entries()) c.liquids.put(e.key, e.value);
            c.powerLinksRel.addAll(newLinks);
            return c;
        }
    }

    public static final class ClipboardData {
        public final String name;
        public final int width;
        public final int height;
        public final Seq<CapturedBuilding> entries;
        public final Schematic schematic;
        public final Seq<String> warnings;

        ClipboardData(String name, int width, int height, Seq<CapturedBuilding> entries, Schematic schematic, Seq<String> warnings) {
            this.name = name;
            this.width = width;
            this.height = height;
            this.entries = entries;
            this.schematic = schematic;
            this.warnings = warnings;
        }
    }

    private static final class TileSnapshot {
        final int x, y;
        final Floor floor;
        final byte floorData;
        final Block overlay;
        final byte overlayData;
        final Block block;
        final byte data;
        final int extraData;
        final boolean isCenter;
        final Team team;
        final int rotation;
        final Object config;
        final boolean hasConfig;
        final ObjectMap<Item, Integer> items;
        final ObjectMap<Liquid, Float> liquids;
        final IntSeq powerLinks;

        TileSnapshot(Tile t) {
            this.x = t.x;
            this.y = t.y;
            this.floor = t.floor();
            this.floorData = t.floorData;
            this.overlay = t.overlay();
            this.overlayData = t.overlayData;
            this.block = t.block();
            this.data = t.data;
            this.extraData = t.extraData;
            this.isCenter = t.isCenter();
            if (t.build != null && t.isCenter()) {
                this.team = t.team();
                this.rotation = t.build.rotation;
                Object rawCfg = safeConfig(t.build);
                this.config = cloneConfigValue(rawCfg);
                this.hasConfig = rawCfg != null;
                this.items = new ObjectMap<>();
                if (t.build.items != null) {
                    t.build.items.each((item, amount) -> {
                        if (amount > 0) this.items.put(item, amount);
                    });
                }
                this.liquids = new ObjectMap<>();
                if (t.build.liquids != null) {
                    t.build.liquids.each((liq, amount) -> {
                        if (amount > 0.0001f) this.liquids.put(liq, amount);
                    });
                }
                this.powerLinks = new IntSeq();
                if (t.build.power != null && t.build.power.links != null) {
                    this.powerLinks.addAll(t.build.power.links);
                }
            } else {
                this.team = Team.derelict;
                this.rotation = 0;
                this.config = null;
                this.hasConfig = false;
                this.items = null;
                this.liquids = null;
                this.powerLinks = null;
            }
        }
    }

    private static final class UndoCommand {
        final String label;
        final Seq<TileSnapshot> before;
        final Seq<TileSnapshot> after;

        UndoCommand(String label, Seq<TileSnapshot> before, Seq<TileSnapshot> after) {
            this.label = label;
            this.before = before;
            this.after = after;
        }
    }

    public static final class PendingAction {
        public final String label;
        public final CatalogKind kind;
        public final Block brush;
        public final Seq<Point2> tiles;
        public final boolean protectOccupied;
        public final boolean allowDestructive;

        PendingAction(String label, CatalogKind kind, Block brush, Seq<Point2> tiles,
                      boolean protectOccupied, boolean allowDestructive) {
            this.label = label;
            this.kind = kind;
            this.brush = brush;
            this.tiles = tiles;
            this.protectOccupied = protectOccupied;
            this.allowDestructive = allowDestructive;
        }
    }

    private static final Seq<UndoCommand> undoStack = new Seq<>();
    private static final Seq<UndoCommand> redoStack = new Seq<>();
    private static final Seq<CheckpointInfo> checkpoints = new Seq<>();
    private static final Seq<Point2> previewTiles = new Seq<>();
    private static CheckpointInfo currentWorldCheckpoint = null;
    private static PendingAction pendingAction = null;
    private static ClipboardData activeClipboard = null;
    private static int clipboardRotation = 0;
    private static boolean worldEditSuppressReset = false;

    private WorldEditEngine() {}

    public static boolean isWorldEditAllowed() {
        return unavailableReason() == null;
    }

    public static String unavailableReason() {
        if (Vars.state == null || !Vars.state.isGame()) return "Enter a world first.";
        if (Vars.net != null && Vars.net.active()) return "Terrain/base batch edits are offline-only to prevent multiplayer desync.";
        if (!PlayModePolicy.isAllowed(PlayModePolicy.Action.WORLD_CHEATS)) {
            return "Blocked in " + PlayModePolicy.currentMode().title + " mode (switch to Unrestricted).";
        }
        return null;
    }

    public static Fi checkpointDirectory() {
        Fi base = Vars.saveDirectory != null ? Vars.saveDirectory : new Fi("saves");
        Fi dir = base.child("hackustry-checkpoints");
        dir.mkdirs();
        return dir;
    }

    /** Creates a named checkpoint in a separate save slot (or isolated file when headless) and verifies readability. */
    public static CheckpointInfo createCheckpoint(String rawName) {
        String name = (rawName == null || rawName.trim().isEmpty()) ? "Checkpoint" : rawName.trim();
        String slug = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "-").replaceAll("^-+|-+$", "");
        if (slug.isEmpty()) slug = "checkpoint";
        long now = Time.millis();
        int wave = Vars.state != null ? Vars.state.wave : 0;
        int w = Vars.world != null ? Vars.world.width() : 0;
        int h = Vars.world != null ? Vars.world.height() : 0;

        boolean slotBacked = false;
        Fi file;
        try {
            if (!Vars.headless && Vars.control != null && Vars.control.saves != null) {
                Saves.SaveSlot slot = Vars.control.saves.addSave("CP: " + name);
                file = slot.file;
                slotBacked = true;
            } else {
                file = checkpointDirectory().child(slug + "-" + now + ".msav");
                SaveIO.save(file);
            }
        } catch (Throwable t) {
            CheckpointInfo failed = new CheckpointInfo("cp-" + now, name, null, now, wave, w, h, false, false, t.getMessage());
            checkpoints.add(failed);
            return failed;
        }

        String verifyErr = verifyCheckpointFile(file);
        boolean ok = verifyErr == null;
        CheckpointInfo info = new CheckpointInfo("cp-" + now, name, file, now, wave, w, h, ok, slotBacked, verifyErr);
        checkpoints.add(info);
        if (ok) currentWorldCheckpoint = info;
        return info;
    }

    /** Verifies a checkpoint file exists, is non-empty, passes SaveIO.isSaveValid, and yields readable metadata. */
    public static String verifyCheckpointFile(Fi file) {
        if (file == null || !file.exists()) return "Checkpoint file missing.";
        if (file.length() <= 0) return "Checkpoint file is empty.";
        try {
            if (!SaveIO.isSaveValid(file)) return "SaveIO rejected checkpoint header/stream.";
            SaveMeta meta = SaveIO.getMeta(file);
            if (meta == null) return "Checkpoint metadata could not be read.";
            return null;
        } catch (Throwable t) {
            return "Checkpoint read failed: " + t.getMessage();
        }
    }

    public static boolean hasVerifiedCheckpoint() {
        return currentWorldCheckpoint != null && currentWorldCheckpoint.verified
            && currentWorldCheckpoint.file != null && currentWorldCheckpoint.file.exists();
    }

    public static CheckpointInfo lastCheckpoint() {
        return currentWorldCheckpoint;
    }

    public static Seq<CheckpointInfo> listCheckpoints() {
        return checkpoints;
    }

    /** Restores a checkpoint into a separate clearly named copy without touching the original checkpoint or active world. */
    public static CheckpointInfo restoreIntoCopy(CheckpointInfo source, String rawCopyName) {
        if (source == null || source.file == null) {
            return new CheckpointInfo("copy-err", rawCopyName, null, Time.millis(), 0, 0, 0, false, false, "No checkpoint selected.");
        }
        String srcErr = verifyCheckpointFile(source.file);
        if (srcErr != null) {
            return new CheckpointInfo("copy-err", rawCopyName, null, Time.millis(), 0, 0, 0, false, false, srcErr);
        }
        String copyName = (rawCopyName == null || rawCopyName.trim().isEmpty())
            ? source.name + " (Restored Copy)" : rawCopyName.trim();
        String slug = copyName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "-").replaceAll("^-+|-+$", "");
        if (slug.isEmpty()) slug = "restored-copy";
        long now = Time.millis();
        Fi copyFile = checkpointDirectory().child(slug + "-" + now + ".msav");
        source.file.copyTo(copyFile);

        boolean slotBacked = false;
        Fi resultFile = copyFile;
        if (!Vars.headless && Vars.control != null && Vars.control.saves != null) {
            try {
                Saves.SaveSlot imported = Vars.control.saves.importSave(copyFile);
                imported.setName(copyName);
                resultFile = imported.file;
                slotBacked = true;
            } catch (Throwable t) {
                return new CheckpointInfo("copy-" + now, copyName, copyFile, now, source.wave, source.width, source.height,
                    false, false, "Import copy failed: " + t.getMessage());
            }
        }
        String verifyErr = verifyCheckpointFile(resultFile);
        return new CheckpointInfo("copy-" + now, copyName, resultFile, now, source.wave, source.width, source.height,
            verifyErr == null, slotBacked, verifyErr);
    }

    /** Loads a verified checkpoint into the current active world (offline only). */
    public static OpResult loadCheckpoint(CheckpointInfo cp) {
        if (Vars.net != null && Vars.net.active()) return OpResult.fail("Cannot load checkpoint during multiplayer.");
        if (cp == null || cp.file == null) return OpResult.fail("No checkpoint selected.");
        String err = verifyCheckpointFile(cp.file);
        if (err != null) return OpResult.fail(err);
        try {
            worldEditSuppressReset = true;
            SaveIO.load(cp.file);
            if (Vars.state != null) Vars.state.set(GameState.State.playing);
            undoStack.clear();
            redoStack.clear();
            pendingAction = null;
            previewTiles.clear();
            currentWorldCheckpoint = cp;
            return OpResult.ok("Loaded checkpoint '" + cp.name + "'.", 0);
        } catch (Throwable t) {
            return OpResult.fail("Failed to load checkpoint: " + t.getMessage());
        } finally {
            worldEditSuppressReset = false;
        }
    }

    // ---- Catalog search (no 40-floor cap!) ----

    public static String modIdOf(Block b) {
        return (b != null && b.minfo != null && b.minfo.mod != null) ? b.minfo.mod.name : "vanilla";
    }

    public static Seq<String> registeredMods() {
        ObjectSet<String> set = new ObjectSet<>();
        set.add("vanilla");
        for (Block b : Vars.content.blocks()) {
            set.add(modIdOf(b));
        }
        Seq<String> out = set.toSeq();
        out.sort();
        return out;
    }

    public static Seq<Block> searchCatalog(CatalogKind kind, String query, String modFilter) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        String mf = (modFilter == null || modFilter.trim().isEmpty() || modFilter.equalsIgnoreCase("All"))
            ? null : modFilter.trim();
        Seq<Block> out = new Seq<>();
        for (Block b : Vars.content.blocks()) {
            if (b == null) continue;
            boolean match = switch (kind) {
                case FLOOR -> (b instanceof Floor) && !(b instanceof OverlayFloor);
                case ORE -> b instanceof OverlayFloor;
                case POOL -> (b instanceof Floor f) && f.isLiquid;
                case BLOCK -> !(b instanceof Floor) && b != Blocks.air && !b.isAir();
            };
            if (!match) continue;
            if (mf != null && !modIdOf(b).equalsIgnoreCase(mf)) continue;
            if (!q.isEmpty()) {
                String loc = b.localizedName != null ? b.localizedName.toLowerCase(Locale.ROOT) : "";
                String name = b.name != null ? b.name.toLowerCase(Locale.ROOT) : "";
                String mod = modIdOf(b).toLowerCase(Locale.ROOT);
                if (!loc.contains(q) && !name.contains(q) && !mod.contains(q)) continue;
            }
            out.add(b);
        }
        return out;
    }

    // ---- Brush shapes, seeded veins & seeded lakes ----

    public static Seq<Point2> previewBrushTiles(BrushShape shape, int x0, int y0, int x1, int y1,
                                                int radius, Seq<Point2> freehandPts) {
        IntSet seen = new IntSet();
        Seq<Point2> out = new Seq<>();
        int r = Math.max(0, Math.min(24, radius));

        switch (shape) {
            case SQUARE -> {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dy = -r; dy <= r; dy++) addInBounds(x0 + dx, y0 + dy, seen, out);
                }
            }
            case CIRCLE -> {
                int r2 = r * r;
                for (int dx = -r; dx <= r; dx++) {
                    for (int dy = -r; dy <= r; dy++) {
                        if (dx * dx + dy * dy <= r2) addInBounds(x0 + dx, y0 + dy, seen, out);
                    }
                }
            }
            case RECTANGLE -> {
                int minX = Math.min(x0, x1), maxX = Math.max(x0, x1);
                int minY = Math.min(y0, y1), maxY = Math.max(y0, y1);
                for (int x = minX; x <= maxX; x++) {
                    for (int y = minY; y <= maxY; y++) addInBounds(x, y, seen, out);
                }
            }
            case LINE -> {
                int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
                int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
                int err = dx - dy;
                int cx = x0, cy = y0;
                int guard = 0;
                while (guard++ < 4096) {
                    for (int bx = -r; bx <= r; bx++) {
                        for (int by = -r; by <= r; by++) {
                            if (bx * bx + by * by <= r * r) addInBounds(cx + bx, cy + by, seen, out);
                        }
                    }
                    if (cx == x1 && cy == y1) break;
                    int e2 = 2 * err;
                    if (e2 > -dy) { err -= dy; cx += sx; }
                    if (e2 < dx) { err += dx; cy += sy; }
                }
            }
            case FREEHAND -> {
                if (freehandPts != null) {
                    for (Point2 p : freehandPts) {
                        if (p == null) continue;
                        for (int dx = -r; dx <= r; dx++) {
                            for (int dy = -r; dy <= r; dy++) {
                                if (dx * dx + dy * dy <= r * r) addInBounds(p.x + dx, p.y + dy, seen, out);
                            }
                        }
                    }
                }
            }
        }
        return out;
    }

    /** Seeded organic ore vein generator — deterministic per seed and clipped safely to map bounds. */
    public static Seq<Point2> previewVeinTiles(int cx, int cy, int radius, long seed, float density) {
        IntSet seen = new IntSet();
        Seq<Point2> out = new Seq<>();
        int r = Math.max(1, Math.min(20, radius));
        float d = Mathf.clamp(density, 0.1f, 1f);
        Rand rand = new Rand(seed);
        float p1 = rand.nextFloat() * Mathf.PI2;
        float p2 = rand.nextFloat() * Mathf.PI2;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                float dist = Mathf.dst(dx, dy) / r;
                if (dist > 1.05f) continue;
                float ang = Mathf.atan2(dy, dx);
                float wave = 0.72f + 0.22f * Mathf.sin(ang * 3f + p1) + 0.14f * Mathf.cos(ang * 5f + p2);
                if (dist <= wave && rand.chance(Mathf.clamp(d * (1.25f - dist * 0.55f), 0.05f, 1f))) {
                    addInBounds(cx + dx, cy + dy, seen, out);
                }
            }
        }
        return out;
    }

    /** Seeded organic liquid lake generator — deterministic per seed and clipped safely to map bounds. */
    public static Seq<Point2> previewLakeTiles(int cx, int cy, int radius, long seed) {
        IntSet seen = new IntSet();
        Seq<Point2> out = new Seq<>();
        int r = Math.max(1, Math.min(24, radius));
        Rand rand = new Rand(seed);
        float p1 = rand.nextFloat() * Mathf.PI2;
        float p2 = rand.nextFloat() * Mathf.PI2;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                float dist = Mathf.dst(dx, dy) / r;
                float ang = Mathf.atan2(dy, dx);
                float edge = 0.78f + 0.18f * Mathf.sin(ang * 2f + p1) + 0.12f * Mathf.cos(ang * 4f + p2);
                if (dist <= edge) {
                    addInBounds(cx + dx, cy + dy, seen, out);
                }
            }
        }
        return out;
    }

    private static void addInBounds(int x, int y, IntSet seen, Seq<Point2> out) {
        if (Vars.world == null || x < 0 || y < 0 || x >= Vars.world.width() || y >= Vars.world.height()) return;
        int packed = Point2.pack(x, y);
        if (seen.add(packed)) out.add(new Point2(x, y));
    }

    // ---- Mobile confirmation / preview staging ----

    public static void setActivePreviewTiles(Seq<Point2> tiles) {
        previewTiles.clear();
        if (tiles != null) previewTiles.addAll(tiles);
    }

    public static void clearActivePreviewTiles() {
        previewTiles.clear();
    }

    public static PendingAction stagePreview(String label, Seq<Point2> tiles, Block brush, CatalogKind kind,
                                             boolean protectOccupied, boolean allowDestructive) {
        Seq<Point2> safe = tiles != null ? new Seq<>(tiles) : new Seq<>();
        pendingAction = new PendingAction(label, kind, brush, safe, protectOccupied, allowDestructive);
        setActivePreviewTiles(safe);
        return pendingAction;
    }

    public static PendingAction pendingPreview() {
        return pendingAction;
    }

    public static OpResult commitPending() {
        if (pendingAction == null) return OpResult.fail("No pending edit preview.");
        PendingAction p = pendingAction;
        pendingAction = null;
        previewTiles.clear();
        return paintTiles(p.tiles, p.brush, p.kind, p.label, p.protectOccupied, p.allowDestructive);
    }

    public static void cancelPending() {
        pendingAction = null;
        previewTiles.clear();
    }

    public static void drawPreview() {
        if (Vars.headless || previewTiles.isEmpty()) return;
        Draw.color(Color.valueOf("3df5e6"), 0.45f);
        Lines.stroke(1.2f);
        int limit = Math.min(previewTiles.size, 600);
        for (int i = 0; i < limit; i++) {
            Point2 p = previewTiles.get(i);
            Lines.rect(p.x * Vars.tilesize - Vars.tilesize / 2f, p.y * Vars.tilesize - Vars.tilesize / 2f,
                Vars.tilesize, Vars.tilesize);
        }
        Draw.reset();
    }

    // ---- Painting with protection + grouped Undo ----

    public static boolean isProtectedTile(Tile t) {
        if (t == null) return false;
        if (t.overlay() == Blocks.spawn) return true;
        if (t.block() instanceof CoreBlock) return true;
        return t.build != null && t.build.block instanceof CoreBlock;
    }

    public static OpResult paintTiles(Seq<Point2> coords, Block brush, CatalogKind kind,
                                      String label, boolean protectOccupied) {
        return paintTiles(coords, brush, kind, label, protectOccupied, false);
    }

    public static OpResult paintTiles(Seq<Point2> coords, Block brush, CatalogKind kind,
                                      String label, boolean protectOccupied, boolean allowDestructive) {
        String err = unavailableReason();
        if (err != null) return OpResult.fail(err);
        if (coords == null || coords.isEmpty()) return OpResult.fail("No valid in-bounds tiles selected.");
        if (brush == null && kind != CatalogKind.ORE) return OpResult.fail("No brush block selected.");

        // Check whether stroke touches protected/occupied tiles.
        Seq<Tile> targets = new Seq<>();
        IntSet seen = new IntSet();
        int skippedProtected = 0;
        int skippedOccupied = 0;
        boolean touchesDestructive = false;

        for (Point2 p : coords) {
            if (p == null) continue;
            Tile t = Vars.world.tile(p.x, p.y);
            if (t == null || !seen.add(Point2.pack(t.x, t.y))) continue;
            boolean prot = isProtectedTile(t);
            boolean occ = t.build != null || (!t.block().isAir() && !(t.block() instanceof Floor));
            if (prot && !allowDestructive) {
                skippedProtected++;
                continue;
            }
            if (occ && protectOccupied && (kind == CatalogKind.BLOCK || kind == CatalogKind.POOL) && brush != t.block()) {
                skippedOccupied++;
                continue;
            }
            if (prot || (kind == CatalogKind.BLOCK && occ) || (kind == CatalogKind.POOL && occ)) {
                touchesDestructive = true;
            }
            targets.add(t);
        }

        if (targets.isEmpty()) {
            return OpResult.fail("All target tiles were protected/occupied (skipped protected=" + skippedProtected
                + ", occupied=" + skippedOccupied + ").");
        }
        if (touchesDestructive && allowDestructive && !hasVerifiedCheckpoint()) {
            return OpResult.fail("Create and verify a checkpoint before destructive edits over cores, spawns, or occupied buildings.");
        }

        // Capture full center snapshots for any buildings affected by BLOCK/POOL edits.
        IntMap<Tile> snapshotTiles = new IntMap<>();
        for (Tile t : targets) {
            snapshotTiles.put(Point2.pack(t.x, t.y), t);
            if (t.build != null && t.build.tile != null) {
                Tile c = t.build.tile;
                snapshotTiles.put(Point2.pack(c.x, c.y), c);
                addFootprintTiles(c, t.build.block, snapshotTiles);
            }
        }

        Seq<TileSnapshot> before = captureSnapshots(snapshotTiles.values());
        int changed = 0;
        Team playerTeam = Vars.player != null ? Vars.player.team() : Team.sharded;
        for (Tile t : targets) {
            switch (kind) {
                case FLOOR -> {
                    if (brush instanceof Floor f && t.floor() != f) {
                        t.setFloor(f);
                        changed++;
                    }
                }
                case POOL -> {
                    if (brush instanceof Floor f && f.isLiquid && t.floor() != f) {
                        t.setFloor(f);
                        t.setOverlay(Blocks.air);
                        changed++;
                    }
                }
                case ORE -> {
                    Block targetOv = (brush == null || brush == Blocks.air) ? Blocks.air : brush;
                    if (t.overlay() != targetOv) {
                        t.setOverlay(targetOv);
                        changed++;
                    }
                }
                case BLOCK -> {
                    if (brush == Blocks.air) {
                        if (!t.block().isAir()) {
                            t.setBlock(Blocks.air);
                            changed++;
                        }
                    } else if (brush.size == 1) {
                        t.setBlock(brush, playerTeam, 0);
                        changed++;
                    }
                }
            }
        }
        if (changed == 0) {
            return OpResult.ok("No tiles changed (already matched target).", 0);
        }

        Seq<TileSnapshot> after = captureSnapshots(snapshotTiles.values());
        pushUndo(new UndoCommand(label != null ? label : "Paint " + (brush != null ? brush.localizedName : "air"), before, after));

        Seq<String> warnings = new Seq<>();
        if (skippedProtected > 0) warnings.add("Skipped " + skippedProtected + " protected core/spawn tile(s).");
        if (skippedOccupied > 0) warnings.add("Skipped " + skippedOccupied + " occupied tile(s).");
        return OpResult.ok("Updated " + changed + " tile(s).", changed, warnings);
    }

    /** Undoable single-block placement for BlocksDialog ("Place Near Player"). */
    public static OpResult placeBlockUndoable(Block block, Team team, int tx, int ty, int rotation, boolean protectOccupied) {
        String err = unavailableReason();
        if (err != null) return OpResult.fail(err);
        if (block == null || Vars.world == null) return OpResult.fail("Invalid block or world.");
        Seq<Point2> fp = footprintCoords(tx, ty, block);
        IntMap<Tile> snapMap = new IntMap<>();
        for (Point2 p : fp) {
            Tile t = Vars.world.tile(p.x, p.y);
            if (t == null) return OpResult.fail("Placement footprint extends outside map bounds.");
            if (isProtectedTile(t)) return OpResult.fail("Placement blocked by protected core or spawn marker at (" + p.x + ", " + p.y + ").");
            if (protectOccupied && (t.build != null || (!t.block().isAir() && !(t.block() instanceof Floor)))) {
                return OpResult.fail("Placement blocked by occupied tile at (" + p.x + ", " + p.y + ").");
            }
            snapMap.put(Point2.pack(t.x, t.y), t);
            if (t.build != null && t.build.tile != null) {
                addFootprintTiles(t.build.tile, t.build.block, snapMap);
            }
        }
        Seq<TileSnapshot> before = captureSnapshots(snapMap.values());
        Tile center = Vars.world.tile(tx, ty);
        center.setBlock(block, team != null ? team : Team.sharded, rotation & 3);
        Seq<TileSnapshot> after = captureSnapshots(snapMap.values());
        pushUndo(new UndoCommand("Place " + block.localizedName, before, after));
        return OpResult.ok("Placed " + block.localizedName + " at (" + tx + ", " + ty + ")", fp.size);
    }

    // ---- Base selection, schematic copy/paste/rotate/move/replace ----

    public static ClipboardData captureBase(int x0, int y0, int x1, int y1, String name) {
        int minX = Math.min(x0, x1), maxX = Math.max(x0, x1);
        int minY = Math.min(y0, y1), maxY = Math.max(y0, y1);
        Seq<CapturedBuilding> entries = new Seq<>();
        Seq<String> warnings = new Seq<>();
        ObjectSet<Building> seenBuilds = new ObjectSet<>();

        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                Tile t = Vars.world.tile(x, y);
                if (t == null || t.build == null || !t.isCenter()) continue;
                Building b = t.build;
                if (!seenBuilds.add(b)) continue;
                Object rawCfg = safeConfig(b);
                boolean cfgOk = isConfigPortable(rawCfg);
                String warn = null;
                if (rawCfg != null && !cfgOk) {
                    warn = b.block.localizedName + " at (" + t.x + "," + t.y + ") has non-schematic config type: " + rawCfg.getClass().getSimpleName();
                    warnings.add(warn);
                }
                CapturedBuilding cb = new CapturedBuilding(
                    b.block, t.x - minX, t.y - minY, b.rotation, b.team,
                    cfgOk ? cloneConfigValue(rawCfg) : null, cfgOk, warn
                );
                if (b.items != null) {
                    b.items.each((item, amount) -> {
                        if (amount > 0) cb.items.put(item, amount);
                    });
                }
                if (b.liquids != null) {
                    b.liquids.each((liq, amount) -> {
                        if (amount > 0.0001f) cb.liquids.put(liq, amount);
                    });
                }
                if (b.power != null && b.power.links != null) {
                    for (int i = 0; i < b.power.links.size; i++) {
                        int packed = b.power.links.get(i);
                        int lx = Point2.x(packed), ly = Point2.y(packed);
                        // Keep relative offset; paste checks whether linked target stays valid.
                        cb.powerLinksRel.add(new Point2(lx - t.x, ly - t.y));
                    }
                }
                entries.add(cb);
            }
        }
        int w = Math.max(1, maxX - minX + 1);
        int h = Math.max(1, maxY - minY + 1);
        StringMap tags = new StringMap();
        tags.put("name", name != null ? name : "Selection");
        Seq<Stile> stiles = new Seq<>();
        for (CapturedBuilding cb : entries) {
            stiles.add(new Stile(cb.block, cb.rx, cb.ry, cloneConfigValue(cb.config), (byte) cb.rotation));
        }
        Schematic schem = new Schematic(stiles, tags, w, h);
        ClipboardData data = new ClipboardData(tags.get("name"), w, h, entries, schem, warnings);
        activeClipboard = data;
        clipboardRotation = 0;
        return data;
    }

    public static ClipboardData activeClipboard() {
        return activeClipboard;
    }

    public static int clipboardRotation() {
        return clipboardRotation;
    }

    public static void setClipboardRotation(int steps) {
        clipboardRotation = ((steps % 4) + 4) % 4;
    }

    /** Exact sizeOffset-aware CCW rotation for all block footprints (1x1, 2x2, 3x3, 4x4+). */
    public static ClipboardData rotateClipboard(ClipboardData clip, int steps) {
        if (clip == null) return null;
        int rot = ((steps % 4) + 4) % 4;
        if (rot == 0) return clip;

        Seq<CapturedBuilding> cur = clip.entries;
        for (int s = 0; s < rot; s++) {
            Seq<CapturedBuilding> next = new Seq<>();
            for (CapturedBuilding cb : cur) {
                int off = cb.block.sizeOffset;
                int sz = cb.block.size;
                int nrx = -cb.ry - 2 * off - sz + 1;
                int nry = cb.rx;
                int nrot = (cb.rotation + 1) & 3;
                Object ncfg = rotateConfig(cb.config);
                Seq<Point2> nlinks = new Seq<>();
                for (Point2 p : cb.powerLinksRel) nlinks.add(new Point2(-p.y, p.x));
                next.add(cb.copyWith(nrx, nry, nrot, ncfg, nlinks));
            }
            cur = next;
        }
        // Normalize so rotated bounding box starts at (0, 0).
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
        for (CapturedBuilding cb : cur) {
            int off = cb.block.sizeOffset;
            int sz = cb.block.size;
            minX = Math.min(minX, cb.rx + off);
            minY = Math.min(minY, cb.ry + off);
            maxX = Math.max(maxX, cb.rx + off + sz - 1);
            maxY = Math.max(maxY, cb.ry + off + sz - 1);
        }
        if (cur.isEmpty()) { minX = 0; minY = 0; maxX = 0; maxY = 0; }
        Seq<CapturedBuilding> norm = new Seq<>();
        Seq<Stile> stiles = new Seq<>();
        for (CapturedBuilding cb : cur) {
            int fx = cb.rx - minX;
            int fy = cb.ry - minY;
            CapturedBuilding nc = cb.copyWith(fx, fy, cb.rotation, cb.config, cb.powerLinksRel);
            norm.add(nc);
            stiles.add(new Stile(nc.block, nc.rx, nc.ry, cloneConfigValue(nc.config), (byte) nc.rotation));
        }
        StringMap tags = new StringMap();
        tags.put("name", clip.name);
        int w = Math.max(1, maxX - minX + 1);
        int h = Math.max(1, maxY - minY + 1);
        return new ClipboardData(clip.name, w, h, norm, new Schematic(stiles, tags, w, h), new Seq<>(clip.warnings));
    }

    public static PasteValidation validatePaste(ClipboardData rawClip, int targetX, int targetY,
                                                int rotations, boolean overwriteOccupied) {
        return validatePasteInternal(rawClip, targetX, targetY, rotations, overwriteOccupied, null);
    }

    private static PasteValidation validatePasteInternal(ClipboardData rawClip, int targetX, int targetY,
                                                         int rotations, boolean overwriteOccupied,
                                                         IntSet ignoredSourcePositions) {
        Seq<String> errors = new Seq<>();
        Seq<String> warnings = new Seq<>();
        Seq<Point2> affected = new Seq<>();
        boolean touchesOccupied = false;
        boolean touchesProtected = false;
        if (rawClip == null || rawClip.entries.isEmpty()) {
            errors.add("Clipboard is empty.");
            return new PasteValidation(false, errors, warnings, affected, false, false);
        }
        ClipboardData clip = rotateClipboard(rawClip, rotations);
        warnings.addAll(clip.warnings);

        IntSet seenFp = new IntSet();
        for (CapturedBuilding cb : clip.entries) {
            int cx = targetX + cb.rx;
            int cy = targetY + cb.ry;
            for (Point2 p : footprintCoords(cx, cy, cb.block)) {
                int packed = Point2.pack(p.x, p.y);
                if (Vars.world == null || p.x < 0 || p.y < 0 || p.x >= Vars.world.width() || p.y >= Vars.world.height()) {
                    errors.add(cb.block.localizedName + " footprint out of bounds at (" + p.x + "," + p.y + ").");
                    continue;
                }
                if (!seenFp.add(packed)) {
                    errors.add("Overlapping footprint inside clipboard at (" + p.x + "," + p.y + ").");
                }
                affected.add(p);
                boolean inSource = ignoredSourcePositions != null && ignoredSourcePositions.contains(packed);
                Tile t = Vars.world.tile(p.x, p.y);
                if (!inSource && isProtectedTile(t)) {
                    touchesProtected = true;
                    errors.add("Blocked by protected core/spawn at (" + p.x + "," + p.y + ").");
                } else if (!inSource && (t.build != null || (!t.block().isAir() && !(t.block() instanceof Floor)))) {
                    touchesOccupied = true;
                    if (!overwriteOccupied) {
                        errors.add("Occupied cell at (" + p.x + "," + p.y + ") by " + t.block().localizedName + ".");
                    }
                }
            }
            if (!cb.configSupported && cb.configWarning != null) {
                warnings.add(cb.configWarning);
            }
        }
        return new PasteValidation(errors.isEmpty(), errors, warnings, affected, touchesOccupied, touchesProtected);
    }

    public static OpResult pasteBase(ClipboardData rawClip, int targetX, int targetY,
                                     int rotations, boolean overwriteOccupied) {
        String err = unavailableReason();
        if (err != null) return OpResult.fail(err);
        PasteValidation val = validatePaste(rawClip, targetX, targetY, rotations, overwriteOccupied);
        if (!val.ok) {
            return OpResult.fail("Paste rejected (" + val.errors.size + " issue(s)): " + val.errors.first());
        }
        if (val.touchesOccupied && overwriteOccupied && !hasVerifiedCheckpoint()) {
            return OpResult.fail("Create and verify a checkpoint before overwriting occupied tiles.");
        }
        ClipboardData clip = rotateClipboard(rawClip, rotations);
        IntMap<Tile> snapMap = new IntMap<>();
        for (Point2 p : val.affectedTiles) {
            Tile t = Vars.world.tile(p.x, p.y);
            if (t == null) continue;
            snapMap.put(Point2.pack(t.x, t.y), t);
            if (t.build != null && t.build.tile != null) addFootprintTiles(t.build.tile, t.build.block, snapMap);
        }
        Seq<TileSnapshot> before = captureSnapshots(snapMap.values());
        // Clear target footprints first, then place centers, then restore configs/inventories/power links.
        for (Point2 p : val.affectedTiles) {
            Tile t = Vars.world.tile(p.x, p.y);
            if (t != null && !t.block().isAir()) t.setBlock(Blocks.air);
        }
        Seq<String> warnings = new Seq<>(val.warnings);
        applyCapturedBuildings(clip.entries, targetX, targetY, warnings);
        Seq<TileSnapshot> after = captureSnapshots(snapMap.values());
        pushUndo(new UndoCommand("Paste " + clip.name, before, after));
        return OpResult.ok("Pasted " + clip.entries.size + " building(s) at (" + targetX + "," + targetY + ").",
            clip.entries.size, warnings);
    }

    /**
     * Moves a selected base atomically (zero duplication!): validates destination excluding source footprint,
     * removes source buildings cleanly, places rotated buildings with exact inventories/configs/links,
     * and records ONE grouped UndoCommand.
     */
    public static OpResult moveBase(int x0, int y0, int x1, int y1, int dstX, int dstY,
                                    int rotations, boolean overwriteOutside) {
        String err = unavailableReason();
        if (err != null) return OpResult.fail(err);
        ClipboardData clip = captureBase(x0, y0, x1, y1, "Move Selection");
        if (clip.entries.isEmpty()) return OpResult.fail("No buildings in selection.");

        // Protect cores/spawns inside source selection from being destroyed silently without checkpoint.
        IntSet sourceFootprint = new IntSet();
        boolean sourceHasProtected = false;
        int minX = Math.min(x0, x1), minY = Math.min(y0, y1);
        for (CapturedBuilding cb : clip.entries) {
            int cx = minX + cb.rx, cy = minY + cb.ry;
            if (cb.block instanceof CoreBlock) sourceHasProtected = true;
            for (Point2 p : footprintCoords(cx, cy, cb.block)) {
                sourceFootprint.add(Point2.pack(p.x, p.y));
            }
        }
        if (sourceHasProtected) {
            return OpResult.fail("Refused to move a Core block.");
        }

        PasteValidation val = validatePasteInternal(clip, dstX, dstY, rotations, overwriteOutside, sourceFootprint);
        if (!val.ok) {
            return OpResult.fail("Move rejected: " + val.errors.first());
        }
        if (val.touchesOccupied && overwriteOutside && !hasVerifiedCheckpoint()) {
            return OpResult.fail("Create and verify a checkpoint before overwriting buildings outside the selection.");
        }

        ClipboardData rotated = rotateClipboard(clip, rotations);
        IntMap<Tile> snapMap = new IntMap<>();
        IntSet.IntSetIterator sit = sourceFootprint.iterator();
        while (sit.hasNext) {
            int packed = sit.next();
            Tile t = Vars.world.tile(Point2.x(packed), Point2.y(packed));
            if (t != null) snapMap.put(packed, t);
        }
        for (Point2 p : val.affectedTiles) {
            Tile t = Vars.world.tile(p.x, p.y);
            if (t != null) {
                snapMap.put(Point2.pack(t.x, t.y), t);
                if (t.build != null && t.build.tile != null) addFootprintTiles(t.build.tile, t.build.block, snapMap);
            }
        }

        Seq<TileSnapshot> before = captureSnapshots(snapMap.values());
        // Pass 1: erase ALL source buildings + any overwritten destination tiles first (zero duplication!).
        sit = sourceFootprint.iterator();
        while (sit.hasNext) {
            int packed = sit.next();
            Tile t = Vars.world.tile(Point2.x(packed), Point2.y(packed));
            if (t != null && !t.block().isAir()) t.setBlock(Blocks.air);
        }
        for (Point2 p : val.affectedTiles) {
            Tile t = Vars.world.tile(p.x, p.y);
            if (t != null && !t.block().isAir()) t.setBlock(Blocks.air);
        }

        // Pass 2: paste rotated buildings & restore inventories/configs/links cleanly.
        Seq<String> warnings = new Seq<>(val.warnings);
        applyCapturedBuildings(rotated.entries, dstX, dstY, warnings);
        Seq<TileSnapshot> after = captureSnapshots(snapMap.values());
        pushUndo(new UndoCommand("Move " + clip.entries.size + " building(s)", before, after));
        return OpResult.ok("Moved " + clip.entries.size + " building(s) to (" + dstX + "," + dstY + ").",
            clip.entries.size, warnings);
    }

    public static OpResult replaceBlockInRegion(int x0, int y0, int x1, int y1, Block from, Block to) {
        String err = unavailableReason();
        if (err != null) return OpResult.fail(err);
        if (from == null || to == null) return OpResult.fail("Select both source and target blocks.");
        if (from instanceof CoreBlock || to instanceof CoreBlock) {
            return OpResult.fail("Refused to bulk-replace Core blocks.");
        }
        if (from.size != to.size) {
            return OpResult.fail("Footprint mismatch: " + from.size + "x" + from.size + " cannot replace " + to.size + "x" + to.size + ".");
        }
        int minX = Math.min(x0, x1), maxX = Math.max(x0, x1);
        int minY = Math.min(y0, y1), maxY = Math.max(y0, y1);
        Seq<Tile> centers = new Seq<>();
        IntMap<Tile> snapMap = new IntMap<>();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                Tile t = Vars.world.tile(x, y);
                if (t != null && t.build != null && t.isCenter() && t.block() == from) {
                    centers.add(t);
                    snapMap.put(Point2.pack(t.x, t.y), t);
                    addFootprintTiles(t, from, snapMap);
                }
            }
        }
        if (centers.isEmpty()) return OpResult.ok("No matching " + from.localizedName + " found.", 0);
        Seq<TileSnapshot> before = captureSnapshots(snapMap.values());
        for (Tile t : centers) {
            Team tm = t.team();
            int rot = t.build.rotation;
            t.setBlock(to, tm, rot);
        }
        Seq<TileSnapshot> after = captureSnapshots(snapMap.values());
        pushUndo(new UndoCommand("Replace " + from.localizedName + " -> " + to.localizedName, before, after));
        return OpResult.ok("Replaced " + centers.size + " block(s).", centers.size);
    }

    private static void applyCapturedBuildings(Seq<CapturedBuilding> entries, int originX, int originY, Seq<String> warnings) {
        Seq<Building> placed = new Seq<>();
        for (CapturedBuilding cb : entries) {
            Tile center = Vars.world.tile(originX + cb.rx, originY + cb.ry);
            if (center == null) continue;
            center.setBlock(cb.block, cb.team, cb.rotation);
            placed.add(center.build);
        }
        // Pass 2: restore inventories, configs, and valid relative power links after every target building exists!
        for (int i = 0; i < entries.size; i++) {
            CapturedBuilding cb = entries.get(i);
            Building b = placed.get(i);
            if (b == null) continue;
            if (b.items != null && !cb.items.isEmpty()) {
                b.items.clear();
                for (var e : cb.items.entries()) b.items.set(e.key, e.value);
            }
            if (b.liquids != null && !cb.liquids.isEmpty()) {
                b.liquids.clear();
                for (var e : cb.liquids.entries()) b.liquids.set(e.key, e.value);
            }
            if (cb.configSupported && cb.config != null) {
                try {
                    b.configureAny(cloneConfigValue(cb.config));
                } catch (Throwable t) {
                    warnings.add("Config restore skipped for " + cb.block.localizedName + ": " + t.getMessage());
                }
            }
            if (b.power != null && b.power.links != null && !cb.powerLinksRel.isEmpty()) {
                b.power.links.clear();
                for (Point2 rel : cb.powerLinksRel) {
                    Tile target = Vars.world.tile(b.tileX() + rel.x, b.tileY() + rel.y);
                    if (target != null && target.build != null && target.build.power != null) {
                        int tp = target.build.pos();
                        if (!b.power.links.contains(tp)) b.power.links.add(tp);
                        int bp = b.pos();
                        if (!target.build.power.links.contains(bp)) target.build.power.links.add(bp);
                    } else {
                        warnings.add("Power link dropped for " + cb.block.localizedName + " (no target at offset " + rel.x + "," + rel.y + ").");
                    }
                }
            }
        }
    }

    // ---- Bounded Undo / Redo ----

    private static void pushUndo(UndoCommand cmd) {
        undoStack.add(cmd);
        while (undoStack.size > MAX_UNDO) {
            undoStack.remove(0);
        }
        redoStack.clear();
    }

    public static boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public static boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public static int undoCount() {
        return undoStack.size;
    }

    public static int redoCount() {
        return redoStack.size;
    }

    public static String lastUndoLabel() {
        return undoStack.isEmpty() ? null : undoStack.peek().label;
    }

    public static OpResult undo() {
        String err = unavailableReason();
        if (err != null) return OpResult.fail(err);
        if (undoStack.isEmpty()) return OpResult.fail("Nothing to undo.");
        UndoCommand cmd = undoStack.pop();
        applySnapshots(cmd.before);
        redoStack.add(cmd);
        return OpResult.ok("Undid: " + cmd.label, cmd.before.size);
    }

    public static OpResult redo() {
        String err = unavailableReason();
        if (err != null) return OpResult.fail(err);
        if (redoStack.isEmpty()) return OpResult.fail("Nothing to redo.");
        UndoCommand cmd = redoStack.pop();
        applySnapshots(cmd.after);
        undoStack.add(cmd);
        return OpResult.ok("Redid: " + cmd.label, cmd.after.size);
    }

    private static Seq<TileSnapshot> captureSnapshots(Iterable<Tile> tiles) {
        Seq<TileSnapshot> out = new Seq<>();
        for (Tile t : tiles) {
            if (t != null) out.add(new TileSnapshot(t));
        }
        return out;
    }

    private static void applySnapshots(Seq<TileSnapshot> snaps) {
        // Pass 1: restore floor/floorData/overlay/overlayData and clear buildings cleanly.
        for (TileSnapshot s : snaps) {
            Tile t = Vars.world.tile(s.x, s.y);
            if (t == null) continue;
            if (!t.block().isAir()) t.setBlock(Blocks.air);
            if (s.floor != null) t.setFloor(s.floor);
            t.floorData = s.floorData;
            t.setOverlay(s.overlay != null ? s.overlay : Blocks.air);
            t.overlayData = s.overlayData;
        }
        // Pass 2: restore center blocks.
        Seq<TileSnapshot> centers = new Seq<>();
        for (TileSnapshot s : snaps) {
            if (s.isCenter && s.block != null && !s.block.isAir() && !(s.block instanceof Floor)) {
                Tile t = Vars.world.tile(s.x, s.y);
                if (t == null) continue;
                t.setBlock(s.block, s.team, s.rotation);
                t.data = s.data;
                t.extraData = s.extraData;
                centers.add(s);
            } else if (s.block == null || s.block.isAir()) {
                Tile t = Vars.world.tile(s.x, s.y);
                if (t != null) {
                    t.data = s.data;
                    t.extraData = s.extraData;
                }
            }
        }
        // Pass 3: restore inventories, configs, and power links.
        for (TileSnapshot s : centers) {
            Tile t = Vars.world.tile(s.x, s.y);
            if (t == null || t.build == null) continue;
            Building b = t.build;
            if (b.items != null && s.items != null) {
                b.items.clear();
                for (var e : s.items.entries()) b.items.set(e.key, e.value);
            }
            if (b.liquids != null && s.liquids != null) {
                b.liquids.clear();
                for (var e : s.liquids.entries()) b.liquids.set(e.key, e.value);
            }
            if (s.hasConfig && s.config != null) {
                try {
                    b.configureAny(cloneConfigValue(s.config));
                } catch (Throwable ignored) {}
            }
            if (b.power != null && b.power.links != null && s.powerLinks != null) {
                b.power.links.clear();
                b.power.links.addAll(s.powerLinks);
            }
        }
    }

    // ---- Footprint & config helpers ----

    private static Seq<Point2> footprintCoords(int cx, int cy, Block b) {
        Seq<Point2> out = new Seq<>();
        int off = b.sizeOffset;
        int sz = Math.max(1, b.size);
        for (int dx = 0; dx < sz; dx++) {
            for (int dy = 0; dy < sz; dy++) {
                out.add(new Point2(cx + off + dx, cy + off + dy));
            }
        }
        return out;
    }

    private static void addFootprintTiles(Tile center, Block b, IntMap<Tile> map) {
        if (center == null || b == null) return;
        for (Point2 p : footprintCoords(center.x, center.y, b)) {
            Tile t = Vars.world.tile(p.x, p.y);
            if (t != null) map.put(Point2.pack(t.x, t.y), t);
        }
    }

    private static Object safeConfig(Building b) {
        try {
            return b.config();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isConfigPortable(Object cfg) {
        if (cfg == null) return true;
        return cfg instanceof Integer || cfg instanceof Float || cfg instanceof Boolean || cfg instanceof String
            || cfg instanceof Item || cfg instanceof Liquid || cfg instanceof UnitType || cfg instanceof Block
            || cfg instanceof Point2 || cfg instanceof Point2[] || cfg instanceof byte[] || cfg instanceof Byte;
    }

    private static Object cloneConfigValue(Object cfg) {
        if (cfg == null) return null;
        if (cfg instanceof Point2 p) return new Point2(p.x, p.y);
        if (cfg instanceof Point2[] arr) {
            Point2[] copy = new Point2[arr.length];
            for (int i = 0; i < arr.length; i++) copy[i] = arr[i] != null ? new Point2(arr[i].x, arr[i].y) : null;
            return copy;
        }
        if (cfg instanceof byte[] arr) return Arrays.copyOf(arr, arr.length);
        return cfg;
    }

    private static Object rotateConfig(Object cfg) {
        if (cfg instanceof Point2 p) return new Point2(-p.y, p.x);
        if (cfg instanceof Point2[] arr) {
            Point2[] copy = new Point2[arr.length];
            for (int i = 0; i < arr.length; i++) copy[i] = arr[i] != null ? new Point2(-arr[i].y, arr[i].x) : null;
            return copy;
        }
        return cloneConfigValue(cfg);
    }

    public static void onWorldReset() {
        if (worldEditSuppressReset) return;
        undoStack.clear();
        redoStack.clear();
        previewTiles.clear();
        pendingAction = null;
        currentWorldCheckpoint = null;
    }
}
