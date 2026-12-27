# Orbital Catch

[Türkçe kurulum ve uçuş rehberi](ONIZLEME.md) · [Flight manual](docs/flight-manual.md) · [Build details](docs/release.md) · [Contributing](CONTRIBUTING.md)

Fly a returning rocket booster through crosswinds. Catch it between the tower arms or deploy the legs and land on a pad or a moving ship. On the ship, match the deck’s motion before touchdown.

![Orbital Catch running on Android during a practice descent over the sea](docs/free-flight.png)

**Version 1.5.0** shares a C++20 simulation between Android and macOS. Android includes a flight school, scored missions, a daily challenge, replay export and a free-flight sandbox. The Android interface supports Turkish, English and Brazilian Portuguese. The Mac version has four missions, training and replay.

## Play your first flight

Choose **Flight School** on Android or press **T** in the Mac menu. In the first lesson the engine starts at 33%. Tap **+** twice or press **W** twice to reach 35%, then keep the booster upright. Use the replay to check your alignment as the pins reach the arms.

## Build on Android

Use JDK 17, Android SDK Platform 37.0, NDK 27.3.13750724 and CMake 3.22.1. Set `ANDROID_HOME` to your SDK directory. The Gradle wrapper downloads the pinned distribution and dependencies on the first build.

From the repository root, build a separate preview for Android 7.0 or later.

```sh
cd android
./gradlew -I preview.gradle :app:assembleDebug
```

Install `android/app/build/outputs/apk/debug/app-debug.apk` on your device. The preview uses `com.orbitalcatch.boosterlander.preview`, so it can coexist with the store version. It uses your local Android debug key. A preview signed on another computer may have a different key.

For an unsigned release build, leave `android/keystore.properties` absent and run `./gradlew :app:bundleRelease` inside `android/`. A published fork should use its own application ID and signing credentials. The separate `verifiedRelease` task is for the original publisher. It checks the original upload certificate and requests a timestamp for the signature digest.

## Build on macOS

Install the Xcode command line tools, then run the following command from the repository root.

```sh
make run
```

Use the arrow keys to select a mission and press **Enter** to fly. Press **P** to watch the autopilot. The desktop renderer loads the shared Android scenery from the repository.

## Explore the source

| Location | What to look for |
| --- | --- |
| [src](src/) | Simulation, collision checks, guidance, rendering and macOS audio |
| [Android bridge](android/app/src/main/cpp/) | JNI boundary and native build |
| [Android game](android/app/src/main/kotlin/com/orbitalcatch/boosterlander/) | Flight controls, career progression, scoring, replays and synthesized sound |
| [Resources](android/app/src/main/res/) | Scenery, launch icons, themes and strings |
| [Tests](tests/) | Flight scenarios, input timing, layout, persistence and replay checks |

Run `make test` with a C++20 compiler. On macOS, `make test-mac` also tests the desktop interface and local saves. See [Contributing](CONTRIBUTING.md) for JVM and Android checks.

## License and credits

The [MIT License](LICENSE) covers the original code, documentation and project artwork to the extent the contributors hold the rights. [Third-party notices](THIRD_PARTY_NOTICES.md) describe the exceptions for the wrapper and legacy icons. Orbital Catch is an independent game. Its simulation is intended for play.

## Code signing policy

See the [code signing policy](docs/signing.md) for the publisher, Android certificate and release checks. The [privacy policy](docs/signing.md#privacy-policy) covers progress, backups and sharing.
