#!/usr/bin/env bash
# Run Gradle for CI, retrying transient repository/network failures such as
# Maven Central HTTP 429 rate limits. Real build/test failures are not retried.
set -euo pipefail

if [ -f ./gradlew ]; then
  chmod +x ./gradlew 2>/dev/null || true
fi

max_attempts="${ORBITDRIVE_GRADLE_ATTEMPTS:-3}"
attempt=1

while [ "$attempt" -le "$max_attempts" ]; do
  log_file="$(mktemp)"
  set +e
  ./gradlew "$@" 2>&1 | tee "$log_file"
  status="${PIPESTATUS[0]}"
  set -e

  if [ "$status" -eq 0 ]; then
    rm -f "$log_file"
    exit 0
  fi

  if [ "$attempt" -ge "$max_attempts" ] || ! grep -Eqi \
    '429|Too Many Requests|Could not (GET|download|resolve)|Read timed out|Connection (reset|refused)|Temporary failure in name resolution|502 Bad Gateway|503 Service Unavailable|504 Gateway Timeout' \
    "$log_file"; then
    rm -f "$log_file"
    exit "$status"
  fi

  echo "::warning title=Transient Gradle repository failure::Attempt ${attempt}/${max_attempts} hit a transient network/repository error; retrying."
  rm -f "$log_file"
  sleep $((attempt * 10))
  attempt=$((attempt + 1))
done
