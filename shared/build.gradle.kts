plugins { kotlin("multiplatform") version "2.4.10" }

kotlin {
    jvm("desktop")
    // Avoid installing the Native toolchain during Android and desktop builds.
    if (providers.gradleProperty("withIos").isPresent) {
        iosArm64()
        iosSimulatorArm64()
    }
    sourceSets.getByName("desktopTest").dependencies {
        implementation("junit:junit:4.13.2")
    }
}

// Exercise the same navigation, animation state and gameplay tests on the JVM.
kotlin.sourceSets.getByName("desktopTest").kotlin.apply {
    srcDir("../app/src/test/java")
    include("**/WildGameTest.kt","**/IslandWalkTest.kt", "**/IslandLifeTest.kt", "**/TideRunTest.kt", "**/SmokeTest.kt")
}
