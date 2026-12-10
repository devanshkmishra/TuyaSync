// Renders the Android app's screens on the desktop JVM with Compose Multiplatform, so the UI can be
// type-checked and screenshotted without an Android SDK or emulator:  ../gradlew -p preview run --args=out-dir
pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.google.com")
    }
}
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        maven("https://maven.google.com")
    }
}
rootProject.name = "tuyasync-preview"
