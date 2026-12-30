package hackustry.world;

import arc.graphics.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import arc.util.noise.*;
import hackustry.content.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.maps.generators.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;

/** Multi-biome planet generator for Hackusis Prime with 8 custom ores, 6 liquid pools, Sentinel security fortresses, and boss waves. */
public class HackusisPlanetGenerator extends PlanetGenerator {
    private static final Color C_OBSIDIAN = Color.valueOf("242834");
    private static final Color C_AETHER = Color.valueOf("304c72");
    private static final Color C_CHRONO = Color.valueOf("8c7442");
    private static final Color C_GLITCH = Color.valueOf("503478");
    private static final Color C_VOID = Color.valueOf("181426");
    private static final Color C_POOL = Color.valueOf("3df5e6");

    {
        baseSeed = 4207;
    }

    @Override
    public float getHeight(Vec3 position) {
        float h = Simplex.noise3d(seed, 5, 0.55, 1.4, position.x, position.y, position.z);
        return Mathf.clamp(h * 0.45f + 0.5f, 0f, 1f);
    }

    @Override
    public void getColor(Vec3 position, Color out) {
        float n = Simplex.noise3d(seed + 11, 4, 0.55, 1.8, position.x, position.y, position.z);
        float lat = Math.abs(position.y);
        if (n < 0.34f) out.set(C_POOL).lerp(C_AETHER, 0.45f);
        else if (lat > 0.72f) out.set(C_VOID);
        else if (n > 0.72f) out.set(C_CHRONO);
        else if (n > 0.56f) out.set(C_GLITCH);
        else if (n > 0.44f) out.set(C_AETHER);
        else out.set(C_OBSIDIAN);
    }

    @Override
    public void generate(Tiles tiles, Sector sec, WorldParams params) {
        this.tiles = tiles;
        this.sector = sec;
        this.width = tiles.width;
        this.height = tiles.height;
        this.seed = params.seedOffset + (sec != null ? sec.id * 97 : 1337) + baseSeed;
        this.rand.setSeed(this.seed);

        int sectorId = sec != null ? sec.id : 0;
        int difficulty = switch (sectorId) {
            case 0 -> 1; // Quantum Landing
            case 1 -> 3; // Chrono Canyons
            case 2 -> 4; // Aether Bastion
            case 3 -> 6; // Void Trench
            case 4 -> 9; // Null Singularity
            default -> Mathf.clamp(2 + (sectorId % 7), 2, 10);
        };

        // 1. Multi-biome terrain pass
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                float elev = Simplex.noise2d(seed, 5, 0.55, 1.0 / 38.0, x, y);
                float biome = Simplex.noise2d(seed + 53, 4, 0.5, 1.0 / 64.0, x, y);
                float poolNoise = Simplex.noise2d(seed + 101, 3, 0.5, 1.0 / 26.0, x, y);

                Floor fl;
                Block wall = Blocks.air;
                Block ov = Blocks.air;

                if (sectorId == 0) {
                    fl = biome > 0.58f ? HackusatedEnvironment.aetherSlate : HackusatedEnvironment.obsidianFloor;
                } else if (sectorId == 1) {
                    fl = biome > 0.55f ? HackusatedEnvironment.glitchShale : HackusatedEnvironment.chronoSand;
                } else if (sectorId == 2) {
                    fl = biome > 0.58f ? HackusatedEnvironment.singularityPlating : HackusatedEnvironment.aetherSlate;
                } else if (sectorId == 3) {
                    fl = biome > 0.58f ? HackusatedEnvironment.glitchShale : HackusatedEnvironment.voidBasalt;
                } else if (sectorId == 4) {
                    fl = biome > 0.50f ? HackusatedEnvironment.singularityPlating : HackusatedEnvironment.voidBasalt;
                } else {
                    if (biome < 0.3f) fl = HackusatedEnvironment.obsidianFloor;
                    else if (biome < 0.5f) fl = HackusatedEnvironment.aetherSlate;
                    else if (biome < 0.68f) fl = HackusatedEnvironment.chronoSand;
                    else if (biome < 0.84f) fl = HackusatedEnvironment.glitchShale;
                    else fl = HackusatedEnvironment.voidBasalt;
                }

                // Liquid pools
                if (poolNoise < 0.24f) {
                    fl = pickPool(sectorId, biome);
                } else if (elev > 0.74f) {
                    wall = fl.wall != null ? fl.wall : HackusatedEnvironment.obsidianWall;
                } else if (rand.chance(0.015)) {
                    wall = pickProp(sectorId);
                }

                // Mineable ores (starter vanilla + all custom ores scaled by sector tier!)
                if (wall == Blocks.air && !fl.isLiquid) {
                    ov = pickOre(x, y, sectorId, difficulty);
                }

                tiles.set(x, y, new Tile(x, y, fl, ov, wall));
            }
        }

        // 2. Carve & place Player Core Landing Zone (SW-ish or Center-South)
        int cx = width / 2;
        int cy = sectorId >= 3 ? Math.max(26, height / 6) : height / 2;
        clearPad(tiles, cx, cy, 18, HackusatedEnvironment.singularityPlating);
        placeStarterResources(tiles, cx, cy, sectorId);

        Tile coreTile = tiles.getn(cx, cy);
        CoreBlockStartHelper.placePlayerCore(coreTile, sectorId);

        // 3. Enemy Spawns & Breachable Sentinel Security Fortresses!
        int ex = cx;
        int ey = Math.min(height - 26, cy + (sectorId >= 3 ? height * 2 / 3 : height / 3));
        clearPad(tiles, ex, ey, 16, HackusatedEnvironment.singularityPlating);

        if (sectorId == 0) {
            // Sector 1: Easy spawn north + 1 derelict ruin cache NE to encourage scouting!
            tiles.getn(ex, ey).setOverlay(Blocks.spawn);
            buildRuinedCache(tiles, Math.min(width - 20, cx + 48), Math.min(height - 20, cy + 36), false);
        } else if (sectorId == 1 || sectorId == 2) {
            // Sectors 2 & 3: Enemy spawn + guarded Sentinel Outpost protecting high-tier ore vault!
            tiles.getn(ex, ey).setOverlay(Blocks.spawn);
            tiles.getn(Math.max(18, cx - 44), ey).setOverlay(Blocks.spawn);
            buildSentinelFortress(tiles, Math.min(width - 24, cx + 44), cy + 28, difficulty, false);
        } else if (sectorId == 3) {
            // Sector 4 (Void Trench): Attack sector with Sentinel outpost & enemy core + Void Plasma moat!
            buildSentinelFortress(tiles, ex, ey, difficulty, false);
            buildSentinelFortress(tiles, Math.max(24, cx - 46), Math.min(height - 24, cy + 56), difficulty - 1, false);
        } else if (sectorId == 4) {
            // Sector 5 (Null Singularity): Boss Citadel protecting Null Ingot & Quantum Matrix!
            buildSentinelFortress(tiles, ex, ey, difficulty, true);
            buildSentinelFortress(tiles, Math.max(24, cx - 44), ey - 10, 7, false);
            buildSentinelFortress(tiles, Math.min(width - 24, cx + 44), ey - 10, 7, false);
        } else {
            // Numbered outer sectors scale cleanly
            tiles.getn(ex, ey).setOverlay(Blocks.spawn);
            if (difficulty >= 5) buildSentinelFortress(tiles, ex, ey, difficulty, false);
        }
    }

    private Floor pickPool(int sectorId, float biome) {
        return switch (sectorId) {
            case 0 -> biome > 0.52f ? HackusatedEnvironment.poolLiquidHackium : HackusatedEnvironment.poolHyperCoolant;
            case 1 -> HackusatedEnvironment.poolChronoFluid;
            case 2 -> HackusatedEnvironment.poolOmegaSerum;
            case 3 -> biome > 0.5f ? HackusatedEnvironment.poolVoidPlasma : HackusatedEnvironment.poolNullSludge;
            case 4 -> biome > 0.45f ? HackusatedEnvironment.poolNullSludge : HackusatedEnvironment.poolVoidPlasma;
            default -> {
                int r = (int) (biome * 6) % 6;
                yield switch (r) {
                    case 0 -> HackusatedEnvironment.poolHyperCoolant;
                    case 1 -> HackusatedEnvironment.poolLiquidHackium;
                    case 2 -> HackusatedEnvironment.poolChronoFluid;
                    case 3 -> HackusatedEnvironment.poolOmegaSerum;
                    case 4 -> HackusatedEnvironment.poolVoidPlasma;
                    default -> HackusatedEnvironment.poolNullSludge;
                };
            }
        };
    }

    private Block pickProp(int sectorId) {
        if (sectorId == 1) return HackusatedEnvironment.chronoObeliskProp;
        if (sectorId >= 3) return HackusatedEnvironment.voiditeShardProp;
        return HackusatedEnvironment.hackiumCrystalProp;
    }

    private Block pickOre(int x, int y, int sectorId, int diff) {
        float n = Simplex.noise2d(seed + 211, 2, 0.5, 1.0 / 11.0, x, y);
        if (n < 0.72f) return Blocks.air;
        float k = Simplex.noise2d(seed + 307, 2, 0.5, 1.0 / 19.0, x, y);

        // Include vanilla copper/lead/titanium/coal for smooth early progression
        if (k < 0.24f) return Blocks.oreCopper;
        if (k < 0.36f) return Blocks.oreLead;
        if (k < 0.44f) return Blocks.oreCoal;
        if (k < 0.52f) return Blocks.oreTitanium;

        // Custom progression ores unlocked by sector depth!
        if (sectorId == 0) {
            return k < 0.78f ? HackusatedEnvironment.oreHackium : HackusatedEnvironment.oreAetherCrystal;
        } else if (sectorId == 1) {
            return k < 0.76f ? HackusatedEnvironment.oreChronosShard : HackusatedEnvironment.oreGlitchDust;
        } else if (sectorId == 2) {
            return k < 0.78f ? HackusatedEnvironment.oreOmegaAlloy : HackusatedEnvironment.oreAetherCrystal;
        } else if (sectorId == 3) {
            return k < 0.78f ? HackusatedEnvironment.oreVoidite : HackusatedEnvironment.oreGlitchDust;
        } else if (sectorId == 4) {
            return k < 0.78f ? HackusatedEnvironment.oreNullIngot : HackusatedEnvironment.oreQuantumMatrix;
        }
        // Outer sectors mix all 8!
        if (diff >= 7) return k < 0.78f ? HackusatedEnvironment.oreNullIngot : HackusatedEnvironment.oreQuantumMatrix;
        return k < 0.75f ? HackusatedEnvironment.oreOmegaAlloy : HackusatedEnvironment.oreVoidite;
    }

    public static void clearPad(Tiles tiles, int cx, int cy, int rad, Floor padFloor) {
        int r2 = rad * rad;
        for (int dx = -rad; dx <= rad; dx++) {
            for (int dy = -rad; dy <= rad; dy++) {
                if (dx * dx + dy * dy > r2) continue;
                int tx = cx + dx, ty = cy + dy;
                if (tx < 1 || ty < 1 || tx >= tiles.width - 1 || ty >= tiles.height - 1) continue;
                Tile t = tiles.getn(tx, ty);
                t.setFloor(padFloor);
                t.setBlock(Blocks.air);
                t.setOverlay(Blocks.air);
            }
        }
    }

    /** Matches Mindustry's Block.sizeOffset calculation: -((size - 1) / 2). */
    public static int footprintOffset(int size) {
        return -((size - 1) / 2);
    }

    public static boolean footprintInBounds(Tiles tiles, int cx, int cy, int size) {
        int off = footprintOffset(size);
        int minX = cx + off;
        int minY = cy + off;
        int maxX = minX + size - 1;
        int maxY = minY + size - 1;
        return minX >= 0 && minY >= 0 && maxX < tiles.width && maxY < tiles.height;
    }

    public static boolean isInFootprint(int tx, int ty, int cx, int cy, int size) {
        int off = footprintOffset(size);
        int minX = cx + off;
        int minY = cy + off;
        return tx >= minX && tx < minX + size && ty >= minY && ty < minY + size;
    }

    private static boolean canPlaceFootprint(Tiles tiles, int cx, int cy, Block block) {
        int size = block.size;
        if (!footprintInBounds(tiles, cx, cy, size)) return false;
        int off = footprintOffset(size);
        for (int dx = 0; dx < size; dx++) {
            for (int dy = 0; dy < size; dy++) {
                Tile t = tiles.getn(cx + off + dx, cy + off + dy);
                if (t.block() != Blocks.air || t.build != null || t.floor().isLiquid) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void placeFootprintStrict(Tiles tiles, int cx, int cy, Block block, Team team) {
        if (!footprintInBounds(tiles, cx, cy, block.size)) {
            throw new IllegalStateException("Block " + block.name + " (" + block.size + "x" + block.size + ") out of bounds at (" + cx + "," + cy + ") on " + tiles.width + "x" + tiles.height);
        }
        if (!canPlaceFootprint(tiles, cx, cy, block)) {
            throw new IllegalStateException("Block " + block.name + " (" + block.size + "x" + block.size + ") overlaps existing block or liquid at (" + cx + "," + cy + ")");
        }
        tiles.getn(cx, cy).setBlock(block, team, 0);
    }

    private static int clampCenter(int value, int min, int max) {
        if (min > max) return value;
        return Mathf.clamp(value, min, max);
    }

    private void placeStarterResources(Tiles tiles, int cx, int cy, int sectorId) {
        stampOrePatch(tiles, cx - 12, cy - 8, 4, Blocks.oreCopper);
        stampOrePatch(tiles, cx + 12, cy - 8, 4, Blocks.oreLead);
        stampOrePatch(tiles, cx - 14, cy + 8, 4, HackusatedEnvironment.oreHackium);
        stampOrePatch(tiles, cx + 14, cy + 8, 4, HackusatedEnvironment.oreAetherCrystal);
        if (sectorId >= 1) stampOrePatch(tiles, cx, cy - 14, 3, HackusatedEnvironment.oreChronosShard);
        if (sectorId >= 2) stampOrePatch(tiles, cx, cy + 14, 3, HackusatedEnvironment.oreOmegaAlloy);
        if (sectorId >= 3) stampOrePatch(tiles, cx + 18, cy, 3, HackusatedEnvironment.oreVoidite);
        if (sectorId >= 4) stampOrePatch(tiles, cx - 18, cy, 3, HackusatedEnvironment.oreNullIngot);
    }

    public static void stampOrePatch(Tiles tiles, int cx, int cy, int r, Block ore) {
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                if (dx * dx + dy * dy > r * r) continue;
                int tx = cx + dx, ty = cy + dy;
                if (tx < 2 || ty < 2 || tx >= tiles.width - 2 || ty >= tiles.height - 2) continue;
                Tile t = tiles.getn(tx, ty);
                if (!t.floor().isLiquid) t.setOverlay(ore);
            }
        }
    }

    public static void buildRuinedCache(Tiles tiles, int cx, int cy, boolean guarded) {
        cx = clampCenter(cx, 10, tiles.width - 11);
        cy = clampCenter(cy, 10, tiles.height - 11);
        clearPad(tiles, cx, cy, 10, HackusatedEnvironment.singularityPlating);
        stampOrePatch(tiles, cx, cy, 5, HackusatedEnvironment.oreQuantumMatrix);
        if (guarded) {
            placeFootprintStrict(tiles, cx + 4, cy + 4, HackusatedBlocks.sentinelTurret, Team.crux);
        }
        // Broken ruin walls for atmosphere (2x2 footprint [x..x+1, y..y+1])
        for (int a = -6; a <= 6; a += 2) {
            if (Math.abs(a) >= 4) {
                placeFootprintStrict(tiles, cx + a, cy - 6, Blocks.scrapWallLarge, Team.derelict);
                placeFootprintStrict(tiles, cx + a, cy + 6, Blocks.scrapWallLarge, Team.derelict);
            }
        }
    }

    /** Places a real breachable enemy Sentinel Fortress (destructible walls, laser turrets, dome, core + treasure ore!). */
    public static void buildSentinelFortress(Tiles tiles, int cx, int cy, int diff, boolean bossCitadel) {
        int rad = bossCitadel ? 18 : 12;
        int turRad = bossCitadel ? 10 : 7;
        int wRad = bossCitadel ? 14 : 10;
        // Cover full 2x2 outer wall corners: ceil(sqrt(2) * (wRad + 1)) -> 16 (outpost) / 22 (citadel).
        int padRad = bossCitadel ? 22 : 16;

        // Clamp center so walls ([-wRad .. +wRad+1]) and wave spawn marker (cy + rad + 2) fit strictly inside clearPad margins.
        int minX = wRad + 1;
        int maxX = tiles.width - (wRad + 3);
        int minY = wRad + 1;
        int maxY = tiles.height - Math.max(wRad + 3, rad + 3);
        cx = clampCenter(cx, minX, maxX);
        cy = clampCenter(cy, minY, maxY);

        clearPad(tiles, cx, cy, padRad, HackusatedEnvironment.singularityPlating);

        // Reward veins right inside the breached fortress!
        stampOrePatch(tiles, cx - 6, cy - 6, 4, bossCitadel ? HackusatedEnvironment.oreNullIngot : HackusatedEnvironment.oreVoidite);
        stampOrePatch(tiles, cx + 6, cy + 6, 4, HackusatedEnvironment.oreQuantumMatrix);

        // Enemy core + spawn marker
        Block core = bossCitadel ? Blocks.coreNucleus : Blocks.coreFoundation;
        placeFootprintStrict(tiles, cx, cy, core, Team.crux);
        int spawnY = cy + rad + 2;
        if (tiles.in(cx, spawnY)) tiles.getn(cx, spawnY).setOverlay(Blocks.spawn);

        // Security shield dome(s) separated cleanly from the core, turrets, walls, and gates.
        // Normal outpost: (-4, -4) covers [-5..-3]x[-5..-3], clear of coreFoundation [-1..2], turrets at +-7, and walls at -10/10.
        // Boss citadel: (0, -6) and (+6, 0) stay clear of coreNucleus [-2..2], cardinal turrets at +-10, and corner turrets at (+-9, +-9).
        int domeX = bossCitadel ? cx : cx - 4;
        int domeY = bossCitadel ? cy - 6 : cy - 4;
        placeFootprintStrict(tiles, domeX, domeY, HackusatedBlocks.sentinelDome, Team.crux);

        // Ring of destructible Sentinel laser turrets
        for (int[] off : new int[][]{{-turRad, 0}, {turRad, 0}, {0, turRad}, {0, -turRad}}) {
            placeFootprintStrict(tiles, cx + off[0], cy + off[1], HackusatedBlocks.sentinelTurret, Team.crux);
        }

        // Perimeter ring of breachable 2x2 Sentinel Bastion Walls with open cardinal gates ([-2..+3])
        for (int i = -wRad; i <= wRad; i += 2) {
            if (Math.abs(i) <= 2) continue; // gates for thrilling push!
            placeFootprintStrict(tiles, cx + i, cy - wRad, HackusatedBlocks.sentinelWall, Team.crux);
            placeFootprintStrict(tiles, cx + i, cy + wRad, HackusatedBlocks.sentinelWall, Team.crux);
            if (Math.abs(i) < wRad) {
                placeFootprintStrict(tiles, cx - wRad, cy + i, HackusatedBlocks.sentinelWall, Team.crux);
                placeFootprintStrict(tiles, cx + wRad, cy + i, HackusatedBlocks.sentinelWall, Team.crux);
            }
        }

        // Extra boss turrets and second shield dome in Citadel
        if (bossCitadel) {
            for (int[] off : new int[][]{{-9, -9}, {9, -9}, {-9, 9}, {9, 9}}) {
                placeFootprintStrict(tiles, cx + off[0], cy + off[1], HackusatedBlocks.sentinelTurret, Team.crux);
            }
            placeFootprintStrict(tiles, cx + 6, cy, HackusatedBlocks.sentinelDome, Team.crux);
        }
    }

    /** Build escalating custom security & boss waves per sector difficulty! */
    public static Seq<SpawnGroup> buildWaves(int sectorId) {
        Seq<SpawnGroup> waves = new Seq<>();
        waves.add(new SpawnGroup(UnitTypes.dagger) {{ begin = 0; end = 12; spacing = 1; unitAmount = 3; unitScaling = 1.5f; }});
        waves.add(new SpawnGroup(UnitTypes.flare) {{ begin = 2; end = 16; spacing = 2; unitAmount = 2; unitScaling = 1.5f; }});

        if (sectorId >= 1) {
            waves.add(new SpawnGroup(UnitTypes.mace) {{ begin = 3; spacing = 2; unitAmount = 3; unitScaling = 2f; }});
            waves.add(new SpawnGroup(UnitTypes.fortress) {{ begin = 6; spacing = 3; unitAmount = 2; unitScaling = 1.5f; }});
            // Mini-Boss Warden Prime!
            waves.add(new SpawnGroup(HackusatedUnits.wardenPrime) {{ begin = 9; spacing = 5; unitAmount = 1; shields = 2_000_000f; }});
        }
        if (sectorId >= 2) {
            waves.add(new SpawnGroup(UnitTypes.eclipse) {{ begin = 8; spacing = 4; unitAmount = 2; unitScaling = 1f; }});
            waves.add(new SpawnGroup(UnitTypes.corvus) {{ begin = 12; spacing = 5; unitAmount = 1; unitScaling = 1f; }});
        }
        if (sectorId >= 3) {
            waves.add(new SpawnGroup(UnitTypes.toxopid) {{ begin = 10; spacing = 4; unitAmount = 2; }});
            // Boss II: Abyssal Archon!
            waves.add(new SpawnGroup(HackusatedUnits.abyssalArchon) {{ begin = 14; spacing = 6; unitAmount = 1; shields = 10_000_000f; }});
        }
        if (sectorId >= 4) {
            waves.add(new SpawnGroup(HackusatedUnits.wardenPrime) {{ begin = 8; spacing = 4; unitAmount = 2; shields = 5_000_000f; }});
            waves.add(new SpawnGroup(HackusatedUnits.abyssalArchon) {{ begin = 12; spacing = 5; unitAmount = 1; shields = 20_000_000f; }});
            // Final Boss III: Singularity Overlord!
            waves.add(new SpawnGroup(HackusatedUnits.singularityOverlord) {{ begin = 18; spacing = 8; unitAmount = 1; shields = 100_000_000f; }});
        }
        return waves;
    }

    /** Small inner helper keeping player core placement clean. */
    private static final class CoreBlockStartHelper {
        static void placePlayerCore(Tile tile, int sectorId) {
            Block core = switch (sectorId) {
                case 0, 1 -> HackusatedBlocks.miniCore;
                case 2, 3 -> HackusatedBlocks.hackusatedCore;
                case 4 -> HackusatedBlocks.nexusCore;
                default -> HackusatedBlocks.miniCore;
            };
            tile.setBlock(core, Team.sharded, 0);
        }
    }
}
