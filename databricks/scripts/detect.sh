# Sourced by bundle.sh, check-workspace.sh and print-app-env.sh.
# Detects catalog, SQL warehouse and edition of the workspace (read-only) and exports them as
# BUNDLE_VAR_* so `databricks bundle` picks them up. Values you set yourself win:
#   BUNDLE_VAR_catalog=my_catalog ./scripts/bundle.sh deploy -t dev
#
# Uses the profile from DATABRICKS_CONFIG_PROFILE, or -p/--profile in the arguments.
# Also writes .databricks/bundle/<target>/variable-overrides.json, so afterwards a plain
# `databricks bundle deploy -t <target>` uses the detected values too.

_tw_profile=()
_tw_target=dev
_tw_find_args() {
  while [[ $# -gt 0 ]]; do
    case "$1" in
      -p|--profile) _tw_profile=(--profile "$2"); shift ;;
      --profile=*) _tw_profile=(--profile "${1#--profile=}") ;;
      -t|--target) _tw_target="$2"; shift ;;
      --target=*) _tw_target="${1#--target=}" ;;
    esac
    shift
  done
}

_tw_dbx() { databricks "$@" "${_tw_profile[@]}" -o json 2>/dev/null; }
# The CLI prints either a plain array or an object that wraps one.
_tw_items() { jq -c 'if type == "array" then . else (.catalogs // .warehouses // .endpoints // []) end' 2>/dev/null || echo '[]'; }

TW_STARTER_WAREHOUSE="Serverless Starter Warehouse"
TW_SYSTEM_CATALOGS='^(system|samples|hive_metastore|__databricks_internal)$'

# tablewise_detect [args...]: sets TW_CATALOGS, TW_WAREHOUSES, TW_EDITION and exports BUNDLE_VAR_catalog,
# BUNDLE_VAR_warehouse_id, BUNDLE_VAR_serving_best_effort. Returns 1 with a message if something is missing.
tablewise_detect() {
  _tw_find_args "$@"
  command -v jq >/dev/null || { echo "detect: jq is required" >&2; return 1; }
  _tw_dbx current-user me >/dev/null || { echo "detect: cannot reach the workspace (databricks auth login, or -p <profile>)" >&2; return 1; }

  TW_CATALOGS="$(_tw_dbx catalogs list | _tw_items | jq -r '.[].name')"
  TW_WAREHOUSES="$(_tw_dbx warehouses list | _tw_items)"

  # Free Edition: default catalog "workspace", no "main", only the built-in starter warehouse.
  local starter count
  starter="$(jq -r --arg n "$TW_STARTER_WAREHOUSE" '.[] | select(.name == $n) | .id' <<<"$TW_WAREHOUSES" | head -1)"
  count="$(jq 'length' <<<"$TW_WAREHOUSES")"
  TW_EDITION=paid
  if grep -qx workspace <<<"$TW_CATALOGS" && ! grep -qx main <<<"$TW_CATALOGS" && [[ "$count" -le 1 && -n "$starter" ]]; then
    TW_EDITION=free
  fi

  # Catalog: workspace default namespace, else "main", else the first non-system catalog.
  if [[ -z "${BUNDLE_VAR_catalog:-}" ]]; then
    local default
    default="$(_tw_dbx settings default-namespace get | jq -r '.namespace.value // .value // empty' 2>/dev/null)"
    if [[ -n "$default" ]] && grep -qx "$default" <<<"$TW_CATALOGS" && ! grep -qE "$TW_SYSTEM_CATALOGS" <<<"$default"; then
      BUNDLE_VAR_catalog="$default"
    elif grep -qx main <<<"$TW_CATALOGS"; then
      BUNDLE_VAR_catalog=main
    else
      BUNDLE_VAR_catalog="$(grep -vE "$TW_SYSTEM_CATALOGS" <<<"$TW_CATALOGS" | head -1)"
    fi
  fi
  [[ -n "${BUNDLE_VAR_catalog:-}" ]] || { echo "detect: no usable Unity Catalog catalog found; set BUNDLE_VAR_catalog" >&2; return 1; }

  # Warehouse: the starter warehouse, else the first serverless one, else the first one.
  if [[ -z "${BUNDLE_VAR_warehouse_id:-}" ]]; then
    BUNDLE_VAR_warehouse_id="${starter:-$(jq -r '([.[] | select(.enable_serverless_compute == true)] + .)[0].id // empty' <<<"$TW_WAREHOUSES")}"
  fi
  [[ -n "${BUNDLE_VAR_warehouse_id:-}" ]] || { echo "detect: no SQL warehouse found; create one or set BUNDLE_VAR_warehouse_id" >&2; return 1; }

  # Free Edition limits custom model serving: a failing endpoint deployment only warns there.
  : "${BUNDLE_VAR_serving_best_effort:=$([[ "$TW_EDITION" == free ]] && echo true || echo false)}"

  export BUNDLE_VAR_catalog BUNDLE_VAR_warehouse_id BUNDLE_VAR_serving_best_effort

  mkdir -p ".databricks/bundle/$_tw_target"
  jq -n --arg c "$BUNDLE_VAR_catalog" --arg w "$BUNDLE_VAR_warehouse_id" --arg b "$BUNDLE_VAR_serving_best_effort" \
    '{catalog: $c, warehouse_id: $w, serving_best_effort: $b}' > ".databricks/bundle/$_tw_target/variable-overrides.json"
}
