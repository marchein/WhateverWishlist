import groovy.json.JsonSlurper
import java.net.URI

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
}

// The root package.json holds the version of the whole project, so there is nothing to keep in sync here.
val appVersion = (JsonSlurper().parse(rootDir.resolve("../package.json")) as Map<*, *>)["version"] as String
val (major, minor, patch) = appVersion.split(".").map(String::toInt)

fun setting(name: String) = providers.gradleProperty(name).orNull?.trim()?.trimEnd('/').orEmpty()
val serverUrl = setting("wishlist.serverUrl")
val webUrl = setting("wishlist.webUrl").ifEmpty { serverUrl }

// Set by the GitHub workflow. Without them the release build is signed with the local debug key.
val keystore: String? = System.getenv("ANDROID_KEYSTORE_FILE")?.takeIf(String::isNotBlank)

android {
  namespace = "cx.hein.wishlist"
  compileSdk {
    version = release(37) { minorApiLevel = 2 }
  }

  defaultConfig {
    applicationId = "cx.hein.wishlist"
    minSdk = 28
    targetSdk = 37
    versionName = appVersion
    versionCode = major * 10_000 + minor * 100 + patch
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    buildConfigField("String", "SERVER_URL", "\"$serverUrl\"")
    buildConfigField("String", "WEB_URL", "\"$webUrl\"")
    manifestPlaceholders["webHost"] = URI(webUrl).host
  }

  signingConfigs {
    if (keystore != null) {
      create("release") {
        storeFile = file(keystore)
        storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
        keyAlias = System.getenv("ANDROID_KEY_ALIAS")
        keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
      }
    }
  }

  buildTypes {
    debug { applicationIdSuffix = ".debug" }
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName(if (keystore != null) "release" else "debug")
    }
    // The release build for a local backend: shows that nothing breaks when R8 shrinks the code.
    create("minified") {
      initWith(getByName("release"))
      applicationIdSuffix = ".minified"
      signingConfig = signingConfigs.getByName("debug")
    }
  }

  buildFeatures {
    compose = true
    buildConfig = true
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  lint {
    // Dependabot reports outdated libraries; a new release must not break the build.
    disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
  }
}

kotlin {
  compilerOptions {
    optIn.addAll(
      "androidx.compose.material3.ExperimentalMaterial3Api",
      "androidx.compose.foundation.ExperimentalFoundationApi",
      "androidx.compose.foundation.layout.ExperimentalLayoutApi",
      "kotlinx.serialization.ExperimentalSerializationApi",
    )
  }
}

dependencies {
  implementation(platform(libs.compose.bom))
  implementation(libs.compose.ui)
  implementation(libs.compose.material3)
  implementation(libs.compose.icons)
  implementation(libs.activity.compose)
  implementation(libs.navigation.compose)
  implementation(libs.lifecycle.compose)
  implementation(libs.core.ktx)
  implementation(libs.core.splashscreen)
  implementation(libs.browser)
  implementation(libs.serialization.json)
  implementation(libs.okhttp)
  implementation(libs.coil.compose)
  implementation(libs.coil.okhttp)

  testImplementation(libs.junit)

  androidTestImplementation(platform(libs.compose.bom))
  androidTestImplementation(libs.compose.test.junit4)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.compose.test.manifest)
}
