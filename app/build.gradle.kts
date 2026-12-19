plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.solagotchi"
    compileSdk = 37
    sourceSets.getByName("main").kotlin.srcDir("../shared/src/commonMain/kotlin")

    defaultConfig {
        applicationId = "com.zecagotchi"
        minSdk = 26
        targetSdk = 37
        versionCode = 17
        versionName = "1.6.2"
        val questApi = providers.gradleProperty("questApi").orElse("").get().trimEnd('/')
        require(questApi.isEmpty() || Regex("https://[A-Za-z0-9.-]+(:[0-9]+)?").matches(questApi) ||
            Regex("http://127[.]0[.]0[.]1:[0-9]+").matches(questApi))
        if (questApi.isNotBlank()) {
            applicationId = "com.zecagotchi.studio"
            versionNameSuffix = "-studio"
            manifestPlaceholders["launcherLabel"] = "Zecagotchi Studio"
        } else manifestPlaceholders["launcherLabel"] = "@string/app_name"
        buildConfigField("String", "QUEST_API", "\"" + questApi + "\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val keyDir = file(System.getProperty("user.home") + "/.android")
    val localKey = keyDir.resolve("solagotchi.p12")
    val passFile = keyDir.resolve("solagotchi.pass")
    if (localKey.exists() && passFile.exists()) {
        signingConfigs.create("localRelease") {
            storeFile = localKey
            storePassword = passFile.readText().trim()
            keyAlias = "solagotchi"
            keyPassword = storePassword
        }
    }
    buildTypes {
        getByName("debug") {
            if (providers.gradleProperty("teamPreview").orNull == "true") {
                applicationIdSuffix = ".preview"
                versionNameSuffix = "-preview"
            }
        }
        release {
            signingConfig = signingConfigs.findByName("localRelease")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation("app.rive:rive-android:11.17.2")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.bouncycastle:bcprov-jdk18on:1.80")
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.multimult)
    implementation(libs.seeker.connect)
    implementation(libs.seeker.connect.compose)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
