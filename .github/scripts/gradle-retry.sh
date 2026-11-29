#!/usr/bin/env bash
# Runs ./gradlew with the given arguments up to three times, pausing 30 s and then 60 s between attempts (ADR 0012;
# GRADLE_RETRY_PAUSE_S changes the 30 s unit):
# Maven Central and the Gradle plugin portal have answered 429 or failed the plugin resolution of a CI run. Used for
# the first Gradle invocation of a job, which resolves the build's plugins; the exit code is the last attempt's.
set -uo pipefail

attempts=3
for attempt in $(seq 1 "$attempts"); do
  ./gradlew --console=plain "$@"
  status=$?
  if [ "$status" -eq 0 ]; then
    exit 0
  fi
  if [ "$attempt" -lt "$attempts" ]; then
    pause=$((attempt * ${GRADLE_RETRY_PAUSE_S:-30}))
    echo "::warning::Gradle failed (exit $status, attempt $attempt of $attempts); retrying in ${pause} s."
    sleep "$pause"
  fi
done
exit "$status"
