import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties()
if (keystorePropsFile.exists()) {
  keystorePropsFile.inputStream().use { keystoreProps.load(it) }
}

android {
  namespace = "com.orbitalcatch.boosterlander"
  compileSdk = 37
  ndkVersion = "27.3.13750724"

  defaultConfig {
    applicationId = "com.orbitalcatch.boosterlander"
    minSdk = 24
    targetSdk = 37
    versionCode = 7
    versionName = "1.6.0"

    ndk {
      abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
    }
    externalNativeBuild {
      cmake {
        cppFlags += listOf("-std=c++20", "-O2")
      }
    }
  }

  // The in-game selector must work offline even when the phone uses a different language.
  bundle {
    language { enableSplit = false }
  }

  signingConfigs {
    create("release") {
      if (keystorePropsFile.exists()) {
        storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
        storePassword = keystoreProps.getProperty("storePassword")
        keyAlias = keystoreProps.getProperty("keyAlias")
        keyPassword = keystoreProps.getProperty("keyPassword")
      }
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      if (keystorePropsFile.exists()) {
        signingConfig = signingConfigs.getByName("release")
      }
    }
  }

  externalNativeBuild {
    cmake {
      path = file("src/main/cpp/CMakeLists.txt")
      version = "3.22.1"
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = false
    aidl = false
    buildConfig = false
    shaders = false
  }

  packaging {
    jniLibs {
      useLegacyPackaging = false
    }
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

dependencies {
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.activity.ktx)
}

// This explicit release task requests an RFC 3161 timestamp for the signature digest.
// APK signing stays with AGP. The AAB is signed once, from the unsigned AGP 9.5 bundle.
tasks.register<Exec>("verifiedRelease") {
  group = "build"
  description = "Build the APK, sign the AAB and check Android payload integrity"
  dependsOn("packageReleaseBundle", "assembleRelease", "lintRelease", "lintDebug")
  val offlineBuild = gradle.startParameter.isOffline
  val inputBundle = layout.buildDirectory.file(
    "intermediates/intermediary_bundle/release/packageReleaseBundle/intermediary-bundle.aab"
  ).get().asFile
  val result = layout.buildDirectory.file("outputs/verified/release/app-release.aab").get().asFile
  workingDir(rootProject.projectDir)
  doFirst {
    check(!offlineBuild) { "RFC 3161 timestamping requires a network connection." }
  }
  commandLine(
    File(System.getProperty("java.home"), "bin/java").absolutePath,
    "-Dsun.net.client.defaultConnectTimeout=15000", "-Dsun.net.client.defaultReadTimeout=30000",
    "signing/BundleRelease.java", "sign", inputBundle.absolutePath, result.absolutePath
  )
}

// Separate public trust check. Use the stock JDK with its own default trust roots.
// Keep the original exit status and all diagnostics. No application trust store.
tasks.register<Exec>("verifyReleaseSignature") {
  group = "verification"
  description = "Check the bundle with the default JDK jarsigner -verify -strict"
  val bundle = providers.gradleProperty("orbitalBundle")
    .map { rootProject.file(it) }
    .orElse(layout.buildDirectory.file("outputs/verified/release/app-release.aab").map { it.asFile })
  workingDir(rootProject.projectDir)
  mustRunAfter("verifiedRelease")
  val tool = if (File.separatorChar == '\\') "jarsigner.exe" else "jarsigner"
  commandLine(
    File(System.getProperty("java.home"), "bin/$tool").absolutePath,
    "-verify", "-strict", bundle.get().absolutePath
  )
}
