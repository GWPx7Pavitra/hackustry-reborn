package hackustry.content;

import arc.graphics.*;
import arc.struct.*;
import mindustry.entities.abilities.*;
import mindustry.entities.bullet.*;
import mindustry.gen.*;
import mindustry.type.*;

/** 10 custom OP Hackusated ships & units — including Omega Prime, Hyperion Sovereign, and Chrono Sprite! */
public final class HackusatedUnits {
    public static UnitType omegaPrime, hyperionSovereign, chronoSprite,
        voidReaper, aegisGuardian, tempestAngel, glitchSeraph,
        singularityTitan, nanoFabricator, dpsDummy;

    public static final Seq<UnitType> all = new Seq<>();

    private static final Color CYAN = Color.valueOf("3df5e6");
    private static final Color MAGENTA = Color.valueOf("ff4fd8");
    private static final Color GOLD = Color.valueOf("ffd65c");
    private static final Color DARK_OUTLINE = Color.valueOf("161b28");

    private HackusatedUnits() {}

    public static void load() {
        all.clear();

        // 1. Flagship Core Ship for Omega Core!
        omegaPrime = register(new UnitType("omega-prime") {{
            localizedName = "Omega Prime";
            description = "Flagship command warship of the Omega Core. Insane build/mine speed, twin piercing plasma rails, repair aura, and force shield.";
            constructor = UnitEntity::create;
            flying = true;
            coreUnitDock = true;
            alwaysUnlocked = true;
            health = 10_000_000f;
            armor = 250f;
            speed = 11f;
            accel = 0.25f;
            drag = 0.12f;
            rotateSpeed = 20f;
            hitSize = 18f;
            buildSpeed = 45f;
            buildRange = 520f;
            mineSpeed = 80f;
            mineTier = 99;
            itemCapacity = 5000;
            outlineColor = DARK_OUTLINE;
            engineColor = CYAN;
            engineOffset = 10f;
            engineSize = 4.5f;
            abilities.add(new RepairFieldAbility(50000f, 30f, 220f));
            abilities.add(new ForceFieldAbility(70f, 50000f, 5_000_000f, 60f));
            weapons.add(new Weapon("") {{
                mirror = true;
                x = 7f;
                y = 4f;
                reload = 5f;
                shootSound = Sounds.shootBeamPlasma;
                bullet = new LaserBulletType(250_000f) {{
                    length = 380f;
                    width = 14f;
                    lifetime = 12f;
                    collidesAir = true;
                    collidesGround = true;
                    colors = new Color[]{MAGENTA.cpy().a(0.55f), CYAN, Color.white};
                }};
            }});
        }});

        // 2. Colossal Core Ship for Hyperion Nexus Core!
        hyperionSovereign = register(new UnitType("hyperion-sovereign") {{
            localizedName = "Hyperion Sovereign";
            description = "Supreme dreadnought core ship of the Hyperion Nexus Core. Quad orbital rails, 100x build speed, 50k cargo, near-infinite shields.";
            constructor = UnitEntity::create;
            flying = true;
            coreUnitDock = true;
            alwaysUnlocked = true;
            health = 100_000_000f;
            armor = 1000f;
            speed = 9f;
            accel = 0.2f;
            drag = 0.1f;
            rotateSpeed = 14f;
            hitSize = 28f;
            buildSpeed = 120f;
            buildRange = 800f;
            mineSpeed = 160f;
            mineTier = 99;
            itemCapacity = 50000;
            outlineColor = DARK_OUTLINE;
            engineColor = GOLD;
            engineOffset = 15f;
            engineSize = 6.5f;
            abilities.add(new RepairFieldAbility(500_000f, 20f, 320f));
            abilities.add(new ForceFieldAbility(130f, 500_000f, 50_000_000f, 30f));
            weapons.add(new Weapon("") {{
                mirror = true;
                x = 12f;
                y = 6f;
                reload = 4f;
                shootSound = Sounds.shootBeamPlasma;
                bullet = new LaserBulletType(1_000_000f) {{
                    length = 520f;
                    width = 20f;
                    lifetime = 14f;
                    collidesAir = true;
                    collidesGround = true;
                    colors = new Color[]{GOLD.cpy().a(0.6f), CYAN, Color.white};
                }};
            }});
        }});

        // 3. Zippy Micro-Core Drone for Chrono Micro Core!
        chronoSprite = register(new UnitType("chrono-sprite") {{
            localizedName = "Chrono Sprite";
            description = "Hyper-agile micro-core drone with instant tier-99 mining and rapid building.";
            constructor = UnitEntity::create;
            flying = true;
            coreUnitDock = true;
            alwaysUnlocked = true;
            health = 500_000f;
            armor = 50f;
            speed = 18f;
            accel = 0.35f;
            drag = 0.15f;
            rotateSpeed = 30f;
            hitSize = 10f;
            buildSpeed = 30f;
            buildRange = 400f;
            mineSpeed = 60f;
            mineTier = 99;
            itemCapacity = 2000;
            outlineColor = DARK_OUTLINE;
            engineColor = CYAN;
            engineOffset = 6f;
            engineSize = 3f;
            abilities.add(new ShieldRegenFieldAbility(5000f, 500_000f, 40f, 120f));
        }});

        // 4. Void Reaper (Stealth Rail Interceptor)
        voidReaper = register(new UnitType("void-reaper") {{
            localizedName = "Void Reaper";
            description = "Ultra-fast interceptor firing piercing magenta annihilation beams.";
            constructor = UnitEntity::create;
            flying = true;
            alwaysUnlocked = true;
            health = 5_000_000f;
            speed = 15f;
            accel = 0.3f;
            drag = 0.1f;
            rotateSpeed = 24f;
            hitSize = 16f;
            outlineColor = DARK_OUTLINE;
            engineColor = MAGENTA;
            engineOffset = 10f;
            engineSize = 4f;
            weapons.add(new Weapon("") {{
                mirror = false;
                x = 0f;
                y = 6f;
                reload = 3f;
                shootSound = Sounds.shootBeamPlasma;
                bullet = new LaserBulletType(5_000_000f) {{
                    length = 460f;
                    width = 12f;
                    lifetime = 10f;
                    collidesAir = true;
                    collidesGround = true;
                    colors = new Color[]{Color.valueOf("6a24ff"), MAGENTA, Color.white};
                }};
            }});
        }});

        // 5. Aegis Guardian (Shield Tank Carrier)
        aegisGuardian = register(new UnitType("aegis-guardian") {{
            localizedName = "Aegis Guardian";
            description = "Indestructible flying bastion projecting massive shields for every nearby ally.";
            constructor = UnitEntity::create;
            flying = true;
            alwaysUnlocked = true;
            health = 50_000_000f;
            armor = 500f;
            speed = 6f;
            hitSize = 26f;
            outlineColor = DARK_OUTLINE;
            engineColor = CYAN;
            engineOffset = 12f;
            engineSize = 5f;
            abilities.add(new ForceFieldAbility(220f, 1_000_000f, 100_000_000f, 30f));
            abilities.add(new ShieldRegenFieldAbility(200_000f, 10_000_000f, 30f, 260f));
        }});

        // 6. Tempest Angel (Lightning & Heal Cruiser)
        tempestAngel = register(new UnitType("tempest-angel") {{
            localizedName = "Tempest Angel";
            description = "Radiant support cruiser combining massive healing fields with lightning storms.";
            constructor = UnitEntity::create;
            flying = true;
            alwaysUnlocked = true;
            health = 15_000_000f;
            speed = 10f;
            hitSize = 20f;
            outlineColor = DARK_OUTLINE;
            engineColor = GOLD;
            engineOffset = 11f;
            engineSize = 4.5f;
            abilities.add(new RepairFieldAbility(2_000_000f, 15f, 340f));
            weapons.add(new Weapon("") {{
                mirror = true;
                x = 9f;
                y = 2f;
                reload = 4f;
                bullet = new LightningBulletType() {{
                    damage = 50_000f;
                    lightningLength = 36;
                    lightningColor = GOLD;
                }};
            }});
        }});

        // 7. Glitch Seraph (Homing Swarm Destroyer)
        glitchSeraph = register(new UnitType("glitch-seraph") {{
            localizedName = "Glitch Seraph";
            description = "Chaotic destroyer unleashing rapid homing cyan-magenta plasma barrages.";
            constructor = UnitEntity::create;
            flying = true;
            alwaysUnlocked = true;
            health = 12_000_000f;
            speed = 13f;
            hitSize = 18f;
            outlineColor = DARK_OUTLINE;
            engineColor = MAGENTA;
            engineOffset = 9f;
            engineSize = 4f;
            weapons.add(new Weapon("") {{
                mirror = true;
                x = 8f;
                y = 4f;
                reload = 2f;
                bullet = new BasicBulletType(10f, 25_000f) {{
                    homingPower = 0.25f;
                    homingRange = 360f;
                    lifetime = 55f;
                    width = 9f;
                    height = 14f;
                    frontColor = CYAN;
                    backColor = MAGENTA;
                    collidesAir = true;
                    collidesGround = true;
                }};
            }});
        }});

        // 8. Singularity Titan (Siege Mothership)
        singularityTitan = register(new UnitType("singularity-titan") {{
            localizedName = "Singularity Titan";
            description = "Colossal flying mothership firing devastating void-plasma super-shells.";
            constructor = UnitEntity::create;
            flying = true;
            alwaysUnlocked = true;
            health = 250_000_000f;
            armor = 2000f;
            speed = 5f;
            hitSize = 36f;
            outlineColor = DARK_OUTLINE;
            engineColor = MAGENTA;
            engineOffset = 18f;
            engineSize = 7f;
            abilities.add(new ForceFieldAbility(160f, 1_000_000f, 200_000_000f, 30f));
            weapons.add(new Weapon("") {{
                mirror = false;
                x = 0f;
                y = 10f;
                reload = 18f;
                bullet = new BasicBulletType(7f, 25_000_000f) {{
                    splashDamage = 10_000_000f;
                    splashDamageRadius = 120f;
                    lifetime = 90f;
                    width = 24f;
                    height = 24f;
                    frontColor = Color.white;
                    backColor = Color.valueOf("8246e6");
                    pierce = true;
                    pierceCap = 12;
                    collidesAir = true;
                    collidesGround = true;
                }};
            }});
        }});

        // 9. Nano Fabricator (Dedicated Mega-Builder Ship)
        nanoFabricator = register(new UnitType("nano-fabricator") {{
            localizedName = "Nano Fabricator";
            description = "Dedicated mega-builder & universal miner (100x build speed, 200x mine speed, 100k cargo).";
            constructor = UnitEntity::create;
            flying = true;
            alwaysUnlocked = true;
            health = 5_000_000f;
            speed = 14f;
            hitSize = 14f;
            buildSpeed = 100f;
            buildRange = 900f;
            mineSpeed = 200f;
            mineTier = 99;
            itemCapacity = 100_000;
            outlineColor = DARK_OUTLINE;
            engineColor = GOLD;
            engineOffset = 8f;
            engineSize = 4f;
            abilities.add(new RepairFieldAbility(100_000f, 20f, 240f));
        }});

        // 10. DPS Test Dummy (Target Practice Drone!)
        dpsDummy = register(new UnitType("dps-dummy") {{
            localizedName = "DPS Test Dummy";
            description = "100M HP stationary target drone for turret DPS testing. Never shoots back.";
            constructor = UnitEntity::create;
            flying = true;
            alwaysUnlocked = true;
            health = 100_000_000f;
            armor = 0f;
            speed = 0.05f;
            hitSize = 20f;
            outlineColor = DARK_OUTLINE;
            engineSize = 0f;
            drawCell = false;
            abilities.add(new RepairFieldAbility(50_000_000f, 600f, 20f));
        }});
    }

    private static UnitType register(UnitType u) {
        all.add(u);
        return u;
    }
}
