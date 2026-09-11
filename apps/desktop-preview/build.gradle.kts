import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.0.21"
    id("org.jetbrains.compose") version "1.7.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
}

group = "com.book.player"
version = "0.1.0"

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.foundation)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
}

kotlin {
    jvmToolchain(17)
    sourceSets {
        main {
            // Compile the real production waveform composables straight from the
            // Android source tree so the desktop preview can never drift.
            kotlin.srcDir("../android/app/src/main/kotlin/com/book/player/ui/player/components")
            kotlin.exclude(
                "**/BookmarkSheet.kt",
                "**/ChapterSelectionSheet.kt",
                "**/PlayerSheets.kt",
                "**/WaveformProgressBarPreview.kt"
            )
        }
    }
}

compose.desktop {
    application {
        mainClass = "preview.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "AudioboolDesktopPreview"
            packageVersion = "1.0.0"
        }
    }
}