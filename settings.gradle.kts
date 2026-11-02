pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        // 三星 Health Sensor SDK 以本地 aar 形式引入，见 app/build.gradle.kts
        flatDir { dirs("app/libs") }
    }
}
rootProject.name = "WearTemp"
include(":app")
