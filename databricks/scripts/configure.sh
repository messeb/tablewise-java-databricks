#!/usr/bin/env bash
# Detects catalog, SQL warehouse and edition once and stores them in
# .databricks/bundle/<target>/variable-overrides.json. Afterwards the plain CLI works:
#
#   ./scripts/configure.sh -t dev [-p profile]
#   databricks bundle deploy -t dev
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/detect.sh
tablewise_detect "$@"
echo "Wrote .databricks/bundle/$_tw_target/variable-overrides.json:"
cat ".databricks/bundle/$_tw_target/variable-overrides.json"
