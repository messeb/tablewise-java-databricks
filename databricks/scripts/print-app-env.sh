#!/usr/bin/env bash
# Prints the environment variables the Java service needs for a deployed bundle target.
#   ./scripts/print-app-env.sh dev > ../.env.databricks
# Needs: databricks CLI (authenticated) and jq.
set -euo pipefail
target="${1:-dev}"
cd "$(dirname "$0")/.."
summary="$(databricks bundle summary -t "$target" -o json)"
q() { jq -r "$1 // empty" <<<"$summary"; }
catalog="$(q '.variables.catalog.value')"
schema="$(q '.resources.schemas.tablewise.name')"
cat <<ENV
DATABRICKS_HOST=$(q '.workspace.host')
TABLEWISE_MODE=databricks
TABLEWISE_CATALOG=${catalog}
TABLEWISE_SCHEMA=${schema}
TABLEWISE_VOLUME=$(q '.resources.volumes.landing.name')
TABLEWISE_WAREHOUSE_ID=$(q '.resources.sql_warehouses.tablewise_warehouse.id')
TABLEWISE_LLM_ENDPOINT=$(q '.variables.llm_endpoint.value')
TABLEWISE_NOSHOW_ENDPOINT=$(q '.variables.noshow_endpoint.value')
TABLEWISE_VECTOR_INDEX=${catalog}.${schema}.knowledge_docs_index
# Authentication: either a service principal (recommended) ...
# DATABRICKS_CLIENT_ID=
# DATABRICKS_CLIENT_SECRET=
# ... or a personal access token for local tests:
# DATABRICKS_TOKEN=
ENV
