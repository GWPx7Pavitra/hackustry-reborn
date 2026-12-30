package hackustry.content;

import arc.graphics.*;
import mindustry.world.*;
import mindustry.world.blocks.environment.*;

/** Real biome floors, cliff walls, mineable ore overlays (8), liquid pools (6), and crystal props (3) for Hackusis Prime & Archipelago. */
public final class HackusatedEnvironment {
    // Biome Floors (6)
    public static Floor obsidianFloor, aetherSlate, chronoSand, glitchShale, voidBasalt, singularityPlating;
    // Cliff StaticWalls (5)
    public static StaticWall obsidianWall, aetherWall, chronoWall, glitchWall, voidWall;
    // Mineable Ore Overlays (8 — matching all 8 custom items!)
    public static OreBlock oreHackium, oreAetherCrystal, oreGlitchDust, oreChronosShard,
        oreOmegaAlloy, oreVoidite, oreQuantumMatrix, oreNullIngot;
    // Pumpable Liquid Pools (6 — matching all 6 custom liquids!)
    public static Floor poolHyperCoolant, poolLiquidHackium, poolChronoFluid,
        poolOmegaSerum, poolVoidPlasma, poolNullSludge;
    // Decorative Landmarks / Props (3)
    public static Prop hackiumCrystalProp, voiditeShardProp, chronoObeliskProp;

    private HackusatedEnvironment() {}

    public static void load() {
        // --- 6 Biome Floors ---
        obsidianFloor = new Floor("obsidian-floor", 3) {{
            localizedName = "Obsidian Floor";
            mapColor = Color.valueOf("242834");
            supportsOverlay = true;
            wall = obsidianWall;
        }};
        aetherSlate = new Floor("aether-slate", 3) {{
            localizedName = "Aether Slate";
            mapColor = Color.valueOf("30425c");
            supportsOverlay = true;
        }};
        chronoSand = new Floor("chrono-sand", 3) {{
            localizedName = "Chrono Sand";
            mapColor = Color.valueOf("605034");
            supportsOverlay = true;
        }};
        glitchShale = new Floor("glitch-shale", 3) {{
            localizedName = "Glitch Shale";
            mapColor = Color.valueOf("342a4a");
            supportsOverlay = true;
        }};
        voidBasalt = new Floor("void-basalt", 3) {{
            localizedName = "Void Basalt";
            mapColor = Color.valueOf("181822");
            supportsOverlay = true;
        }};
        singularityPlating = new Floor("singularity-plating", 3) {{
            localizedName = "Singularity Plating";
            mapColor = Color.valueOf("2a2e3e");
            supportsOverlay = true;
        }};

        // --- 5 Cliff Walls ---
        obsidianWall = new StaticWall("obsidian-wall") {{
            localizedName = "Obsidian Wall";
            variants = 2;
            mapColor = Color.valueOf("161a24");
        }};
        aetherWall = new StaticWall("aether-wall") {{
            localizedName = "Aether Cliff";
            variants = 2;
            mapColor = Color.valueOf("1c2c44");
        }};
        chronoWall = new StaticWall("chrono-wall") {{
            localizedName = "Chrono Cliff";
            variants = 2;
            mapColor = Color.valueOf("44341c");
        }};
        glitchWall = new StaticWall("glitch-wall") {{
            localizedName = "Glitch Cliff";
            variants = 2;
            mapColor = Color.valueOf("221636");
        }};
        voidWall = new StaticWall("void-wall") {{
            localizedName = "Void Cliff";
            variants = 2;
            mapColor = Color.valueOf("0e0c16");
        }};

        // Link floor -> wall references
        obsidianFloor.wall = obsidianWall;
        aetherSlate.wall = aetherWall;
        chronoSand.wall = chronoWall;
        glitchShale.wall = glitchWall;
        voidBasalt.wall = voidWall;
        singularityPlating.wall = obsidianWall;

        // --- 8 Mineable Ores ---
        oreHackium = makeOre("ore-hackium", HackusatedItems.hackium);
        oreAetherCrystal = makeOre("ore-aether-crystal", HackusatedItems.aetherCrystal);
        oreGlitchDust = makeOre("ore-glitch-dust", HackusatedItems.glitchDust);
        oreChronosShard = makeOre("ore-chronos-shard", HackusatedItems.chronosShard);
        oreOmegaAlloy = makeOre("ore-omega-alloy", HackusatedItems.omegaAlloy);
        oreVoidite = makeOre("ore-voidite", HackusatedItems.voidite);
        oreQuantumMatrix = makeOre("ore-quantum-matrix", HackusatedItems.quantumCoreItem);
        oreNullIngot = makeOre("ore-null-ingot", HackusatedItems.nullIngot);

        // --- 6 Liquid Pools ---
        poolHyperCoolant = new Floor("pool-hyper-coolant", 0) {{
            localizedName = "Hyper Coolant Pool";
            isLiquid = true;
            shallow = true;
            liquidDrop = HackusatedLiquids.hyperCoolant;
            liquidMultiplier = 2.0f;
            speedMultiplier = 0.85f;
            mapColor = Color.valueOf("28b2c8");
            albedo = 0.7f;
        }};
        poolLiquidHackium = new Floor("pool-liquid-hackium", 0) {{
            localizedName = "Molten Hackium Pool";
            isLiquid = true;
            shallow = true;
            liquidDrop = HackusatedLiquids.liquidHackium;
            liquidMultiplier = 2.0f;
            speedMultiplier = 1.05f;
            status = HackusatedStatuses.hyperHaste;
            statusDuration = 60f;
            mapColor = Color.valueOf("18989c");
            albedo = 0.7f;
        }};
        poolChronoFluid = new Floor("pool-chrono-fluid", 0) {{
            localizedName = "Chrono Fluid Rapids";
            isLiquid = true;
            shallow = true;
            liquidDrop = HackusatedLiquids.chronoFluid;
            liquidMultiplier = 2.0f;
            speedMultiplier = 1.2f;
            status = HackusatedStatuses.hyperHaste;
            statusDuration = 120f;
            mapColor = Color.valueOf("b08826");
            albedo = 0.7f;
        }};
        poolOmegaSerum = new Floor("pool-omega-serum", 0) {{
            localizedName = "Omega Serum Spring";
            isLiquid = true;
            shallow = true;
            liquidDrop = HackusatedLiquids.omegaSerum;
            liquidMultiplier = 2.0f;
            speedMultiplier = 1.0f;
            status = HackusatedStatuses.godBlessing;
            statusDuration = 120f;
            mapColor = Color.valueOf("bc8024");
            albedo = 0.8f;
        }};
        poolVoidPlasma = new Floor("pool-void-plasma", 0) {{
            localizedName = "Void Plasma Rift";
            isLiquid = true;
            shallow = true;
            liquidDrop = HackusatedLiquids.voidPlasma;
            liquidMultiplier = 2.0f;
            speedMultiplier = 0.7f;
            damageTaken = 120f;
            status = HackusatedStatuses.nullDrain;
            statusDuration = 90f;
            mapColor = Color.valueOf("761cb2");
            albedo = 0.8f;
        }};
        poolNullSludge = new Floor("pool-null-sludge", 0) {{
            localizedName = "Null Sludge Moat";
            isLiquid = true;
            shallow = true;
            liquidDrop = HackusatedLiquids.nullSludge;
            liquidMultiplier = 2.0f;
            speedMultiplier = 0.25f;
            status = HackusatedStatuses.chronoFreeze;
            statusDuration = 60f;
            mapColor = Color.valueOf("141624");
            albedo = 0.5f;
        }};

        // --- 3 Decorative Props ---
        hackiumCrystalProp = new Prop("hackium-crystal-prop") {{
            localizedName = "Hackium Crystal";
            variants = 0;
        }};
        voiditeShardProp = new Prop("voidite-shard-prop") {{
            localizedName = "Voidite Shard";
            variants = 0;
        }};
        chronoObeliskProp = new Prop("chrono-obelisk-prop") {{
            localizedName = "Chrono Obelisk";
            variants = 0;
        }};
    }

    private static OreBlock makeOre(String name, mindustry.type.Item drop) {
        return new OreBlock(name, drop) {{
            variants = 3;
            oreDefault = false;
            useColor = true;
            playerUnmineable = false;
        }};
    }
}
