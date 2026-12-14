plugins {
  alias(libs.plugins.android.library)
  alias(libs.plugins.kotlin.compose)
  `maven-publish`
}

group = "com.seatmap3d"
version = "0.3.0"

android {
  namespace = "com.seatmap3d"
  compileSdk = 36

  defaultConfig {
    minSdk = 24
    consumerProguardFiles("consumer-rules.pro")
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = true
  }

  testOptions {
    unitTests.isReturnDefaultValues = false
  }

  publishing {
    singleVariant("release") {
      withSourcesJar()
    }
  }
}

kotlin {
  explicitApi()
}

dependencies {
  implementation(libs.androidx.webkit)
  implementation(libs.androidx.annotation)
  api(libs.compose.ui.library)

  testImplementation(libs.junit)
  testImplementation(libs.json)
}

// Published through JitPack from github.com/yousefkadah/seatmap3d-android: apps add
// maven("https://jitpack.io") and com.github.yousefkadah:seatmap3d-android:<tag>. JitPack runs
// jitpack.yml, which publishes this to its Maven repository with the tag as VERSION.
publishing {
  publications {
    register<MavenPublication>("release") {
      groupId = "com.github.yousefkadah"
      artifactId = "seatmap3d-android"
      version = System.getenv("VERSION") ?: project.version.toString()
      afterEvaluate { from(components["release"]) }
      pom {
        name.set("SeatMap3D for Android")
        description.set("The SeatMap3D 3D view-from-your-seat picker for Android apps, in Compose or with views.")
        url.set("https://github.com/yousefkadah/seatmap3d-android")
        licenses {
          license {
            name.set("MIT License")
            url.set("https://opensource.org/licenses/MIT")
          }
        }
      }
    }
  }
}
