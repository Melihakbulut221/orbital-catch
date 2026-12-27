# Building Orbital Catch 1.5.0

The repository includes the source for both platforms. The original publisher's private key and local Android configuration stay outside the repository.

## Android

Use Java 17, SDK Platform 37.0, NDK 27.3.13750724 and CMake 3.22.1. Set `ANDROID_HOME` before running Gradle. The wrapper and the version catalog pin the build tools and direct dependencies.

| Target | Command inside `android/` | Output under `app/build/outputs/` |
| --- | --- | --- |
| Local preview | `./gradlew -I preview.gradle :app:assembleDebug :app:lintDebug` | `apk/debug/app-debug.apk` |
| Release without a publisher key | `./gradlew :app:bundleRelease :app:lintRelease` | `bundle/release/app-release.aab` |

The second command produces an unsigned bundle when `keystore.properties` is absent. To publish a fork, choose an application ID you control, review links and visual branding, and sign with your own credentials. The original application ID is `com.orbitalcatch.boosterlander`. [Android app signing](https://developer.android.com/studio/publish/app-signing) describes the difference between an upload key and an app signing key.

The optional `verifiedRelease` task uses the original publisher's certificate fingerprint to protect the update path. The fingerprint is public. This task needs the original private signing credentials and a network connection for an RFC 3161 timestamp. The normal preview and unsigned release builds do not call it.

## Comparing a build

A fresh checkout may produce different GNU build identifiers in the native libraries and debug symbols. Compare the bundle entries before drawing conclusions from a whole-file digest. Signing and timestamp data also vary. Never treat an unsigned package as an authenticated Android update.

## macOS and tests

Run `make run` at the repository root. `make verify` renders the mission verification images in `build_verify/`. The [test matrix](../CONTRIBUTING.md) lists the separate simulation, desktop and Kotlin tests. The JVM test scripts use `kotlinc` on the path or the Kotlin compiler bundled with the cached Gradle distribution.
