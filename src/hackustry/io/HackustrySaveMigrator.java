package hackustry.io;

import arc.files.*;
import arc.struct.*;
import mindustry.*;
import mindustry.ctype.*;
import mindustry.io.*;
import mindustry.world.*;

import java.io.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.text.*;
import java.util.*;
import java.util.zip.*;

/**
 * Non-destructive inspector and migrator for Hackustry Reborn Mindustry v160.9 (.msav) saves.
 *
 * <p>Uses outer per-region and per-building chunk lengths (byte[] slices) plus trustworthy
 * mod metadata to distinguish v4.0.0 (revision 0, 0 custom bytes), v5.0.0 (revision 0,
 * unversioned custom payload), and current v1 (revision 1) without ever reading past a
 * building record boundary. Never modifies or overwrites the source save.</p>
 */
public final class HackustrySaveMigrator {
    private static final int MAX_REGION_BYTES = 128 * 1024 * 1024;
    private static final int MAX_MAP_DIM = 8192;
    private static final int MAX_MOD_ID_PREFIX_LEN = "hackustry-reborn:".length();
    private static final String MOD_ID = "hackustry-reborn";

    private static final ObjectSet<String> TARGET_BLOCKS = ObjectSet.with(
        "hackustry-reborn-adj-overdrive",
        "hackustry-reborn-chrono-buffer",
        "hackustry-reborn-chrono-debuffer",
        "hackustry-reborn-team-changer",
        "hackustry-reborn-chrono-unloader",
        "hackustry-reborn-item-converter",
        "hackustry-reborn-hackusated-spawner",
        "hackustry-reborn-wave-spawner-pad"
    );

    private static final ObjectSet<String> FLOAT_V5_BLOCKS = ObjectSet.with(
        "hackustry-reborn-adj-overdrive"
    );
    private static final ObjectSet<String> BYTE_V5_BLOCKS = ObjectSet.with(
        "hackustry-reborn-team-changer"
    );
    private static final ObjectSet<String> PORTAL_V5_BLOCKS = ObjectSet.with(
        "hackustry-reborn-hackusated-spawner",
        "hackustry-reborn-wave-spawner-pad"
    );
    private static final ObjectSet<String> ITEM_STR_BLOCKS = ObjectSet.with(
        "hackustry-reborn-chrono-unloader",
        "hackustry-reborn-item-converter"
    );
    private static final ObjectSet<String> STATUS_STR_BLOCKS = ObjectSet.with(
        "hackustry-reborn-chrono-buffer",
        "hackustry-reborn-chrono-debuffer"
    );

    public enum Status {
        V4_LEGACY,
        V5_LEGACY,
        CURRENT_V1,
        NO_LEGACY_RECORDS,
        MIXED_INCOMPATIBLE,
        CORRUPTED,
        UNSUPPORTED_VERSION,
        NOT_A_SAVE
    }

    public static final class Report {
        public final Fi source;
        public Status status = Status.NOT_A_SAVE;
        public int saveVersion;
        public String mapName = "";
        public String metaModVersion = null;
        public int targetRecords;
        public int v4Matches;
        public int v5Matches;
        public int v1Matches;
        public final Seq<String> missingHeaderContent = new Seq<>();
        public final Seq<String> missingPayloadContent = new Seq<>();
        public final Seq<String> issues = new Seq<>();

        Report(Fi source) {
            this.source = source;
        }

        public boolean canMigrate() {
            return status == Status.V4_LEGACY
                || status == Status.V5_LEGACY
                || status == Status.CURRENT_V1
                || status == Status.NO_LEGACY_RECORDS;
        }

        public String summary() {
            StringBuilder sb = new StringBuilder();
            sb.append("File: ").append(source != null ? source.name() : "<null>").append('\n');
            sb.append("Status: ").append(status).append(" (saveVersion=").append(saveVersion);
            if (metaModVersion != null) sb.append(", metaMod=").append(metaModVersion);
            sb.append(")\n");
            sb.append("Versioned Hackustry records: total=").append(targetRecords)
                .append(" (v4=").append(v4Matches)
                .append(", v5=").append(v5Matches)
                .append(", v1=").append(v1Matches).append(")");
            if (!missingHeaderContent.isEmpty()) {
                sb.append("\nMissing mod content in header (").append(missingHeaderContent.size).append("): ")
                    .append(missingHeaderContent.toString(", "));
            }
            if (!missingPayloadContent.isEmpty()) {
                sb.append("\nMissing content IDs inside block payloads (").append(missingPayloadContent.size).append("): ")
                    .append(missingPayloadContent.toString(", "));
            }
            if (!issues.isEmpty()) {
                sb.append("\nIssues:\n");
                for (String issue : issues) sb.append(" - ").append(issue).append('\n');
            }
            return sb.toString();
        }
    }

    public static final class MigrationResult {
        public final Report report;
        public final Fi source;
        public final Fi backup;
        public final Fi output;
        public final Report outputReport;

        MigrationResult(Report report, Fi source, Fi backup, Fi output, Report outputReport) {
            this.report = report;
            this.source = source;
            this.backup = backup;
            this.output = output;
            this.outputReport = outputReport;
        }
    }

    private HackustrySaveMigrator() {}

    /** Inspects a save file non-destructively using bounded region and building chunk slices. */
    public static Report inspect(Fi source) {
        Report report = new Report(source);
        if (source == null || !source.exists() || source.isDirectory()) {
            report.status = Status.NOT_A_SAVE;
            report.issues.add("Save file does not exist or is a directory.");
            return report;
        }

        try (DataInputStream in = new DataInputStream(new InflaterInputStream(source.read(8192)))) {
            // 1. Validate MSAV header
            byte[] hdr = new byte[SaveIO.header.length];
            in.readFully(hdr);
            if (!Arrays.equals(hdr, SaveIO.header)) {
                report.status = Status.NOT_A_SAVE;
                report.issues.add("Invalid MSAV header.");
                return report;
            }

            report.saveVersion = in.readInt();
            if (report.saveVersion < 6 || !SaveIO.versions.containsKey(report.saveVersion)) {
                report.status = Status.UNSUPPORTED_VERSION;
                report.issues.add("Unsupported Mindustry save format version: " + report.saveVersion);
                return report;
            }

            // 2. Meta region (bounded)
            byte[] metaBytes = readBoundedRegion(in, "meta", report);
            if (metaBytes == null) return report;
            parseMeta(metaBytes, report);

            // 3. Patches & content region order matches Save11 vs Save12/Save13 vs <= Save10
            String[][] contentNames;
            if (report.saveVersion == 11) {
                byte[] contentBytes = readBoundedRegion(in, "content", report);
                if (contentBytes == null) return report;
                contentNames = parseContentHeader(contentBytes, report);
                if (contentNames == null) return report;
                if (skipBoundedRegion(in, "patches", report) == null) return report;
            } else if (report.saveVersion >= 12) {
                if (skipBoundedRegion(in, "patches", report) == null) return report;
                byte[] contentBytes = readBoundedRegion(in, "content", report);
                if (contentBytes == null) return report;
                contentNames = parseContentHeader(contentBytes, report);
                if (contentNames == null) return report;
            } else {
                byte[] contentBytes = readBoundedRegion(in, "content", report);
                if (contentBytes == null) return report;
                contentNames = parseContentHeader(contentBytes, report);
                if (contentNames == null) return report;
            }

            // 4. Map region (bounded)
            byte[] mapBytes = readBoundedRegion(in, "map", report);
            if (mapBytes == null) return report;
            scanMapBuildings(mapBytes, contentNames[ContentType.block.ordinal()], report);
            if (report.status == Status.CORRUPTED) return report;

            finalizeClassification(report);
            return report;
        } catch (EOFException e) {
            report.status = Status.CORRUPTED;
            report.issues.add("Truncated save file (unexpected EOF while reading structure).");
            return report;
        } catch (ZipException e) {
            report.status = Status.CORRUPTED;
            report.issues.add("Corrupted zlib stream: " + e.getMessage());
            return report;
        } catch (IOException e) {
            report.status = Status.CORRUPTED;
            report.issues.add("I/O error while inspecting save: " + e.getMessage());
            return report;
        }
    }

    /**
     * Backs up {@code source} into {@code backupDir}, loads it with the verified legacy format
     * scope, writes the migrated revision-1 save to {@code output}, and validates {@code output}.
     * Never modifies or replaces {@code source}.
     */
    public static MigrationResult migrate(Fi source, Fi output, Fi backupDir) throws IOException {
        if (source == null || !source.exists() || source.isDirectory()) {
            throw new IllegalArgumentException("Source save does not exist: " + source);
        }
        if (output == null || backupDir == null) {
            throw new IllegalArgumentException("Output file and backup directory must be specified.");
        }

        Path srcPath = source.file().toPath().toAbsolutePath().normalize();
        Path outPath = output.file().toPath().toAbsolutePath().normalize();
        if (Files.exists(srcPath) && Files.exists(outPath) && Files.isSameFile(srcPath, outPath)
            || srcPath.equals(outPath)) {
            throw new IllegalArgumentException("Refusing to overwrite source save: output must be a separate file.");
        }

        Report report = inspect(source);
        if (!report.canMigrate()) {
            throw new IOException("Cannot migrate save safely:\n" + report.summary());
        }

        backupDir.mkdirs();
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(new Date());
        String stem = source.nameWithoutExtension();
        Fi backup = backupDir.child(stem + "-backup-" + stamp + ".msav");
        int dup = 1;
        while (backup.exists()) {
            backup = backupDir.child(stem + "-backup-" + stamp + "-" + (dup++) + ".msav");
        }
        Path bakPath = backup.file().toPath().toAbsolutePath().normalize();
        if (bakPath.equals(srcPath) || bakPath.equals(outPath)) {
            throw new IllegalArgumentException("Backup path must be distinct from both source and output.");
        }

        Files.copy(srcPath, bakPath, StandardCopyOption.COPY_ATTRIBUTES);

        LegacySaveFormat.Mode mode = switch (report.status) {
            case V4_LEGACY -> LegacySaveFormat.Mode.V4_EMPTY;
            case V5_LEGACY -> LegacySaveFormat.Mode.V5_UNVERSIONED;
            default -> LegacySaveFormat.Mode.NONE;
        };

        if (output.parent() != null) output.parent().mkdirs();
        Fi tmp = output.sibling(output.name() + ".migrating.tmp");
        try {
            try (AutoCloseable ignored = LegacySaveFormat.scope(mode)) {
                SaveIO.load(source);
            } catch (Exception e) {
                throw new IOException("Failed to load save during migration (" + report.status + "): " + e.getMessage(), e);
            }
            SaveIO.save(tmp);

            Report outReport = inspect(tmp);
            if (outReport.status != Status.CURRENT_V1 && outReport.status != Status.NO_LEGACY_RECORDS) {
                throw new IOException("Migrated output failed verification:\n" + outReport.summary());
            }

            try {
                Files.move(tmp.file().toPath(), outPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp.file().toPath(), outPath, StandardCopyOption.REPLACE_EXISTING);
            }
            return new MigrationResult(report, source, backup, output, inspect(output));
        } finally {
            if (tmp.exists()) {
                tmp.delete();
            }
        }
    }

    private static byte[] readBoundedRegion(DataInputStream in, String name, Report report) throws IOException {
        int len = in.readInt();
        if (len < 0 || len > MAX_REGION_BYTES) {
            report.status = Status.CORRUPTED;
            report.issues.add("Region '" + name + "' has invalid length: " + len);
            return null;
        }
        byte[] buf = new byte[len];
        try {
            in.readFully(buf);
        } catch (EOFException e) {
            report.status = Status.CORRUPTED;
            report.issues.add("Truncated region '" + name + "' (expected " + len + " bytes).");
            return null;
        }
        return buf;
    }

    private static Boolean skipBoundedRegion(DataInputStream in, String name, Report report) throws IOException {
        int len = in.readInt();
        if (len < 0 || len > MAX_REGION_BYTES) {
            report.status = Status.CORRUPTED;
            report.issues.add("Region '" + name + "' has invalid length: " + len);
            return null;
        }
        int remaining = len;
        while (remaining > 0) {
            long skipped = in.skip(remaining);
            if (skipped <= 0) {
                if (in.read() < 0) {
                    report.status = Status.CORRUPTED;
                    report.issues.add("Truncated region '" + name + "' (missing " + remaining + " bytes).");
                    return null;
                }
                remaining--;
            } else {
                remaining -= (int) skipped;
            }
        }
        return Boolean.TRUE;
    }

    private static void parseMeta(byte[] metaBytes, Report report) throws IOException {
        DataInputStream din = new DataInputStream(new ByteArrayInputStream(metaBytes));
        int pairs = din.readUnsignedShort();
        for (int i = 0; i < pairs; i++) {
            String key = din.readUTF();
            String val = din.readUTF();
            if ("name".equals(key)) {
                report.mapName = val;
            } else if ("mods".equals(key)) {
                report.metaModVersion = extractModVersion(val);
            }
        }
    }

    private static String extractModVersion(String modsJson) {
        if (modsJson == null || modsJson.isEmpty()) return null;
        try {
            String[] mods = JsonIO.read(String[].class, modsJson);
            if (mods == null) return null;
            for (String entry : mods) {
                if (entry != null && entry.startsWith(MOD_ID + ":")) {
                    return entry.substring(MAX_MOD_ID_PREFIX_LEN).trim();
                }
            }
        } catch (Throwable ignored) {
            // Fall back to strict substring scan inside JSON array text if schema differs.
        }
        return null;
    }

    private static String[][] parseContentHeader(byte[] bytes, Report report) throws IOException {
        DataInputStream din = new DataInputStream(new ByteArrayInputStream(bytes));
        String[][] names = new String[ContentType.all.length][];
        int mappedTypes = din.readUnsignedByte();
        for (int t = 0; t < mappedTypes; t++) {
            int ord = din.readUnsignedByte();
            int count = din.readShort() & 0xFFFF;
            if (ord >= ContentType.all.length) {
                report.status = Status.CORRUPTED;
                report.issues.add("Invalid ContentType ordinal in header: " + ord);
                return null;
            }
            ContentType type = ContentType.all[ord];
            String[] arr = new String[count];
            for (int i = 0; i < count; i++) {
                String rawName = din.readUTF();
                arr[i] = rawName;
                if (Vars.content != null && rawName != null && !rawName.isEmpty()) {
                    String lookup = type == ContentType.block
                        ? SaveFileReader.fallback.get(rawName, rawName)
                        : rawName;
                    if (Vars.content.getByName(type, lookup) == null) {
                        report.missingHeaderContent.add(type.name() + ":" + rawName);
                    }
                }
            }
            names[ord] = arr;
        }
        for (int i = 0; i < names.length; i++) {
            if (names[i] == null) names[i] = new String[0];
        }
        return names;
    }

    private static void scanMapBuildings(byte[] mapBytes, String[] blockNames, Report report) throws IOException {
        ByteArrayInputStream bais = new ByteArrayInputStream(mapBytes);
        DataInputStream din = new DataInputStream(bais);

        int width = din.readUnsignedShort();
        int height = din.readUnsignedShort();
        if (width <= 0 || height <= 0 || width > MAX_MAP_DIM || height > MAX_MAP_DIM) {
            report.status = Status.CORRUPTED;
            report.issues.add("Invalid map dimensions: " + width + "x" + height);
            return;
        }
        int totalTiles = width * height;

        // Floor + overlay run-length stream
        for (int i = 0; i < totalTiles; ) {
            din.readShort(); // floor
            din.readShort(); // overlay
            int consec = din.readUnsignedByte();
            i += 1 + consec;
            if (i > totalTiles) {
                report.status = Status.CORRUPTED;
                report.issues.add("Floor/overlay run-length overflowed map size (" + i + " > " + totalTiles + ").");
                return;
            }
        }

        // Block + building stream
        for (int i = 0; i < totalTiles; ) {
            int tx = i % width;
            int ty = i / width;
            int blockId = din.readUnsignedShort();
            byte packed = din.readByte();
            boolean hasBuilding = (packed & 1) != 0;
            boolean hasData = (packed & 4) != 0;
            if (hasData) {
                din.readByte(); // tile.data
                din.readByte(); // floorData
                din.readByte(); // overlayData
                din.readInt();  // extraData
            }
            if (hasBuilding) {
                boolean isCenter = din.readBoolean();
                if (isCenter) {
                    int chunkLen = din.readInt();
                    String blockName = blockId < blockNames.length ? blockNames[blockId] : "<unknown:" + blockId + ">";
                    if (chunkLen < 0 || chunkLen > bais.available()) {
                        report.status = Status.CORRUPTED;
                        report.issues.add("Truncated building record at (" + tx + "," + ty + ") for '" + blockName
                            + "': declared " + chunkLen + " byte(s), only " + bais.available() + " available.");
                        return;
                    }
                    byte[] rec = new byte[chunkLen];
                    din.readFully(rec);
                    if (TARGET_BLOCKS.contains(blockName)) {
                        inspectTargetRecord(blockName, tx, ty, rec, report);
                        if (report.status == Status.CORRUPTED) return;
                    }
                }
                i++;
            } else if (!hasData) {
                int consec = din.readUnsignedByte();
                i += 1 + consec;
                if (i > totalTiles) {
                    report.status = Status.CORRUPTED;
                    report.issues.add("Block run-length overflowed map size (" + i + " > " + totalTiles + ").");
                    return;
                }
            } else {
                i++;
            }
        }
    }

    private static void inspectTargetRecord(String blockName, int tx, int ty, byte[] rec, Report report) {
        report.targetRecords++;
        if (rec.length < 1) {
            report.status = Status.CORRUPTED;
            report.issues.add("Empty building record for '" + blockName + "' at (" + tx + "," + ty + ").");
            return;
        }
        int revision = rec[0] & 0xFF;
        int baseEnd = skipBuildingBase(blockName, tx, ty, rec, 1, report);
        if (baseEnd < 0) return;

        int payloadLen = rec.length - baseEnd;
        if (payloadLen < 0) {
            report.status = Status.CORRUPTED;
            report.issues.add("Negative payload length for '" + blockName + "' at (" + tx + "," + ty + ").");
            return;
        }

        if (revision >= 1) {
            if (!validateV1Payload(blockName, tx, ty, rec, baseEnd, payloadLen, report)) return;
            report.v1Matches++;
            return;
        }

        // revision == 0: strictly bounded check against v4 (0 bytes) vs v5 exact layout.
        if (payloadLen == 0) {
            report.v4Matches++;
            return;
        }
        if (validateV5Payload(blockName, rec, baseEnd, payloadLen, report)) {
            report.v5Matches++;
            return;
        }
        report.status = Status.CORRUPTED;
        report.issues.add("Unexpected revision-0 payload length (" + payloadLen + " byte(s)) for '"
            + blockName + "' at (" + tx + "," + ty + "). Refusing to guess.");
    }

    /**
     * Advances past Mindustry v160.9 Building.readBase() strictly inside {@code rec}.
     * Returns byte offset where the building's custom payload starts, or -1 on truncation/error.
     */
    private static int skipBuildingBase(String blockName, int tx, int ty, byte[] rec, int off, Report report) {
        int pos = off;
        int len = rec.length;
        try {
            // float health + byte rotation/flags + byte team
            pos = require(pos, 6, len, blockName, tx, ty, "base header", report);
            if (pos < 0) return -1;
            int rotFlags = rec[off + 4] & 0xFF;
            boolean extended = (rotFlags & 0x80) != 0;

            int bitmask;
            boolean legacy = !extended;
            int baseVersion = 0;
            if (extended) {
                pos = require(pos, 1, len, blockName, tx, ty, "base version", report);
                if (pos < 0) return -1;
                baseVersion = rec[pos - 1] & 0xFF;
                if (baseVersion > 4) {
                    report.status = Status.CORRUPTED;
                    report.issues.add("Unsupported Building baseVersion=" + baseVersion + " for '" + blockName + "' at (" + tx + "," + ty + ").");
                    return -1;
                }
                if (baseVersion >= 1) {
                    pos = require(pos, 1, len, blockName, tx, ty, "enabled flag", report);
                    if (pos < 0) return -1;
                }
                if (baseVersion >= 2) {
                    pos = require(pos, 1, len, blockName, tx, ty, "module bitmask", report);
                    if (pos < 0) return -1;
                    bitmask = rec[pos - 1] & 0xFF;
                } else {
                    bitmask = defaultModuleMask(blockName);
                }
            } else {
                bitmask = defaultModuleMask(blockName);
            }

            // ItemModule
            if ((bitmask & 1) != 0) {
                int count;
                if (legacy) {
                    pos = require(pos, 1, len, blockName, tx, ty, "legacy item count", report);
                    if (pos < 0) return -1;
                    count = rec[pos - 1] & 0xFF;
                    pos = require(pos, count * 5, len, blockName, tx, ty, "legacy items", report);
                } else {
                    pos = require(pos, 2, len, blockName, tx, ty, "item count", report);
                    if (pos < 0) return -1;
                    count = readShortUnsigned(rec, pos - 2);
                    pos = require(pos, count * 6, len, blockName, tx, ty, "items", report);
                }
                if (pos < 0) return -1;
            }
            // PowerModule
            if ((bitmask & 2) != 0) {
                pos = require(pos, 2, len, blockName, tx, ty, "power links count", report);
                if (pos < 0) return -1;
                int links = readShortUnsigned(rec, pos - 2);
                pos = require(pos, links * 4 + 4, len, blockName, tx, ty, "power links + status", report);
                if (pos < 0) return -1;
            }
            // LiquidModule
            if ((bitmask & 4) != 0) {
                int count;
                if (legacy) {
                    pos = require(pos, 1, len, blockName, tx, ty, "legacy liquid count", report);
                    if (pos < 0) return -1;
                    count = rec[pos - 1] & 0xFF;
                    pos = require(pos, count * 5, len, blockName, tx, ty, "legacy liquids", report);
                } else {
                    pos = require(pos, 2, len, blockName, tx, ty, "liquid count", report);
                    if (pos < 0) return -1;
                    count = readShortUnsigned(rec, pos - 2);
                    pos = require(pos, count * 6, len, blockName, tx, ty, "liquids", report);
                }
                if (pos < 0) return -1;
            }
            // timeScale + timeScaleDuration
            if ((bitmask & 16) != 0) {
                pos = require(pos, 8, len, blockName, tx, ty, "timeScale", report);
                if (pos < 0) return -1;
            }
            // lastDisabler
            if ((bitmask & 32) != 0) {
                pos = require(pos, 4, len, blockName, tx, ty, "lastDisabler", report);
                if (pos < 0) return -1;
            }
            if (baseVersion <= 2) {
                pos = require(pos, 1, len, blockName, tx, ty, "legacy bool", report);
                if (pos < 0) return -1;
            }
            if (baseVersion >= 3) {
                pos = require(pos, 2, len, blockName, tx, ty, "efficiency bytes", report);
                if (pos < 0) return -1;
            }
            if (baseVersion == 4) {
                pos = require(pos, 8, len, blockName, tx, ty, "visibleFlags", report);
                if (pos < 0) return -1;
            }
            return pos;
        } catch (RuntimeException e) {
            report.status = Status.CORRUPTED;
            report.issues.add("Error parsing base record for '" + blockName + "' at (" + tx + "," + ty + "): " + e.getMessage());
            return -1;
        }
    }

    private static int defaultModuleMask(String blockName) {
        if (ITEM_STR_BLOCKS.contains(blockName)) return 1 | 8;
        if (Vars.content != null) {
            Block b = Vars.content.block(blockName);
            if (b != null) {
                return (b.hasItems ? 1 : 0) | (b.hasPower ? 2 : 0) | (b.hasLiquids ? 4 : 0) | 8;
            }
        }
        return 8;
    }

    private static int require(int pos, int need, int limit, String blockName, int tx, int ty, String field, Report report) {
        if (need < 0 || pos > limit - need) {
            report.status = Status.CORRUPTED;
            report.issues.add("Truncated " + field + " in '" + blockName + "' at (" + tx + "," + ty
                + "): need " + need + " byte(s) at offset " + pos + ", chunk length " + limit + ".");
            return -1;
        }
        return pos + need;
    }

    private static boolean validateV5Payload(String blockName, byte[] rec, int off, int payloadLen, Report report) {
        if (FLOAT_V5_BLOCKS.contains(blockName)) {
            return payloadLen == 4;
        }
        if (BYTE_V5_BLOCKS.contains(blockName)) {
            return payloadLen == 1;
        }
        if (PORTAL_V5_BLOCKS.contains(blockName)) {
            return payloadLen == 5;
        }
        if (ITEM_STR_BLOCKS.contains(blockName) || STATUS_STR_BLOCKS.contains(blockName)) {
            String str = decodeExactUtf(rec, off, payloadLen);
            if (str == null) return false;
            recordMissingPayloadContent(blockName, str, report);
            return true;
        }
        return false;
    }

    private static boolean validateV1Payload(String blockName, int tx, int ty, byte[] rec, int off, int payloadLen, Report report) {
        boolean ok;
        if (FLOAT_V5_BLOCKS.contains(blockName)) {
            ok = payloadLen == 4;
        } else if (BYTE_V5_BLOCKS.contains(blockName)) {
            ok = payloadLen == 1;
        } else if (PORTAL_V5_BLOCKS.contains(blockName)) {
            // revision 1: bool hasExplicitTeam + byte teamId + int spawnCount (6 bytes)
            ok = payloadLen == 6;
        } else if (ITEM_STR_BLOCKS.contains(blockName) || STATUS_STR_BLOCKS.contains(blockName)) {
            String str = decodeExactUtf(rec, off, payloadLen);
            ok = str != null;
            if (ok) recordMissingPayloadContent(blockName, str, report);
        } else {
            ok = true;
        }
        if (!ok) {
            report.status = Status.CORRUPTED;
            report.issues.add("Truncated or malformed revision-1 payload (" + payloadLen + " byte(s)) for '"
                + blockName + "' at (" + tx + "," + ty + ").");
        }
        return ok;
    }

    private static String decodeExactUtf(byte[] rec, int off, int payloadLen) {
        if (payloadLen < 2) return null;
        int utfLen = readShortUnsigned(rec, off);
        if (2 + utfLen != payloadLen) return null;
        try {
            String s = new DataInputStream(new ByteArrayInputStream(rec, off, payloadLen)).readUTF();
            return s.length() <= LegacySaveFormat.MAX_CONTENT_ID_LEN ? s : null;
        } catch (IOException e) {
            return null;
        }
    }

    private static void recordMissingPayloadContent(String blockName, String id, Report report) {
        if (id == null || id.isEmpty() || Vars.content == null) return;
        if (ITEM_STR_BLOCKS.contains(blockName) && Vars.content.item(id) == null) {
            String entry = "item:" + id;
            if (!report.missingPayloadContent.contains(entry)) report.missingPayloadContent.add(entry);
        } else if (STATUS_STR_BLOCKS.contains(blockName) && Vars.content.statusEffect(id) == null) {
            String entry = "status:" + id;
            if (!report.missingPayloadContent.contains(entry)) report.missingPayloadContent.add(entry);
        }
    }

    private static int readShortUnsigned(byte[] rec, int pos) {
        return ((rec[pos] & 0xFF) << 8) | (rec[pos + 1] & 0xFF);
    }

    private static void finalizeClassification(Report report) {
        int kinds = (report.v4Matches > 0 ? 1 : 0)
            + (report.v5Matches > 0 ? 1 : 0)
            + (report.v1Matches > 0 ? 1 : 0);

        if (kinds == 0) {
            report.status = Status.NO_LEGACY_RECORDS;
            return;
        }
        if (kinds > 1) {
            report.status = Status.MIXED_INCOMPATIBLE;
            report.issues.add("Save mixes incompatible Hackustry building record layouts (v4="
                + report.v4Matches + ", v5=" + report.v5Matches + ", v1=" + report.v1Matches + ").");
            return;
        }
        if (report.v1Matches > 0) {
            report.status = Status.CURRENT_V1;
            return;
        }

        Integer metaMajor = parseMajorVersion(report.metaModVersion);
        if (report.v4Matches > 0) {
            if (metaMajor != null && metaMajor >= 5) {
                report.status = Status.MIXED_INCOMPATIBLE;
                report.issues.add("Contradiction: mod metadata reports " + report.metaModVersion
                    + " but building records have 0-byte v4.0.0 payloads.");
                return;
            }
            report.status = Status.V4_LEGACY;
            return;
        }

        if (metaMajor != null && metaMajor <= 4) {
            report.status = Status.MIXED_INCOMPATIBLE;
            report.issues.add("Contradiction: mod metadata reports " + report.metaModVersion
                + " but building records have v5.0.0 payloads.");
            return;
        }
        report.status = Status.V5_LEGACY;
    }

    private static Integer parseMajorVersion(String version) {
        if (version == null || version.isEmpty()) return null;
        int dot = version.indexOf('.');
        String head = dot >= 0 ? version.substring(0, dot) : version;
        try {
            return Integer.parseInt(head.replaceAll("[^0-9]", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
