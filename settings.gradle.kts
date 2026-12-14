pluginManagement {
  repositories {
    google()
    mavenCentral()
    gradlePluginPortal()
  }
}

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
  }
}

rootProject.name = "seatmap3d-android"

include(":seatmap3d")
// JitPack builds only the library (it sets JITPACK=true); the example app is for development.
if (System.getenv("JITPACK") == null) include(":example")
