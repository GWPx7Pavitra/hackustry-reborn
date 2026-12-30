package hackustry.content;

import arc.graphics.*;
import arc.struct.*;
import mindustry.type.*;

/** 6 custom cheat/sandbox liquids registered by Hackustry Reborn v3.0. */
public final class HackusatedLiquids {
    public static Liquid hyperCoolant, chronoFluid, liquidHackium, voidPlasma, omegaSerum, nullSludge;

    public static final Seq<Liquid> all = new Seq<>();

    private HackusatedLiquids() {}

    public static void load() {
        all.clear();

        hyperCoolant = make("hyper-coolant", "Hyper Coolant", "Absolute-zero quantum coolant with 5x heat capacity.", "46f5ff", 5.0f, 0.0f, 0.2f, 0f, true);
        chronoFluid = make("chrono-fluid", "Chrono Fluid", "Golden-cyan temporal fluid that supercharges machinery.", "ffd65c", 3.0f, 0.2f, 0.35f, 0f, true);
        liquidHackium = make("liquid-hackium", "Molten Hackium", "Luminous cyan liquid alloy powering Hackusated machines.", "28e1d7", 2.5f, 0.4f, 0.4f, 0f, true);
        voidPlasma = make("void-plasma", "Void Plasma", "Superheated magenta-indigo plasma used in orbital weaponry.", "be46ff", 1.2f, 1.0f, 0.5f, 2.5f, false);
        omegaSerum = make("omega-serum", "Omega Serum", "Radiant golden repair elixir restoring units and structures.", "ffc346", 2.0f, 0.25f, 0.3f, 0f, true);
        nullSludge = make("null-sludge", "Null Sludge", "Ultra-dense dark sludge that slows targets nearly to a halt.", "2a3048", 0.5f, 0.1f, 0.95f, 0f, false);
    }

    private static Liquid make(String id, String name, String desc, String hex,
                               float heatCap, float temp, float visc, float explo, boolean isCoolant) {
        Liquid liq = new Liquid(id, Color.valueOf(hex)) {{
            localizedName = name;
            description = desc;
            alwaysUnlocked = true;
            heatCapacity = heatCap;
            temperature = temp;
            viscosity = visc;
            explosiveness = explo;
            coolant = isCoolant;
            lightColor = Color.valueOf(hex).a(0.6f);
        }};
        all.add(liq);
        return liq;
    }

    public static void applyProgressionMode(boolean progression) {
        for (Liquid liq : all) {
            if (!progression) {
                liq.alwaysUnlocked = true;
            } else {
                liq.alwaysUnlocked = (liq == hyperCoolant);
            }
        }
    }
}
