# Third-party notices

## Gradle

The Gradle wrapper scripts and JAR in `android/` and `android/gradle/wrapper/` retain their upstream notices. The scripts credit the original authors. The wrapper JAR contains its own `META-INF/LICENSE`. A copy is included in [LICENSES/Apache-2.0.txt](LICENSES/Apache-2.0.txt).

The wrapper downloads the Gradle distribution separately. Its version and SHA-256 checksum are pinned in [gradle-wrapper.properties](android/gradle/wrapper/gradle-wrapper.properties).

## Android dependencies

The [version catalog](android/gradle/libs.versions.toml) specifies the Android Gradle plugin, AndroidX Core KTX and AndroidX Activity KTX. Gradle resolves these dependencies and their transitive components during a build. Their upstream licenses apply. See the [AndroidX license](https://android.googlesource.com/platform/frameworks/support/+/androidx-main/LICENSE.txt). Android SDK and NDK tools and Apple development kits are supplied separately by their vendors.

## Legacy launcher artwork

The legacy `ic_launcher.webp` and `ic_launcher_round.webp` assets under the density-specific `mipmap` directories include the [Android robot](https://developer.android.com/distribute/marketing-tools/brand-guidelines#android-robot).

The Android robot is reproduced or modified from work created and shared by Google and used according to terms described in the [CC BY 3.0 license](https://creativecommons.org/licenses/by/3.0/).

## Scenery and audio

The provenance metadata in `catch_tower.png`, `coastal_sunset.png` and `tower_approach.png` identifies ChatGPT image generation. The game uses these images as scenery. The screenshot in the documentation comes from the Android game. Engine, wind and other sound effects are synthesized in code.

## Names and trademarks

Android is a trademark of Google LLC. All other trademarks belong to their respective owners. The project license grants no rights to third-party trademarks. Orbital Catch is an independent simulation with no affiliation with or endorsement by SpaceX, Google or Apple.
