#!/usr/bin/env bash
# Runs Gradle up to 3 times, waiting 1 and then 2 minutes in between. Used only for steps that download
# plugins and libraries: GitHub's shared runners sometimes cannot reach Maven Central or the Gradle plugin
# portal for a while (daily data 2026-12-15, CI 2026-12-16).
# Usage: .github/scripts/gradle-retry.sh <gradle arguments>
set -u
for try in 1 2 3; do
  ./gradlew "$@" && exit 0
  if [ "$try" = 3 ]; then exit 1; fi
  echo "Gradle failed (try $try of 3), probably a download problem. Trying again."
  sleep $((try * 60))
done
