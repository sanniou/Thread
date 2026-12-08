#!/usr/bin/env bash
# Opt-in live probes: hit the real sites, decode real payloads, assert on mapped values.
#
#   ./tools/live-probe.sh            # all sources
#   ./tools/live-probe.sh nmb
#   ./tools/live-probe.sh discourse
#   ./tools/live-probe.sh tieba
#
# They never run in CI (a network-dependent test is a flaky test). A site that refuses this
# network is reported as skipped with the reason, not as a pass.
set -euo pipefail
cd "$(dirname "$0")/.."

source_name="${1:-all}"
case "$source_name" in
  all)       filter='*LiveProbeTest*' ;;
  nmb)       filter='*NmbLiveProbeTest*' ;;
  tieba)     filter='*TiebaLiveProbeTest*' ;;
  discourse) filter='*DiscourseLiveProbeTest*' ;;
  *) echo "usage: $0 [all|nmb|tieba|discourse]" >&2; exit 2 ;;
esac

export THREAD_LIVE_PROBE=1
export JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk}"
exec flock /tmp/thread-gradle.lock ./gradlew :core-data:jvmTest \
  --tests "$filter" --console=plain -i
