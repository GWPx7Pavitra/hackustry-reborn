package hackustry.io;

import arc.math.*;
import arc.util.io.*;
import mindustry.game.*;

/**
 * Shared revision constants, safe bounds helpers, and explicit legacy-load context
 * for Hackustry Reborn building serialization.
 *
 * <p>Both Hackustry v4.0.0 and v5.0.0 left Building.version() at 0, so raw SaveIO.load()
 * cannot tell them apart inside Building.read(Reads, byte) without risking an over-read
 * into the next building record. Revision 1 makes all future writes self-describing;
 * revision 0 reads require an explicit verified {@link Mode} supplied by
 * {@link HackustrySaveMigrator}.</p>
 */
public final class LegacySaveFormat {
    public static final byte CURRENT_BUILDING_REVISION = 1;

    public static final float MIN_OVERDRIVE = 0.1f;
    public static final float MAX_OVERDRIVE = 50f;
    public static final float DEFAULT_OVERDRIVE = 5f;

    public static final int MIN_SPAWN_COUNT = 1;
    public static final int MAX_SPAWN_COUNT = 50;
    public static final int DEFAULT_SPAWN_COUNT = 1;

    public static final int MAX_CONTENT_ID_LEN = 512;

    public enum Mode {
        /** Normal load: only revision >= 1 is permitted for versioned Hackustry buildings. */
        NONE,
        /** Verified v4.0.0 layout (revision 0, zero custom payload bytes). */
        V4_EMPTY,
        /** Verified v5.0.0 layout (revision 0, unversioned custom payload bytes). */
        V5_UNVERSIONED
    }

    private static final ThreadLocal<Mode> ACTIVE = ThreadLocal.withInitial(() -> Mode.NONE);

    private LegacySaveFormat() {}

    public static Mode active() {
        return ACTIVE.get();
    }

    public static AutoCloseable scope(Mode mode) {
        final Mode previous = ACTIVE.get();
        ACTIVE.set(mode != null ? mode : Mode.NONE);
        return () -> ACTIVE.set(previous);
    }

    public static Mode requireLegacyMode(String blockName) {
        Mode mode = ACTIVE.get();
        if (mode == Mode.NONE) {
            throw new IllegalStateException(
                "Legacy Hackustry save record (revision 0) for '" + blockName
                    + "' cannot be safely distinguished between v4.0.0 (0 bytes) and v5.0.0 (unversioned payload) "
                    + "inside raw SaveIO.load(). Use Hackustry Reborn -> More -> Save Migration & Backups "
                    + "to inspect, back up, and migrate a separate copy without altering the original save."
            );
        }
        return mode;
    }

    public static float clampOverdrive(float raw) {
        if (!Float.isFinite(raw)) return DEFAULT_OVERDRIVE;
        return Mathf.clamp(raw, MIN_OVERDRIVE, MAX_OVERDRIVE);
    }

    public static int clampSpawnCount(int raw) {
        return Mathf.clamp(raw, MIN_SPAWN_COUNT, MAX_SPAWN_COUNT);
    }

    public static Team safeTeam(int rawUnsignedId, Team fallback) {
        if (rawUnsignedId >= 0 && rawUnsignedId < Team.all.length) {
            Team team = Team.all[rawUnsignedId];
            if (team != null) return team;
        }
        return fallback != null ? fallback : Team.sharded;
    }

    public static String readBoundedUtf(Reads read, String fieldName) {
        String value = read.str();
        if (value == null) return "";
        if (value.length() > MAX_CONTENT_ID_LEN) {
            throw new IllegalStateException(
                "Invalid Hackustry save field '" + fieldName + "': length " + value.length()
                    + " exceeds limit " + MAX_CONTENT_ID_LEN
            );
        }
        return value;
    }
}
