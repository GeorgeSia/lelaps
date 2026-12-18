#!/usr/bin/env bash
# Runs the Gradle step that downloads plugins and libraries, so that a short outage of Maven Central or the
# Gradle plugin portal (as seen from GitHub's runners) does not fail the job.
#
# Even with the restored Gradle cache, Gradle asks the plugin portal again once a day: it re-checks the
# "no jar here" answer for each plugin marker after 24 hours. The cache is otherwise complete, so --offline
# works then (checked locally with the network blocked). Order:
#   1. online, as normal;
#   2. offline, from the restored cache; if that works, later Gradle steps of this job use
#      ${GRADLE_OFFLINE:-} (set through $GITHUB_ENV) and stay offline too;
#   3. online again after 1 minute, then after 2 more minutes.
# Failures: daily data 2026-12-15 and -18, CI 2026-12-16.
# Usage: .github/scripts/gradle-retry.sh <gradle arguments>
set -u
./gradlew "$@" && exit 0
echo "Gradle failed, probably a download problem. Trying with the saved copy only (offline)."
if ./gradlew --offline "$@"; then
  echo "GRADLE_OFFLINE=--offline" >> "${GITHUB_ENV:-/dev/null}"
  echo "Worked offline: the next Gradle steps of this job run offline too."
  exit 0
fi
for wait in 60 120; do
  echo "Offline did not work either (something new to download). Trying online again in $wait seconds."
  sleep "$wait"
  ./gradlew "$@" && exit 0
done
exit 1
