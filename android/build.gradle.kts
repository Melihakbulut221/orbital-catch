buildscript {
  dependencies {
    // Keep built-in Kotlin compatible with the Gradle wrapper.
    classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0")
  }
}

plugins {
  alias(libs.plugins.android.application) apply false
}
