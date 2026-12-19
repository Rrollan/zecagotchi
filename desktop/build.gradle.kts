plugins { kotlin("jvm") version "2.4.10" }

val arm = System.getProperty("os.arch") in setOf("aarch64","arm64")
val platform = when {
    System.getProperty("os.name").startsWith("Mac") -> "macos"
    System.getProperty("os.name").startsWith("Windows") -> "windows"
    else -> "linux"
} + if (arm) "-arm64" else ""
dependencies {
    for(lib in listOf("lwjgl","lwjgl-glfw","lwjgl-opengl")) {
        implementation("org.lwjgl:$lib:3.3.6")
        runtimeOnly("org.lwjgl:$lib:3.3.6:natives-$platform")
    }
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.json:json:20240303")
}
val generate = tasks.register<Exec>("generate") {
    inputs.file("prepare.py")
    inputs.dir("../app/src/main")
    outputs.dir("build/port")
    // An existing daemon may have started before the Python environment was activated.
    val python = providers.environmentVariable("VIRTUAL_ENV").map { root ->
        if (platform.startsWith("windows")) "$root/Scripts/python.exe" else "$root/bin/python3"
    }.orElse(if (platform.startsWith("windows")) "python" else "python3")
    inputs.file("requirements.txt")
    inputs.property("python", python)
    commandLine(python.get(), "prepare.py")
}
kotlin.sourceSets.main {
    kotlin.srcDir("../shared/src/commonMain/kotlin")
    kotlin.srcDir("build/port/src")
}
tasks.compileKotlin { dependsOn(generate) }
tasks.processResources { dependsOn(generate); from("build/port/res") }
tasks.register<Sync>("bundle"){
    dependsOn(tasks.jar)
    from(configurations.runtimeClasspath)
    from(tasks.jar)
    into(layout.buildDirectory.dir("bundle"))
}
