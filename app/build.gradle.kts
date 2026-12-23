import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.jetbrains.kotlin.android)
  alias(libs.plugins.compose.compiler)
}

val localProperties =
    Properties().apply {
      val file = rootDir.resolve("local.properties")
      if (file.exists()) {
        file.inputStream().use { load(it) }
      }
    }

android {
  namespace = "com.arturschmidt.claudeglasses"
  compileSdk = 36

  buildFeatures { buildConfig = true }

  defaultConfig {
    applicationId = "com.arturschmidt.claudeglasses"
    minSdk = 31
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

    // Swaps in a test Application whose Claude is a canned fake (see src/androidTest).
    testInstrumentationRunner = "com.arturschmidt.claudeglasses.ClaudeGlassesTestRunner"

    // Meta Wearables Device Access Toolkit.
    // Developer Mode ignores attestation, so "0" is fine until the app ships.
    manifestPlaceholders["mwdat_application_id"] =
        localProperties.getProperty("mwdat_application_id", "0")
    manifestPlaceholders["mwdat_client_token"] =
        localProperties.getProperty("mwdat_client_token", "0")

    // The key is baked into the APK. Fine for a personal build on your own phone;
    // swap ClaudeClient for a server proxy before giving the APK to anyone else.
    buildConfigField(
        "String",
        "ANTHROPIC_API_KEY",
        "\"${localProperties.getProperty("anthropic_api_key", "")}\"",
    )
  }

  // Release signing comes from local.properties, which git ignores. Without those four keys the
  // release APK is still built (CI does exactly that, to check R8), just unsigned.
  val releaseStoreFile = localProperties.getProperty("release_store_file")
  if (releaseStoreFile != null) {
    signingConfigs {
      create("release") {
        storeFile = rootDir.resolve(releaseStoreFile)
        storePassword = localProperties.getProperty("release_store_password")
        keyAlias = localProperties.getProperty("release_key_alias")
        keyPassword = localProperties.getProperty("release_key_password")
      }
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      if (releaseStoreFile != null) signingConfig = signingConfigs.getByName("release")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
      excludes += "/META-INF/DEPENDENCIES"
      excludes += "/META-INF/INDEX.LIST"
    }
  }
}

kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_17 } }

dependencies {
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.core.ktx)
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.material.icons.extended)
  implementation(libs.androidx.material3)

  implementation(libs.mwdat.core)
  implementation(libs.mwdat.camera)
  implementation(libs.mwdat.speech)

  implementation(libs.anthropic.java)

  testImplementation(libs.junit)
  // Android's org.json is a stub in JVM unit tests; this is the real implementation.
  testImplementation(libs.org.json)

  // Simulated glasses for instrumented tests. Nothing in the app uses it, so it stays out of the
  // APK, along with the DUMP permission and test server it would bring.
  androidTestImplementation(libs.mwdat.mockdevice)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.rules)
  androidTestImplementation(libs.androidx.test.junit)
}
