package hackustry.world;

import arc.graphics.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.*;
import arc.util.noise.*;
import hackustry.content.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.maps.generators.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;

/**
 * Unique fractured-moon generator for Aetheris Shard (Part 21 — Beyond Singularity).
 * Produces shattered void/aether rift terrain, debris-ring plating, guaranteed endgame ores,
 * reachable core pad, and enemy bastion structures on Sector 2 (Singularity Fracture).
 */
public class AetherisPlanetGenerator extends PlanetGenerator {
    public AetherisPlanetGenerator() {
        defaultLoadout = Loadouts.basicShard;
        baseSeed = 21077;
    }

    @Override
    public float getHeight(Vec3 position) {
        float ridge = Simplex.noise3d(seed + 11, 4, 0.6, 1.8, position.x, position.y, position.z);
        return Math.max(0.1f, ridge * 0.85f + (position.y > 0.25f ? 0.25f : 0f));
    }

    @Override
    public void getColor(Vec3 position, Color out) {
        float h = getHeight(position);
        if (h > 0.72f) out.set(Color.valueOf("3df5e6")); // glowing fractured crystal crest
        else if (h > 0.48f) out.set(Color.valueOf("ff4fd8")); // void rift vein
        else if (h > 0.28f) out.set(Color.valueOf("232a3d")); // orbital slate
        else out.set(Color.valueOf("121520")); // deep fractured crust
    }

    @Override
    public void generate(Tiles tiles, Sector sec, WorldParams params) {
        this.tiles = tiles;
        this.sector = sec;
        int secId = sec != null ? sec.id : 0;
        int w = tiles.width, h = tiles.height;
        int cx = w / 2, cy = h / 2;

        // 1. Fractured moon terrain with crystalline fissures & orbital debris plating!
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                float crack = Simplex.noise2d(seed + 41 + secId * 13, 3, 0.55, 1.0 / 20.0, x, y);
                float elev = Simplex.noise2d(seed + 97 + secId * 17, 4, 0.5, 1.0 / 28.0, x, y);
                Floor fl = crack > 0.64f ? HackusatedEnvironment.aetherSlate
                    : (crack < 0.34f ? HackusatedEnvironment.voidBasalt : HackusatedEnvironment.obsidianFloor);
                Block wall = elev > 0.82f ? HackusatedEnvironment.voidWall : Blocks.air;
                Block ov = Blocks.air;
                if (wall == Blocks.air) {
                    float oreN = Simplex.noise2d(seed + 223 + secId * 7, 2, 0.5, 1.0 / 11.0, x, y);
                    if (oreN > 0.75f) {
                        ov = switch (secId % 3) {
                            case 0 -> HackusatedEnvironment.oreOmegaAlloy;
                            case 1 -> HackusatedEnvironment.oreChronosShard;
                            default -> HackusatedEnvironment.oreNullIngot;
                        };
                    }
                }
                tiles.set(x, y, new Tile(x, y, fl, ov, wall));
            }
        }

        // 2. Player landing pad + guaranteed starter & endgame resources!
        int startX = secId == 2 ? Math.max(24, w / 4) : cx;
        int startY = secId == 2 ? Math.max(24, h / 4) : cy;
        HackusisPlanetGenerator.clearPad(tiles, startX, startY, 18, HackusatedEnvironment.singularityPlating);
        HackusisPlanetGenerator.stampOrePatch(tiles, startX - 10, startY, 4, Blocks.oreCopper);
        HackusisPlanetGenerator.stampOrePatch(tiles, startX + 10, startY, 4, Blocks.oreLead);
        HackusisPlanetGenerator.stampOrePatch(tiles, startX, startY - 10, 4, HackusatedEnvironment.oreHackium);
        HackusisPlanetGenerator.stampOrePatch(tiles, startX, startY + 10, 4, HackusatedEnvironment.oreOmegaAlloy);
        HackusisPlanetGenerator.stampOrePatch(tiles, startX + 12, startY + 10, 3, HackusatedEnvironment.oreVoidite);
        HackusisPlanetGenerator.stampOrePatch(tiles, startX - 12, startY - 10, 3, HackusatedEnvironment.oreNullIngot);

        // Place player core & wave spawn marker.
        tiles.getn(startX, startY).setBlock(HackusatedBlocks.miniCore, Team.sharded, 0);
        int spawnX = Math.min(w - 10, w - 24);
        int spawnY = Math.min(h - 10, h - 24);
        if (tiles.in(spawnX, spawnY)) tiles.getn(spawnX, spawnY).setOverlay(Blocks.spawn);

        // 3. Sector-specific playable structure landmarks!
        if (secId == 0) {
            // Orbital Station Wreck pad NE of base
            int wx = Math.min(w - 16, startX + 32), wy = Math.min(h - 16, startY + 26);
            HackusisPlanetGenerator.clearPad(tiles, wx, wy, 8, HackusatedEnvironment.singularityPlating);
            tiles.getn(wx, wy).setBlock(Blocks.siliconSmelter, Team.derelict, 0);
            tiles.getn(wx - 3, wy).setBlock(Blocks.titaniumWall, Team.derelict, 0);
            tiles.getn(wx + 3, wy).setBlock(Blocks.titaniumWall, Team.derelict, 0);
        } else if (secId == 1) {
            // Distant energy relays with clear lane between them
            int r1x = Math.min(w - 16, startX + 36), r1y = startY;
            int r2x = Math.min(w - 16, startX + 36), r2y = Math.min(h - 16, startY + 32);
            HackusisPlanetGenerator.clearPad(tiles, r1x, r1y, 5, HackusatedEnvironment.singularityPlating);
            HackusisPlanetGenerator.clearPad(tiles, r2x, r2y, 5, HackusatedEnvironment.singularityPlating);
            tiles.getn(r1x, r1y).setBlock(Blocks.powerNode, Team.derelict, 0);
            tiles.getn(r2x, r2y).setBlock(Blocks.battery, Team.derelict, 0);
        } else {
            // Fortified Enemy Complex in NE for moving gravitational hazard target!
            int fx = Math.min(w - 28, w - 36), fy = Math.min(h - 28, h - 36);
            HackusisPlanetGenerator.buildSentinelFortress(tiles, fx, fy, 9, false);
        }

        // Clear accessible corridor toward landmark.
        if (tiles.in(startX, startY) && tiles.in(spawnX, spawnY)) {
            int steps = Math.max(Math.abs(spawnX - startX), Math.abs(spawnY - startY));
            for (int i = 0; i <= steps; i++) {
                float f = i / (float) Math.max(1, steps);
                int px = Math.round(Mathf.lerp(startX, spawnX, f));
                int py = Math.round(Mathf.lerp(startY, spawnY, f));
                Tile t = tiles.getn(px, py);
                if (t.build == null && !t.floor().isLiquid) {
                    t.setFloor(HackusatedEnvironment.singularityPlating);
                    t.setBlock(Blocks.air);
                }
            }
        }
    }

    @Override
    protected void generate() {}

    @Override
    public void postGenerate(Tiles tiles) {
        if (sector != null && sector.preset != null && Vars.state != null && Vars.state.rules != null) {
            Vars.state.rules.spawns = HackusisPlanetGenerator.buildWaves(4);
        }
    }
}
