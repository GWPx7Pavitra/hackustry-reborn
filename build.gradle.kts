plugins {
    java
}

sourceSets.main {
    java.setSrcDirs(listOf("src"))
}

val toolsSourceSet = sourceSets.create("tools") {
    java.setSrcDirs(listOf("tools"))
}

// Target Mindustry v8 Build 160.9 (latest stable release)
val mindustryVersion = "v160.9"
val isWindows = System.getProperty("os.name").lowercase().contains("windows")
val sdkRoot: String? = System.getenv("ANDROID_HOME")
    ?: System.getenv("ANDROID_SDK_ROOT")
    ?: listOf(
        "${System.getProperty("user.home")}/Library/Android/sdk",
        "${System.getProperty("user.home")}/Android/Sdk"
    ).firstOrNull { File(it).exists() }
val projectName = project.name

repositories {
    mavenCentral()

    ivy {
        url = uri("https://github.com/")
        patternLayout {
            val pattern = when (mindustryVersion) {
                "latest" -> "/[organisation]/[module]/releases/[revision]/download/dependencies.jar"
                "be" -> "/[organisation]/[module]/releases/download/master/[revision].jar"
                else -> "/[organisation]/[module]/releases/download/[revision]/dependencies.jar"
            }
            val path = pattern.substring(0, pattern.lastIndexOf('/'))

            artifact("$path/[classifier].jar")
            artifact(pattern.replaceFirst(Regex("""\.jar$"""), "(-[classifier]).jar"))
        }
        metadataSources { artifact() }

        content {
            if (mindustryVersion == "be") {
                includeVersion("Anuken", "MindustryBuilds", "latest")
            } else {
                includeModule("Anuken", "Mindustry")
            }
        }
    }

    ivy {
        url = uri("https://github.com/")
        patternLayout {
            artifact("/[organisation]/Mindustry/releases/download/[revision]/server-release.jar")
        }
        metadataSources { artifact() }

        content {
            includeModule("Anuken", "MindustryServer")
        }
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    compileOnly(if (mindustryVersion == "be") "Anuken:MindustryBuilds:latest" else "Anuken:Mindustry:$mindustryVersion")
    add(toolsSourceSet.compileOnlyConfigurationName, "Anuken:MindustryServer:$mindustryVersion")
    add(toolsSourceSet.runtimeOnlyConfigurationName, "Anuken:MindustryServer:$mindustryVersion")
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
}

tasks.jar {
    archiveFileName.set("${projectName}Desktop.jar")

    from(configurations.runtimeClasspath.map { files ->
        files.map { if (it.isDirectory) it else zipTree(it) }
    })

    from(projectDir) {
        include("mod.hjson")
        include("icon.png")
    }

    from("assets/") {
        include("**")
    }
}

val jarAndroid = tasks.register("jarAndroid") {
    dependsOn(tasks.jar)

    doLast {
        val sdk = sdkRoot?.let { File(it) }
        if (sdk == null || !sdk.exists()) {
            throw GradleException("No valid Android SDK found. Ensure ANDROID_HOME is set.")
        }

        val platformRoot = File(sdk, "platforms").listFiles()
            ?.filter { File(it, "android.jar").exists() }
            ?.sortedByDescending { it.name }
            ?.firstOrNull()
            ?: throw GradleException("No android.jar found in ${sdk.absolutePath}/platforms")

        val d8Name = if (isWindows) "d8.bat" else "d8"
        val d8FromSdk = File(sdk, "build-tools").listFiles()
            ?.map { File(it, d8Name) }
            ?.filter { it.exists() }
            ?.sortedByDescending { it.parentFile.name }
            ?.firstOrNull()
        val d8Path = d8FromSdk?.absolutePath ?: d8Name

        val classpath = (configurations.compileClasspath.get().files +
            configurations.runtimeClasspath.get().files +
            File(platformRoot, "android.jar"))

        val command = buildList {
            add(d8Path)
            classpath.forEach { addAll(listOf("--classpath", it.path)) }
            addAll(listOf("--min-api", "21"))
            addAll(listOf("--output", "${projectName}Android.jar"))
            add("${projectName}Desktop.jar")
        }

        val exitCode = ProcessBuilder(command)
            .directory(layout.buildDirectory.dir("libs").get().asFile)
            .inheritIO()
            .start()
            .waitFor()

        if (exitCode != 0) throw GradleException("d8 failed with exit code $exitCode")
    }
}

tasks.register<Jar>("deploy") {
    dependsOn(jarAndroid, tasks.jar)
    archiveFileName.set("$projectName.jar")

    val libs = layout.buildDirectory.dir("libs")
    from(provider {
        listOf(
            zipTree(libs.get().file("${projectName}Desktop.jar")),
            zipTree(libs.get().file("${projectName}Android.jar"))
        )
    })

    doLast {
        libs.get().file("${projectName}Android.jar").asFile.delete()
    }
}

val archipelagoWorkDir = layout.buildDirectory.dir("archipelago-tool")

val bootstrapArchipelagoModJar = tasks.register<Jar>("bootstrapArchipelagoModJar") {
    dependsOn(tasks.named("classes"))
    archiveFileName.set("${projectName}-bootstrap.jar")
    destinationDirectory.set(archipelagoWorkDir)
    from(sourceSets.main.get().output)
    from(projectDir) {
        include("mod.hjson")
        include("icon.png")
    }
}

tasks.register<JavaExec>("exportArchipelagoMap") {
    group = "archipelago"
    description = "Regenerates assets/maps/hackusis-archipelago.msav in an isolated Mindustry $mindustryVersion world."
    dependsOn(bootstrapArchipelagoModJar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("ArchipelagoMapTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        "export",
        bootstrapArchipelagoModJar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath,
        layout.projectDirectory.file("assets/maps/hackusis-archipelago.msav").asFile.absolutePath
    )
}

tasks.register<JavaExec>("validateArchipelagoMap") {
    group = "verification"
    description = "Extracts maps/hackusis-archipelago.msav from the built Desktop JAR and validates counts, footprints, gates, roads, ores, and pools on Mindustry $mindustryVersion."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("ArchipelagoMapTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        "validate",
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testArchipelagoRoundtrip") {
    group = "verification"
    description = "Launches the JAR-extracted Archipelago map, builds a test block, saves, resets, and reloads in an isolated disposable directory on Mindustry $mindustryVersion."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("ArchipelagoMapTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        "roundtrip",
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testWavesAndBosses") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks for wave schedules, boss warnings, Archipelago single Overlord, and BossTracker lifecycle."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("WaveAndBossTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testSaveProtection") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks for v4/v5/current save compatibility, migration, missing content, truncation, and backup separation."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("SaveProtectionTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testReversibility") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks for persisted false toggles, category separation, idempotency, rule preset snapshot/restore, cross-team/world isolation, 0x delta freeze, and ConfigIO v2/v1."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("ReversibilityTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testItemsWallsStorage") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks for all 8 item stats, laser turret widths, starter ore mining, Phase Mirror Wall reflection/exceptions/anti-recursion, and core-linked Chrono/Singularity vaults."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("ItemWallStorageTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testPlayModes") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks for Campaign, Assisted, Unrestricted, and Legacy play modes, bypass gating, loss/retry, save summary tags, backed-up conversion, unrelated planet isolation, and host authorization."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("PlayModeTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testEconomyAndOnboarding") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks for Quantum Landing pinned goals, Survey Beacon NE cache choice, starter cache loot, TechTree cycle/reachability verification, Aether Bastion optionality, pumps/conduits, and capped liquid benefits."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("EconomyAndOnboardingTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testCheatStudio") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks for Command Palette search/aliases/reasons, 6 favorites, rebindable shortcuts + duplicate rejection, typing guard, client restrictions, bulk previews, active strip cancel, radial settings, profile JSON import preview/missing-mod/skipped reporting, one-click restore, and explicit scoped unlock backups."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("CheatStudioTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testEditorAndCompare") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks for mod filtering, unit/turret comparison, isolated single-unit editing, shared-projectile copy-on-write cloning across two mods, protected/footprint guards, preset compatibility, rollback, and world reset."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("EditorCompareTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testArmySpawner") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks for mixed-mod squads, seeded deterministic formations, blocked/naval-on-land validation, TOTAL vs PER_MARKER, tick-spread cancelled jobs, missing-unit templates, per-tag cleanup, and host-only enforcement."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("ArmySpawnerTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testTimeControls") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks for unified speed presets, offline exact single-step tick counter, multiple render rates, dialog-open freeze, prior Time provider preservation, projectile stasis without mutating BulletType.speed, independent status preservation, and world-exit cleanup."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("TimeControlTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testTerrainAndCheckpoints") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks for named checkpoints, full mod-filtered floor/ore/pool/block search, edge-clipped brush strokes, resource erase & mixed terrain undo/redo, seeded vein/lake determinism, configured multiblock move/rotation with inventory & link preservation, failed paste rollback, offline guard, and mobile preview confirm/cancel."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("TerrainAndCheckpointsTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testExpedition") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks for seeded Archipelago expedition sites, side trails, BFS reachability across a batch of 10 seeds, all 8 outpost capture combinations + direct NW route, live Citadel/Overlord mechanics, survey pulse fog-of-war gating, Refinery/Ship/Bunker interactions, and save/reload repeat-claim prevention."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("ExpeditionTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testArtifactsAndEvents") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks for all 7 artifacts (equip, repeat-equip guard, activate, expiry, unequip, reload), obstructed blink, destroyed override target, missed convoy, boss-intro suppression, core safe radius, Unrestricted event testing panel, and two-player single-claim reward enforcement."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("ArtifactsAndEventsTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testSectorMissions") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks for all 5 sector mission definitions, ordinary vs Aether-skipped routes, Quantum Landing without cache, Chrono Canyons decision & interrupt, Aether Bastion convoy choice, Void Trench pylons, Null Singularity early-core vs boss outcomes, spoiler-free views, midway save/reload, lost sector retry, late capture, and completed replay with zero duplicate rewards."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("SectorMissionsTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testBossEncounters") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks for Warden Prime, Abyssal Archon (pylons + standalone), Singularity Overlord single-hit multi-threshold crossings (0/3 and 3/3 outposts), mid-charge save/reload, simultaneous bosses, death-during-transition cleanup, captured boss cleanup, Campaign instant-cheat stagger conversion vs Unrestricted full cheat, and practice-spawn reward exclusion."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("BossEncounterTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testBattleSimulator") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks for Battle Simulator presets (5 Aegis vs 2 Archons, Overlord vs 100 Eclipse, Installed-Mod Matchup), missing-unit validation, aborted countdown, two retries, modified team comparison, non-double-counted shield absorption vs hull loss, mid-fight exit restoring exact source world inventory/research/rules/progress, and JSON scenario export with mod versions."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("BattleSimulatorTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testPolishAndAssets") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks verifying zero missing sprites across custom items/liquids/statuses/units/blocks, bundle completeness, zero audio/graphics calls in headless startup, all 4 quality presets keeping warning geometry visible, rate-limited non-musical cues, 4-state refinery/shipyard classification, and narrowest 320px display clamping."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("PolishAndAssetsTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testCoopAndCrossMod") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks (clearly labeled simulated clients) for host + 2 clients (Builder/Observer), centralized validation (permissions/mode/bounds/amount/offline/idempotency), private state isolation, late join & reconnect state sync, dedicated server headless ticks without ClientLoadEvent, protocol mismatch detection, missing mod reporting, and duplicate display-name disambiguation."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("CoopAndCrossModTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("benchmarkLargeBattles") {
    group = "verification"
    description = "Runs reproducible headless JVM benchmark comparing naive whole-world scan vs spatial query + scratch-buffer reuse across 100, 500, and 2,000 units with aura towers, bosses, healers, adaptive particle shedding, and 5-world cleanup verification."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("PerformanceBenchmarkTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("testBeyondSingularity") {
    group = "verification"
    description = "Runs headless Mindustry $mindustryVersion regression checks for Beyond Singularity (Aetheris Shard moon + 3 linked sectors, migrated cleared-campaign unlock, fresh unlock gating, unique terrain & resource reachability, Gravity Anchor reward block, mid-mission reload, defeat & retry, 2 seeded expeditions with modifiers/encounter log/comparison, and clean return to Hackusis Prime)."
    dependsOn(tasks.jar, tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("BeyondSingularityTestTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath
    )
}

tasks.register<JavaExec>("auditRelease") {
    group = "verification"
    description = "Audits desktop and universal JARs for Java 17 bytecode, Android classes.dex, required assets, and prints exact live Mindustry $mindustryVersion content registration counts."
    dependsOn(tasks.jar, tasks.named("deploy"), tasks.named(toolsSourceSet.classesTaskName))
    classpath = toolsSourceSet.runtimeClasspath
    mainClass.set("ReleaseAuditTool")
    doFirst { archipelagoWorkDir.get().asFile.mkdirs() }
    workingDir(archipelagoWorkDir.get().asFile)
    args(
        tasks.jar.get().archiveFile.get().asFile.absolutePath,
        archipelagoWorkDir.get().asFile.absolutePath,
        layout.buildDirectory.file("libs/$projectName.jar").get().asFile.absolutePath
    )
}
