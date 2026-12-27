#!/bin/bash
# Builds the signed app. Works offline once the libraries are in Gradle's cache; the first time run: ONLINE=1 ./build.sh
# Anything given goes to Gradle: -Pstore for the Play Store, -Ptest for a test app beside the real one (see app/build.gradle)
set -euo pipefail; cd "$(dirname "$0")"
export JAVA_HOME=${JAVA_HOME:-$(ls -d "$HOME"/.jdks/jdk-21* | head -1)}
GRADLE=${GRADLE:-$(ls "$HOME"/.gradle/wrapper/dists/gradle-8.14-all/*/gradle-8.14/bin/gradle | head -1)}
"$GRADLE" ${ONLINE:+-Dorg.gradle.internal.http.socketTimeout=180000} $([ -n "${ONLINE:-}" ] || echo --offline) -q :app:assembleRelease "$@"
ls -l app/build/outputs/apk/release/*.apk
