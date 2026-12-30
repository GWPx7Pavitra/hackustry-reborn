package hackustry.content;

import arc.graphics.*;
import arc.struct.*;
import mindustry.type.*;

/** 8 custom cheat/sandbox status effects registered by Hackustry Reborn v3.0. */
public final class HackusatedStatuses {
    public static StatusEffect omegaOverdrive, godBlessing, chronoFreeze, nullDrain,
        hyperHaste, glassCannon, pacified, glitchWarp;

    public static final Seq<StatusEffect> all = new Seq<>();

    private HackusatedStatuses() {}

    public static void load() {
        all.clear();

        omegaOverdrive = add(new StatusEffect("omega-overdrive") {{
            localizedName = "Omega Overdrive";
            description = "5x speed, 5x fire rate, 5x build speed, 2x max HP.";
            color = Color.valueOf("ffd65c");
            speedMultiplier = 5f;
            reloadMultiplier = 5f;
            buildSpeedMultiplier = 5f;
            healthMultiplier = 2f;
            damageMultiplier = 2f;
            alwaysUnlocked = true;
        }});

        godBlessing = add(new StatusEffect("god-blessing") {{
            localizedName = "God Blessing";
            description = "10x damage, 10x HP, massive regen (-5000 dps).";
            color = Color.valueOf("50ffd2");
            healthMultiplier = 10f;
            damageMultiplier = 10f;
            reloadMultiplier = 3f;
            speedMultiplier = 2f;
            damage = -83.3f; // heals ~5000 HP/sec!
            alwaysUnlocked = true;
        }});

        chronoFreeze = add(new StatusEffect("chrono-freeze") {{
            localizedName = "Chrono Freeze";
            description = "Locks targets almost motionless and stops firing.";
            color = Color.valueOf("78ebff");
            speedMultiplier = 0.001f;
            reloadMultiplier = 0.001f;
            disarm = true;
            alwaysUnlocked = true;
        }});

        nullDrain = add(new StatusEffect("null-drain") {{
            localizedName = "Null Drain";
            description = "Rapid continuous void damage, slow, and disarm.";
            color = Color.valueOf("c84bff");
            speedMultiplier = 0.35f;
            disarm = true;
            damage = 2500f; // ~150k DPS!
            alwaysUnlocked = true;
        }});

        hyperHaste = add(new StatusEffect("hyper-haste") {{
            localizedName = "Hyper Haste";
            description = "8x movement speed and 4x build speed.";
            color = Color.valueOf("3df5e6");
            speedMultiplier = 8f;
            buildSpeedMultiplier = 4f;
            alwaysUnlocked = true;
        }});

        glassCannon = add(new StatusEffect("glass-cannon") {{
            localizedName = "Glass Cannon";
            description = "50x weapon damage at 0.1x health.";
            color = Color.valueOf("ff5a64");
            damageMultiplier = 50f;
            healthMultiplier = 0.1f;
            reloadMultiplier = 3f;
            alwaysUnlocked = true;
        }});

        pacified = add(new StatusEffect("pacified") {{
            localizedName = "Pacified";
            description = "Completely disarms the unit.";
            color = Color.valueOf("bebed7");
            disarm = true;
            alwaysUnlocked = true;
        }});

        glitchWarp = add(new StatusEffect("glitch-warp") {{
            localizedName = "Glitch Warp";
            description = "Chaotic 12x speed and 10x fire rate.";
            color = Color.valueOf("ff4fd8");
            speedMultiplier = 12f;
            reloadMultiplier = 10f;
            damageMultiplier = 3f;
            alwaysUnlocked = true;
        }});
    }

    private static StatusEffect add(StatusEffect s) {
        all.add(s);
        return s;
    }

    public static void applyProgressionMode(boolean progression) {
        for (StatusEffect s : all) {
            if (!progression) s.alwaysUnlocked = true;
            else s.alwaysUnlocked = (s == omegaOverdrive);
        }
    }
}
