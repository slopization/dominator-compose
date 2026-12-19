plugins {
    kotlin("multiplatform") version "2.3.20"
    id("org.jetbrains.compose") version "1.10.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.20"
    id("com.android.kotlin.multiplatform.library") version "9.1.1"
}

kotlin {
    jvm("desktop")
    android {
        namespace = "dev.dominator.hud"
        compileSdk = 36
        minSdk = 24
    }
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            implementation("org.jetbrains.compose.foundation:foundation:1.10.3")
            implementation("org.jetbrains.compose.components:components-resources:1.10.3")
        }
        getByName("desktopTest").dependencies { implementation(kotlin("test")) }
        getByName("desktopMain").dependencies {
            implementation(compose.desktop.currentOs)
        }
    }
}

compose.desktop {
    application {
        mainClass = "MainKt"
    }
}
compose.resources { packageOfResClass = "dev.dominator.resources" }
