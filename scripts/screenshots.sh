#!/usr/bin/env bash
# Regenerates docs/images/*.png from the running compose stack.
set -euo pipefail
cd "$(dirname "$0")/.."
docker run --rm --network riskstream_default \
  -v "$PWD/dashboard/scripts:/scripts:ro" -v "$PWD/docs/images:/out" \
  -e BASE_URL=http://dashboard -e OUT_DIR=/out \
  mcr.microsoft.com/playwright:v1.66.0-noble \
  bash -c "mkdir -p /tmp/shots && cd /tmp/shots && npm init -y >/dev/null && npm i --silent playwright@1.66.0 && cp /scripts/screenshots.mjs . && node screenshots.mjs"
