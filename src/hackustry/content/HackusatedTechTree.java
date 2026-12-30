package hackustry.content;

import arc.struct.*;
import mindustry.content.TechTree;
import mindustry.game.Objectives.*;
import mindustry.type.*;

import static hackustry.content.HackusatedBlocks.*;
import static hackustry.content.HackusatedItems.*;
import static hackustry.content.HackusatedLiquids.*;
import static hackustry.content.HackusatedPlanets.*;
import static hackustry.content.HackusatedStatuses.*;
import static hackustry.content.HackusatedUnits.*;
import static mindustry.content.TechTree.*;
import static mindustry.type.ItemStack.with;

/** Complete branched TechTree for Hackusis Prime linking ALL custom items, liquids, statuses, blocks, ships, and sectors. */
public final class HackusatedTechTree {
    private HackusatedTechTree() {}

    public static void load() {
        hackusisPrime.techTree = nodeRoot("hackusis-prime", miniCore, () -> {

            // ===== 1. SECTORS PROGRESSION =====
            node(quantumLanding, () -> {
                node(chronoCanyons, Seq.with(new SectorComplete(quantumLanding)), () -> {
                    node(voidTrench, Seq.with(new SectorComplete(chronoCanyons)), () -> {
                        node(nullSingularity, Seq.with(new SectorComplete(voidTrench)), () -> {});
                    });
                });
                node(aetherBastion, Seq.with(new SectorComplete(quantumLanding)), () -> {});
            });

            // ===== 2. RESOURCES (ALL 8 ITEMS + 6 LIQUIDS + 8 STATUSES) =====
            nodeProduce(hackium, () -> {
                nodeProduce(aetherCrystal, () -> {
                    nodeProduce(omegaAlloy, () -> {
                        // Reachable via Chrono Canyons; Aether Bastion stays cleanly optional!
                        nodeProduce(quantumCoreItem, Seq.with(new OnSector(chronoCanyons)), () -> {});
                    });
                });
                nodeProduce(chronosShard, Seq.with(new OnSector(chronoCanyons)), () -> {
                    nodeProduce(glitchDust, () -> {
                        nodeProduce(voidite, Seq.with(new OnSector(voidTrench)), () -> {
                            nodeProduce(nullIngot, Seq.with(new OnSector(nullSingularity)), () -> {});
                        });
                    });
                });

                // Liquids chain
                nodeProduce(hyperCoolant, () -> {
                    nodeProduce(liquidHackium, () -> {
                        nodeProduce(chronoFluid, () -> {
                            nodeProduce(omegaSerum, () -> {
                                nodeProduce(voidPlasma, () -> {
                                    nodeProduce(nullSludge, () -> {});
                                });
                            });
                        });
                    });
                });

                // Custom statuses catalogued cleanly under Hackium branch
                nodeProduce(omegaOverdrive, () -> {
                    nodeProduce(godBlessing, () -> {});
                    nodeProduce(hyperHaste, () -> {});
                    nodeProduce(chronoFreeze, () -> {
                        nodeProduce(pacified, () -> {});
                        nodeProduce(nullDrain, () -> {});
                    });
                    nodeProduce(glassCannon, () -> {});
                    nodeProduce(glitchWarp, () -> {});
                });
            });

            // ===== 3. LOGISTICS, TELEPORTERS & SOURCES =====
            node(hackusatedConveyor, with(hackium, 10), () -> {
                node(hackusatedSource, with(hackium, 40, aetherCrystal, 25), () -> {
                    node(omniVoid, with(hackium, 30), () -> {});
                    node(turboItemSource, with(chronosShard, 80, glitchDust, 60), () -> {
                        node(turboLiquidSource, with(chronosShard, 80), () -> {});
                        node(turboPowerSource, with(chronosShard, 100, omegaAlloy, 40), () -> {
                            node(superBattery, with(omegaAlloy, 120), () -> {});
                            node(cheatHeatSource, with(glitchDust, 120), () -> {});
                        });
                    });
                });
                node(chronoUnloader, with(chronosShard, 60, hackium, 60), () -> {
                    node(chronoPusher, with(chronosShard, 60), () -> {
                        node(itemConverter, with(omegaAlloy, 100, quantumCoreItem, 40), () -> {});
                    });
                });
            });

            // ===== 4. DEFENSE, WALLS & DPS =====
            node(hackiumBlaster, with(mindustry.content.Items.copper, 25, hackium, 10), () -> {});
            node(hackusatedWall, with(hackium, 10), () -> {
                node(hackusatedWallLarge, with(hackium, 40), () -> {
                    node(hackusatedWallHuge, with(aetherCrystal, 80), () -> {
                        node(hackusatedWallMega, with(omegaAlloy, 150), () -> {});
                    });
                    node(sentinelWall, with(voidite, 80), () -> {});
                    node(reflectWall, with(aetherCrystal, 120), () -> {
                        node(regenWall, with(omegaAlloy, 80), () -> {});
                    });
                });
                node(dpsWall1, with(hackium, 20), () -> {
                    node(dpsWall2, with(hackium, 40), () -> {
                        node(dpsWall3, with(hackium, 80), () -> {});
                    });
                });
                node(hackusatedDome, with(aetherCrystal, 160, chronosShard, 80), () -> {
                    node(sentinelDome, with(voidite, 150), () -> {});
                    node(globalDome, with(voidite, 300, nullIngot, 120), () -> {});
                });
            });

            // ===== 5. SUPPORT, HEAL, OVERDRIVE & CONTROL =====
            node(hackusatedMender, with(hackium, 60, aetherCrystal, 40), () -> {
                node(globalMender, with(omegaAlloy, 140), () -> {
                    node(repairTower, with(omegaAlloy, 180, quantumCoreItem, 60), () -> {});
                });
                node(hackusatedOverdrive, with(chronosShard, 90), () -> {
                    node(adjOverdrive, with(chronosShard, 180, glitchDust, 80), () -> {
                        node(buildTower, with(quantumCoreItem, 100), () -> {});
                        node(globalRadar, with(aetherCrystal, 120), () -> {});
                    });
                    node(chronoBuffer, with(omegaAlloy, 120), () -> {
                        node(chronoDebuffer, with(glitchDust, 120), () -> {});
                    });
                });
                node(enemyFreezer, with(chronosShard, 100), () -> {
                    node(enemyDisarmer, with(glitchDust, 120), () -> {});
                    node(blackHolePuller, with(voidite, 150), () -> {
                        node(chronoRepulsor, with(voidite, 150), () -> {});
                    });
                    node(hypnoTower, with(voidite, 220, quantumCoreItem, 80), () -> {
                        node(enemyEraser, with(nullIngot, 200), () -> {
                            node(killSwitch, with(nullIngot, 350, quantumCoreItem, 150), () -> {});
                        });
                    });
                });
                node(teamChanger, with(glitchDust, 60), () -> {
                    node(waveSkipper, with(hackium, 40), () -> {});
                });
            });

            // ===== 6. FIRST-10-MIN REFINERY, BEACON, LIQUIDS, FLEET & ENDGAME =====
            node(hackiumPump, with(mindustry.content.Items.copper, 20, mindustry.content.Items.lead, 15, hackium, 8), () -> {
                node(hackiumConduit, with(mindustry.content.Items.copper, 2, hackium, 1), () -> {
                    node(liquidAugmenter, with(hackium, 25, aetherCrystal, 15), () -> {
                        node(voidPlasmaCannon, with(hackium, 35, omegaAlloy, 20), () -> {});
                        node(stasisTrap, with(hackium, 25, chronosShard, 20), () -> {});
                    });
                });
            });

            node(coreFiller, with(hackium, 80), () -> {
                node(chronoVault, with(hackium, 120, aetherCrystal, 80), () -> {
                    node(infiniteVault, with(quantumCoreItem, 200, nullIngot, 120), () -> {});
                });
            });

            // Reachable right on Sector 0: Drill -> Crucible -> Survey Beacon + Omega Ship Fabricator + Fleet!
            node(hackiumDrill, with(mindustry.content.Items.copper, 25, mindustry.content.Items.lead, 15), () -> {
                node(hackiumCrucible, with(hackium, 40, aetherCrystal, 25), () -> {
                    node(surveyBeacon, with(omegaAlloy, 10, hackium, 10), () -> {});
                    node(chronosSynthesizer, with(chronosShard, 100, glitchDust, 80), () -> {
                        node(singularityForge, with(voidite, 160, omegaAlloy, 120), () -> {});
                    });
                    node(omegaFactory, with(hackium, 80, omegaAlloy, 40), () -> {
                        // Buildable ships live directly under Omega Ship Fabricator (before unlimited spawning!).
                        node(chronoSprite, () -> {
                            node(nanoFabricator, () -> {});
                            node(aegisGuardian, () -> {});
                            node(voidReaper, () -> {
                                node(glitchSeraph, () -> {
                                    node(singularityTitan, Seq.with(new SectorComplete(voidTrench)), () -> {});
                                });
                            });
                            node(tempestAngel, () -> {});
                            node(omegaPrime, Seq.with(new SectorComplete(quantumLanding)), () -> {
                                node(hyperionSovereign, Seq.with(new SectorComplete(nullSingularity)), () -> {});
                            });
                        });
                        // Unlimited spawning sits deeper after players earn useful manufactured ships.
                        node(hackusatedSpawner, with(quantumCoreItem, 120, omegaAlloy, 120), Seq.with(new SectorComplete(voidTrench)), () -> {
                            node(waveSpawnerPad, with(glitchDust, 100), () -> {});
                            node(dpsDummy, () -> {});
                            node(wardenPrime, Seq.with(new SectorComplete(chronoCanyons)), () -> {
                                node(abyssalArchon, Seq.with(new SectorComplete(voidTrench)), () -> {
                                    node(singularityOverlord, Seq.with(new SectorComplete(nullSingularity)), () -> {});
                                });
                            });
                        });
                    });
                });
                node(hackusatedDrill, with(hackium, 50, aetherCrystal, 40), () -> {
                    node(megaDrill, with(omegaAlloy, 160, voidite, 80), () -> {});
                    node(chronoOreTiler, with(chronosShard, 120), () -> {
                        node(chronoLiquidTiler, with(chronosShard, 120), () -> {});
                    });
                });
            });

            node(hackusatedCore, with(hackium, 300, aetherCrystal, 200, chronosShard, 120), Seq.with(new SectorComplete(quantumLanding)), () -> {
                // Tier 2+ OP Turrets
                node(hackusatedTurret, with(omegaAlloy, 120, aetherCrystal, 120), () -> {
                    node(freezeTurret, with(chronosShard, 120), () -> {});
                    node(pointEraser, with(aetherCrystal, 140), () -> {});
                    node(healBeamTurret, with(omegaAlloy, 100), () -> {});
                    node(lightningSpire, with(glitchDust, 180), () -> {});
                    node(sentinelTurret, with(voidite, 160), () -> {});
                    node(mustDieTurret, with(voidite, 260, glitchDust, 200), () -> {
                        node(oneShotTurret, with(nullIngot, 220, quantumCoreItem, 160), () -> {
                            node(meltdownOmega, with(nullIngot, 400, quantumCoreItem, 250), () -> {});
                        });
                    });
                });

                // Endgame Core
                node(nexusCore, with(omegaAlloy, 500, voidite, 400, nullIngot, 250, quantumCoreItem, 250), Seq.with(new SectorComplete(voidTrench)), () -> {});
            });
        });
    }
}
