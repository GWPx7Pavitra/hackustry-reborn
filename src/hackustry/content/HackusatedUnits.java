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
        singularityTitan, nanoFabricator, dpsDummy,
        wardenPrime, abyssalArchon, singularityOverlord;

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
            trailLength = 14;
            trailColor = CYAN;
            lightRadius = 90f;
            lightColor = CYAN;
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
            trailLength = 20;
            trailColor = GOLD;
            lightRadius = 130f;
            lightColor = GOLD;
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
            trailLength = 10;
            trailColor = CYAN;
            lightRadius = 60f;
            lightColor = CYAN;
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
            trailLength = 18;
            trailColor = MAGENTA;
            lightRadius = 85f;
            lightColor = MAGENTA;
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

        // 11. Boss I: Warden Prime (Sector 2/3 Security Guardian!)
        wardenPrime = register(new UnitType("warden-prime") {{
            localizedName = "Warden Prime";
            description = "Armored Sentinel guardian boss. 25M HP, crimson-gold orbital beams, EMP slow missiles, and regenerating shield.";
            constructor = UnitEntity::create;
            flying = true;
            alwaysUnlocked = true;
            health = 25_000_000f;
            armor = 600f;
            speed = 3.2f;
            accel = 0.08f;
            drag = 0.05f;
            rotateSpeed = 4.5f;
            hitSize = 36f;
            outlineColor = Color.valueOf("181018");
            engineColor = Color.valueOf("ff3a5c");
            engineOffset = 18f;
            engineSize = 7f;
            trailLength = 18;
            trailColor = Color.valueOf("ff3a5c");
            lightRadius = 120f;
            lightColor = Color.valueOf("ff3a5c");
            abilities.add(new ForceFieldAbility(110f, 150_000f, 10_000_000f, 90f));
            weapons.add(new Weapon("") {{
                shootCone = 28f;
                mirror = true;
                x = 13f;
                y = 6f;
                reload = 22f;
                shootSound = Sounds.shootBeamPlasma;
                bullet = new LaserBulletType(180_000f) {{
                    length = 420f;
                    width = 18f;
                    lifetime = 16f;
                    collidesAir = true;
                    collidesGround = true;
                    colors = new Color[]{Color.valueOf("ff2e5566"), Color.valueOf("ff783c"), Color.white};
                }};
            }});
            weapons.add(new Weapon("") {{
                mirror = true;
                x = 18f;
                y = -2f;
                reload = 40f;
                bullet = new BasicBulletType(6.5f, 45_000f) {{
                    splashDamage = 25_000f;
                    splashDamageRadius = 70f;
                    homingPower = 0.14f;
                    homingRange = 360f;
                    status = HackusatedStatuses.chronoFreeze;
                    statusDuration = 75f;
                    lifetime = 80f;
                    width = 12f;
                    height = 16f;
                    frontColor = GOLD;
                    backColor = Color.valueOf("ff3a5c");
                }};
            }});
        }});

        // 12. Boss II: Abyssal Archon (Sector 4 Void Trench Boss!)
        abyssalArchon = register(new UnitType("abyssal-archon") {{
            localizedName = "Abyssal Archon";
            description = "Void dreadnought boss. 150M HP, Null Drain plasma barrages, chain lightning storms, and heavy regenerating barriers.";
            constructor = UnitEntity::create;
            flying = true;
            alwaysUnlocked = true;
            health = 150_000_000f;
            armor = 1200f;
            speed = 2.8f;
            accel = 0.06f;
            drag = 0.05f;
            rotateSpeed = 3.8f;
            hitSize = 44f;
            outlineColor = Color.valueOf("120a1e");
            engineColor = Color.valueOf("d746ff");
            engineOffset = 22f;
            engineSize = 8f;
            trailLength = 22;
            trailColor = Color.valueOf("d746ff");
            lightRadius = 150f;
            lightColor = Color.valueOf("d746ff");
            abilities.add(new ForceFieldAbility(150f, 600_000f, 60_000_000f, 60f));
            abilities.add(new RepairFieldAbility(1_500_000f, 45f, 180f));
            weapons.add(new Weapon("") {{
                shootCone = 30f;
                mirror = true;
                x = 16f;
                y = 8f;
                reload = 14f;
                shootSound = Sounds.shootBeamPlasma;
                bullet = new LaserBulletType(650_000f) {{
                    length = 520f;
                    width = 24f;
                    lifetime = 18f;
                    status = HackusatedStatuses.nullDrain;
                    statusDuration = 90f;
                    collidesAir = true;
                    collidesGround = true;
                    colors = new Color[]{Color.valueOf("761cb288"), MAGENTA, Color.white};
                }};
            }});
            weapons.add(new Weapon("") {{
                mirror = true;
                x = 10f;
                y = 0f;
                reload = 18f;
                bullet = new LightningBulletType() {{
                    damage = 120_000f;
                    lightningLength = 34;
                    lightningColor = Color.valueOf("d746ff");
                }};
            }});
        }});

        // 13. Final Boss III: Singularity Overlord (Sector 5 & Archipelago NW Citadel!)
        singularityOverlord = register(new UnitType("singularity-overlord") {{
            localizedName = "Singularity Overlord";
            description = "Supreme citadel boss: 500M HP, 2500 armor, 200M regenerating force shield, twin orbital annihilation rails, homing plasma volleys, and chain lightning!";
            constructor = UnitEntity::create;
            flying = true;
            alwaysUnlocked = true;
            health = 500_000_000f;
            armor = 2500f;
            speed = 2.4f;
            accel = 0.05f;
            drag = 0.05f;
            rotateSpeed = 3.0f;
            hitSize = 56f;
            outlineColor = Color.valueOf("120816");
            engineColor = Color.valueOf("ff2e55");
            engineOffset = 26f;
            engineSize = 10f;
            trailLength = 26;
            trailColor = Color.valueOf("ff2e55");
            lightRadius = 190f;
            lightColor = Color.valueOf("ff2e55");
            abilities.add(new ForceFieldAbility(220f, 2_000_000f, 200_000_000f, 45f));
            abilities.add(new RepairFieldAbility(5_000_000f, 30f, 240f));
            weapons.add(new Weapon("") {{
                shootCone = 32f;
                mirror = true;
                x = 20f;
                y = 10f;
                reload = 12f;
                shootSound = Sounds.beamMeltdown;
                bullet = new LaserBulletType(2_500_000f) {{
                    length = 640f;
                    width = 32f;
                    lifetime = 20f;
                    status = HackusatedStatuses.nullDrain;
                    statusDuration = 120f;
                    collidesAir = true;
                    collidesGround = true;
                    colors = new Color[]{Color.valueOf("ff2e5588"), GOLD, Color.white};
                }};
            }});
            weapons.add(new Weapon("") {{
                mirror = true;
                x = 14f;
                y = -4f;
                reload = 14f;
                bullet = new BasicBulletType(8f, 350_000f) {{
                    splashDamage = 200_000f;
                    splashDamageRadius = 110f;
                    homingPower = 0.25f;
                    homingRange = 540f;
                    pierce = true;
                    pierceCap = 6;
                    lifetime = 95f;
                    width = 18f;
                    height = 22f;
                    frontColor = GOLD;
                    backColor = Color.valueOf("ff2e55");
                    collidesAir = true;
                    collidesGround = true;
                }};
            }});
            weapons.add(new Weapon("") {{
                mirror = false;
                x = 0f;
                y = 14f;
                reload = 16f;
                bullet = new LightningBulletType() {{
                    damage = 400_000f;
                    lightningLength = 44;
                    lightningColor = Color.valueOf("ff3a5c");
                }};
            }});
        }});
    }

    public static void applyProgressionMode(boolean progression) {
        for (UnitType u : all) {
            if (!progression) {
                u.alwaysUnlocked = true;
            } else {
                // Only Chrono Sprite starter drone stays unlocked by default in Progression Mode
                u.alwaysUnlocked = (u == chronoSprite);
            }
        }
    }

    private static UnitType register(UnitType u) {
        all.add(u);
        return u;
    }
}
