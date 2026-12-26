#!/usr/bin/env bash
# Outbox relay A/B/C, each on a fresh stack with identical code; only configuration differs.
#   A: both relays poll every 100 ms (original behaviour)
#   B: both relays wake on commit
#   C: transaction-service wakes on commit, risk-engine polls (its outbox is not on the decision-latency path)
set -euo pipefail
cd "$(dirname "$0")/.."
run_mode() {
  export TX_OUTBOX_WAKEUP=$2 RISK_OUTBOX_WAKEUP=$3
  docker compose down -v --remove-orphans >/dev/null 2>&1
  docker compose up -d --build --wait --wait-timeout 300 transaction-service risk-engine case-service prometheus >/dev/null
  RATE=100 DURATION=20s ./loadtest/run.sh "warmup-$1" >/dev/null
  for rate in 200 500; do
    RATE=$rate DURATION=60s ./loadtest/run.sh "$1-$rate"
  done
}
rm -f loadtest/results/*.md
run_mode A-poll false false
run_mode B-wakeup-both true true
run_mode C-wakeup-tx true false
