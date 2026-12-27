# Contributing to Orbital Catch

Start with the [build guide](README.md) or the [Turkish instructions](ONIZLEME.md). Use the Android preview application ID for local play. You can build it with the standard Android debug key.

## Reproducing a flight

When reporting a bug, include the platform, game version, mission, wind, speed setting, assist mode and the last few control inputs. If a daily challenge is involved, include the UTC date or its invite code. For a scoring change, record the expected and actual contact speed, tilt and offset.

## Testing a change

| Area | Command from the project root |
| --- | --- |
| Physics, guidance and scores | `make test` |
| macOS renderer and saves | `make test-mac` |
| Pilot progression | `bash tests/test_career.sh` |
| Ghost tracks, replays and feedback | `bash tests/test_ghost.sh` |
| Android preview and Lint | `(cd android && ./gradlew -I preview.gradle :app:assembleDebug :app:lintDebug)` |

For changes to the simulation, add a reproducible case under `tests/`. For interface changes, try a compact phone and a wide landscape layout. Keep Turkish, English and Brazilian Portuguese strings in sync.

## Sharing a change

Keep the change focused and list the tests that ran. Include the origin and redistribution terms for any new asset. Leave local SDK paths, signing credentials, build outputs and screenshots containing personal information out of the patch. If you find an exposed secret, alert the maintainer privately without posting it in an issue.
