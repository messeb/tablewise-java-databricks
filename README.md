<p align="center">
  <img src="docs/assets/readme-header.png" alt="Tablewise: reservations in a Java service, intelligence on Databricks" width="100%">
</p>

# Tablewise

[![CI](https://github.com/messeb/tablewise-java-databricks/actions/workflows/ci.yml/badge.svg)](https://github.com/messeb/tablewise-java-databricks/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
![Java 25](https://img.shields.io/badge/Java-25-orange)
![Spring Boot 4](https://img.shields.io/badge/Spring%20Boot-4-6db33f)
![Databricks SDK](https://img.shields.io/badge/Databricks-SDK%20for%20Java-ff3621)

A demo restaurant reservation system that shows **what a Java service can do with Databricks**. It uses the [Databricks SDK for Java](https://github.com/databricks/databricks-sdk-java) for everything: LLM endpoints, Vector Search, a custom model behind Model Serving, SQL on a warehouse, Genie, Jobs and Unity Catalog volumes. Every capability also has a **local fallback**, so the app runs fully offline.

- **The app** (`app/`): Java 25, Spring Boot 4. It runs locally or in a **Cloudflare Container** (`cloudflare/`).
- **The data product** (`databricks/`): a **Databricks Asset Bundle** with a Lakeflow pipeline, jobs, a model, a warehouse, a vector search endpoint and a volume.

> 📖 **[Databricks review: what each feature contributes →](docs/databricks-review.md)**
> 🧭 [Use cases and data flow](docs/use-cases.md) · 🧅 [Architecture: onion + DDD](docs/architecture.md)

## What it does

| In the app | Powered by (Databricks) | Offline fallback |
|---|---|---|
| Book with "table for 4 at Luna, Friday 8pm" | Foundation Model API (chat → JSON) | Regex parser |
| No-show risk for each booking; risky ones need confirmation | MLflow model in Unity Catalog → Model Serving | Logistic regression trained in-process |
| Concierge answers from menus and house rules | Vector Search (managed embeddings) + LLM | TF-IDF + templates |
| Dashboard: KPIs, covers, leaderboard, 14-day forecast | SQL Warehouse over gold tables + forecast job | SQL on the app DB |
| "Ask your data" | Genie, or LLM text-to-SQL behind a read-only guard | Question templates |
| Review sentiment and topics | LLM per review; AI Functions in SQL for all reviews | Keyword rules |
| Start and watch data jobs | Lakeflow Jobs | In-process task runner |
| Events into the lakehouse | Files API → UC Volume → Auto Loader → AUTO CDC | Local folder |

## Quick start (local, no Databricks)

```bash
cd app
mvn spring-boot:run          # JDK 25+
open http://localhost:8080
```

The app seeds four restaurants and 120 days of booking history into H2. Without `DATABRICKS_HOST` it stays in local mode. A `~/.databrickscfg` on its own does **not** switch it to Databricks.

```bash
mvn test                                   # 70 tests: domain, use cases, adapters, fallback run, ArchUnit
pip install pandas numpy scikit-learn pytest && pytest databricks/tests   # job logic, offline
```

## Deploy the Databricks side

```bash
cd databricks
./scripts/configure.sh -t dev                   # once: detects catalog + warehouse, stores them for the CLI
databricks bundle deploy -t dev
databricks bundle run -t dev tablewise_setup    # seed → pipeline → forecast, insights, model → endpoint
./scripts/print-app-env.sh dev > ../.env.databricks
```

### Free Edition or paid workspace

The bundle hardcodes neither a catalog nor a warehouse. `scripts/configure.sh` detects both and writes them to `.databricks/bundle/<target>/variable-overrides.json`, which the plain `databricks bundle` commands read. `scripts/bundle.sh <args>` detects and runs in one step.

| | Detected as |
|---|---|
| Catalog | the workspace default namespace (`workspace` on Free Edition), else `main`, else the first non-system catalog |
| SQL warehouse | the *Serverless Starter Warehouse*, else the first serverless one, else the first one |
| Edition | Free Edition if the catalog is `workspace`, there is no `main` and the only warehouse is the starter warehouse. Model serving is then best-effort: if the endpoint cannot be created, the job only warns and the app scores locally |

To override, set the values yourself, for example `BUNDLE_VAR_catalog=my_catalog ./scripts/bundle.sh deploy -t dev`, or call `databricks bundle deploy --var catalog=… --var warehouse_id=…`. Free Edition allows one vector search endpoint, which `tablewise-vs` uses.

The app makes the same check. With Databricks configured, **Operations → Platform status** shows *Free Edition* or *paid workspace* and lists settings that do not fit, for example a catalog that does not exist.

Then start the app against it:

```bash
set -a; source ../.env.databricks; set +a
export DATABRICKS_TOKEN=...            # or DATABRICKS_CLIENT_ID / DATABRICKS_CLIENT_SECRET
cd ../app && mvn spring-boot:run
```

In the app, open **Operations → Publish knowledge**, then run the `tablewise_knowledge_index` job to build the vector index.

**Optional Genie space:** create a Genie space over `gold_daily_metrics`, `silver_reservations`, `review_insights` and `dim_restaurants`, then set `TABLEWISE_GENIE_SPACE_ID`. The bundle does not create it.

**Service principal (prod):** `databricks bundle deploy -t prod --var app_service_principal=<application-id>` grants run and query permissions. The principal also needs `USE CATALOG`/`USE SCHEMA`, `SELECT` on the tables, `READ VOLUME`/`WRITE VOLUME` on `landing`, and `CAN USE` on the warehouse.

> 💸 On paid workspaces the vector search endpoint is billed while it exists. Run `databricks bundle destroy -t <target>` when you are done.

## Run on Cloudflare

```bash
cd cloudflare
npm install
npx wrangler secret put DATABRICKS_CLIENT_ID
npx wrangler secret put DATABRICKS_CLIENT_SECRET
npx wrangler secret put DEMO_PASSWORD        # optional basic auth (user "demo")
# set DATABRICKS_HOST, TABLEWISE_WAREHOUSE_ID, … under "vars" in wrangler.jsonc
npx wrangler deploy                          # builds ../Dockerfile (linux/amd64), needs Docker
```

The Worker routes every request to one named container instance (`standard-1`, sleeps after 15 minutes). The container disk is ephemeral, so set `TABLEWISE_DB_URL` to Postgres or Lakebase to keep bookings.

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `TABLEWISE_MODE` | `auto` | `local`, `databricks`, or `auto` (Databricks first, local on error) |
| `DATABRICKS_HOST` | – | Workspace URL; without it the app stays local |
| `TABLEWISE_CATALOG` / `TABLEWISE_SCHEMA` / `TABLEWISE_VOLUME` | `main` / `tablewise` / `landing` | Where the data product lives |
| `TABLEWISE_WAREHOUSE_ID` | – | SQL warehouse for analytics |
| `TABLEWISE_LLM_ENDPOINT` | `databricks-meta-llama-3-3-70b-instruct` | Chat endpoint; must accept string `content` |
| `TABLEWISE_NOSHOW_ENDPOINT` | `tablewise-noshow` | Serving endpoint of the no-show model |
| `TABLEWISE_VECTOR_INDEX` | `<catalog>.<schema>.knowledge_docs_index` | Vector index |
| `TABLEWISE_GENIE_SPACE_ID` | – | Optional Genie space |
| `TABLEWISE_DB_URL` | H2 file | JDBC URL (Postgres / Lakebase) |

## Repository layout

```
app/          Spring Boot service: domain, ports, local + Databricks adapters, fallback proxy, web UI
databricks/   Asset bundle: resources/*.yml, pipeline SQL, job scripts, offline tests
cloudflare/   Worker + Container config
docs/         Use cases, Databricks review, images
Dockerfile    Image for the service
```

## Contributing

Contributions are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md) and the [Code of Conduct](CODE_OF_CONDUCT.md). Report security issues as described in [SECURITY.md](SECURITY.md).

## Support

See [SUPPORT.md](SUPPORT.md) or open a [discussion](https://github.com/messeb/tablewise-java-databricks/discussions).

## License

MIT, see [LICENSE](LICENSE).
