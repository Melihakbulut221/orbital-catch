#!/usr/bin/env bash
# Local JVM checks. No Android runtime or network access is required.
set -euo pipefail
cd "$(dirname "$0")/.."
src=android/app/src/main/kotlin/com/orbitalcatch/boosterlander
sources=("$src/L.kt" "$src/PilotCareer.kt" "$src/CompanyState.kt" "$src/FlightCircuit.kt" "$src/FlightRecords.kt" tests/career/*.kt)
out=$(mktemp -d "${TMPDIR:-/tmp}/orbitalcatch-career.XXXXXXXX")
trap 'rm -rf "$out"' EXIT

if [[ -z ${JAVA_HOME:-} && -x "$HOME/Library/Java/temurin-17/Contents/Home/bin/java" ]]; then
    export JAVA_HOME="$HOME/Library/Java/temurin-17/Contents/Home"
fi
if [[ -n ${JAVA_HOME:-} ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi

if command -v kotlinc >/dev/null; then
    kotlinc "${sources[@]}" -include-runtime -d "$out/checks.jar"
    java -jar "$out/checks.jar"
else
    # An existing Gradle distribution includes a standalone Kotlin compiler.
    # Read the pinned distribution name without invoking Gradle or its wrapper.
    dist=$(sed -n 's|^distributionUrl=.*/\(gradle-.*\)\.zip$|\1|p' android/gradle/wrapper/gradle-wrapper.properties)
    cache="${GRADLE_USER_HOME:-$HOME/.gradle}/wrapper/dists"
    libs=("$cache/$dist"/*/"${dist%-*}/lib")
    lib=${libs[0]}
    if [[ ! -d "$lib" ]]; then
        echo "Use kotlinc on PATH or a locally cached $dist distribution." >&2
        exit 1
    fi
    stdlib=("$lib"/kotlin-stdlib-[0-9]*.jar)
    java -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect \
        -classpath "${stdlib[0]}" "${sources[@]}" -d "$out/checks.jar"
    java -cp "$out/checks.jar:${stdlib[0]}" com.orbitalcatch.boosterlander.CareerChecksKt
fi
