package hackustry.content;

import arc.graphics.*;
import arc.struct.*;
import mindustry.type.*;

/** 8 custom cheat/sandbox items registered by Hackustry Reborn v3.0. */
public final class HackusatedItems {
    public static Item hackium, voidite, chronosShard, omegaAlloy,
        quantumCoreItem, glitchDust, aetherCrystal, nullIngot;

    public static final Seq<Item> all = new Seq<>();

    private HackusatedItems() {}

    public static void load() {
        all.clear();

        hackium = make("hackium", "Hackium", "Superconductive luminous cyan meta-ingot for OP structures.", "3df5e6", 0.5f, 0f, 0f, 1.5f, 9, 0.2f);
        voidite = make("voidite", "Voidite", "Dense obsidian-violet singularity crystal with extreme energy density.", "8246e6", 1.2f, 0f, 1.5f, 0.8f, 10, 0.2f);
        chronosShard = make("chronos-shard", "Chronos Shard", "Golden-cyan temporal shard accelerating clocks and logistics.", "ffd65c", 0.2f, 0f, 0.2f, 2.0f, 9, 0.2f);
        omegaAlloy = make("omega-alloy", "Omega Alloy", "Radiant gold-magenta alloy forged for endgame super-weapons.", "ff6ec8", 0.8f, 0f, 0.4f, 1.8f, 10, 0.1f);
        quantumCoreItem = make("quantum-core-item", "Quantum Matrix", "Hyper-dense white-cyan processor matrix used in portals and cores.", "50ebff", 0f, 0f, 0f, 2.5f, 10, 0.1f);
        glitchDust = make("glitch-dust", "Glitch Dust", "Unstable electric magenta powder with wild explosive charge.", "ff4fd8", 3.5f, 1.5f, 0.6f, 3.0f, 8, 0.2f);
        aetherCrystal = make("aether-crystal", "Aether Crystal", "Pure sky-blue barrier crystal radiating massive shield energy.", "78cdff", 0f, 0f, 0f, 1.2f, 8, 0.2f);
        nullIngot = make("null-ingot", "Null Ingot", "Pitch-black void bar engineered to absorb infinite force.", "2d344a", 0f, 0f, 0f, 0f, 12, 0.1f);
    }

    private static Item make(String id, String name, String desc, String hex,
                             float explosivenessVal, float flammabilityVal, float radioactivityVal,
                             float chargeVal, int hardnessVal, float costVal) {
        Item item = new Item(id, Color.valueOf(hex));
        // Assign after construction so parameter names can never shadow inherited Item fields.
        item.localizedName = name;
        item.description = desc;
        item.alwaysUnlocked = true;
        item.explosiveness = explosivenessVal;
        item.flammability = flammabilityVal;
        item.radioactivity = radioactivityVal;
        item.charge = chargeVal;
        item.hardness = hardnessVal;
        item.cost = costVal;
        item.healthScaling = 5f;
        all.add(item);
        return item;
    }

    public static void applyProgressionMode(boolean progression) {
        for (Item item : all) {
            if (!progression) {
                item.alwaysUnlocked = true;
            } else {
                item.alwaysUnlocked = (item == hackium || item == aetherCrystal);
            }
        }
    }
}
