#!/bin/sh
# Retry dependency transfer rate limits only; never retry a failed test.
set -eu
log=$(mktemp)
trap 'rm -f "$log"' EXIT
attempt=1
while :; do
    if [ "$attempt" -eq 1 ]; then
        if mvn -B -ntp "$@" >"$log" 2>&1; then cat "$log"; exit 0; else code=$?; fi
    else
        if mvn -B -ntp -U "$@" >"$log" 2>&1; then cat "$log"; exit 0; else code=$?; fi
    fi
    cat "$log"
    if [ "$attempt" -ge 3 ] || ! grep -Ei 'Could not transfer artifact|Failed to (read artifact descriptor|collect dependencies|resolve dependencies)|Could not resolve' "$log" | grep -Eq '429|Too Many Requests' || grep -Eq 'There are test failures|COMPILATION ERROR|Failures: [1-9][0-9]*|Errors: [1-9][0-9]*' "$log"; then
        exit "$code"
    fi
    delay=$((attempt * 10))
    printf 'Maven dependency rate limited; retry %s/3 after %ss.\n' "$((attempt+1))" "$delay" >&2
    sleep "$delay"
    attempt=$((attempt+1))
done
