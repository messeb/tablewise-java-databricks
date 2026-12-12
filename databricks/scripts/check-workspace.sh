#!/usr/bin/env bash
# Read-only preflight check: shows what scripts/bundle.sh will detect (catalog, warehouse, edition)
# and whether the model endpoints exist. Changes nothing in the workspace.
#
#   ./scripts/check-workspace.sh [-p profile]
#
# Needs: databricks CLI (authenticated) and jq.
set -uo pipefail
cd "$(dirname "$0")/.."
source scripts/detect.sh

ok() { printf '  \033[32m✔\033[0m %s\n' "$*"; }
warn() { printf '  \033[33m!\033[0m %s\n' "$*"; }

tablewise_detect "$@" || exit 1

LLM_ENDPOINT="${TABLEWISE_LLM_ENDPOINT:-databricks-meta-llama-3-3-70b-instruct}"
EMBEDDING_ENDPOINT="${TABLEWISE_EMBEDDING_ENDPOINT:-databricks-gte-large-en}"

echo "Detected"
ok "edition: $([[ "$TW_EDITION" == free ]] && echo "Databricks Free Edition" || echo "paid workspace")"
ok "catalog: $BUNDLE_VAR_catalog (available: $(tr '\n' ' ' <<<"$TW_CATALOGS"))"
ok "SQL warehouse: $(jq -r --arg id "$BUNDLE_VAR_warehouse_id" '.[] | select(.id == $id) | .name' <<<"$TW_WAREHOUSES") ($BUNDLE_VAR_warehouse_id)"
ok "model serving best-effort: $BUNDLE_VAR_serving_best_effort"

echo
echo "Foundation Model API"
for ep in "$LLM_ENDPOINT" "$EMBEDDING_ENDPOINT"; do
  if state="$(_tw_dbx serving-endpoints get "$ep")"; then
    ok "$ep: $(jq -r '.state.ready // "available"' <<<"$state")"
  else
    warn "$ep not found; set --var llm_endpoint=/embedding_endpoint=. The service falls back locally."
  fi
done

echo
echo "Vector Search"
vs="$(_tw_dbx vector-search-endpoints list-endpoints | _tw_items)"
if [[ "$TW_EDITION" == free ]] && [[ "$(jq 'length' <<<"$vs")" -ge 1 ]] && ! jq -e '.[] | select(.name | test("tablewise-vs$"))' <<<"$vs" >/dev/null; then
  warn "Free Edition allows one vector search endpoint and '$(jq -r '.[0].name' <<<"$vs")' exists; delete it first"
else
  ok "$(jq 'length' <<<"$vs") endpoint(s); the bundle creates or reuses 'tablewise-vs'"
fi

echo
echo "Next steps"
echo "  ./scripts/bundle.sh deploy -t dev"
echo "  ./scripts/bundle.sh run -t dev tablewise_setup"
echo "  ./scripts/print-app-env.sh dev > ../.env.databricks"
