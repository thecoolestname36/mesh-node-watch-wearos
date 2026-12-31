// SPDX-License-Identifier: GPL-3.0-or-later
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/** What belongs to this machine only; see README.md. */
val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "io.github.thecoolestname36.meshnode"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.thecoolestname36.meshnode"
        minSdk = 33 // Wear OS 4
        targetSdk = 36 // Wear OS 6: the app stays visible when the screen dims
        versionCode = 1
        versionName = "0.1"
    }

    buildTypes {
        debug {
            buildConfigField("String", "RADIO_HOST", "\"${local.getProperty("radio.host") ?: ""}\"")
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    testOptions.unitTests.all { it.maxParallelForks = 3 } // most of the tests wait for something
}

/** Puts the chosen map into the app as `map.kmz`. */
abstract class CopyMap : DefaultTask() {
    @get:InputFile
    abstract val map: RegularFileProperty

    @get:OutputDirectory
    abstract val assets: DirectoryProperty

    @TaskAction
    fun copy() {
        map.get().asFile.copyTo(assets.file("map.kmz").get().asFile, overwrite = true)
    }
}

androidComponents.onVariants { variant ->
    val copyMap = tasks.register<CopyMap>("copy${variant.name.replaceFirstChar(Char::uppercase)}Map") {
        map = rootProject.file(local.getProperty("map.file") ?: "maps/sample.kmz")
    }
    variant.sources.assets?.addGeneratedSourceDirectory(copyMap, CopyMap::assets)
}

dependencies {
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.meshtastic.sdk.core)
    implementation(libs.meshtastic.sdk.transport.ble)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.navigation)
    implementation(libs.wear.input)
    implementation(libs.xmlutil.core)

    debugImplementation(libs.meshtastic.sdk.transport.tcp)

    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.meshtastic.sdk.testing)
}
