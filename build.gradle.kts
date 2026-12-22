import java.io.File
import java.lang.management.ManagementFactory
import org.apache.tools.ant.filters.FixCrLfFilter

plugins {
    id("java")
    id("application")
}

group = "com.larsons"
// The game's version is written once, in GameVersion.java (the game checks it when a player joins a
// lobby, and the saves note it); the jar takes it from there. CHANGELOG.md says what each version brought.
version = Regex("""NUMBER\s*=\s*"([^"]+)"""")
    .find(file("src/main/java/com/larsons/game/GameVersion.java").readText())?.groupValues?.get(1) ?: "0.0.0"

repositories {
    mavenCentral()
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

// The OS this build is running on, as LWJGL's native artifacts name it —
// copied from Larsons-Game-Engine so both projects resolve the same natives.
apply(from = "gradle/lwjgl-natives.gradle.kts")
val lwjglNatives: String by extra
val lwjglVersion: String by extra

dependencies {
    // The whole game draws through OpenGL 3.3 core: the arcade, its players and
    // every menu are GPU draw calls. AWT is only used off-screen, to decode PNGs
    // and to rasterise the font atlas.
    implementation(platform("org.lwjgl:lwjgl-bom:$lwjglVersion"))
    implementation("org.lwjgl:lwjgl")
    implementation("org.lwjgl:lwjgl-opengl")
    implementation("org.lwjgl:lwjgl-glfw")
    // The system's own "open file" dialog, for choosing a sound file (Pause > Sounds > Choose...).
    implementation("org.lwjgl:lwjgl-tinyfd")
    // Decoding the 3D models' textures (PNG and JPEG inside .glb files) quickly, off the render thread.
    implementation("org.lwjgl:lwjgl-stb")
    // Simpler copies of the looter-shooter's rooms and monsters for when they are far away.
    implementation("org.lwjgl:lwjgl-meshoptimizer")
    runtimeOnly("org.lwjgl:lwjgl::$lwjglNatives")
    runtimeOnly("org.lwjgl:lwjgl-opengl::$lwjglNatives")
    runtimeOnly("org.lwjgl:lwjgl-glfw::$lwjglNatives")
    runtimeOnly("org.lwjgl:lwjgl-tinyfd::$lwjglNatives")
    runtimeOnly("org.lwjgl:lwjgl-stb::$lwjglNatives")
    runtimeOnly("org.lwjgl:lwjgl-meshoptimizer::$lwjglNatives")

    testImplementation(platform("org.junit:junit-bom:5.10.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val isMac = System.getProperty("os.name", "").lowercase().contains("mac")
val isLinux = System.getProperty("os.name", "").lowercase().contains("linux")
val isWindows = System.getProperty("os.name", "").lowercase().contains("windows")
// The machine's memory: one of 8 GB or less (a MacBook Air, which shares it with
// the graphics) gets a smaller heap that hands back what it no longer needs
// (same rule as core/Launcher.memoryFlags).
val totalMemory: Long = (ManagementFactory.getOperatingSystemMXBean()
        as? com.sun.management.OperatingSystemMXBean)?.totalMemorySize ?: 0L
val lowMemory = totalMemory > 0 && totalMemory <= (9L shl 30)
// ZGC runs on 64-bit x86 everywhere and on ARM64 Linux and macOS.
val zgcSupported = System.getProperty("os.arch", "").lowercase().let { arch ->
    arch == "amd64" || arch == "x86_64" || (arch == "aarch64" && !isWindows)
}

application {
    mainClass = "com.larsons.game.Main"

    // Headless AWT is deliberate: GLFW owns the only window, and on macOS AWT
    // and GLFW cannot both have the first thread. Everything AWT does in this
    // game (ImageIO, Graphics2D into BufferedImages, font rasterisation) works
    // headless. A heap proportional to the machine, as in Larson's Game.
    applicationDefaultJvmArgs = buildList {
        add(if (lowMemory) "-XX:MaxRAMPercentage=50" else "-XX:MaxRAMPercentage=60")
        if (lowMemory && zgcSupported) {
            add("-XX:SoftMaxHeapSize=${totalMemory * 3 / 10 shr 20}m")
            add("-XX:ZUncommitDelay=30")
        }
        // A collector that never stops the game for more than a fraction of a
        // millisecond. The default (G1) paused the render thread for up to
        // ~50 ms in Larson's Game - six frames at 120 fps.
        // Generational ZGC is a flag on JDK 21-22 and the default after.
        if (zgcSupported) {
            add("-XX:+UseZGC")
            if (JavaVersion.current() < JavaVersion.VERSION_23) add("-XX:+ZGenerational")
        }
        add("-Djava.awt.headless=true")
        // GLFW must run on the process's first thread on macOS.
        if (isMac) add("-XstartOnFirstThread")
    }
}

tasks.test {
    useJUnitPlatform()
    systemProperty("java.awt.headless", "true")
    // the tests' saves (a player's, a host's accounts) go in build/, never the computer's own place for them
    systemProperty("larsons.saves", layout.buildDirectory.dir("test-saves").get().asFile.absolutePath)
    // (more than the 512 MB default, as Larson's Game's levels needed; the arcade's character models are big too)
    maxHeapSize = "2g"
    // file names spelled as players' own computers spell them (a jukebox song may be "ça va.mp3"), even where
    // the build runs with no locale set: a bare Linux box says POSIX, whose file names have no "ç"
    environment("LC_ALL", "C.UTF-8")
}

// Every launched JVM sees the `-Dlarsons.*` flags on the Gradle command line.
// Gradle forks the game and the fork inherits none of them, so without this
//   ./gradlew run -Dlarsons.gpu=required
// would look like the flag did nothing. Same rule as the engine's build.
tasks.withType<JavaExec>().configureEach {
    System.getProperties().forEach { key, value ->
        val name = key.toString()
        if (name.startsWith("larsons.")) systemProperty(name, value.toString())
    }
    // Relative paths (assets/, config/, screenshots/) mean the repository root.
    workingDir = projectDir
}

/**
 * Environment that asks a hybrid-graphics machine for its discrete GPU.
 *
 * Linux (Mesa): DRI_PRIME=1 selects the secondary (usually discrete) GPU and
 * is ignored on a single-GPU machine. Linux (NVIDIA PRIME render offload):
 * both NVIDIA variables are needed, and the vendor one would break GL on a
 * machine without the NVIDIA driver — so it is only set when that driver is
 * actually loaded. Windows and macOS cannot be steered from the environment:
 * Windows picks per executable (Settings > System > Display > Graphics >
 * java.exe > High performance) and macOS switches to the discrete GPU by
 * itself for an OpenGL context.
 */
fun discreteGpuEnvironment(): Map<String, String> {
    if (!isLinux) return emptyMap()
    val env = linkedMapOf("DRI_PRIME" to "1")
    if (File("/proc/driver/nvidia/version").exists()) {
        env["__NV_PRIME_RENDER_OFFLOAD"] = "1"
        env["__GLX_VENDOR_LIBRARY_NAME"] = "nvidia"
    }
    return env
}

// The launch the IntelliJ profile "Run Game (GPU)" uses:
//   ./gradlew runGpu
//   ./gradlew runGpu --args="--screen=lobby --bots=5"     (a lobby of your own, with players run by the game)
//
// Same game, same classpath as `run`, plus: the discrete GPU requested where
// the OS lets us ask, and `larsons.gpu=required`, which
// makes the game say so loudly (console and HUD) if the driver it got is a
// software rasteriser rather than real GPU acceleration.
tasks.register<JavaExec>("runGpu") {
    group = "application"
    description = "Run the game with GPU acceleration on (discrete GPU preferred)"
    mainClass = "com.larsons.game.Main"
    classpath = sourceSets["main"].runtimeClasspath
    jvmArgs(application.applicationDefaultJvmArgs)

    systemProperty("larsons.gpu", System.getProperty("larsons.gpu") ?: "required")
    // multisampling is the game's own setting (Settings > Display; Lite turns it off); -Dlarsons.gpu.msaa=4 for one run
    // vsync is the player's choice (Pause > Settings, saved); -Dlarsons.gpu.vsync=off sets it for one run
    environment(discreteGpuEnvironment())

    doFirst {
        val env = discreteGpuEnvironment()
        println(
            """
            |
            |  Larson's Arcade — GPU launch
            |    renderer : OpenGL 3.3 core (LWJGL $lwjglVersion, $lwjglNatives)
            |    gpu hint : ${if (env.isEmpty()) "left to the OS" else env.entries.joinToString(" ")}
            |    models   : $projectDir/assets/models
            |
            """.trimMargin()
        )
    }
}

// A lobby with no window, for a computer left running (the IntelliJ profile
// "Run Dedicated Server"): the room from assets/models, players join it as
// they would a lobby hosted from the game. Type help in the Run window for
// its commands (players, say, kick, stop).
//   ./gradlew runServer
//   ./gradlew runServer --args="--port=7777 --name='Friday Night' --max=8"
tasks.register<JavaExec>("runServer") {
    group = "application"
    description = "Run a lobby with no window (a dedicated server)"
    mainClass = "com.larsons.game.Main"
    classpath = sourceSets["main"].runtimeClasspath
    jvmArgs("-Djava.awt.headless=true", "-Xmx512m")
    args("--server")
    // its commands are typed in the Run window
    standardInput = System.`in`
}

tasks.jar {
    manifest {
        attributes["Main-Class"] = "com.larsons.game.Main"
    }
}

// Every OS's LWJGL natives, for the jar that is shared: the build's own
// runtime classpath only has this machine's. LWJGL keeps each OS's and
// architecture's libraries under their own folder in its natives jars
// (windows/x64/..., macos/arm64/...), so all of them sit side by side in one
// jar and LWJGL picks the right one where the game starts.
val shareNatives: Configuration by configurations.creating
dependencies {
    for (os in listOf("windows", "windows-arm64", "macos", "macos-arm64", "linux", "linux-arm64")) {
        for (module in listOf("lwjgl", "lwjgl-opengl", "lwjgl-glfw", "lwjgl-tinyfd", "lwjgl-stb", "lwjgl-meshoptimizer")) {
            shareNatives("org.lwjgl:$module:$lwjglVersion:natives-$os")
        }
    }
}

// A runnable jar with the game, LWJGL and its natives for Windows, macOS and
// Linux (x64 and ARM64) inside:
//   ./gradlew gameJar && java -jar build/libs/larsons-arcade.jar
//   java -jar build/libs/larsons-arcade.jar --server      (a lobby with no window)
// The game looks for `assets/` in the working directory, then beside the jar.
// From a jar it relaunches itself once with the build's JVM flags, in the
// jar's folder (core/Launcher), so a double-click runs it as runGpu does.
val gameJar = tasks.register<Jar>("gameJar") {
    group = "distribution"
    description = "Runnable jar with the game, LWJGL and its natives for Windows, macOS and Linux"
    archiveBaseName = "larsons-arcade"
    archiveVersion = ""
    manifest {
        attributes["Main-Class"] = "com.larsons.game.Main"
        // LWJGL's core jar has Java 9+ versions of some classes
        attributes["Multi-Release"] = "true"
        attributes["Implementation-Title"] = "Larson's Arcade"
        attributes["Implementation-Version"] = project.version
    }
    from(sourceSets["main"].output)
    from(configurations.runtimeClasspath.map { classpath ->
        classpath.map { if (it.isDirectory) it else zipTree(it) }
    })
    from(shareNatives.elements.map { natives -> natives.map { zipTree(it) } })
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "module-info.class",
            "META-INF/versions/*/module-info.class", "META-INF/INDEX.LIST")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

// --- the copy of the game to share ---------------------------------------------------
//
//   ./gradlew shareZip     build/distributions/Larsons-Arcade.zip
//
// The IntelliJ profile "Build Game to Share (zip)" runs it. One folder,
// Larsons-Arcade/, with the jar (the game, LWJGL and every system's natives),
// a launcher to double-click for Windows, macOS and Linux, HOW TO PLAY.txt
// (all three from dist/), and what the arcade needs of assets/: its models,
// the casino's deck of cards (assets/casino) and its sounds - the jukebox's songs too, any MP3 dropped into
// assets/sounds/jukebox (or straight into assets/sounds), so everyone who
// unzips it hears them. Nobody needs an IDE, or anything but Java 21, to play it.
// The looter-shooter's tomb and graveyard (assets/shooter, 65 MB more) stay out
// of it while that game is being made, all but the picture of its plain room,
// which needs no other files; to send them along, for a friend's speed test:
//
//   ./gradlew shareZip -Pshooter

tasks.register<Zip>("shareZip") {
    group = "distribution"
    description = "build/distributions/Larsons-Arcade.zip: the game to share (unzip, double-click Play)"
    archiveFileName = "Larsons-Arcade.zip"
    destinationDirectory = layout.buildDirectory.dir("distributions")
    into("Larsons-Arcade") {
        from(gameJar)
        // the launchers and the instructions with the line endings their
        // systems need, whatever git checked out; the scripts executable on
        // macOS and Linux, even when the zip is made on Windows
        from("dist") {
            filesMatching(listOf("*.bat", "*.cmd", "*.txt")) {
                filter<FixCrLfFilter>("eol" to FixCrLfFilter.CrLf.newInstance("crlf"),
                        "eof" to FixCrLfFilter.AddAsisRemove.newInstance("remove"))
            }
            filesMatching(listOf("*.sh", "*.command")) {
                filter<FixCrLfFilter>("eol" to FixCrLfFilter.CrLf.newInstance("lf"),
                        "eof" to FixCrLfFilter.AddAsisRemove.newInstance("remove"))
                permissions { unix("rwxr-xr-x") }
            }
        }
        // the arcade's own: its room, cabinet and players, the casino's cards, and its sounds and music
        from("assets") {
            into("assets")
            include("models/**", "casino/**", "sounds/**", "shooter/pictures/plain.jpg")
            if (project.hasProperty("shooter")) include("shooter/**")
            exclude("**/.gitkeep", "**/.DS_Store", "**/Thumbs.db")
        }
    }
    isPreserveFileTimestamps = true
    // never a zip without the arcade in it
    val models = file("assets/models")
    doFirst {
        val needed = listOf("arcade_room.glb", "arcade_cabinet.glb", "casino_room.glb", "poker_props.glb",
            "lobby_feminine.glb", "lobby_masculine.glb", "wardrobe/shirt_crewtee_color.jpg")
        val missing = needed.filter { !models.resolve(it).isFile }
        if (missing.isNotEmpty()) {
            throw GradleException("assets/models is missing ${missing.joinToString()}: copy them from the "
                    + "3D-Modeling repository's multiplayer_lobby/export folder")
        }
    }
    // where it is, for whoever ran it from IntelliJ's run dropdown, and how many songs of the jukebox's went in
    // (every MP3 in assets/sounds/jukebox, and any straight in assets/sounds, as the game's net/Jukebox finds them)
    val zip = archiveFile
    val sounds = file("assets/sounds")
    doLast {
        val file = zip.get().asFile
        fun song(f: File) = f.isFile && !f.name.startsWith(".") && f.name.lowercase().endsWith(".mp3")
        val songs = sounds.resolve("jukebox").walkTopDown().maxDepth(4).count { song(it) } +
                (sounds.listFiles()?.count { song(it) } ?: 0)
        println(
            """
            |
            |  The game to share is ready (%.0f MB):
            |    %s
            |  The jukebox's songs in it: %d of your own (MP3s dropped into assets/sounds/jukebox), and the arcade's 20.
            |  Upload it to Google Drive, OneDrive or Dropbox and send your friends the link.
            |  HOW TO PLAY.txt inside the zip tells them how to install Java, start it, and host or join.
            |
            """.trimMargin().format(file.length() / 1e6, file.absolutePath, songs)
        )
    }
}

// The looter-shooter's rooms carry their soft light in a file beside them; after a room has changed:
//   ./gradlew roomLight [-Proom=tomb]
tasks.register<JavaExec>("roomLight") {
    group = "application"
    description = "Works out the soft light of the looter-shooter's rooms (assets/shooter/rooms/*.light)."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "com.larsons.game.tools.RoomLightTool"
    workingDir = projectDir
    args = listOf("assets/shooter") + ((project.findProperty("room") as String?) ?: "").split(" ").filter { it.isNotBlank() }
    jvmArgs("-Djava.awt.headless=true", "-Xmx6g")
}

// Look at a model (a check on what Blender exported): ./gradlew modelView -Pglb=<file.glb> [-Pargs="clip=... shot=..."]
tasks.register<JavaExec>("modelView") {
    group = "application"
    description = "Opens a .glb model, plays one of its animations, and optionally saves a picture."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "com.larsons.game.tools.ModelView"
    workingDir = projectDir
    val model = (project.findProperty("glb") as String?) ?: "assets/models/lobby_feminine.glb"
    val extra = ((project.findProperty("args") as String?) ?: "").split(" ").filter { it.isNotBlank() }
    args = listOf(model) + extra
    jvmArgs("-Djava.awt.headless=true")
    if (isMac) jvmArgs("-XstartOnFirstThread")
}
