#!/usr/bin/env bash
# `databricks bundle` with catalog, warehouse and edition detected from the workspace.
#
#   ./scripts/bundle.sh deploy -t dev
#   ./scripts/bundle.sh run -t dev tablewise_setup
#   ./scripts/bundle.sh destroy -t dev
#
# Needs: databricks CLI (authenticated) and jq.
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/detect.sh
tablewise_detect "$@"
echo "catalog=$BUNDLE_VAR_catalog warehouse=$BUNDLE_VAR_warehouse_id edition=$TW_EDITION" >&2
exec databricks bundle "$@"
