plugins {
    kotlin("jvm") version "2.1.21"
    kotlin("plugin.serialization") version "2.1.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.21"
    application
}

kotlin {
    sourceSets["main"].kotlin.srcDirs(
        "src/main/kotlin",
        "../app/src/main/kotlin/app/tuyasync/android/ui",
        "../tuya-core/src/main/kotlin",
    )
}

dependencies {
    // Compose Multiplatform 1.5.12 is the newest version whose desktop artifacts all come from Maven Central.
    implementation("org.jetbrains.compose.desktop:desktop-jvm-linux-x64:1.5.12")
    implementation("org.jetbrains.compose.material3:material3-desktop:1.5.12")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
}

application {
    mainClass.set("app.tuyasync.preview.MainKt")
}

// These two live only on Google's Maven; the preview runs without them.
configurations.all {
    exclude(group = "androidx.annotation", module = "annotation")
    exclude(group = "androidx.collection", module = "collection")
}
