#!/usr/bin/env bash
# Runs k6 against the compose stack and measures submit-to-decision latency from risk-engine's database.
#   RATE=200 DURATION=60s ./loadtest/run.sh <label>
set -euo pipefail
cd "$(dirname "$0")/.."
LABEL=${1:-run}
RATE=${RATE:-200}
DURATION=${DURATION:-60s}
RUN_ID="$(date +%Y%m%d%H%M%S)"
ACCOUNTS=${ACCOUNTS:-200000}
OUT=loadtest/results
mkdir -p "$OUT/raw"

echo "run $RUN_ID: $RATE req/s for $DURATION"
docker run --rm --network riskstream_default -v "$PWD/loadtest:/scripts:ro" -v "$PWD/$OUT/raw:/out" \
  -e RATE="$RATE" -e DURATION="$DURATION" -e RUN_ID="$RUN_ID" -e ACCOUNTS="$ACCOUNTS" \
  grafana/k6:2.4.0 run --quiet --summary-export "/out/k6-$RUN_ID.json" /scripts/submit.js > "$OUT/raw/k6-$RUN_ID.txt" 2>&1 || true
# The summary export includes setup_data (the gateway token); drop it.
jq "del(.setup_data)" "$OUT/raw/k6-$RUN_ID.json" > "$OUT/raw/k6-$RUN_ID.tmp" && mv "$OUT/raw/k6-$RUN_ID.tmp" "$OUT/raw/k6-$RUN_ID.json"

SENT=$(jq '.metrics["http_reqs"].count' "$OUT/raw/k6-$RUN_ID.json")
OK=$(jq '.metrics.checks.passes' "$OUT/raw/k6-$RUN_ID.json")
DROPPED=$(jq '.metrics.dropped_iterations.count // 0' "$OUT/raw/k6-$RUN_ID.json")
HTTP=$(jq -r '.metrics.http_req_duration | "p50 \(.med|.*100|floor/100) ms, p95 \(.["p(95)"]|.*100|floor/100) ms, p99 \(.["p(99)"]|.*100|floor/100) ms"' "$OUT/raw/k6-$RUN_ID.json")

# Wait until every accepted transaction has a decision (or 120 s pass).
psql() { docker compose exec -T postgres psql -U riskstream -d riskdb -At -c "$1"; }
for _ in $(seq 1 120); do
  DECIDED=$(psql "SELECT count(*) FROM decisions WHERE account_id LIKE 'acc-load-$RUN_ID-%'")
  [ "$DECIDED" -ge "$OK" ] && break
  sleep 1
done
STATS=$(psql "SELECT count(*),
   trunc(extract(epoch FROM (max(decided_at) - min(received_at)))::numeric, 3),
   trunc((percentile_cont(0.50) WITHIN GROUP (ORDER BY extract(epoch FROM decided_at - received_at)) * 1000)::numeric, 1),
   trunc((percentile_cont(0.95) WITHIN GROUP (ORDER BY extract(epoch FROM decided_at - received_at)) * 1000)::numeric, 1),
   trunc((percentile_cont(0.99) WITHIN GROUP (ORDER BY extract(epoch FROM decided_at - received_at)) * 1000)::numeric, 1),
   trunc((max(extract(epoch FROM decided_at - received_at)) * 1000)::numeric, 1)
 FROM decisions WHERE account_id LIKE 'acc-load-$RUN_ID-%'")
IFS='|' read -r N SPAN P50 P95 P99 MAX <<<"$STATS"
# Truncated, never rounded up. Span = first accept to last decision, so this slightly understates throughput.
TPUT=$(python3 -c "import math; print(math.floor($N / $SPAN * 10) / 10)")

CPU=$(sysctl -n machdep.cpu.brand_string 2>/dev/null || grep -m1 'model name' /proc/cpuinfo | cut -d: -f2)
DOCKER=$(docker info --format '{{.NCPU}} CPUs, {{.MemTotal}} bytes RAM')
cat <<MD | tee "$OUT/$RUN_ID-$LABEL.md"
### $LABEL ($RUN_ID)
- Settings: k6 constant-arrival-rate $RATE req/s for $DURATION, $ACCOUNTS accounts, 6 partitions, 1 replica per service, trace sampling ${TRACE_SAMPLING:-0.1}, outbox wakeup-on-commit: transaction-service=${TX_OUTBOX_WAKEUP:-true}, risk-engine=${RISK_OUTBOX_WAKEUP:-false}
- Host: $CPU; Docker: $DOCKER
- HTTP: $SENT requests (incl. 1 login), $OK submits returned 201, $DROPPED iterations dropped by k6; accept latency $HTTP
- Decisions: $N of $OK decided ($(psql "SELECT count(*) FILTER (WHERE outcome <> 'APPROVE') FROM decisions WHERE account_id LIKE 'acc-load-$RUN_ID-%'") REVIEW/DECLINE); throughput $TPUT decisions/s (first accept to last decision: ${SPAN}s)
- Submit-to-decision latency: p50 $P50 ms, p95 $P95 ms, p99 $P99 ms, max $MAX ms
MD
