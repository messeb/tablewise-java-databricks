#!/usr/bin/env bash
# Prints the environment variables the Java service needs for a deployed bundle target.
#   ./scripts/print-app-env.sh dev > ../.env.databricks
# Needs: databricks CLI (authenticated) and jq.
set -euo pipefail
target="${1:-dev}"
cd "$(dirname "$0")/.."
source scripts/detect.sh
tablewise_detect "${@:2}"
summary="$(databricks bundle summary -t "$target" "${@:2}" -o json)"   # extra args, e.g. -p profile
q() { jq -r "$1 // empty" <<<"$summary"; }
catalog="$(q '.variables.catalog.value')"
schema="$(q '.resources.schemas.tablewise.name')"
warehouse_id="$(q '.variables.warehouse_id.value')"
# The summary has no host when it comes from a CLI login profile; ask the CLI's auth config then.
host="$(q '.workspace.host')"
[[ -z "$host" ]] && host="${DATABRICKS_HOST:-}"
[[ -z "$host" ]] && host="$(databricks auth env "${_tw_profile[@]}" 2>/dev/null | jq -r '.env.DATABRICKS_HOST // empty' 2>/dev/null)"
[[ -z "$host" ]] && host="$(databricks auth describe "${_tw_profile[@]}" -o json 2>/dev/null | jq -r '[.. | objects | .host? // empty] | first // empty' 2>/dev/null)"
[[ -z "$host" ]] && echo "print-app-env: could not find the workspace host; set DATABRICKS_HOST yourself" >&2
cat <<ENV
DATABRICKS_HOST=${host}
TABLEWISE_MODE=databricks
TABLEWISE_CATALOG=${catalog}
TABLEWISE_SCHEMA=${schema}
TABLEWISE_VOLUME=$(q '.resources.volumes.landing.name')
TABLEWISE_WAREHOUSE_ID=${warehouse_id}
TABLEWISE_LLM_ENDPOINT=$(q '.variables.llm_endpoint.value')
TABLEWISE_NOSHOW_ENDPOINT=$(q '.variables.noshow_endpoint.value')
TABLEWISE_VECTOR_INDEX=${catalog}.${schema}.knowledge_docs_index
# Authentication: either a service principal (recommended) ...
# DATABRICKS_CLIENT_ID=
# DATABRICKS_CLIENT_SECRET=
# ... or a personal access token for local tests:
# DATABRICKS_TOKEN=
ENV
